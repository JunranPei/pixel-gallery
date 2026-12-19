package com.pixel.gallery.glide

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import com.bumptech.glide.Registry
import com.bumptech.glide.annotation.GlideModule
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.data.DataFetcher.DataCallback
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory
import com.bumptech.glide.module.LibraryGlideModule
import com.bumptech.glide.signature.ObjectKey
import com.pixel.gallery.glide.SoftwareVideoPreview.isFlatVideoFrame
import com.pixel.gallery.utils.BitmapUtils
import com.pixel.gallery.utils.MemoryUtils
import com.pixel.gallery.utils.StorageUtils.openMetadataRetriever
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlin.math.min
import kotlin.math.roundToInt

@GlideModule
class VideoThumbnailGlideModule : LibraryGlideModule() {
    override fun registerComponents(context: Context, glide: Glide, registry: Registry) {
        registry.append(VideoThumbnail::class.java, Bitmap::class.java, VideoThumbnailLoader.Factory())
    }
}

class VideoThumbnail(
    val context: Context,
    val uri: Uri,
    val frameTimeMicros: Long? = null,
    val cacheVersion: Long = 0L,
)

internal class VideoThumbnailLoader : ModelLoader<VideoThumbnail, Bitmap> {
    override fun buildLoadData(model: VideoThumbnail, width: Int, height: Int, options: Options): ModelLoader.LoadData<Bitmap> {
        val cacheKey = "${model.uri}-${model.frameTimeMicros ?: "auto-v4"}-${model.cacheVersion}-${width}x${height}"
        return ModelLoader.LoadData(ObjectKey(cacheKey), VideoThumbnailFetcher(model, width, height))
    }

    override fun handles(model: VideoThumbnail): Boolean = true

    internal class Factory : ModelLoaderFactory<VideoThumbnail, Bitmap> {
        override fun build(multiFactory: MultiModelLoaderFactory): ModelLoader<VideoThumbnail, Bitmap> = VideoThumbnailLoader()

        override fun teardown() {}
    }
}

internal class VideoThumbnailFetcher(private val model: VideoThumbnail, val width: Int, val height: Int) : DataFetcher<Bitmap> {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cancelled = AtomicBoolean()

    private fun useSoftwarePreview(callback: DataCallback<in Bitmap>, original: Bitmap? = null) {
        if (cancelled.get()) {
            original?.recycle()
            return
        }
        val decoded = if ((model.frameTimeMicros ?: 0L) == 0L) {
            SoftwareVideoPreview.bitmap(
                model.context, model.uri, width, height, cancelled::get,
                representative = model.frameTimeMicros == null,
            )
        } else null
        if (decoded != null) original?.recycle()
        val bitmap = decoded ?: original
        if (cancelled.get()) bitmap?.recycle()
        else if (bitmap != null) callback.onDataReady(bitmap)
        else callback.onLoadFailed(IOException("Unable to read a video frame"))
    }

    override fun loadData(priority: Priority, callback: DataCallback<in Bitmap>) {
        ioScope.launch {
            val retriever = openMetadataRetriever(model.context, model.uri)
            if (retriever == null) {
                useSoftwarePreview(callback)
            } else {
                try {
                    var bitmap: Bitmap? = null

                    // A caller requesting an explicit video frame needs that exact visual.
                    // Embedded artwork is only suitable for the generic thumbnail path.
                    if (model.frameTimeMicros == null) {
                        retriever.embeddedPicture?.let { bytes ->
                            try {
                                bitmap = BitmapFactory.decodeStream(ByteArrayInputStream(bytes))
                            } catch (_: IOException) {
                                // ignore
                            }
                        }
                    }

                    if (bitmap == null) {
                        // there is no consistent strategy across devices to match
                        // the thumbnails returned by the content resolver / Media Store
                        // so we derive one in an arbitrary way
                        val timeMicros = model.frameTimeMicros ?: run {
                            var timeMillis: Long? = null
                            val durationMillis = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                            if (durationMillis != null) {
                                timeMillis = if (durationMillis < 15000) 0 else min(durationMillis / 2, 15000)
                            }
                            if (timeMillis != null) timeMillis * 1000 else -1
                        }
                        val option = MediaMetadataRetriever.OPTION_CLOSEST_SYNC

                        var videoWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull()
                        var videoHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull()
                        if (videoWidth == null || videoHeight == null) {
                            throw Exception("failed to get video dimensions")
                        }

                        val rotationDegrees = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                        val isRotated = rotationDegrees % 180 == 90
                        if (isRotated) {
                            videoWidth = videoHeight.also { videoHeight = videoWidth }
                        }

                        var dstWidth = 0
                        var dstHeight = 0
                        if (width > 0 && height > 0) {
                            // cover fit
                            val targetAspectRatio = width / height.toFloat()
                            val videoAspectRatio = videoWidth / videoHeight
                            if (targetAspectRatio > videoAspectRatio) {
                                dstHeight = (width / videoAspectRatio).roundToInt()
                                dstWidth = (dstHeight * videoAspectRatio).roundToInt()
                            } else {
                                dstWidth = (height * videoAspectRatio).roundToInt()
                                dstHeight = (dstWidth / videoAspectRatio).roundToInt()
                            }
                        }
                        if (dstWidth == 0 || dstWidth > videoWidth || dstHeight == 0 || dstHeight > videoHeight) {
                            dstWidth = videoWidth.toInt()
                            dstHeight = videoHeight.toInt()
                        }

                        // the returned frame is already rotated according to the video metadata
                        fun getFrameAtTime(timeMicros: Long): Bitmap? {
                            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                                val pixelCount = dstWidth * dstHeight
                                val targetBitmapSizeBytes = BitmapUtils.getExpectedImageSize(pixelCount.toLong(), getPreferredConfig())
                                if (!MemoryUtils.canAllocate(targetBitmapSizeBytes)) {
                                    throw Exception("not enough memory to allocate $targetBitmapSizeBytes bytes for the scaled frame at $dstWidth x $dstHeight")
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    retriever.getScaledFrameAtTime(timeMicros, option, dstWidth, dstHeight, getBitmapParams())
                                } else {
                                    retriever.getScaledFrameAtTime(timeMicros, option, dstWidth, dstHeight)
                                }
                            } else {
                                val pixelCount = videoWidth * videoHeight
                                val targetBitmapSizeBytes = BitmapUtils.getExpectedImageSize(pixelCount.toLong(), getPreferredConfig())
                                if (!MemoryUtils.canAllocate(targetBitmapSizeBytes)) {
                                    throw Exception("not enough memory to allocate $targetBitmapSizeBytes bytes for the full frame at $videoWidth x $videoHeight")
                                }
                                retriever.getFrameAtTime(timeMicros, option)
                            }
                        }

                        bitmap = getFrameAtTime(timeMicros)
                        if (bitmap == null && timeMicros > 0) {
                            // retry to get the first frame instead of an arbitrary one
                            bitmap = getFrameAtTime(0)
                        }
                    }

                    if (bitmap == null || model.frameTimeMicros == null && bitmap.isFlatVideoFrame()) {
                        useSoftwarePreview(callback, bitmap)
                    } else {
                        callback.onDataReady(bitmap)
                    }
                } catch (e: Exception) {
                    useSoftwarePreview(callback)
                } finally {
                    // cannot rely on `MediaMetadataRetriever` being `AutoCloseable` on older APIs
                    retriever.release()
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun getBitmapParams(): MediaMetadataRetriever.BitmapParams {
        val params = MediaMetadataRetriever.BitmapParams()
        params.preferredConfig = this.getPreferredConfig()
        return params
    }

    private fun getPreferredConfig(): Bitmap.Config {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // improved precision with the same memory cost as `ARGB_8888` (4 bytes per pixel)
            // for wide-gamut and HDR content which does not require alpha blending
            Bitmap.Config.RGBA_1010102
        } else {
            Bitmap.Config.ARGB_8888
        }
    }

    // already cleaned up in loadData and ByteArrayInputStream will be GC'd
    override fun cleanup() {}

    override fun cancel() { cancelled.set(true) }

    override fun getDataClass(): Class<Bitmap> = Bitmap::class.java

    override fun getDataSource(): DataSource = DataSource.LOCAL
}
