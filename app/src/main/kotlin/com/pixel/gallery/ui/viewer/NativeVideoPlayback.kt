package com.pixel.gallery.ui.viewer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.PowerManager
import android.util.Log
import android.view.Surface
import androidx.core.content.ContextCompat
import androidx.media3.common.VideoSize
import com.pixel.gallery.utils.startsWithMpegPack
import java.io.FileNotFoundException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia.VideoTrack.Orientation

/** Software playback for containers or video tracks the primary player could not show. */
class NativeVideoPlayback internal constructor(
    private val context: Context,
    uri: Uri,
    position: Long,
    preferAvformat: Boolean,
    renderTextSubtitles: Boolean,
    private val onVideoSize: (VideoSize) -> Unit,
    private val onComplete: () -> Unit,
    private val onInterrupted: () -> Unit,
    private val onFailure: () -> Unit,
) {
    private val vlc = LibVLC(context, arrayListOf("--no-video-title-show", "--avcodec-hw=none").apply {
        // VLC eagerly initializes its text renderer, even for an MPEG clip with no subtitles.
        if (!renderTextSubtitles) add("--text-renderer=none")
        if (ViewerLoadMetrics.isEnabled) add("--verbose=2")
    })
    private val player: MediaPlayer
    private var descriptor: AssetFileDescriptor? = null
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "${context.packageName}:video")
    private var hasAudioFocus = false
    private val audioFocus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        .setOnAudioFocusChangeListener { change -> if (change < 0) onInterrupted() }
        .build()
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onInterrupted()
    }
    private var muted = false
    private var speed = 1f
    private var loop = false
    private var playRequested = false
    private var previewAllowed = false
    private var pictureAvailable = false
    private var runningRequested = false
    private var resumePosition = position.coerceAtLeast(0)
    private var reportedDuration = 0L
    private var stopped = false
    private var size = VideoSize.UNKNOWN

    val isPlaying get() = !stopped && playRequested && player.isPlaying
    val currentPosition get() = when {
        stopped -> 0L
        resumePosition > 0 -> resumePosition
        else -> {
            val time = player.time
            val length = duration
            if (time > 0) {
                if (length > 0) time.coerceAtMost(length) else time
            } else {
                val fraction = player.position
                if (length > 0 && fraction in 0f..1f) (fraction.toDouble() * length).toLong() else 0L
            }
        }
    }
    val duration: Long get() {
        if (stopped) return 0L
        val length = player.length
        if (length > 0) reportedDuration = length
        return reportedDuration
    }
    val canSeek get() = !stopped && player.isSeekable
    val width get() = size.width
    val height get() = size.height
    internal val audioTracks get() = if (stopped) 0 else player.audioTracksCount

    init {
        player = try {
            MediaPlayer(vlc)
        } catch (error: Throwable) {
            vlc.release()
            throw error
        }
        try {
            val media = if (uri.scheme == "content") {
                val file = context.contentResolver.openAssetFileDescriptor(uri, "r")
                    ?: throw FileNotFoundException(uri.toString())
                descriptor = file
                Media(vlc, file)
            } else {
                Media(vlc, uri)
            }
            try {
                val programStream = descriptor?.startsWithMpegPack() ?: if (uri.scheme == "file") {
                    runCatching {
                        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.startsWithMpegPack() }
                    }.getOrNull() == true
                } else false
                // The PS demuxer can expose byte progress even when its clock does
                // not advance. Prefer the bundled timestamp-based demuxer for PS.
                if (preferAvformat || programStream) media.addOption(":demux=avformat,any")
                media.setHWDecoderEnabled(false, false)
                player.media = media
            } finally {
                media.release()
            }
            player.setEventListener(::onEvent)
            ContextCompat.registerReceiver(context, noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        } catch (error: Throwable) {
            player.release()
            vlc.release()
            descriptor?.close()
            throw error
        }
    }

    private fun onEvent(event: MediaPlayer.Event) {
        if (stopped) return
        when (event.type) {
            MediaPlayer.Event.Playing -> {
                player.rate = speed
                applyVolume()
                seekToResumePosition()
                if (!runningRequested) player.pause()
            }
            MediaPlayer.Event.SeekableChanged -> seekToResumePosition()
            MediaPlayer.Event.LengthChanged -> {
                if (event.lengthChanged > 0) reportedDuration = event.lengthChanged
                seekToResumePosition()
            }
            MediaPlayer.Event.Vout, MediaPlayer.Event.ESSelected -> updateSizeFromTrack()
            MediaPlayer.Event.EndReached -> {
                runningRequested = false
                if (!loop || !playRequested) onComplete()
                applyPlayback()
            }
            MediaPlayer.Event.EncounteredError -> {
                stop()
                onFailure()
            }
        }
    }

    private fun seekToResumePosition() {
        if (resumePosition <= 0 || !canSeek) return
        val length = duration
        val resume = resumePosition
        if (length <= 0 && !pictureAvailable) return
        resumePosition = 0
        if (length <= 0 || resume < length - 1000) player.setTime(resume, false)
    }

    fun setSurface(surface: Surface?, width: Int = 0, height: Int = 0) {
        if (stopped) return
        val output = player.vlcVout
        if (output.areViewsAttached()) output.detachViews()
        pictureAvailable = false
        if (surface == null) return
        output.setVideoSurface(surface, null)
        resizeSurface(width, height)
        output.attachViews { _, _, _, visibleWidth, visibleHeight, sarNum, sarDen ->
            publishSize(visibleWidth, visibleHeight, sarNum, sarDen)
        }
    }

    private fun updateSizeFromTrack() {
        val track = player.currentVideoTrack ?: return
        if (track.orientation in Orientation.LeftTop..Orientation.RightBottom) {
            publishSize(track.height, track.width, track.sarDen, track.sarNum)
        } else {
            publishSize(track.width, track.height, track.sarNum, track.sarDen)
        }
    }

    private fun publishSize(width: Int, height: Int, sarNum: Int, sarDen: Int) {
        if (width <= 0 || height <= 0 || stopped) return
        val ratio = if (sarNum > 0 && sarDen > 0) sarNum.toFloat() / sarDen else 1f
        val dimensions = VideoSize(width, height, ratio)
        if (size != dimensions) {
            size = dimensions
            onVideoSize(dimensions)
        }
    }

    fun resizeSurface(width: Int, height: Int) {
        if (width > 0 && height > 0 && !stopped) player.vlcVout.setWindowSize(width, height)
    }

    fun onPictureAvailable() {
        if (stopped) return
        if (size == VideoSize.UNKNOWN) updateSizeFromTrack()
        pictureAvailable = true
        seekToResumePosition()
        applyPlayback()
    }

    fun configure(muted: Boolean, speed: Float, loop: Boolean) {
        this.muted = muted
        this.loop = loop
        applyVolume()
        setSpeed(speed)
    }

    fun setSpeed(speed: Float): Boolean {
        if (stopped) return false
        this.speed = speed
        player.rate = speed
        return true
    }

    fun setPlaybackPolicy(play: Boolean, preview: Boolean) {
        playRequested = play
        previewAllowed = preview
        applyPlayback()
    }

    private fun applyPlayback() {
        if (stopped) return
        if (playRequested && !hasAudioFocus) {
            hasAudioFocus = audioManager.requestAudioFocus(audioFocus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            if (!hasAudioFocus) {
                onInterrupted()
                return
            }
        } else if (!playRequested) {
            abandonAudioFocus()
        }
        applyVolume()
        val run = playRequested || (previewAllowed && !pictureAvailable)
        if (run == runningRequested) return
        runningRequested = run
        if (run) {
            if (!wakeLock.isHeld) wakeLock.acquire()
            player.play()
        } else {
            if (player.isPlaying) player.pause()
            if (wakeLock.isHeld) wakeLock.release()
        }
    }

    private fun applyVolume() {
        if (!stopped) player.volume = if (playRequested && hasAudioFocus && !muted) 100 else 0
    }

    private fun abandonAudioFocus() {
        if (hasAudioFocus) {
            hasAudioFocus = false
            audioManager.abandonAudioFocusRequest(audioFocus)
        }
    }

    fun start() = setPlaybackPolicy(play = true, preview = previewAllowed)

    fun pause() = setPlaybackPolicy(play = false, preview = previewAllowed)

    fun seekTo(position: Long) {
        if (!canSeek) return
        resumePosition = 0
        player.setTime(position.coerceAtLeast(0), false)
    }

    fun stop() {
        if (stopped) return
        stopped = true
        playRequested = false
        abandonAudioFocus()
        if (wakeLock.isHeld) wakeLock.release()
        context.unregisterReceiver(noisyReceiver)
        // VLC 3 stops synchronously and may wait for the decoder or video output.
        // Keep stop and release on one worker, including when the viewer has closed.
        CoroutineScope(Dispatchers.IO).launch {
            try {
                player.setEventListener(null)
                player.stop()
            } catch (error: Exception) {
                Log.w("GalleryVideo", "Could not stop video decoder", error)
            } finally {
                try {
                    player.release()
                } finally {
                    vlc.release()
                    descriptor?.close()
                }
            }
        }
    }

    fun release() = stop()
}
