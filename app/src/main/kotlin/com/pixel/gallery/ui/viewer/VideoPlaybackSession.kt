package com.pixel.gallery.ui.viewer

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.view.Surface
import android.view.SurfaceView
import androidx.compose.runtime.*
import androidx.media3.common.*
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp4.Mp4Extractor
import com.pixel.gallery.MainActivity
import com.pixel.gallery.R
import com.pixel.gallery.data.repository.*
import com.pixel.gallery.services.VideoPlaybackService
import java.util.UUID
import kotlinx.coroutines.*

private const val COMPATIBILITY_FRAME_TIMEOUT_MS = 8_000L
private const val PRIMARY_FRAME_TIMEOUT_MS = 4_000L

/** View-only playback state. Never changes the media file or the image renderer. */
class VideoPlaybackSession internal constructor(
    val activity: MainActivity?,
    context: Context,
    val uri: String,
    private val sourceKey: String,
    private val repository: VideoSettingsRepository,
    initialSettings: VideoSettings,
    val motionPhoto: Boolean,
    val onEnded: () -> Unit,
    initialWindowState: VideoWindowSnapshot? = null,
    private val sourceMimeType: String? = null,
) {
    private val restoredWindow = initialWindowState?.takeIf { !motionPhoto && it.uri == uri }
    val id = UUID.randomUUID().toString()
    private val appContext = context.applicationContext
    private val localVideo = Uri.parse(uri).scheme.let { it == "content" || it == "file" }
    var settings = initialSettings
        private set
    var muted by mutableStateOf(restoredWindow?.muted ?: initialSettings.muted)
        private set
    var speed by mutableFloatStateOf(restoredWindow?.speed ?: if (initialSettings.rememberSpeed) initialSettings.lastSpeed else 1f)
        private set
    var firstFrame by mutableStateOf(false)
    var videoSize by mutableStateOf(VideoSize.UNKNOWN)
        private set
    var native by mutableStateOf<NativeVideoPlayback?>(null)
        private set
    var surface: SurfaceView? = null
    var texture: android.view.TextureView? = null
    internal val outputReadiness = VideoOutputReadiness()
    private val outputScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var retainedFrame by mutableStateOf<Bitmap?>(null)
        private set
    private var retainedFrameJob: Job? = null
    var retainedFrameMayClear by mutableStateOf(false)
        private set
    internal fun onActivityResumed() { retainedFrameMayClear = true }
    var contentRotationDegrees: Int = 0
    var onPresentationCheckpoint: (() -> Unit)? = null
    var captureBusy by mutableStateOf(false)
    var error by mutableStateOf(false)
        private set
    private var released = false
    private var active = false
    private var routeVisible = false
    private var activityVisible = true
    private var inPip = false
    private var pipEntering = false
    private var videoOutputAttached = false
    private var outputCheck: Job? = null
    private var surfaceProbe: Job? = null
    private var awaitingAudioReturnOutput = false
    private var pipSourceRect: Rect? = null
    private var lastPipParams: PictureInPictureParams? = null
    private var pipAudioRequested = false
    private val hasBackgroundAudio get() = pipAudioRequested || settings.backgroundAction == VideoBackgroundAction.AUDIO
    val playbackRequested: Boolean get() = wantsPlay
    private val pipAction = "${appContext.packageName}.VIDEO_PIP.$id"
    private var pipActionState: Pair<Boolean, Boolean>? = null
    private var pipActions = emptyList<RemoteAction>()
    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (released || activity?.videoSession !== this@VideoPlaybackSession ||
                activity.isInPictureInPictureMode != true) return
            when (intent.getStringExtra("command")) {
                "listen" -> listenInBackground()
                "toggle" -> togglePlay()
                "mute" -> toggleMute()
            }
        }
    }

    internal fun preparePipTransition() {
        pipEntering = true
        activity?.prepareVideoPip(pipSourceRect)
    }
    private var wantsPlay = restoredWindow?.wantsPlay ?: (motionPhoto || initialSettings.autoplay)
    private var applyingPolicy = false
    private var audioRegistered = false
    private var initialPosition = restoredWindow?.position ?:
        if (!motionPhoto && initialSettings.rememberPosition) repository.position(sourceKey) else 0L
    private val openingPosition = initialPosition

    val player: ExoPlayer = ExoPlayer.Builder(context, VideoRenderersFactory(context))
        // Keep the current compressed GOP seekable when the video track is disabled.
        // Otherwise enabling it can reset the audio stream as well. The allocator's
        // existing byte budget and Media3's back-buffer pressure fallback still apply.
        .setLoadControl(DefaultLoadControl.Builder().setBackBuffer(0, true).build())
        .setMediaSourceFactory(DefaultMediaSourceFactory(context, DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setMp4ExtractorFlags(Mp4Extractor.FLAG_READ_MOTION_PHOTO_METADATA)))
        .build()

    init {
        androidx.core.content.ContextCompat.registerReceiver(appContext, pipReceiver,
            IntentFilter(pipAction), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        ViewerLoadMetrics.event(
            "VIDEO_SESSION_CREATE",
            "session=$id uri=$uri sourceKey=$sourceKey motionPhoto=$motionPhoto " +
                "autoplay=${initialSettings.autoplay} background=${initialSettings.backgroundAction} " +
                "rememberPosition=${initialSettings.rememberPosition} " +
                "pid=${android.os.Process.myPid()} media3=${MediaLibraryInfo.VERSION}",
        )
        speed = speed.takeIf { it in VideoPlaybackSpeeds } ?: 1f
        player.setAudioAttributes(AudioAttributes.DEFAULT, true)
        player.setHandleAudioBecomingNoisy(true)
        player.setWakeMode(C.WAKE_MODE_LOCAL)
        if (ViewerLoadMetrics.isEnabled) {
            var sequence = 0L
            var previousCallbackNs = 0L
            player.setVideoFrameMetadataListener { ptsUs, releaseNs, format, _ ->
                val nowNs = System.nanoTime()
                ViewerLoadMetrics.videoFrame(
                    "session=$id seq=${++sequence} callbackNanos=$nowNs ptsUs=$ptsUs " +
                        "releaseNanos=$releaseNs callbackGapNs=${if (previousCallbackNs == 0L) -1 else nowNs - previousCallbackNs} " +
                        "generation=${outputReadiness.generation} fps=${format.frameRate}",
                )
                previousCallbackNs = nowNs
            }
        }
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onVideoDecoderReleased(eventTime: AnalyticsListener.EventTime, decoderName: String) {
                ViewerLoadMetrics.event("VIDEO_DECODER_RELEASED", "session=$id decoder=$decoderName")
            }
            override fun onAudioUnderrun(eventTime: AnalyticsListener.EventTime, bufferSize: Int,
                bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
                ViewerLoadMetrics.event("VIDEO_AUDIO_UNDERRUN", "session=$id bufferMs=$bufferSizeMs elapsedMs=$elapsedSinceLastFeedMs")
            }
            override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime,
                decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                ViewerLoadMetrics.event("VIDEO_DECODER_INIT",
                    "session=$id decoder=$decoderName durationMs=$initializationDurationMs initializedMs=$initializedTimestampMs")
            }
            override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                ViewerLoadMetrics.event("VIDEO_DROPPED_FRAMES", "session=$id count=$droppedFrames elapsedMs=$elapsedMs")
            }
            override fun onVideoFrameProcessingOffset(eventTime: AnalyticsListener.EventTime,
                totalProcessingOffsetUs: Long, frameCount: Int) {
                ViewerLoadMetrics.event("VIDEO_PROCESSING_OFFSET",
                    "session=$id sumUs=$totalProcessingOffsetUs count=$frameCount")
            }
            override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
                // TextureView confirms latching in onSurfaceTextureUpdated instead.
                if (native == null && !outputReadiness.texture && outputReadiness.owns(output)) {
                    outputReadiness.rendered(output)
                    surface?.takeIf { it.holder.surface === output }?.let { confirmSurfaceBuffer(it) }
                }
            }
        })
        player.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                if (native != null) return
                firstFrame = true
                ViewerLoadMetrics.event(
                    "VIDEO_FIRST_FRAME",
                    videoDiagnostics(),
                )
                updatePipParams()
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                ViewerLoadMetrics.event(
                    "VIDEO_PLAY_WHEN_READY",
                    "requested=$playWhenReady reason=$reason ${videoDiagnostics()}",
                )
                if (!applyingPolicy && native == null) {
                    wantsPlay = playWhenReady
                    checkpoint()
                    refreshAudioService()
                    updatePipParams()
                }
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                ViewerLoadMetrics.event(
                    "VIDEO_PLAYBACK_STATE",
                    "state=${playbackStateName(playbackState)} code=$playbackState ${videoDiagnostics()}",
                )
                if (native != null) return
                if (playbackState == Player.STATE_READY && initialPosition > 0) {
                    if (restoredWindow == null && player.duration > 0 && initialPosition >= player.duration - 1000) player.seekTo(0)
                    initialPosition = 0
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (!firstFrame && active && routeVisible && activityVisible && !motionPhoto) {
                        useCompatibilityDecoder("ended_without_picture")
                    } else completed()
                }
                checkVideoOutput()
            }
            override fun onTracksChanged(tracks: Tracks) {
                checkVideoOutput()
            }
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                checkVideoOutput()
            }
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) checkpoint()
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                // Track selection is intentionally changed to audio-only while the
                // activity is in the background. Media3 reports UNKNOWN at that
                // point; keeping the last real dimensions prevents the returning
                // surface from making a one-frame 16:9 layout jump.
                if (videoSize.width > 0 && videoSize.height > 0) {
                    this@VideoPlaybackSession.videoSize = videoSize
                }
                ViewerLoadMetrics.event(
                    "VIDEO_SIZE",
                    "size=${videoSize.width}x${videoSize.height} ratio=${videoSize.pixelWidthHeightRatio} ${videoDiagnostics()}",
                )
                updatePipParams()
            }
            override fun onPlayerError(error: PlaybackException) {
                ViewerLoadMetrics.event(
                    "VIDEO_PLAYER_ERROR",
                    "error=${error.errorCodeName} message=${error.message ?: "none"} ${videoDiagnostics()}",
                )
                val containerParsingFailed = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                useCompatibilityDecoder(error.errorCodeName, preferAvformat = containerParsingFailed)
            }
        })
        applyOptions()
        player.setMediaItem(MediaItem.fromUri(uri), initialPosition)
        player.prepare()
    }

    private fun useCompatibilityDecoder(reason: String, preferAvformat: Boolean = false) {
        if (released || native != null || error) return
        val position = if (firstFrame) player.currentPosition else openingPosition
        ViewerLoadMetrics.event(
            "VIDEO_COMPATIBILITY_DECODER",
            "reason=$reason ${videoDiagnostics()}",
        )
        outputCheck?.cancel()
        outputCheck = null
        surfaceProbe?.cancel()
        val fallback = runCatching {
            NativeVideoPlayback(appContext, Uri.parse(uri), position,
                preferAvformat = preferAvformat,
                renderTextSubtitles = sourceMimeType != "video/mpeg" && sourceMimeType != "video/mpeg2",
                onVideoSize = { size ->
                    videoSize = size
                    updatePipParams()
                },
                onComplete = ::completed,
                onInterrupted = ::pause,
                onFailure = ::failPlayback)
        }.getOrElse {
            android.util.Log.w("GalleryVideo", "Could not initialize the compatibility decoder", it)
            failPlayback()
            return
        }
        native = fallback
        firstFrame = false
        videoSize = VideoSize.UNKNOWN
        videoOutputAttached = false
        player.stop()
        applyOptions()
        applyPolicy()
    }

    private fun failPlayback() {
        error = true
        wantsPlay = false
        ViewerLoadMetrics.event("VIDEO_PLAYBACK_FAILED", videoDiagnostics())
        applyPolicy()
        updatePipParams()
    }

    internal val canUseSoftwareDecoder: Boolean get() = !motionPhoto && native == null && !error

    internal fun playWithSoftwareDecoder() {
        if (canUseSoftwareDecoder) useCompatibilityDecoder("requested_by_user")
    }

    private fun checkVideoOutput() {
        val visibleOutput = active && routeVisible && (activityVisible || inPip) && videoOutputAttached &&
            !awaitingAudioReturnOutput && !error
        val compatibility = native != null
        val primaryReady = !motionPhoto && player.playbackState == Player.STATE_READY
        val shouldCheck = visibleOutput &&
            (compatibility && !outputReadiness.isBuffered ||
                primaryReady && (!outputReadiness.isBuffered || missingAudioTrack() || missingSeekableTimeline()))
        if (!shouldCheck) {
            outputCheck?.cancel()
            outputCheck = null
            return
        }
        if (outputCheck?.isActive == true) return
        val generation = outputReadiness.generation
        val wait = when {
            compatibility -> COMPATIBILITY_FRAME_TIMEOUT_MS
            missingSeekableTimeline() -> 500L
            missingAudioTrack() || !firstFrame && !player.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO) -> 500L
            else -> PRIMARY_FRAME_TIMEOUT_MS
        }
        outputCheck = outputScope.launch {
            delay(wait)
            outputCheck = null
            if (generation != outputReadiness.generation) return@launch
            if (compatibility) {
                if (outputReadiness.isBuffered) return@launch
                native?.stop()
                failPlayback()
            } else {
                val incompleteTimeline = player.playbackState == Player.STATE_READY && missingSeekableTimeline()
                val reason = when {
                    incompleteTimeline -> "local_video_without_seekable_timeline"
                    missingAudioTrack() -> "no_selected_audio_track"
                    outputReadiness.isBuffered -> return@launch
                    player.currentTracks.isTypeSelected(C.TRACK_TYPE_VIDEO) -> "no_picture_on_bound_output"
                    else -> "no_selected_video_track"
                }
                useCompatibilityDecoder(reason, preferAvformat = incompleteTimeline)
            }
        }
    }

    private fun missingAudioTrack(): Boolean {
        val tracks = player.currentTracks
        return tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)
    }

    private fun missingSeekableTimeline(): Boolean =
        localVideo && !player.isCurrentMediaItemSeekable && player.duration <= 0L

    internal fun onTextureFrame(output: Surface) {
        if (!outputReadiness.owns(output) || outputReadiness.isBuffered) return
        outputReadiness.rendered(output)
        pictureAvailable()
    }

    private fun pictureAvailable() {
        outputCheck?.cancel()
        outputCheck = null
        if (!firstFrame) {
            firstFrame = true
            ViewerLoadMetrics.event("VIDEO_FIRST_FRAME", videoDiagnostics())
        }
        native?.onPictureAvailable()
        updatePipParams()
        checkVideoOutput()
    }

    /**
     * Capture one small cover before Android tears down the SurfaceView on background.
     * This is a transition cover only; it is released after the replacement output
     * has presented a frame and is never kept as a media cache.
     */
    internal fun captureRetainedFrame(reason: String) {
        val autoPip = settings.backgroundAction == VideoBackgroundAction.PIP &&
            wantsPlay && active && routeVisible && firstFrame && pipSupported
        if (inPip || pipEntering || activity?.isVideoPip == true || autoPip) return
        retainedFrameMayClear = false
        if (released || retainedFrame != null || retainedFrameJob?.isActive == true) return
        if (!outputReadiness.isBuffered) return
        val view = surface ?: return
        val output = view.holder.surface
        if (!output.isValid && texture == null) return
        val sourceWidth = native?.width ?: videoSize.width
        val sourceHeight = native?.height ?: videoSize.height
        if (sourceWidth <= 0 || sourceHeight <= 0) return
        val scale = minOf(1f, 720f / maxOf(sourceWidth, sourceHeight).toFloat())
        val width = (sourceWidth * scale).toInt().coerceAtLeast(1)
        val height = (sourceHeight * scale).toInt().coerceAtLeast(1)
        retainedFrameJob = outputScope.launch {
            val frame = try {
                withTimeoutOrNull(180) { captureSessionFrame(this@VideoPlaybackSession, width, height) }
            } catch (_: CancellationException) {
                null
            } catch (_: Exception) {
                null
            }
            // A successful outgoing copy remains valid after the surface is unbound.
            if (frame != null && !released) {
                retainedFrame = frame
                ViewerLoadMetrics.event(
                    "VIDEO_RETAINED_FRAME",
                    "reason=$reason size=${frame.width}x${frame.height} ${videoDiagnostics()}",
                )
            } else {
                frame?.recycle()
                ViewerLoadMetrics.event(
                    "VIDEO_RETAINED_FRAME_MISS",
                    "reason=$reason ${videoDiagnostics()}",
                )
            }
            retainedFrameJob = null
        }
    }

    internal fun clearRetainedFrame() {
        if (retainedFrame != null) ViewerLoadMetrics.event("VIDEO_COVER_CLEAR", videoDiagnostics())
        // Compose/RenderThread may still reference the published bitmap.
        retainedFrame = null
    }

    internal fun clearRetainedFrame(expected: Bitmap, generation: Int) {
        if (retainedFrame === expected && retainedFrameMayClear && outputReadiness.canReveal(generation)) {
            clearRetainedFrame()
        }
    }

    private fun confirmSurfaceBuffer(view: SurfaceView, nativeOutput: Boolean = false) {
        val output = view.holder.surface
        val generation = outputReadiness.generation
        surfaceProbe?.cancel()
        surfaceProbe = outputScope.launch {
            // Keep probing this output through slow initial decode. Stop once a buffer is available.
            withTimeoutOrNull(if (nativeOutput) COMPATIBILITY_FRAME_TIMEOUT_MS else PRIMARY_FRAME_TIMEOUT_MS) {
                while (outputReadiness.owns(output, generation) && !released) {
                    val copied = try {
                        withTimeoutOrNull(100) { captureVideoFrame(view, 1, 1) }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { null }
                    if (copied != null) {
                        copied.recycle()
                        if (!outputReadiness.owns(output, generation)) break
                        outputReadiness.bufferAvailable(output, generation)
                        ViewerLoadMetrics.event("VIDEO_BUFFER_AVAILABLE", "generation=$generation ${videoDiagnostics()}")
                        if (nativeOutput) outputReadiness.rendered(output)
                        pictureAvailable()
                        break
                    }
                    delay(60)
                }
            }
        }
    }

    fun updateSettings(value: VideoSettings) {
        if (settings == value) return
        settings = value
        ViewerLoadMetrics.event(
            "VIDEO_SETTINGS_UPDATE",
            "autoplay=${value.autoplay} background=${value.backgroundAction} muted=${value.muted} " +
                "speed=${value.lastSpeed} ${videoDiagnostics()}",
        )
        applyOptions()
        applyPolicy()
    }

    private fun applyOptions() {
        player.volume = if (muted) 0f else 1f
        player.setPlaybackSpeed(speed)
        player.repeatMode = if (motionPhoto || settings.endAction == VideoEndAction.LOOP) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        native?.configure(muted, speed, motionPhoto || settings.endAction == VideoEndAction.LOOP)
    }

    fun toggleMute() { muted = !muted; applyOptions(); updatePipParams() }
    fun setSpeed(value: Float): Boolean {
        if (value !in VideoPlaybackSpeeds) return false
        if (native?.setSpeed(value) == false) return false
        speed = value
        player.setPlaybackSpeed(value)
        if (settings.rememberSpeed) repository.update { it.copy(lastSpeed = value) }
        return true
    }

    fun updateVisibility(isActive: Boolean, isRouteVisible: Boolean, isActivityVisible: Boolean, isInPip: Boolean) {
        if (active == isActive && routeVisible == isRouteVisible &&
            activityVisible == isActivityVisible && inPip == isInPip) return
        ViewerLoadMetrics.event(
            "VIDEO_VISIBILITY",
            "active=$isActive routeVisible=$isRouteVisible activityVisible=$isActivityVisible " +
                "inPip=$isInPip ${videoDiagnostics()}",
        )
        if (active && (!isActive || !isRouteVisible || !isActivityVisible)) checkpoint()
        if (isActivityVisible && !isInPip && !activityVisible) pipAudioRequested = false
        active = isActive
        routeVisible = isRouteVisible
        activityVisible = isActivityVisible
        if (inPip && !isInPip && !isActivityVisible && !pipAudioRequested) wantsPlay = false
        inPip = isInPip
        if (inPip || activityVisible) pipEntering = false
        applyPolicy()
        updatePipParams()
    }

    private fun applyPolicy() {
        if (released) return
        val allowed = !error && active && routeVisible && (activityVisible || inPip || pipEntering ||
            (!motionPhoto && hasBackgroundAudio))
        applyingPolicy = true
        player.playWhenReady = allowed && wantsPlay && native == null
        // Audio-only playback must not keep decoding an invisible video track.
        val audioOnly = !activityVisible && !inPip && !pipEntering && hasBackgroundAudio
        if (audioOnly) awaitingAudioReturnOutput = true
        if (!audioOnly && videoOutputAttached) awaitingAudioReturnOutput = false
        val disableVideo = audioOnly || awaitingAudioReturnOutput
        if (player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO) != disableVideo) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, disableVideo).build()
        }
        native?.setPlaybackPolicy(
            play = allowed && wantsPlay && (videoOutputAttached || audioOnly),
            preview = allowed && !disableVideo && videoOutputAttached,
        )
        applyingPolicy = false
        ViewerLoadMetrics.event(
            "VIDEO_POLICY",
            "allowed=$allowed audioOnly=$audioOnly waitingOutput=$awaitingAudioReturnOutput wantsPlay=$wantsPlay applying=$applyingPolicy " +
                "${videoDiagnostics()}",
        )
        refreshAudioService()
        checkVideoOutput()
    }

    internal fun onVideoOutputAttached(attached: Boolean) {
        videoOutputAttached = attached
        outputCheck?.cancel()
        outputCheck = null
        surfaceProbe?.cancel()
        if (attached && native != null && !outputReadiness.texture) {
            surface?.let { confirmSurfaceBuffer(it, nativeOutput = true) }
        }
        // Queue the real output before re-enabling the video renderer. Audio continues
        // while Android recreates the window; no placeholder decoder is needed.
        if (native != null || (attached && awaitingAudioReturnOutput)) applyPolicy()
        else checkVideoOutput()
    }

    fun togglePlay() {
        if (error || released) return
        wantsPlay = !wantsPlay
        if (wantsPlay && player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        applyPolicy()
        updatePipParams()
    }

    fun pause() { wantsPlay = false; checkpoint(); applyPolicy(); updatePipParams() }
    fun play() {
        if (error || released) return
        wantsPlay = true
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        applyPolicy()
        updatePipParams()
    }

    fun stopBackgroundPlayback() {
        wantsPlay = false
        pipAudioRequested = false
        checkpoint()
        audioRegistered = false
        VideoPlaybackService.drop(appContext, id)
        applyPolicy()
        updatePipParams()
    }

    private fun listenInBackground() {
        val host = activity ?: return
        if (!host.isInPictureInPictureMode || released) return
        pipAudioRequested = true
        refreshAudioService()
        if (!audioRegistered) {
            pipAudioRequested = false
            return
        }
        // Disable auto-enter before unpinning, retaining this session and user settings.
        updatePipParams()
        if (!host.moveTaskToBack(true)) {
            pipAudioRequested = false
            refreshAudioService()
            updatePipParams()
        }
    }
    private fun completed() {
        if (!motionPhoto) repository.savePosition(sourceKey, 0)
        wantsPlay = false
        applyPolicy()
        updatePipParams()
        if (!motionPhoto && active && routeVisible && settings.endAction == VideoEndAction.NEXT) onEnded()
    }

    fun checkpoint() {
        if (released || motionPhoto || !settings.rememberPosition) return
        val position = native?.currentPosition?.toLong() ?: player.currentPosition
        val duration = native?.duration?.toLong() ?: player.duration
        repository.savePosition(sourceKey, if (duration > 0 && position >= duration - 1000) 0 else position)
    }

    internal fun windowSnapshot() = VideoWindowSnapshot(
        uri = uri,
        position = (native?.currentPosition?.toLong() ?: player.currentPosition).coerceAtLeast(0),
        wantsPlay = wantsPlay,
        muted = muted,
        speed = speed,
    )

    val pipSupported: Boolean get() = activity?.packageManager?.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) == true
    fun enterPip(): Boolean {
        val host = activity ?: return false
        if (!pipSupported || motionPhoto || !active || !routeVisible || !firstFrame) return false
        pipAudioRequested = false
        checkpoint()
        onPresentationCheckpoint?.invoke()
        updatePipParams()
        preparePipTransition()
        val entered = runCatching { host.enterPictureInPictureMode(pipParams()) }.getOrDefault(false)
        if (!entered) { pipEntering = false; host.cancelVideoPip() }
        return entered
    }

    fun onUserLeaveHint() {
        if (active && routeVisible) onPresentationCheckpoint?.invoke()
        if (!pipAudioRequested && settings.backgroundAction == VideoBackgroundAction.PIP && wantsPlay && active && routeVisible && firstFrame) {
            updatePipParams()
            activity?.armVideoPip(pipSourceRect)
            pipEntering = true
            if (Build.VERSION.SDK_INT < 31) enterPip()
        }
    }

    private fun pipParams(): PictureInPictureParams {
        val width = native?.width ?: videoSize.width
        val height = native?.height ?: videoSize.height
        val pixelRatio = videoSize.pixelWidthHeightRatio
        val rawRatio = if (width > 0 && height > 0) width.toFloat() * pixelRatio / height else 16f / 9f
        val ratio = (if (contentRotationDegrees % 180 != 0) 1f / rawRatio else rawRatio).coerceIn(1f / 2.39f, 2.39f)
        val builder = PictureInPictureParams.Builder().setAspectRatio(Rational((ratio * 10000).toInt(), 10000))
            .setActions(pipControls())
        if (activity?.isVideoPipLayoutLocked != true && activity?.isVideoPip != true) {
            (texture ?: surface)?.let { view ->
                val rect = Rect()
                if (view.isAttachedToWindow && view.getGlobalVisibleRect(rect) && !rect.isEmpty) pipSourceRect = rect
            }
        }
        pipSourceRect?.let(builder::setSourceRectHint)
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setSeamlessResizeEnabled(true)
            builder.setAutoEnterEnabled(!motionPhoto && active && routeVisible && wantsPlay && firstFrame &&
                pipSourceRect != null && !pipAudioRequested && settings.backgroundAction == VideoBackgroundAction.PIP)
        }
        return builder.build()
    }

    private fun pipControls(): List<RemoteAction> {
        val state = wantsPlay to muted
        if (pipActionState == state) return pipActions
        fun action(command: String, icon: Int, label: Int): RemoteAction {
            val intent = Intent(pipAction).setPackage(appContext.packageName).putExtra("command", command)
            val pending = PendingIntent.getBroadcast(appContext, "$id:$command".hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val text = appContext.getString(label)
            return RemoteAction(Icon.createWithResource(appContext, icon), text, text, pending)
        }
        pipActions = listOf(
            action("listen", R.drawable.ic_pip_headphones, R.string.video_pip_listen),
            action("toggle", if (wantsPlay) R.drawable.ic_pip_pause else R.drawable.ic_pip_play,
                if (wantsPlay) R.string.video_background_pause else R.string.video_resume),
            action("mute", if (muted) R.drawable.ic_pip_volume_off else R.drawable.ic_pip_volume_on,
                if (muted) R.string.video_unmute else R.string.video_mute),
        )
        pipActionState = state
        return pipActions
    }

    fun updatePipParams() {
        if (activity?.videoSession !== this || !pipSupported || released) return
        val params = pipParams()
        if (params == lastPipParams) return
        runCatching {
            activity?.setPictureInPictureParams(params)
            lastPipParams = params
            ViewerLoadMetrics.event("VIDEO_PIP_PARAMS", "session=$id source=$pipSourceRect " +
                "ratio=${params.aspectRatio} locked=${activity?.isVideoPipLayoutLocked}")
        }
    }

    private fun refreshAudioService() {
        val needed = !error && !motionPhoto && active && routeVisible && hasBackgroundAudio &&
            (wantsPlay || pipAudioRequested || (audioRegistered && !activityVisible))
        if (needed && !audioRegistered) {
            audioRegistered = VideoPlaybackService.retain(appContext, this)
            if (!audioRegistered && !activityVisible) pause()
        } else if (!needed && audioRegistered) {
            audioRegistered = false
            VideoPlaybackService.drop(appContext, id)
        } else if (needed && audioRegistered) {
            VideoPlaybackService.refresh(appContext, id)
        }
    }

    fun release() {
        ViewerLoadMetrics.event(
            "VIDEO_SESSION_RELEASE",
            videoDiagnostics() + " surfaceGeneration=${outputReadiness.generation}",
        )
        checkpoint()
        onPresentationCheckpoint?.invoke()
        onPresentationCheckpoint = null
        released = true
        runCatching { appContext.unregisterReceiver(pipReceiver) }
        retainedFrameJob?.cancel()
        retainedFrameJob = null
        clearRetainedFrame()
        outputScope.cancel()
        VideoPlaybackService.drop(appContext, id)
        native?.release()
        player.release()
        surface = null
    }

    internal fun diagnosticsSnapshot(): String = videoDiagnostics()

    private fun videoDiagnostics(): String {
        val output = surface?.holder?.surface
        val textureView = texture
        val counters = if (ViewerLoadMetrics.isEnabled) player.videoDecoderCounters?.let {
            " videoRendered=${it.renderedOutputBufferCount} videoDropped=${it.droppedBufferCount}" +
                " videoSkipped=${it.skippedOutputBufferCount} maxConsecutiveDropped=${it.maxConsecutiveDroppedBufferCount}"
        } ?: "" else ""
        return "session=$id firstFrame=$firstFrame native=${native != null} " +
            "playback=${playbackStateName(player.playbackState)} playWhenReady=${player.playWhenReady} " +
            "isPlaying=${player.isPlaying} position=${player.currentPosition} duration=${player.duration} " +
            "size=${videoSize.width}x${videoSize.height} " +
            "surfaceValid=${output?.isValid ?: false} textureAvailable=${textureView?.isAvailable ?: false} " +
            "outputGeneration=${outputReadiness.generation} outputReady=${outputReadiness.isReady} " +
            "outputBuffered=${outputReadiness.isBuffered} active=$active routeVisible=$routeVisible " +
            "activityVisible=$activityVisible inPip=$inPip released=$released" +
            " audioSelected=${player.currentTracks.isTypeSelected(C.TRACK_TYPE_AUDIO)}$counters" +
            (native?.let { " compatibilityPosition=${it.currentPosition} compatibilityAudioTracks=${it.audioTracks}" } ?: "")
    }

    private fun playbackStateName(value: Int): String = when (value) {
        Player.STATE_IDLE -> "IDLE"
        Player.STATE_BUFFERING -> "BUFFERING"
        Player.STATE_READY -> "READY"
        Player.STATE_ENDED -> "ENDED"
        else -> value.toString()
    }
}
