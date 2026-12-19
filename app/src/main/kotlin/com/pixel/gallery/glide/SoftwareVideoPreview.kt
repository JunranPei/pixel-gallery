package com.pixel.gallery.glide

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.ImageReader
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import android.util.Size
import com.pixel.gallery.utils.startsWithMpegPack
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** Blocking fallback used only by background metadata and thumbnail workers. */
internal object SoftwareVideoPreview {
    private val decodeSlot = Semaphore(1, true)
    private val main = Handler(Looper.getMainLooper())
    private val durationDispatcher = Dispatchers.IO.limitedParallelism(1)
    private data class DurationKey(val uri: Uri, val modified: Long, val size: Long)
    private val durations = LruCache<DurationKey, Long>(512)

    private inline fun <T> read(
        context: Context,
        uri: Uri,
        metadataOnly: Boolean = false,
        retryWithAvformat: Boolean = false,
        noinline cancelled: (() -> Boolean)? = null,
        block: (LibVLC, Media) -> T?,
    ): T? {
        if (uri.scheme != "file" && uri.scheme != "content") return null
        if (cancelled == null) {
            if (!decodeSlot.tryAcquire(4, TimeUnit.SECONDS)) return null
        } else {
            while (!decodeSlot.tryAcquire(100, TimeUnit.MILLISECONDS)) {
                if (cancelled()) return null
            }
        }
        try {
            if (cancelled?.invoke() == true) return null
            val options = arrayListOf(
                "--text-renderer=none", "--no-audio", "--no-video-title-show",
                "--avcodec-threads=2",
            )
            if (metadataOnly) options.add("--no-video")
            if (cancelled != null) {
                // Automatic GL output can supply RGBX to the RGBA ImageReader.
                options.add("--vout=android-display")
                options.add("--android-display-chroma=RGBA")
            }
            val vlc = LibVLC(context.applicationContext, options)
            try {
                var useAvformat = false
                while (cancelled?.invoke() != true) {
                    val descriptor = if (uri.scheme == "content") {
                        context.contentResolver.openAssetFileDescriptor(uri, "r") ?: return null
                    } else null
                    descriptor.use {
                        val media = if (descriptor != null) Media(vlc, descriptor) else Media(vlc, uri)
                        try {
                            useAvformat = useAvformat || (descriptor?.startsWithMpegPack() ?: runCatching {
                                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.startsWithMpegPack() }
                            }.getOrNull() == true)
                            if (useAvformat) media.addOption(":demux=avformat,any")
                            media.setHWDecoderEnabled(false, false)
                            block(vlc, media)?.let { return it }
                        } finally {
                            media.release()
                        }
                    }
                    if (useAvformat || !retryWithAvformat) break
                    useAvformat = true
                }
                return null
            } finally {
                vlc.release()
            }
        } catch (error: InterruptedException) {
            throw error
        } catch (error: Exception) {
            Log.d("GalleryVideo", "Software preview unavailable: ${error.javaClass.simpleName}")
            return null
        } catch (_: LinkageError) {
            return null
        } finally {
            decodeSlot.release()
        }
    }

    suspend fun duration(context: Context, uri: Uri, modified: Long, size: Long): Long? {
        val key = DurationKey(uri, modified, size)
        durations.get(key)?.let { return it }
        return runInterruptible(durationDispatcher) {
            durations.get(key) ?: read(context, uri, metadataOnly = true) { vlc, media ->
                // The preparser can skip fd:// inputs. Open the demuxer with both
                // outputs disabled, so reading the timeline does not decode video frames.
                val player = MediaPlayer(vlc)
                try {
                    player.media = media
                    player.play()
                    val deadline = SystemClock.elapsedRealtime() + 1200
                    var length = player.length
                    while (length <= 0 && SystemClock.elapsedRealtime() < deadline) {
                        Thread.sleep(25)
                        length = player.length
                    }
                    length.takeIf { it > 0 }?.also { durations.put(key, it) }
                } finally {
                    player.stop()
                    player.release()
                }
            }
        }
    }

    fun Bitmap.isFlatVideoFrame(): Boolean {
        if (config == Bitmap.Config.HARDWARE) return false
        return isFlatVideoFrame(width, height, ::getPixel)
    }

    private inline fun isFlatVideoFrame(width: Int, height: Int, pixelAt: (Int, Int) -> Int): Boolean {
        val center = pixelAt(width / 2, height / 2)
        for (row in 1..7) {
            for (column in 1..7) {
                val pixel = pixelAt((width - 1) * column / 8, (height - 1) * row / 8)
                if (pixel ushr 24 == 0) continue
                for (shift in 0..16 step 8) {
                    val difference = ((pixel ushr shift) and 0xFF) - ((center ushr shift) and 0xFF)
                    if (difference !in -10..10) return false
                }
            }
        }
        return true
    }

    private fun videoTrack(media: Media): IMedia.VideoTrack? {
        if (!media.parse(IMedia.Parse.ParseLocal)) return null
        return (0 until media.trackCount).asSequence().map { media.getTrack(it) }
            .filterIsInstance<IMedia.VideoTrack>().firstOrNull { it.width > 0 && it.height > 0 }
    }

    fun dimensions(context: Context, uri: Uri, mimeType: String): Size? {
        if (mimeType == "video/mpeg" || mimeType == "video/mpeg2" || mimeType == "video/*") {
            readMpegDimensions(context, uri)?.let { return it }
        }
        if (mimeType == "video/ogg" || mimeType == "video/*") {
            readTheoraDimensions(context, uri)?.let { return it }
        }
        return read(context, uri) { _, media ->
            videoTrack(media)?.let { Size(it.width, it.height) }
        }
    }

    private fun readMpegDimensions(context: Context, uri: Uri): Size? = try {
        context.contentResolver.openInputStream(uri)?.buffered()?.use { stream ->
            var startCode = 0
            var width = 0
            var height = 0
            for (offset in 0 until 256 * 1024) {
                val byte = stream.read()
                if (byte < 0) break
                startCode = (startCode shl 8) or byte
                if (startCode == 0x000001B3 && width == 0) {
                    val first = stream.read()
                    val second = stream.read()
                    val third = stream.read()
                    if (third < 0) break
                    width = (first shl 4) or (second shr 4)
                    height = ((second and 0xF) shl 8) or third
                    if (width == 0 || height == 0) break
                } else if (width > 0) {
                    if (startCode == 0x000001B5) {
                        val type = stream.read()
                        val profile = stream.read()
                        val sizeBits = stream.read()
                        if (type shr 4 == 1 && sizeBits >= 0) {
                            width = width or ((((profile and 1) shl 1) or (sizeBits shr 7)) shl 12)
                            height = height or (((sizeBits shr 5) and 3) shl 12)
                            break
                        }
                    } else if (startCode == 0x00000100 || startCode == 0x000001B8) break
                }
            }
            if (width > 0 && height > 0) Size(width, height) else null
        }
    } catch (_: Exception) {
        null
    }

    private fun readTheoraDimensions(context: Context, uri: Uri): Size? = try {
        context.contentResolver.openInputStream(uri)?.buffered()?.use { stream ->
            if (List(4) { stream.read() } != listOf(0x4F, 0x67, 0x67, 0x53)) return@use null
            var signature = 0L
            repeat(64 * 1024) {
                val byte = stream.read()
                if (byte < 0) return@use null
                signature = ((signature shl 8) or byte.toLong()) and 0x00FFFFFFFFFFFFFFL
                if (signature == 0x807468656F7261L) {
                    val fields = IntArray(13) { stream.read() }
                    if (fields.last() < 0 || fields[0] != 3) return@use null
                    val codedWidth = ((fields[3] shl 8) or fields[4]) * 16
                    val codedHeight = ((fields[5] shl 8) or fields[6]) * 16
                    val width = (fields[7] shl 16) or (fields[8] shl 8) or fields[9]
                    val height = (fields[10] shl 16) or (fields[11] shl 8) or fields[12]
                    return@use if (width in 1..codedWidth && height in 1..codedHeight) Size(width, height) else null
                }
            }
            null
        }
    } catch (_: Exception) {
        null
    }

    fun bitmap(
        context: Context, uri: Uri, width: Int, height: Int, cancelled: () -> Boolean,
        representative: Boolean = true,
    ): Bitmap? =
        read(context, uri, retryWithAvformat = true, cancelled = cancelled) { vlc, media ->
            if (cancelled()) return@read null
            val limitWidth = if (width > 0) width.coerceAtMost(384) else 384
            val limitHeight = if (height > 0) height.coerceAtMost(384) else 384
            val images = ArrayBlockingQueue<Unit>(1)
            val attached = CountDownLatch(1)
            ImageReader.newInstance(limitWidth, limitHeight, PixelFormat.RGBA_8888, 2).use { reader ->
                reader.setOnImageAvailableListener({ images.offer(Unit) }, main)
                val player = MediaPlayer(vlc)
                var flatFrame: Bitmap? = null
                var sought = false
                try {
                    player.media = media
                    main.post {
                        try {
                            if (!cancelled()) {
                                player.vlcVout.setVideoSurface(reader.surface, null)
                                player.vlcVout.setWindowSize(limitWidth, limitHeight)
                                // The direct Android output requires a video layout listener.
                                player.vlcVout.attachViews { _, _, _, _, _, _, _ -> }
                            }
                        } finally {
                            attached.countDown()
                        }
                    }
                    attached.await()
                    if (cancelled()) return@read null
                    player.play()
                    val deadline = SystemClock.elapsedRealtime() + 3000
                    while (SystemClock.elapsedRealtime() < deadline) {
                        if (cancelled()) return@read null
                        if (images.poll(100, TimeUnit.MILLISECONDS) != null) {
                            val frame = reader.acquireLatestImage()?.use frameImage@{ image ->
                                val plane = image.planes[0]
                                val pixels = plane.buffer
                                fun pixelAt(x: Int, y: Int): Int {
                                    val index = pixels.position() + y * plane.rowStride + x * plane.pixelStride
                                    val red = pixels.get(index).toInt() and 0xFF
                                    val green = pixels.get(index + 1).toInt() and 0xFF
                                    val blue = pixels.get(index + 2).toInt() and 0xFF
                                    return 0xFF000000.toInt() or (red shl 16) or (green shl 8) or blue
                                }
                                val track = player.currentVideoTrack
                                val aspect = track?.let {
                                    val rotated = it.orientation in IMedia.VideoTrack.Orientation.LeftTop..IMedia.VideoTrack.Orientation.RightBottom
                                    val sar = if (it.sarNum > 0 && it.sarDen > 0) it.sarNum.toFloat() / it.sarDen else 1f
                                    val ratio = it.width * sar / it.height
                                    if (rotated) 1f / ratio else ratio
                                }?.takeIf { it.isFinite() && it > 0f } ?: image.width.toFloat() / image.height
                                val cropWidth = minOf(image.width, (image.height * aspect).roundToInt()).coerceAtLeast(1)
                                val cropHeight = (cropWidth / aspect).roundToInt().coerceIn(1, image.height)
                                val left = (image.width - cropWidth) / 2
                                val top = (image.height - cropHeight) / 2
                                if (flatFrame != null && isFlatVideoFrame(cropWidth, cropHeight) { x, y ->
                                        pixelAt(left + x, top + y)
                                    }) return@frameImage null
                                val scale = minOf(1f, limitWidth.toFloat() / cropWidth, limitHeight.toFloat() / cropHeight)
                                val outputWidth = (cropWidth * scale).roundToInt().coerceAtLeast(1)
                                val outputHeight = (cropHeight * scale).roundToInt().coerceAtLeast(1)
                                val colors = IntArray(outputWidth * outputHeight)
                                for (y in 0 until outputHeight) {
                                    val sourceY = top + y * cropHeight / outputHeight
                                    for (x in 0 until outputWidth) {
                                        val sourceX = left + x * cropWidth / outputWidth
                                        colors[y * outputWidth + x] = pixelAt(sourceX, sourceY)
                                    }
                                }
                                Bitmap.createBitmap(colors, outputWidth, outputHeight, Bitmap.Config.ARGB_8888)
                            }
                            if (frame != null) {
                                if (!representative || !frame.isFlatVideoFrame()) return@read frame
                                if (flatFrame == null) flatFrame = frame else frame.recycle()
                            }
                        }
                        if (!sought && flatFrame != null && player.isSeekable && player.length >= 4000) {
                            sought = true
                            player.setTime(player.length * 2 / 3, false)
                        }
                    }
                    flatFrame.also { flatFrame = null }
                } finally {
                    flatFrame?.recycle()
                    try { player.stop() } finally { player.release() }
                }
            }
        }
}
