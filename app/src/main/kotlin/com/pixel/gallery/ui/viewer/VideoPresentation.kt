package com.pixel.gallery.ui.viewer

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import java.util.concurrent.atomic.AtomicBoolean

/** Surface readiness and cover changes invalidate this layer, not controls/zoom/layout parents. */
@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun VideoPresentation(
    session: VideoPlaybackSession?,
    firstFrameModel: Any?,
    presented: Boolean,
    aspectRatio: Float,
    texture: Boolean,
    keepScreenOn: Boolean,
) {
    val opening = LocalViewerOpening.current
    val openingRunning = opening?.isRunning == true
    val showSurface = !openingRunning && session?.firstFrame == true && presented && session.outputReadiness.isBuffered
    val openingPreview = opening?.preview
    val cover = session?.retainedFrame
    val generation = session?.outputReadiness?.generation
    val mayClear = session?.retainedFrameMayClear == true
    val canFinishHandoff = showSurface && (openingPreview != null || (cover != null && mayClear))
    val view = LocalView.current
    if (Build.VERSION.SDK_INT >= 29 && view.isHardwareAccelerated) {
        DisposableEffect(session, cover, openingPreview, generation, canFinishHandoff, mayClear, view) {
            val observer = view.viewTreeObserver
            var active = true
            val callback = if (session != null && generation != null &&
                canFinishHandoff && observer.isAlive) Runnable {
                // Frame-commit callbacks may run on RenderThread. Touch session state on main only.
                view.post {
                    if (active) {
                        ViewerLoadMetrics.event("VIDEO_HANDOFF_COMMITTED",
                            "session=${session.id} generation=$generation")
                        if (session.outputReadiness.canReveal(generation)) opening?.clearVideoPreview()
                        if (cover != null) session.clearRetainedFrame(cover, generation)
                    }
                }
            } else null
            if (callback != null) {
                observer.registerFrameCommitCallback(callback)
                view.invalidate()
            }
            onDispose {
                active = false
                if (callback != null && observer.isAlive) observer.unregisterFrameCommitCallback(callback)
            }
        }
    } else {
        LaunchedEffect(session, cover, openingPreview, generation, canFinishHandoff, mayClear) {
            if (session != null && generation != null && canFinishHandoff) {
                withFrameNanos { }
                withFrameNanos { }
                if (session.outputReadiness.canReveal(generation)) opening?.clearVideoPreview()
                if (cover != null) session.clearRetainedFrame(cover, generation)
            }
        }
    }
    session?.let { playback ->
        key(playback, playback.native) {
            VideoOutputSurface(playback, aspectRatio, texture, keepScreenOn,
                // Keep the output attached, and start drawing its window cutout only when ready.
                Modifier.fillMaxSize().drawWithContent { if (showSurface) drawContent() })
        }
    }
    if (cover == null && (!showSurface || openingPreview != null)) {
        if (!openingRunning) {
            openingPreview?.takeUnless { it.isRecycled }?.let { bitmap ->
                Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize())
            }
        }
        if (firstFrameModel != null) {
            // The SurfaceView is composed separately from the animated, clipped poster.
            val posterModifier = Modifier.fillMaxSize()
                .then(if (openingRunning) Modifier.viewerVisualMotion { opening.visual } else Modifier)
            GlideImage(firstFrameModel, contentDescription = null, contentScale = ContentScale.Fit,
                requestBuilderTransform = { it.dontTransform().format(DecodeFormat.PREFER_RGB_565)
                    .diskCacheStrategy(com.pixel.gallery.glide.DiagnosticCachePolicy.disk(DiskCacheStrategy.RESOURCE)).override(720) },
                modifier = posterModifier)
        }
    }
    cover?.let { bitmap ->
        val drawn = remember(bitmap) { AtomicBoolean(false) }
        Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().drawWithContent {
                drawContent()
                if (drawn.compareAndSet(false, true)) {
                    ViewerLoadMetrics.event("VIDEO_COVER_DRAW",
                        "session=${session?.id} generation=$generation showSurface=$showSurface")
                }
            })
    }
}
