package com.pixel.gallery.ui.viewer

import com.pixel.gallery.ui.components.LocalGalleryMessages
import androidx.compose.material3.SnackbarDuration

import com.pixel.gallery.ui.GalleryHeader
import com.pixel.gallery.ui.GalleryPage
import com.pixel.gallery.ui.GalleryPageContent
import com.pixel.gallery.ui.components.GalleryDialog
import com.pixel.gallery.ui.components.ConfirmationReminder
import com.pixel.gallery.ui.components.ConfirmationFact
import android.app.Activity
import com.pixel.gallery.MainActivity
import com.pixel.gallery.data.repository.ImageViewerSettings
import com.pixel.gallery.data.repository.VideoSettingsViewModel
import com.pixel.gallery.data.repository.ViewerScreenDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.app.WallpaperManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import android.content.res.Configuration
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.pixel.gallery.BuildConfig
import com.pixel.gallery.ui.components.DeleteConfirmDialog
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.pixel.gallery.data.local.entity.MediaEntry
import com.pixel.gallery.R
import com.pixel.gallery.glide.AvesAppGlideModule
import com.pixel.gallery.glide.IndexedJpegScreenPreview
import com.pixel.gallery.glide.IndexedPngScreenPreview
import com.pixel.gallery.glide.SvgImage
import com.pixel.gallery.glide.TiffImage
import com.pixel.gallery.glide.VideoThumbnail
import com.pixel.gallery.utils.MimeTypes
import com.pixel.gallery.ui.viewer.formats.ViewerFormatRegistry
import com.pixel.gallery.ui.viewer.formats.ViewerPreviewKind
import com.pixel.gallery.ui.viewer.formats.ViewerRenderPlan
import com.pixel.gallery.ui.viewer.formats.ViewerRegionDecoderKind
import com.pixel.gallery.ui.viewer.decoders.UltraHdrTileSupport
import io.github.indexedjpeg.IndexedJpegPyramidType
import io.github.indexedjpeg.IndexedJpegStatus
import io.github.indexedjpeg.IndexedJpegStore
import io.github.indexedpng.IndexedPngStatus
import io.github.indexedpng.IndexedPngStore
import io.github.indexedtiff.IndexedTiffStatus
import io.github.indexedtiff.IndexedTiffStore
import io.github.indexedwebp.IndexedWebpStatus
import io.github.indexedwebp.IndexedWebpStore
import io.github.indexedraw.IndexedRawStatus
import io.github.indexedraw.IndexedRawStore
import io.github.indexedheif.IndexedHeifStatus
import io.github.indexedheif.IndexedHeifStore
import io.github.indexedheif.HeifFileType
import io.github.indexedbmp.IndexedBmpStatus
import io.github.indexedbmp.IndexedBmpStore
import io.github.indexedjxl.IndexedJxlStatus
import io.github.indexedjxl.IndexedJxlStore
import com.pixel.gallery.services.ViewerPhotoMetadata
import com.pixel.gallery.ui.theme.EmphasizedTypography
import com.pixel.gallery.ui.components.shareMedia
import com.pixel.gallery.ui.viewmodel.PhotosViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.Priority
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.integration.compose.ExperimentalGlideComposeApi
import com.bumptech.glide.integration.compose.GlideImage
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.bumptech.glide.signature.ObjectKey
import me.saket.telephoto.zoomable.glide.ZoomableGlideImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.rememberZoomableState
import me.saket.telephoto.zoomable.zoomable
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import org.osmdroid.tileprovider.tilesource.XYTileSource
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import com.pixel.gallery.ui.components.rememberVerticalRevealState
import com.pixel.gallery.ui.components.verticalRevealDrag
import com.pixel.gallery.ui.components.revealHeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput



private val MapnikHttps = XYTileSource(
    "Mapnik",
    0, 19, 256, ".png",
    arrayOf(
        "https://a.tile.openstreetmap.org/",
        "https://b.tile.openstreetmap.org/",
        "https://c.tile.openstreetmap.org/"
    ),
    "© OpenStreetMap contributors"
)

private val viewerPhotoMetadataCache = ConcurrentHashMap<String, ViewerPhotoMetadata>()

private val rawIndexExtensions = setOf(
    "3fr", "arw", "bay", "cap", "cr2", "cr3", "crw", "dcr", "dcs", "dng",
    "drf", "eip", "erf", "fff", "gpr", "iiq", "k25", "kdc", "mdc", "mef",
    "mos", "mrw", "nef", "nrw", "obm", "orf", "pef", "ptx", "pxn", "r3d",
    "raf", "raw", "rw2", "rwl", "rwz", "sr2", "srf", "srw", "x3f",
)

private enum class IndexedImageFormat(val displayName: String) {
    JPEG("JPEG"),
    PNG("PNG"),
    TIFF("TIFF"),
    WEBP("WebP"),
    RAW("RAW"),
    HEIF("HEIF/AVIF"),
    BMP("BMP"),
    JXL("JPEG XL"),
}

private data class IndexedImageTarget(
    val format: IndexedImageFormat,
    val path: String,
    val detectedFromContent: Boolean = false,
)

private enum class IndexedImageAction { BUILD, REBUILD, DELETE }

private data class IndexedImageAvailability(
    val ready: Boolean,
    val upgradeAvailable: Boolean = false,
    val jpegPyramidType: IndexedJpegPyramidType? = null,
)

private fun MediaEntry.viewerCacheKey(): String = "$contentId:$dateModifiedMillis"

/**
 * Remembers a content-based format result only after its index has been built.
 * The key includes the MediaStore modification time, so replacing or editing a file naturally
 * falls back to its declared format and requires a fresh on-demand check.
 */
private object IndexedImageFormatMemory {
    private const val PREFS = "indexed_image_format_memory"

    fun get(context: android.content.Context, mediaKey: String?): IndexedImageFormat? {
        val storedName = mediaKey?.let {
            context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                .getString(it, null)
        } ?: return null
        return runCatching { IndexedImageFormat.valueOf(storedName) }.getOrNull()
    }

    fun put(context: android.content.Context, mediaKey: String?, format: IndexedImageFormat) {
        mediaKey ?: return
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit()
            .putString(mediaKey, format.name)
            .apply()
    }
}

private fun MediaEntry.viewerMetricsDescriptor(role: String): String {
    val fileName = Uri.encode(File(path).name)
    return "$role={id=$contentId name=$fileName mime=$sourceMimeType bytes=$sizeBytes " +
        "dimensions=${width}x$height rotation=$sourceRotationDegrees " +
        "dateTaken=${sourceDateTakenMillis ?: 0L} modified=$dateModifiedMillis added=$dateAddedSecs}"
}

private fun MediaEntry.canContainMotionPhoto(): Boolean =
    sourceMimeType.equals("image/jpeg", ignoreCase = true) ||
        path.endsWith(".jpg", ignoreCase = true) ||
        path.endsWith(".jpeg", ignoreCase = true)

private val pngSignature = byteArrayOf(
    0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a,
)

private data class DetectedImageContent(
    val indexedFormat: IndexedImageFormat?,
    val displayName: String,
)

private fun File.detectImageContent(): DetectedImageContent? {
    if (!isFile || !canRead() || length() < 2L) return null
    return try {
        inputStream().buffered().use { input ->
            val header = ByteArray(512)
            val length = input.read(header)
            val asciiHeader = String(header, 0, length.coerceAtLeast(0), Charsets.US_ASCII)
            when {
                length >= 2 && header[0] == 0xff.toByte() && header[1] == 0xd8.toByte() ->
                    DetectedImageContent(IndexedImageFormat.JPEG, "JPEG")
                length >= pngSignature.size && header.copyOfRange(0, pngSignature.size).contentEquals(pngSignature) ->
                    DetectedImageContent(IndexedImageFormat.PNG, "PNG")
                length >= 4 &&
                    ((header[0] == 0x49.toByte() && header[1] == 0x49.toByte() && header[2] == 0x2a.toByte() && header[3] == 0.toByte()) ||
                        (header[0] == 0x4d.toByte() && header[1] == 0x4d.toByte() && header[2] == 0.toByte() && header[3] == 0x2a.toByte()) ||
                        (header[0] == 0x49.toByte() && header[1] == 0x49.toByte() && header[2] == 0x2b.toByte() && header[3] == 0.toByte()) ||
                        (header[0] == 0x4d.toByte() && header[1] == 0x4d.toByte() && header[2] == 0.toByte() && header[3] == 0x2b.toByte())) ->
                    DetectedImageContent(IndexedImageFormat.TIFF, "TIFF")
                length >= 12 && String(header, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                    String(header, 8, 4, Charsets.US_ASCII) == "WEBP" ->
                    DetectedImageContent(IndexedImageFormat.WEBP, "WebP")
                length >= 2 && header[0] == 0x42.toByte() && header[1] == 0x4d.toByte() ->
                    DetectedImageContent(IndexedImageFormat.BMP, "BMP")
                length >= 2 && header[0] == 0xff.toByte() && header[1] == 0x0a.toByte() ->
                    DetectedImageContent(IndexedImageFormat.JXL, "JPEG XL")
                length >= 12 && header.copyOfRange(0, 12).contentEquals(
                    byteArrayOf(0, 0, 0, 12, 0x4a, 0x58, 0x4c, 0x20, 0x0d, 0x0a, 0x87.toByte(), 0x0a),
                ) -> DetectedImageContent(IndexedImageFormat.JXL, "JPEG XL")
                length >= 6 && String(header, 0, 6, Charsets.US_ASCII) in setOf("GIF87a", "GIF89a") ->
                    DetectedImageContent(null, "GIF")
                length >= 4 && header[0] == 0.toByte() && header[1] == 0.toByte() && header[2] in byteArrayOf(1, 2) && header[3] == 0.toByte() ->
                    DetectedImageContent(null, if (header[2] == 1.toByte()) "ICO" else "CUR")
                length >= 4 && String(header, 0, 4, Charsets.US_ASCII) == "8BPS" ->
                    DetectedImageContent(null, "Photoshop PSD")
                length >= 12 && header.copyOfRange(0, 12).contentEquals(
                    byteArrayOf(0, 0, 0, 12, 0x6a, 0x50, 0x20, 0x20, 0x0d, 0x0a, 0x87.toByte(), 0x0a),
                ) -> DetectedImageContent(null, "JPEG 2000")
                length >= 4 && String(header, 0, 4, Charsets.US_ASCII) == "qoif" ->
                    DetectedImageContent(null, "QOI")
                length >= 5 && asciiHeader.startsWith("%PDF-") ->
                    DetectedImageContent(null, "PDF")
                asciiHeader.trimStart().let { it.startsWith("<svg", true) ||
                    (it.startsWith("<?xml", true) && it.contains("<svg", true)) } ->
                    DetectedImageContent(null, "SVG")
                HeifFileType.hasCompatibleBrand(this@detectImageContent) ->
                    DetectedImageContent(IndexedImageFormat.HEIF, "HEIF/AVIF")
                else -> null
            }
        }
    } catch (_: IOException) {
        null
    }
}

private fun IndexedImageFormat.hasMatchingExtension(path: String): Boolean = when (this) {
    IndexedImageFormat.JPEG -> path.endsWith(".jpg", true) || path.endsWith(".jpeg", true)
    IndexedImageFormat.PNG -> path.endsWith(".png", true)
    IndexedImageFormat.TIFF -> path.endsWith(".tif", true) || path.endsWith(".tiff", true)
    IndexedImageFormat.WEBP -> path.endsWith(".webp", true)
    IndexedImageFormat.HEIF -> path.endsWith(".heic", true) || path.endsWith(".heif", true) ||
        path.endsWith(".hif", true) || path.endsWith(".avif", true)
    IndexedImageFormat.BMP -> path.endsWith(".bmp", true)
    IndexedImageFormat.JXL -> path.endsWith(".jxl", true)
    IndexedImageFormat.RAW -> true
}

private fun MediaEntry.declaredIndexFormat(): IndexedImageFormat? {
    val normalizedMime = sourceMimeType.substringBefore(';').trim().lowercase()
    return when {
        canContainMotionPhoto() -> IndexedImageFormat.JPEG
        normalizedMime == "image/png" || path.endsWith(".png", true) -> IndexedImageFormat.PNG
        normalizedMime == "image/tiff" || path.endsWith(".tif", true) || path.endsWith(".tiff", true) -> IndexedImageFormat.TIFF
        normalizedMime == "image/webp" || path.endsWith(".webp", true) -> IndexedImageFormat.WEBP
        MimeTypes.isRaw(normalizedMime) || path.substringAfterLast('.', "").lowercase() in rawIndexExtensions -> IndexedImageFormat.RAW
        MimeTypes.isIsoBMFFImage(normalizedMime) || path.substringAfterLast('.', "").lowercase() in setOf("heic", "heif", "hif", "avif") -> IndexedImageFormat.HEIF
        normalizedMime == MimeTypes.BMP || path.endsWith(".bmp", true) -> IndexedImageFormat.BMP
        normalizedMime == "image/jxl" || path.endsWith(".jxl", true) -> IndexedImageFormat.JXL
        else -> null
    }
}

private fun trackedDrawableListener(
    token: ViewerLoadMetrics.WorkToken,
    tokenRef: AtomicReference<ViewerLoadMetrics.WorkToken?>,
) = object : RequestListener<Drawable> {
    override fun onLoadFailed(
        e: GlideException?,
        model: Any?,
        target: Target<Drawable>,
        isFirstResource: Boolean,
    ): Boolean {
        if (tokenRef.compareAndSet(token, null)) {
            ViewerLoadMetrics.workFailed(
                token,
                e?.rootCauses?.firstOrNull()?.javaClass?.simpleName
                    ?: e?.javaClass?.simpleName
                    ?: "unknown",
            )
        }
        return false
    }

    override fun onResourceReady(
        resource: Drawable,
        model: Any,
        target: Target<Drawable>,
        dataSource: DataSource,
        isFirstResource: Boolean,
    ): Boolean {
        if (tokenRef.compareAndSet(token, null)) {
            ViewerLoadMetrics.workReady(
                token,
                source = dataSource.name,
                detail = "drawable=${resource.intrinsicWidth}x${resource.intrinsicHeight} " +
                    "model=${model.javaClass.simpleName} first=$isFirstResource",
            )
        }
        return false
    }
}


@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalGlideComposeApi::class, ExperimentalFoundationApi::class)
internal fun ViewerScreen(
    initialId: Long,
    photos: List<MediaEntry>,
    transformStateStore: ViewerTransformStateStore,
    onBack: () -> Unit,
    allowTransfer: Boolean = true,
    onRequestTransfer: (MediaEntry) -> Unit = {},
    onCurrentMediaChanged: (Long?) -> Unit = {},
    onUnlockFromVault: (MediaEntry) -> Unit = {},
    allowUnlockFromVault: Boolean = false,
    enableUltraHdr: Boolean = false,
    viewModel: PhotosViewModel = hiltViewModel(),
    onEditLabels: (Set<Long>) -> Unit = {},
    labelsForMedia: (Long) -> List<String> = { emptyList() },
    labelIdsForMedia: (Long) -> List<Long> = { emptyList() },
    onOpenLabel: (Long) -> Unit = {},
    allowLabels: Boolean = true,
    isForeground: Boolean = true,
    reservedIds: Set<Long> = emptySet()
): GalleryPageContent {
    val context = LocalContext.current
    val configuredColdTestMode by viewModel.largeImageColdTestMode.collectAsState()
    val coldTestMode = BuildConfig.IMAGE_LOAD_NO_CACHE || (BuildConfig.VIEWER_METRICS_ENABLED && configuredColdTestMode)
    val restoredDrawGate = LocalRestoredWindowDrawGate.current
    val messages = LocalGalleryMessages.current
    val presentationModel: VideoSettingsViewModel = hiltViewModel()
    val videoPreferences by presentationModel.settings.collectAsState()
    val imagePreferences by presentationModel.imageSettings.collectAsState(initial = ImageViewerSettings())
    // ImageViewerSettings defaults rememberZoom to true. Use that same default while
    // DataStore is resolving so a restored image is rendered immediately instead of
    // entering the no-memory renderer and being keyed out when the setting arrives.
    val rememberImageZoom = imagePreferences?.rememberView ?: true
    val currentRememberImageZoom by rememberUpdatedState(rememberImageZoom)
    val imageTransforms = remember(presentationModel.repository) {
        rememberedImageTransforms(
            presentationModel.repository,
            transformStateStore,
        ) { currentRememberImageZoom }
    }
    var toolbarVideo by remember { mutableStateOf<VideoPlaybackSession?>(null) }
    var autoplayNextId by remember { mutableStateOf<Long?>(null) }
    var videoOptionsOpen by remember { mutableStateOf(false) }
    val inVideoPip = (context as? MainActivity)?.isVideoPip == true
    val initialIndex = remember(initialId, photos) {
        val startedAt = android.os.SystemClock.elapsedRealtimeNanos()
        photos.indexOfFirst { it.contentId == initialId }.coerceAtLeast(0).also { index ->
            ViewerLoadMetrics.event(
                "INITIAL_INDEX_RESOLVED",
                "initialId=$initialId index=$index count=${photos.size} " +
                    "duration=${(android.os.SystemClock.elapsedRealtimeNanos() - startedAt) / 1_000_000L}ms",
            )
        }
    }
    val entryId = remember(initialId) {
        ViewerLoadMetrics.ensureEntry(
            context.applicationContext,
            initialId,
            source = "ViewerScreen",
            sourceItems = photos.size,
        )
    }
    
    val pagerState = rememberPagerState(initialPage = initialIndex) { photos.size }
    LaunchedEffect(photos.size) {
        // Restored page state can outlive an item removed from its label/album.
        // Keep valid pages untouched and clamp before enabling media actions.
        if (photos.isNotEmpty() && pagerState.currentPage > photos.lastIndex) {
            pagerState.scrollToPage(photos.lastIndex)
        }
    }
    var showUI by rememberSaveable { mutableStateOf(false) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var indexMenuAnchor by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var indexMenuSourceHidden by remember { mutableStateOf(false) }
    var expandedBottomActions by rememberSaveable { mutableStateOf(false) }
    val bottomActionsReveal = rememberVerticalRevealState(expandedBottomActions) { expandedBottomActions = it }
    val actionDensity = LocalDensity.current
    var bottomActionsHeightPx by remember { mutableIntStateOf(0) }
    val videoControlsBottomPadding = with(actionDensity) { bottomActionsHeightPx.toDp() }
    var actionLabelsHeight by remember { mutableIntStateOf(0) }
    var secondaryActionsHeight by remember { mutableIntStateOf(0) }
    val actionsRangePx = (actionLabelsHeight + secondaryActionsHeight).toFloat().coerceAtLeast(with(actionDensity) { 80.dp.toPx() })
    val actionsFlingThresholdPx = with(actionDensity) { 600.dp.toPx() }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var requestedViewerOrientation by remember { mutableStateOf<Int?>(null) }
    var ultraHdrActive by remember { mutableStateOf(false) }

    val currentMedia = remember(pagerState.currentPage, photos) {
        photos.getOrNull(pagerState.currentPage)
    }
    val currentMediaChanged by rememberUpdatedState(onCurrentMediaChanged)
    LaunchedEffect(currentMedia?.contentId) {
        // Actions belong to the visible media, not the page that opened a panel.
        showMenu = false
        showDeleteConfirm = false
        videoOptionsOpen = false
        currentMediaChanged(currentMedia?.contentId)
    }
    val directionMedia = photos.getOrNull(pagerState.settledPage)
    val directionIsVideo = directionMedia?.sourceMimeType?.startsWith("video/") == true
    val directionKey = directionMedia?.let { "${it.uri}:${it.dateModifiedMillis}" }
    val screenDirection = if (directionIsVideo) {
        videoPreferences?.screenDirection
    } else {
        // Images use the persisted default while DataStore is resolving. This keeps
        // the rotation layer identity stable on a background return.
        imagePreferences?.screenDirection ?: ViewerScreenDirection.SYSTEM
    }
    val rememberDirection = if (directionIsVideo) {
        videoPreferences?.rememberView == true
    } else {
        imagePreferences?.rememberView ?: true
    }
    val rotationScope = rememberCoroutineScope()
    // The memory toggle changes future restore/save policy. It must not recreate
    // the current media layer or reset a rotation already visible in this viewer.
    val contentRotation = remember(directionKey, screenDirection) {
        ViewerContentRotation(if (rememberDirection && directionKey != null)
            presentationModel.repository.contentRotation(directionIsVideo, directionKey) else 0, rotationScope)
    }
    val frameSnapshot = remember { AtomicReference("viewer-not-composed") }
    SideEffect {
        val frameMedia = photos.getOrNull(pagerState.currentPage)
        frameSnapshot.set(
            "currentPage=${pagerState.currentPage} settledPage=${pagerState.settledPage} " +
                "scrolling=${pagerState.isScrollInProgress} " +
                "media=${frameMedia?.viewerCacheKey() ?: "none"} " +
                "foreground=$isForeground ui=$showUI info=$showInfo menu=$showMenu " +
                "rotation=${contentRotation.degrees} settledRotation=${contentRotation.settledDegrees} " +
                "rotationBusy=${contentRotation.busy} " +
                "rememberZoom=$rememberImageZoom rememberDirection=$rememberDirection " +
                "direction=${screenDirection ?: "none"}",
        )
    }
    DisposableEffect(contentRotation) { onDispose { contentRotation.cancel() } }
    LaunchedEffect(directionKey, screenDirection) {
        if (screenDirection != null && directionKey != null) {
            snapshotFlow { !pagerState.isScrollInProgress }.first { it }
            requestedViewerOrientation = screenDirection.requestedOrientation()
        }
    }
    val viewerLifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(directionKey, directionIsVideo, isForeground, imageTransforms, viewerLifecycle) {
        fun checkpoint() {
            imageTransforms.checkpoint()
        }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) checkpoint() }
        viewerLifecycle.addObserver(observer)
        onDispose { viewerLifecycle.removeObserver(observer); checkpoint() }
    }

    DisposableEffect(isForeground) {
        val taskWindow = if (isForeground) ViewerGlideTaskCompression.enter() else null
        onDispose { taskWindow?.close() }
    }

    DisposableEffect(entryId) {
        ViewerLoadMetrics.event(
            "VIEWER_ATTACH",
            "initialId=$initialId initialIndex=$initialIndex count=${photos.size}",
            entryId = entryId,
        )
        onDispose {
            ViewerLoadMetrics.event("VIEWER_DISPOSE", entryId = entryId)
            ViewerLoadMetrics.entryEnded(context.applicationContext, entryId, "viewer-dispose")
        }
    }

    if (ViewerLoadMetrics.isEnabled) {
        DisposableEffect(entryId, isForeground, viewerLifecycle) {
            val activity = context as? Activity
            var frameListener: android.view.Window.OnFrameMetricsAvailableListener? = null
            var perFrameListener: android.view.Choreographer.FrameCallback? = null
            var attached = false
            fun stopTrace() {
                if (!attached) return
                attached = false
                activity?.let { ViewerLoadMetrics.detachFrameMetrics(it, entryId, frameListener) }
                ViewerLoadMetrics.detachPerFrameTrace(entryId, perFrameListener, reason = "viewer-inactive")
                frameListener = null
                perFrameListener = null
            }
            fun updateTrace() {
                val visible = isForeground && viewerLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                if (!visible) stopTrace()
                else if (!attached) {
                    attached = true
                    frameListener = activity?.let {
                        ViewerLoadMetrics.attachFrameMetrics(it, entryId) { frameSnapshot.get() }
                    }
                    perFrameListener = ViewerLoadMetrics.attachPerFrameTrace(entryId, System.identityHashCode(context)) { frameSnapshot.get() }
                }
            }
            val observer = LifecycleEventObserver { _, _ -> updateTrace() }
            viewerLifecycle.addObserver(observer)
            updateTrace()
            onDispose {
                viewerLifecycle.removeObserver(observer)
                stopTrace()
            }
        }
    }

    LaunchedEffect(entryId) {
        val current = photos.getOrNull(initialIndex)
        val left = photos.getOrNull(initialIndex - 1)
        val right = photos.getOrNull(initialIndex + 1)
        val triplet = listOfNotNull(left, current, right)
        ViewerLoadMetrics.event(
            "ENTRY_NEIGHBOR_CONTEXT",
            buildString {
                append("index=$initialIndex count=${photos.size} ")
                append(left?.viewerMetricsDescriptor("left") ?: "left={none}")
                append(' ')
                append(current?.viewerMetricsDescriptor("current") ?: "current={none}")
                append(' ')
                append(right?.viewerMetricsDescriptor("right") ?: "right={none}")
                append(" tripletBytes=${triplet.sumOf { it.sizeBytes.coerceAtLeast(0L) }}")
                append(" tripletPixels=${triplet.sumOf { it.width.toLong() * it.height.toLong() }}")
            },
            imageKey = current?.viewerCacheKey(),
            entryId = entryId,
        )
        ViewerLoadMetrics.checkpoint(context.applicationContext, entryId, "viewer-compose")
        delay(50)
        ViewerLoadMetrics.checkpoint(context.applicationContext, entryId, "50ms")
        delay(50)
        ViewerLoadMetrics.checkpoint(context.applicationContext, entryId, "100ms")
        delay(150)
        ViewerLoadMetrics.checkpoint(context.applicationContext, entryId, "250ms")
        delay(250)
        ViewerLoadMetrics.checkpoint(context.applicationContext, entryId, "500ms")
        delay(500)
        ViewerLoadMetrics.checkpoint(context.applicationContext, entryId, "1000ms")
        delay(1000)
        ViewerLoadMetrics.checkpoint(context.applicationContext, entryId, "2000ms")
        delay(1000)
        ViewerLoadMetrics.checkpoint(context.applicationContext, entryId, "3000ms")
    }

    // Entering a camera JPEG only reads XMP. Embedded Motion Photo video is
    // extracted lazily when the user explicitly requests playback.
    var motionVideoFile by remember { mutableStateOf<File?>(null) }
    var isPlayingMotion by remember { mutableStateOf(false) }
    var isExtractingMotion by remember { mutableStateOf(false) }
    val viewerScope = rememberCoroutineScope()
    val pagerIsDragged by pagerState.interactionSource.collectIsDraggedAsState()
    // After an edge swipe is released back toward the settled page, Pager can remain
    // scroll-active for a few frames even though the current image already looks centred.
    // A new fast stroke during that window used to be captured by Pager and could expose
    // the opposite neighbour without first panning across the zoomed image. Disable only
    // user paging during this return animation; the Android image view then owns the new
    // stroke immediately, while Pager is still free to finish settling programmatically.
    val pagerReturningToSettledPage =
        pagerState.isScrollInProgress &&
            !pagerIsDragged &&
            pagerState.targetPage == pagerState.settledPage

    LaunchedEffect(pagerState.isScrollInProgress) {
        ViewerLoadMetrics.snapshotEvent(
            if (pagerState.isScrollInProgress) "PAGER_SCROLL_START" else "PAGER_SCROLL_END",
            "current=${pagerState.currentPage} settled=${pagerState.settledPage} " +
                "target=${pagerState.targetPage} offset=${pagerState.currentPageOffsetFraction} " +
                "dragged=$pagerIsDragged",
            imageKey = photos.getOrNull(pagerState.currentPage)?.viewerCacheKey(),
        )
    }

    LaunchedEffect(pagerReturningToSettledPage) {
        ViewerLoadMetrics.event(
            "PAGER_RETURN_GUARD",
            "enabled=$pagerReturningToSettledPage current=${pagerState.currentPage} " +
                "settled=${pagerState.settledPage} target=${pagerState.targetPage} " +
                "dragged=$pagerIsDragged scrolling=${pagerState.isScrollInProgress}",
            imageKey = photos.getOrNull(pagerState.settledPage)?.viewerCacheKey(),
        )
    }

    val currentMediaCacheKey = remember(currentMedia?.contentId, currentMedia?.dateModifiedMillis) {
        currentMedia?.viewerCacheKey()
    }
    val jpegIndexStore = remember(context.applicationContext) {
        IndexedJpegStore(context.applicationContext)
    }
    val pngIndexStore = remember(context.applicationContext) {
        IndexedPngStore(context.applicationContext)
    }
    val tiffIndexStore = remember(context.applicationContext) {
        IndexedTiffStore(context.applicationContext)
    }
    val webpIndexStore = remember(context.applicationContext) {
        IndexedWebpStore(context.applicationContext)
    }
    val rawIndexStore = remember(context.applicationContext) {
        IndexedRawStore(context.applicationContext)
    }
    val heifIndexStore = remember(context.applicationContext) {
        IndexedHeifStore(context.applicationContext)
    }
    val bmpIndexStore = remember(context.applicationContext) {
        IndexedBmpStore(context.applicationContext)
    }
    val jxlIndexStore = remember(context.applicationContext) {
        IndexedJxlStore(context.applicationContext)
    }
    val jpegIndexGenerations = remember { mutableStateMapOf<String, Long>() }
    var localIndexCapabilityRevision by remember { mutableLongStateOf(0L) }
    DisposableEffect(jpegIndexStore, viewerScope) {
        val registration = jpegIndexStore.addChangeListener { change ->
            viewerScope.launch {
                jpegIndexGenerations[change.sourcePath] = change.generation
            }
        }
        onDispose(registration::close)
    }
    val currentLocalIndexPath = remember(
        currentMedia?.contentId,
        currentMedia?.dateModifiedMillis,
        currentMedia?.path,
    ) {
        currentMedia
            ?.path
            ?.takeIf { it.isNotEmpty() && File(it).isFile }
    }
    val currentJpegIndexGeneration = currentLocalIndexPath?.let { path ->
        val normalizedPath = File(path).absolutePath
        jpegIndexGenerations[normalizedPath]
            ?: jpegIndexStore.currentGenerationFor(normalizedPath)
    } ?: 0L
    val declaredIndexFormat = remember(
        currentMedia?.contentId,
        currentMedia?.dateModifiedMillis,
        currentMedia?.path,
        currentMedia?.sourceMimeType,
    ) {
        currentMedia?.declaredIndexFormat()
    }
    val rememberedIndexFormat = remember(context.applicationContext, currentMediaCacheKey) {
        IndexedImageFormatMemory.get(context.applicationContext, currentMediaCacheKey)
    }
    var resolvedIndexFormat by remember(currentMediaCacheKey, rememberedIndexFormat) {
        mutableStateOf(rememberedIndexFormat)
    }
    val activeIndexFormat = resolvedIndexFormat ?: declaredIndexFormat
    val currentIndexTarget = remember(
        currentLocalIndexPath,
        activeIndexFormat,
        resolvedIndexFormat,
    ) {
        currentLocalIndexPath?.let { path ->
            activeIndexFormat?.let { format ->
                IndexedImageTarget(
                    format = format,
                    path = path,
                    detectedFromContent = resolvedIndexFormat == format && !format.hasMatchingExtension(path),
                )
            }
        }
    }
    var imageIndexReady by remember { mutableStateOf<Boolean?>(null) }
    var imageIndexUpgradeAvailable by remember { mutableStateOf(false) }
    var jpegIndexPyramidType by remember {
        mutableStateOf<IndexedJpegPyramidType?>(null)
    }
    var imageIndexAction by remember { mutableStateOf<IndexedImageAction?>(null) }
    var imageIndexBusy by remember { mutableStateOf(false) }
    var pendingIndexBuildAfterResolution by remember(currentMediaCacheKey) { mutableStateOf(false) }
    var unsupportedIndexFormat by remember(currentMediaCacheKey) { mutableStateOf<String?>(null) }
    LaunchedEffect(currentIndexTarget, currentJpegIndexGeneration) {
        if (com.pixel.gallery.BuildConfig.IMAGE_LOAD_NO_CACHE) {
            imageIndexReady = false
            imageIndexAction = null
            pendingIndexBuildAfterResolution = false
            return@LaunchedEffect
        }
        if (!pendingIndexBuildAfterResolution) imageIndexAction = null
        imageIndexBusy = false
        val availability = currentIndexTarget?.let { target ->
            withContext(Dispatchers.IO) {
                when (target.format) {
                    IndexedImageFormat.JPEG -> {
                        val status = jpegIndexStore.status(target.path)
                        val ready = status as? IndexedJpegStatus.Ready
                        IndexedImageAvailability(
                            ready = ready != null,
                            upgradeAvailable = ready?.canUpgradeToAddressablePyramid == true,
                            jpegPyramidType = ready?.pyramidType,
                        )
                    }
                    IndexedImageFormat.PNG -> IndexedImageAvailability(
                        pngIndexStore.status(target.path) is IndexedPngStatus.Ready,
                    )
                    IndexedImageFormat.TIFF -> IndexedImageAvailability(
                        tiffIndexStore.status(target.path) is IndexedTiffStatus.Ready,
                    )
                    IndexedImageFormat.WEBP -> IndexedImageAvailability(
                        webpIndexStore.status(target.path) is IndexedWebpStatus.Ready,
                    )
                    IndexedImageFormat.RAW -> IndexedImageAvailability(
                        rawIndexStore.status(target.path) is IndexedRawStatus.Ready,
                    )
                    IndexedImageFormat.HEIF -> IndexedImageAvailability(
                        heifIndexStore.status(target.path) is IndexedHeifStatus.Ready,
                    )
                    IndexedImageFormat.BMP -> IndexedImageAvailability(
                        bmpIndexStore.status(target.path) is IndexedBmpStatus.Ready,
                    )
                    IndexedImageFormat.JXL -> IndexedImageAvailability(
                        jxlIndexStore.status(target.path) is IndexedJxlStatus.Ready,
                    )
                }
            }
        }
        val isReady = availability?.ready
        imageIndexReady = isReady
        imageIndexUpgradeAvailable = availability?.upgradeAvailable == true
        jpegIndexPyramidType = availability?.jpegPyramidType
        if (pendingIndexBuildAfterResolution) {
            imageIndexAction = if (isReady == true) {
                IndexedImageAction.DELETE
            } else {
                IndexedImageAction.BUILD
            }
            pendingIndexBuildAfterResolution = false
        }
    }
    val settledMediaCacheKey = remember(pagerState.settledPage, photos) {
        photos.getOrNull(pagerState.settledPage)?.viewerCacheKey()
    }
    LaunchedEffect(settledMediaCacheKey, enableUltraHdr) {
        ViewerLoadMetrics.event(
            "HDR_STATE_RESET",
            "settledKey=$settledMediaCacheKey enabled=$enableUltraHdr previous=$ultraHdrActive",
            imageKey = settledMediaCacheKey,
        )
        ultraHdrActive = false
        if (!enableUltraHdr) {
            UltraHdrTileSupport.clearAll()
        }
    }
    DisposableEffect(context, isForeground, enableUltraHdr, ultraHdrActive) {
        val activity = context as? Activity
        if (isForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && activity != null) {
            val powerManager = context.getSystemService(PowerManager::class.java)
            val enableHdr =
                enableUltraHdr && ultraHdrActive && powerManager?.isPowerSaveMode != true
            ViewerLoadMetrics.event(
                "WINDOW_COLOR_MODE_SET",
                "requested=${if (enableHdr) "HDR" else "DEFAULT"} " +
                    "ultraHdrActive=$ultraHdrActive powerSave=${powerManager?.isPowerSaveMode}",
                imageKey = settledMediaCacheKey,
            )
            activity.window.colorMode = if (enableHdr) {
                ActivityInfo.COLOR_MODE_HDR
            } else {
                ActivityInfo.COLOR_MODE_DEFAULT
            }
        }
        onDispose {
            if (isForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ViewerLoadMetrics.event(
                    "WINDOW_COLOR_MODE_DISPOSE",
                    "requested=DEFAULT",
                    imageKey = settledMediaCacheKey,
                )
                activity?.window?.colorMode = ActivityInfo.COLOR_MODE_DEFAULT
            }
        }
    }
    val latestMediaCacheKey = rememberUpdatedState(currentMediaCacheKey)
    var viewerPhotoMetadata by remember(currentMediaCacheKey) {
        mutableStateOf<ViewerPhotoMetadata?>(null)
    }

    LaunchedEffect(currentMediaCacheKey) {
        expandedBottomActions = false
        val metadataToken = ViewerLoadMetrics.workStarted(
            type = "MOTION_METADATA",
            imageKey = currentMediaCacheKey ?: "none",
            detail = "mime=${currentMedia?.sourceMimeType}",
        )
        isPlayingMotion = false
        val oldFile = motionVideoFile
        motionVideoFile = null
        isExtractingMotion = false
        if (oldFile != null) {
            val deleteToken = ViewerLoadMetrics.workStarted(
                "MOTION_TEMP_DELETE",
                currentMediaCacheKey ?: "none",
                "path=${oldFile.name}",
            )
            val deleted = withContext(Dispatchers.IO) { oldFile.delete() }
            ViewerLoadMetrics.workReady(deleteToken, detail = "deleted=$deleted")
        }

        val media = currentMedia
        viewerPhotoMetadata = if (media == null || !media.canContainMotionPhoto()) {
            ViewerLoadMetrics.workReady(metadataToken, source = "NOT_APPLICABLE")
            ViewerPhotoMetadata.NONE
        } else {
            val cacheKey = media.viewerCacheKey()
            val cached = viewerPhotoMetadataCache[cacheKey]
            if (cached != null) {
                ViewerLoadMetrics.workReady(
                    metadataToken,
                    source = "MEMORY_CACHE",
                    detail = "hasMotion=${cached.hasMotionPhoto}",
                )
                cached
            } else {
                withContext(Dispatchers.IO) {
                    viewModel.inspectViewerPhoto(media.path)
                }.also {
                    viewerPhotoMetadataCache[cacheKey] = it
                    ViewerLoadMetrics.workReady(
                        metadataToken,
                        source = "EXIF_XMP",
                        detail = "hasMotion=${it.hasMotionPhoto} cacheSize=${viewerPhotoMetadataCache.size}",
                    )
                }
            }
        }
    }

    val hasMotionPhoto = viewerPhotoMetadata?.hasMotionPhoto == true

    DisposableEffect(Unit) {
        onDispose {
            motionVideoFile?.delete()
        }
    }

    DisposableEffect(context, isForeground) {
        val activity = context as? Activity
        val previousOrientation = activity?.requestedOrientation
        onDispose {
            if (isForeground) {
                val window = activity?.window
                if (window != null) {
                    WindowCompat.getInsetsController(window, window.decorView)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
                previousOrientation?.let { activity?.requestedOrientation = it }
            }
        }
    }

    LaunchedEffect(context, isForeground, requestedViewerOrientation) {
        if (isForeground) {
            requestedViewerOrientation?.let { orientation ->
                (context as? Activity)?.requestedOrientation = orientation
            }
        }
    }

    // Auto-hide UI timer
    LaunchedEffect(isForeground, showUI, showMenu, videoOptionsOpen, expandedBottomActions, bottomActionsReveal.dragging, pagerState.currentPage, isPlayingMotion) {
        if (!isForeground) return@LaunchedEffect
        ViewerLoadMetrics.event(
            "UI_AUTO_HIDE_SCHEDULE",
            "showUI=$showUI page=${pagerState.currentPage} playingMotion=$isPlayingMotion",
        )
        // A menu is anchored to the top bar. Keep both bars present while it
        // is open so the menu cannot disappear before the user taps an item.
        if (showUI && !showMenu && !videoOptionsOpen && !expandedBottomActions && !bottomActionsReveal.dragging && !isPlayingMotion) {
            delay(3000)
            showUI = false
            ViewerLoadMetrics.event("UI_AUTO_HIDE_FIRE", "page=${pagerState.currentPage}")
        }
    }

    // Immersive Mode
    LaunchedEffect(context, isForeground, showUI) {
        if (!isForeground) return@LaunchedEffect
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        ViewerLoadMetrics.event(
            "SYSTEM_BARS_SET",
            "visible=$showUI",
            imageKey = currentMediaCacheKey,
        )
        if (showUI) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    val favouriteFlow = remember(currentMedia?.contentId) {
        currentMedia?.let { media ->
            viewModel.isFavourite(media.contentId)
                .onStart {
                    ViewerLoadMetrics.event(
                        "FAVOURITE_QUERY_START",
                        "contentId=${media.contentId}",
                        imageKey = media.viewerCacheKey(),
                    )
                }
                .onEach { value ->
                    ViewerLoadMetrics.event(
                        "FAVOURITE_QUERY_EMIT",
                        "contentId=${media.contentId} value=$value",
                        imageKey = media.viewerCacheKey(),
                    )
                }
                .onCompletion { error ->
                    ViewerLoadMetrics.event(
                        "FAVOURITE_QUERY_END",
                        "contentId=${media.contentId} error=${error?.javaClass?.simpleName ?: "none"}",
                        imageKey = media.viewerCacheKey(),
                    )
                }
        } ?: flowOf(false)
    }
    val isFavourite by favouriteFlow.collectAsState(initial = false)
    val isCurrentReserved = currentMedia?.contentId?.let(reservedIds::contains) == true
    val currentLabels = currentMedia?.contentId?.let(labelsForMedia).orEmpty()
    val editLabelsDescription = stringResource(R.string.label_edit)
    LaunchedEffect(isCurrentReserved) {
        if (isCurrentReserved) {
            showDeleteConfirm = false
            if (!imageIndexBusy) imageIndexAction = null
        }
    }
    
    val headerVisibility by animateFloatAsState(
        targetValue = if (showUI && !inVideoPip) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
        label = "ViewerHeaderVisibility",
    )
    val openingEffect by viewModel.viewerOpeningEffect.collectAsState()
    val openingMedia = photos.getOrNull(initialIndex)
    val isVideoOpening = openingMedia?.sourceMimeType?.startsWith("video/") == true
    val openingRatio = openingMedia?.let {
        val ratio = if (it.width > 0 && it.height > 0) it.width.toFloat() / it.height else 1f
        if (it.sourceRotationDegrees % 180 != 0) 1f / ratio else ratio
    } ?: 1f
    val hasSavedOpeningTransform = remember(initialId, openingEffect) {
        openingMedia?.let {
            // The native image renderer stores its transform under the media:
            // key; viewerCacheKey is used by the Glide fallback renderer.
            val saved = imageTransforms.get("media:${it.contentId}:${it.dateModifiedMillis}")
                ?: imageTransforms.get(it.viewerCacheKey())
            hasMeaningfulViewerTransform(saved)
        } == true
    }
    val opening = rememberViewerOpeningTransition(initialId, openingMedia?.viewerTransitionKey(),
        openingEffect, isForeground && !inVideoPip, openingRatio,
        allowThumbnail = !hasSavedOpeningTransform && contentRotation.settledDegrees == 0 &&
            (openingMedia?.width ?: 0) > 0 && (openingMedia?.height ?: 0) > 0,
        retainVideoPreview = isVideoOpening)
    val viewerGesturesEnabled = isForeground && !inVideoPip && !showInfo && !showMenu &&
        !showDeleteConfirm && !videoOptionsOpen && imageIndexAction == null &&
        !pagerState.isScrollInProgress && !pagerReturningToSettledPage && !opening.isRunning
    val dismissGesture = rememberViewerDismissGesture(
        key = currentMedia?.viewerTransitionKey(),
        isForeground = isForeground,
        enabled = viewerGesturesEnabled && currentMedia != null && !isPlayingMotion,
        onDismiss = onBack,
    )
    val rotationGesture = rememberViewerRotationGesture(
        isForeground = isForeground,
        enabled = viewerGesturesEnabled,
        onProgress = { contentRotation.drag(it) },
        onFinish = { step -> contentRotation.finish(step) { degrees ->
            directionKey?.let { presentationModel.repository.saveContentRotation(directionIsVideo, it, degrees) }
        } },
    )
    SideEffect { dismissGesture.canUseThumbnailTarget = { contentRotation.settledDegrees == 0 } }
    DisposableEffect(rotationGesture, dismissGesture) {
        rotationGesture.dismissGesture = dismissGesture
        onDispose { if (rotationGesture.dismissGesture === dismissGesture) rotationGesture.dismissGesture = null }
    }
    return GalleryPage(
        modifier = Modifier.onSizeChanged {
            dismissGesture.resize(it.width, it.height)
            opening.resize(it)
        }
            .onGloballyPositioned {
                dismissGesture.windowOrigin = it.localToWindow(Offset.Zero)
                opening.windowOrigin = dismissGesture.windowOrigin
            }
            .drawBehind { drawRect(Color.Black.copy(alpha =
                if (opening.isRunning) opening.visual.backdropAlpha else dismissGesture.visual.backdropAlpha)) },
        topBar = {
            GalleryHeader(
                modifier = Modifier
                    .viewerRotationArea(rotationGesture.takeIf { showUI || headerVisibility > 0f }, excluded = true)
                    .graphicsLayer {
                        alpha = headerVisibility * dismissGesture.visual.chromeAlpha * opening.visual.chromeAlpha
                        translationY = -size.height * (1f - headerVisibility)
                    }
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)
                        )
                    ),
                visible = !inVideoPip && (showUI || headerVisibility > 0f),
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                actions = {
                    toolbarVideo?.takeIf { it.uri == currentMedia?.uri }?.let { session ->
                        VideoToolbarActions(session, onRotateScreen = {
                            val landscape = context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                            requestedViewerOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        }, onBusyChanged = { busy -> videoOptionsOpen = busy })
                    }
                    if (hasMotionPhoto || motionVideoFile != null) {
                        IconButton(
                            enabled = !isExtractingMotion,
                            onClick = {
                                if (isPlayingMotion) {
                                    isPlayingMotion = false
                                } else if (motionVideoFile != null) {
                                    isPlayingMotion = true
                                } else {
                                    val media = currentMedia ?: return@IconButton
                                    val requestedKey = currentMediaCacheKey ?: return@IconButton
                                    isExtractingMotion = true
                                    viewerScope.launch {
                                        val extracted = withContext(Dispatchers.IO) {
                                            viewModel.extractMotionVideo(media.path)
                                        }
                                        if (latestMediaCacheKey.value == requestedKey) {
                                            motionVideoFile = extracted
                                            isPlayingMotion = extracted != null
                                            isExtractingMotion = false
                                        } else {
                                            withContext(Dispatchers.IO) { extracted?.delete() }
                                        }
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (isPlayingMotion) Icons.Default.MotionPhotosPause else Icons.Default.MotionPhotosOn,
                                contentDescription = "Motion Photo",
                                tint = Color.White
                            )
                        }
                    }
                    val softwarePlayback = toolbarVideo?.takeIf { it.uri == currentMedia?.uri && it.canUseSoftwareDecoder }
                    if (currentIndexTarget != null || softwarePlayback != null) {
                        IconButton(modifier = Modifier.onGloballyPositioned { indexMenuAnchor = it.boundsInWindow() }
                            .alpha(if (indexMenuSourceHidden) 0f else 1f), onClick = {
                            showUI = true
                            showMenu = !showMenu
                        }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More", tint = Color.White)
                        }
                    }
                    com.pixel.gallery.ui.components.AnchoredOverflowPopup(
                        expanded = showMenu,
                        anchor = indexMenuAnchor,
                        width = 236.dp,
                        onDismissRequest = { showMenu = false },
                        onReopen = { showMenu = true },
                        onSourceHidden = { indexMenuSourceHidden = it },
                    ) {
                        softwarePlayback?.let { playback ->
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.video_use_software_decoder)) },
                                onClick = {
                                    showMenu = false
                                    playback.playWithSoftwareDecoder()
                                },
                            )
                        }
                        currentIndexTarget?.takeUnless { com.pixel.gallery.BuildConfig.IMAGE_LOAD_NO_CACHE }?.let { indexTarget ->
                            val indexReady = imageIndexReady == true
                            val indexChecking = imageIndexReady == null
                            val formatName = indexTarget.format.displayName
                            if (indexReady && imageIndexUpgradeAvailable) DropdownMenuItem(
                                text = { Text("Upgrade $formatName index") },
                                enabled = !imageIndexBusy && !isCurrentReserved,
                                onClick = {
                                    showMenu = false
                                    imageIndexAction = IndexedImageAction.REBUILD
                                },
                                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        when {
                                            imageIndexBusy -> "Building $formatName index…"
                                            indexChecking -> "Checking $formatName index…"
                                            indexReady -> "Delete $formatName index"
                                            else -> "Build $formatName index"
                                        }
                                    )
                                },
                                enabled = !imageIndexBusy && !indexChecking && !isCurrentReserved,
                                onClick = {
                                    showMenu = false
                                    if (indexReady) {
                                        imageIndexAction = IndexedImageAction.DELETE
                                    } else {
                                        imageIndexBusy = true
                                        val requestedTarget = indexTarget
                                        viewerScope.launch {
                                            val detected = withContext(Dispatchers.IO) {
                                                File(requestedTarget.path).detectImageContent()
                                                    ?: DetectedImageContent(null, "Unrecognized image format")
                                            }
                                            if (currentIndexTarget == requestedTarget) {
                                                val detectedFormat = detected.indexedFormat
                                                when {
                                                    detectedFormat == null -> {
                                                        unsupportedIndexFormat = detected.displayName
                                                        imageIndexBusy = false
                                                    }
                                                    detectedFormat == requestedTarget.format -> {
                                                        imageIndexBusy = false
                                                        imageIndexAction = IndexedImageAction.BUILD
                                                    }
                                                    else -> {
                                                        pendingIndexBuildAfterResolution = true
                                                        resolvedIndexFormat = detectedFormat
                                                    }
                                                }
                                            } else {
                                                imageIndexBusy = false
                                            }
                                        }
                                    }
                                },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            if (indexReady) Icons.Outlined.DeleteSweep else Icons.Outlined.Storage,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    navigationIconContentColor = Color.White
                )
            )
        },
    ) { _ ->
    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().viewerRotationArea(rotationGesture)
                .then(if (opening.isRunning && !isVideoOpening) Modifier.viewerVisualMotion { opening.visual } else Modifier),
            pageSpacing = 16.dp,
            beyondViewportPageCount = if (com.pixel.gallery.BuildConfig.IMAGE_LOAD_NO_CACHE) 0 else 1,
            userScrollEnabled = !isPlayingMotion && !pagerReturningToSettledPage && !opening.isRunning,
            key = { page -> photos.getOrNull(page)?.contentId ?: page }
        ) { page ->
            if (com.pixel.gallery.BuildConfig.IMAGE_LOAD_NO_CACHE && page != pagerState.settledPage) return@HorizontalPager
            val media = photos.getOrNull(page) ?: return@HorizontalPager
            val mediaIndexPath = remember(media.path) {
                media.path.takeIf { it.isNotEmpty() }?.let { File(it).absolutePath }
            }
            val mediaJpegIndexGeneration = mediaIndexPath?.let { path ->
                jpegIndexGenerations[path] ?: jpegIndexStore.currentGenerationFor(path)
            } ?: 0L
            val mediaIndexCapabilityRevision =
                mediaJpegIndexGeneration * 31L + localIndexCapabilityRevision
            val pageKey = remember(media.contentId, media.dateModifiedMillis) {
                media.viewerCacheKey()
            }
            val swipeMainTokenRef = remember(pageKey) {
                AtomicReference<ViewerLoadMetrics.WorkToken?>()
            }
            var fullPreviewReady by remember(pageKey) { mutableStateOf(false) }
            val onRestoredImageFailure: () -> Unit = {
                if (isForeground && page == pagerState.currentPage) {
                    restoredDrawGate?.resolve("viewer:$initialId", "image-error")
                }
            }
            val onPageContentReady: (Boolean) -> Unit = { ready ->
                fullPreviewReady = ready
                if (ready) opening.ready(media.viewerTransitionKey())
                if (ready && isForeground && page == pagerState.currentPage) {
                    restoredDrawGate?.resolve("viewer:$initialId")
                }
            }
            val readyForRestoredWindow = fullPreviewReady || media.sourceMimeType.startsWith("video/")
            SideEffect {
                if (isForeground && page == pagerState.currentPage && readyForRestoredWindow) {
                    restoredDrawGate?.resolve("viewer:$initialId",
                        if (fullPreviewReady) "image-ready" else "video-route")
                }
            }
            DisposableEffect(pageKey) {
                ViewerLoadMetrics.event(
                    "PAGER_PAGE_ATTACH",
                    "page=$page current=${pagerState.currentPage} settled=${pagerState.settledPage} " +
                        "distance=${kotlin.math.abs(initialIndex - page)} mime=${media.sourceMimeType}",
                    imageKey = pageKey,
                )
                onDispose {
                    swipeMainTokenRef.getAndSet(null)?.let {
                        ViewerLoadMetrics.workCleared(it, "page-dispose")
                    }
                    ViewerLoadMetrics.event(
                        "PAGER_PAGE_DISPOSE",
                        "page=$page current=${pagerState.currentPage} settled=${pagerState.settledPage}",
                        imageKey = pageKey,
                    )
                }
            }
            LaunchedEffect(page, pagerState.currentPage, pagerState.settledPage, pagerState.isScrollInProgress) {
                ViewerLoadMetrics.event(
                    "PAGER_PAGE_STATE",
                    "page=$page current=${pagerState.currentPage} settled=${pagerState.settledPage} " +
                        "scrolling=${pagerState.isScrollInProgress}",
                    imageKey = pageKey,
                )
            }
            val isVideo = media.sourceMimeType.startsWith("video/")
            val context = LocalContext.current
            val isGif = remember(media.sourceMimeType, media.path) {
                media.sourceMimeType.equals("image/gif", ignoreCase = true) ||
                    media.path.endsWith(".gif", ignoreCase = true)
            }
            CompositionLocalProvider(
                LocalViewerOpening provides opening.takeIf { it.key == media.viewerTransitionKey() },
                LocalViewerDismissGesture provides
                    dismissGesture.takeIf { pagerState.settledPage == page && !pagerState.isScrollInProgress }) {
            Box(
                modifier = Modifier.fillMaxSize().then(
                    if (!isVideo && pagerState.settledPage == page) Modifier.viewerDismissMotion(dismissGesture)
                    else Modifier),
                contentAlignment = Alignment.Center
            ) {
                if (isVideo) {
                    val shouldPrepareVideo = pagerState.settledPage == page
                    val firstFrameModel = remember(media.uri, media.dateModifiedMillis) {
                        VideoThumbnail(
                            context = context,
                            uri = Uri.parse(media.uri),
                            frameTimeMicros = 0L,
                            cacheVersion = media.dateModifiedMillis,
                        )
                    }
                    VideoPlayer(
                        uri = media.uri, 
                        controlsBottomPadding = videoControlsBottomPadding,
                        rotationGesture = rotationGesture,
                        contentRotation = contentRotation.takeIf { pagerState.settledPage == page },
                        filePath = media.path,
                        sourceMimeType = media.sourceMimeType,
                        fallbackDurationMillis = media.durationMillis ?: 0L,
                        firstFrameModel = firstFrameModel,
                        showUI = showUI, 
                        isActive = pagerState.settledPage == page && !pagerState.isScrollInProgress,
                        isForeground = isForeground,
                        // Show the poster while preferences load, then prepare playback.
                        shouldPrepare = shouldPrepareVideo && videoPreferences != null,
                        sourceVersion = media.dateModifiedMillis,
                        startOnOpen = autoplayNextId == media.contentId,
                        onSession = {
                            toolbarVideo = it
                            if (it != null && autoplayNextId == media.contentId) autoplayNextId = null
                        },
                        onEnded = {
                            val next = ((page + 1)..photos.lastIndex).firstOrNull { photos[it].sourceMimeType.startsWith("video/") }
                            if (next != null) {
                                autoplayNextId = photos[next].contentId
                                viewerScope.launch { pagerState.scrollToPage(next) }
                            }
                        },
                        onTap = { showUI = !showUI }
                    )
                } else {
                    val rawRatio = if (media.width > 0 && media.height > 0) media.width.toFloat() / media.height else 1f
                    val displayRatio = if (media.sourceRotationDegrees % 180 != 0) 1f / rawRatio else rawRatio
                    RotatingMediaLayer(contentRotation.takeIf { pagerState.settledPage == page }, displayRatio,
                        Modifier.fillMaxSize(), nativeImage = !isGif) {
                    // The store remains the same for this viewer. The setting only
                    // controls whether its callbacks read/write persistent memory.
                    val pageImageTransforms = imageTransforms
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()
                        .viewerOpeningContent(opening, media.viewerTransitionKey(), fullPreviewReady)) {
                        val isActivePage = pagerState.settledPage == page
                        val isPagerIdle = !pagerState.isScrollInProgress
                        val isPageActuallyVisible by remember(pagerState, page) {
                            derivedStateOf {
                                val layoutInfo = pagerState.layoutInfo
                                layoutInfo.visiblePagesInfo.any { pageInfo ->
                                    pageInfo.index == page &&
                                        pageInfo.offset < layoutInfo.viewportEndOffset &&
                                        pageInfo.offset + layoutInfo.pageSize > layoutInfo.viewportStartOffset
                                }
                            }
                        }
                        val isPreviewVisible by remember(pagerState, page) {
                            derivedStateOf {
                                pagerState.settledPage == page ||
                                    (pagerState.isScrollInProgress && isPageActuallyVisible)
                            }
                        }
                        val allowSwipeThumbnailSourceLoad =
                            pagerState.isScrollInProgress && isPageActuallyVisible
                        val swipeThumbnailModel = remember(
                            media.uri,
                            media.sourceMimeType,
                            media.sizeBytes,
                            media.sourceRotationDegrees,
                            media.dateModifiedMillis
                        ) {
                            AvesAppGlideModule.getModel(
                                context = context,
                                uri = Uri.parse(media.uri),
                                mimeType = media.sourceMimeType,
                                pageId = null,
                                sizeBytes = media.sizeBytes,
                                isThumbnail = true,
                                rotationDegrees = media.sourceRotationDegrees,
                                dateModifiedMillis = media.dateModifiedMillis,
                                // This 200 px image only bridges Grid/pager motion. Persisting it
                                // causes JPEG writes and cache trimming on viewer entry.
                                allowPersistentThumbnailCache = false,
                                traceViewerLoad = ViewerLoadMetrics.isEnabled,
                            ).also { model ->
                                ViewerLoadMetrics.event(
                                    "SWIPE_THUMB_MODEL",
                                    "page=$page model=${model.javaClass.simpleName}",
                                    imageKey = pageKey,
                                )
                            }
                        }
                        val swipeThumbnailSignature = remember(media.dateModifiedMillis) {
                            ObjectKey(media.dateModifiedMillis)
                        }
                        val swipeThumbnailTransform = remember(
                            swipeThumbnailSignature,
                            pageKey,
                            page,
                            allowSwipeThumbnailSourceLoad,
                        ) {
                            { request: com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> ->
                                // At rest the 200 px image is only allowed to reuse the Grid
                                // cache. A cache miss must not decode another copy of the source
                                // while the current page's screen-sized ARGB preview is waiting.
                                // Once a pager gesture starts it may load normally so the incoming
                                // page always has a lightweight moving placeholder.
                                val configured = request
                                    // Match Grid's untransformed 200 px cache entry. Compose
                                    // applies ContentScale.Fit when drawing this cover.
                                    .dontTransform()
                                    .format(DecodeFormat.PREFER_RGB_565)
                                    .diskCacheStrategy(com.pixel.gallery.glide.DiagnosticCachePolicy.disk(DiskCacheStrategy.RESOURCE))
                                    .signature(swipeThumbnailSignature)
                                    .override(200)
                                    .priority(
                                        if (allowSwipeThumbnailSourceLoad) Priority.NORMAL
                                        else Priority.LOW
                                    )
                                    .onlyRetrieveFromCache(!com.pixel.gallery.BuildConfig.IMAGE_LOAD_NO_CACHE && !allowSwipeThumbnailSourceLoad)
                                    .addListener(openingReadyListener(opening, media.viewerTransitionKey()))
                                if (ViewerLoadMetrics.isEnabled) {
                                    val mainToken = ViewerLoadMetrics.workStarted(
                                        "SWIPE_THUMB_200PX",
                                        pageKey,
                                        "page=$page sourceAllowed=$allowSwipeThumbnailSourceLoad " +
                                            "model=${swipeThumbnailModel.javaClass.simpleName}",
                                    )
                                    swipeMainTokenRef.getAndSet(mainToken)?.let {
                                        ViewerLoadMetrics.workCleared(it, "request-replaced")
                                    }
                                    configured.addListener(
                                        trackedDrawableListener(mainToken, swipeMainTokenRef),
                                    )
                                } else {
                                    configured
                                }
                            }
                        }

                        RotatingMediaLayer(contentRotation.takeIf { !isGif && pagerState.settledPage == page },
                            displayRatio, Modifier.fillMaxSize()) {
                        GlideImage(
                            model = swipeThumbnailModel,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(if (fullPreviewReady) 0f else 1f),
                            contentScale = ContentScale.Fit,
                            requestBuilderTransform = swipeThumbnailTransform
                        )
                        }

                        if (isGif) {
                            val model = remember(media.uri, media.sourceMimeType, media.sizeBytes) {
                                AvesAppGlideModule.getModel(
                                    context = context,
                                    uri = Uri.parse(media.uri),
                                    mimeType = media.sourceMimeType,
                                    pageId = null,
                                    sizeBytes = media.sizeBytes
                                )
                            }
                        val containerWidth = constraints.maxWidth.toFloat()
                        val containerHeight = constraints.maxHeight.toFloat()

                        val scaleFit = remember(
                            media.width,
                            media.height,
                            media.sourceRotationDegrees,
                            containerWidth,
                            containerHeight
                        ) {
                            val rotation = media.sourceRotationDegrees
                            val isSwapped = rotation == 90 || rotation == 270
                            val imgWidth = (if (isSwapped) media.height else media.width).toFloat()
                            val imgHeight = (if (isSwapped) media.width else media.height).toFloat()

                            if (imgWidth <= 0f || imgHeight <= 0f || containerWidth <= 0f || containerHeight <= 0f) {
                                1f
                            } else {
                                val imgRatio = imgWidth / imgHeight
                                val layoutRatio = containerWidth / containerHeight

                                if (imgRatio > layoutRatio) {
                                    containerWidth / imgWidth
                                } else {
                                    containerHeight / imgHeight
                                }
                            }
                        }

                        val scaleToOriginal = remember(scaleFit) {
                            if (scaleFit > 0f) 1f / scaleFit else 1f
                        }

                        val minUserZoom = remember(scaleToOriginal) {
                            minOf(scaleToOriginal * 0.333f, 0.333f).coerceAtLeast(0.05f)
                        }

                        val calculatedMaxZoom = remember(scaleToOriginal) {
                            maxOf(scaleToOriginal * 3.0f, 3.0f).coerceIn(3.0f, 60.0f)
                        }

                        val targetDoubleTapZoom = remember(scaleToOriginal) {
                            if (kotlin.math.abs(scaleToOriginal - 1.0f) < 0.05f) 2.0f else scaleToOriginal
                        }

                        val zoomSpec = remember(calculatedMaxZoom, minUserZoom) {
                            val spec = ZoomSpec(
                                maxZoomFactor = calculatedMaxZoom,
                                preventOverOrUnderZoom = true
                            )
                            try {
                                val zoomRangeClass = Class.forName("me.saket.telephoto.zoomable.ZoomRange")
                                val customRange = zoomRangeClass
                                    .getDeclaredConstructor(Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
                                    .apply { isAccessible = true }
                                    .newInstance(minUserZoom, calculatedMaxZoom)
                                val rangeField = ZoomSpec::class.java.declaredFields.firstOrNull {
                                    it.name == "range" || it.type.name.contains("ZoomRange")
                                }
                                rangeField?.apply { isAccessible = true }?.set(spec, customRange)
                            } catch (e: Exception) {
                                android.util.Log.e("GalleryCompose", "Failed to patch ZoomSpec range: $e")
                            }
                            spec
                        }

                        val zoomableState = key(media.contentId) {
                            rememberZoomableImageState(
                                zoomableState = rememberZoomableState(
                                    zoomSpec = zoomSpec
                                )
                            )
                        }


                            val coroutineScope = rememberCoroutineScope()
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zoomable(zoomableState.zoomableState)
                                    .pointerInput(scaleFit, scaleToOriginal) {
                                        detectTapGestures(
                                            onTap = {
                                                if (isPlayingMotion) {
                                                    isPlayingMotion = false
                                                } else {
                                                    showUI = !showUI
                                                }
                                            },
                                            onDoubleTap = { centroid: Offset ->
                                                val state = zoomableState.zoomableState
                                                val userZoom = state.contentTransformation.scaleMetadata.userZoom
                                                if (kotlin.math.abs(userZoom - 1f) < 0.05f) {
                                                    coroutineScope.launch {
                                                        state.zoomTo(zoomFactor = targetDoubleTapZoom, centroid = centroid)
                                                    }
                                                } else {
                                                    coroutineScope.launch {
                                                        state.resetZoom()
                                                    }
                                                }
                                            }
                                        )
                                    }
                                    .graphicsLayer {
                                        val transformation = zoomableState.zoomableState.contentTransformation
                                        scaleX = transformation.scale.scaleX
                                        scaleY = transformation.scale.scaleY
                                        translationX = transformation.offset.x
                                        translationY = transformation.offset.y
                                        transformOrigin = transformation.transformOrigin
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                GlideImage(
                                    model = model,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit,
                                    requestBuilderTransform = { request ->
                                        request
                                            .withViewerTaskCompression()
                                            .listener(object : com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable> {
                                                override fun onLoadFailed(
                                                    e: com.bumptech.glide.load.engine.GlideException?,
                                                    model: Any?,
                                                    target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>,
                                                    isFirstResource: Boolean,
                                                ): Boolean {
                                                    fullPreviewReady = false
                                                    return false
                                                }

                                                override fun onResourceReady(
                                                    resource: android.graphics.drawable.Drawable,
                                                    model: Any,
                                                    target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>,
                                                    dataSource: com.bumptech.glide.load.DataSource,
                                                    isFirstResource: Boolean,
                                                ): Boolean {
                                                    onPageContentReady(true)
                                                    return false
                                                }
                                            })
                                    },
                                )
                            }
                        } else {
                            // [Legacy/Original Code commented out per user request - migrated to Simple-Gallery native SubsamplingScaleImageView component]
                            /*
                            ZoomableGlideImage(
                                model = model,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                state = zoomableState,
                                contentScale = ContentScale.Fit,
                                requestBuilderTransform = transform,
                                onClick = { 
                                    if (isPlayingMotion) {
                                        isPlayingMotion = false
                                    } else {
                                        showUI = !showUI 
                                    }
                                },
                                onDoubleClick = { state, centroid ->
                                    val userZoom = state.contentTransformation.scaleMetadata.userZoom
                                    if (kotlin.math.abs(userZoom - 1f) < 0.05f) {
                                        state.zoomTo(zoomFactor = targetDoubleTapZoom, centroid = centroid)
                                    } else {
                                        state.resetZoom()
                                    }
                                }
                            )
                            */
                            val metadataPending = isActivePage &&
                                pagerState.currentPage == page &&
                                media.canContainMotionPhoto() && viewerPhotoMetadata == null
                            val renderPlan = remember(media.contentId, media.dateModifiedMillis) {
                                ViewerFormatRegistry.resolve(media).also {
                                    ViewerLoadMetrics.event(
                                        "RENDER_PLAN_RESOLVED",
                                        "page=$page plan=$it",
                                        imageKey = pageKey,
                                    )
                                }
                            }
                            val onImageClick = {
                                if (isPlayingMotion) isPlayingMotion = false else showUI = !showUI
                            }
                            if (renderPlan is ViewerRenderPlan.PreviewOnly) {
                                GlideViewerFallback(
                                    transformStateStore = pageImageTransforms,
                                    imagePath = media.path.ifEmpty { media.uri },
                                    width = media.width,
                                    height = media.height,
                                    orientationDegrees = media.sourceRotationDegrees,
                                    dateModifiedMillis = media.dateModifiedMillis,
                                    isVisiblePage = isPreviewVisible,
                                    modifier = Modifier.fillMaxSize(),
                                    onContentReadyChanged = onPageContentReady,
                                    onContentLoadFailed = onRestoredImageFailure,
                                    onClick = onImageClick
                                )
                            } else if (renderPlan is ViewerRenderPlan.RawEmbeddedPreview) {
                                RawEmbeddedPreviewViewer(
                                    uri = media.uri,
                                    filePath = media.path,
                                    width = media.width,
                                    height = media.height,
                                    orientationDegrees = media.sourceRotationDegrees,
                                    dateModifiedMillis = media.dateModifiedMillis,
                                    isActivePage = isActivePage,
                                    isPreviewVisible = isPreviewVisible,
                                    rawIndexReady = imageIndexReady == true &&
                                        currentIndexTarget?.format == IndexedImageFormat.RAW &&
                                        currentIndexTarget.path == media.path,
                                    transformStateStore = pageImageTransforms,
                                    modifier = Modifier.fillMaxSize(),
                                    onContentReadyChanged = onPageContentReady,
                                    onContentLoadFailed = onRestoredImageFailure,
                                    onClick = onImageClick,
                                )
                            } else if (
                                renderPlan is ViewerRenderPlan.IndexedBmp ||
                                renderPlan is ViewerRenderPlan.IndexedJxl
                            ) {
                                val indexedFormat = if (renderPlan is ViewerRenderPlan.IndexedJxl) {
                                    IndexedImageFormat.JXL
                                } else {
                                    IndexedImageFormat.BMP
                                }
                                val indexedRegionKind = if (renderPlan is ViewerRenderPlan.IndexedJxl) {
                                    ViewerRegionDecoderKind.JXL
                                } else {
                                    ViewerRegionDecoderKind.BMP
                                }
                                val rareIndexReady = imageIndexReady == true &&
                                    currentIndexTarget?.format == indexedFormat &&
                                    currentIndexTarget.path == media.path
                                if (!rareIndexReady) {
                                    GlideViewerFallback(
                                        transformStateStore = pageImageTransforms,
                                        imagePath = media.path.ifEmpty { media.uri },
                                        width = media.width,
                                        height = media.height,
                                        orientationDegrees = media.sourceRotationDegrees,
                                        dateModifiedMillis = media.dateModifiedMillis,
                                        isVisiblePage = isPreviewVisible,
                                        modifier = Modifier.fillMaxSize(),
                                        onContentReadyChanged = onPageContentReady,
                                        onContentLoadFailed = onRestoredImageFailure,
                                        onClick = onImageClick,
                                    )
                                } else {
                                    SimpleSubsamplingImageView(
                                        uri = media.uri,
                                        filePath = media.path,
                                        contentId = media.contentId,
                                        orientationDegrees = media.sourceRotationDegrees,
                                        isActivePage = isActivePage,
                                        isPagerIdle = isPagerIdle,
                                        isPreviewVisible = isPreviewVisible,
                                        enableSubsampling = !metadataPending,
                                        dateModifiedMillis = media.dateModifiedMillis,
                                        sourceWidth = media.width,
                                        sourceHeight = media.height,
                                        previewModel = media.path.ifEmpty { media.uri },
                                        intermediatePreviewModel = swipeThumbnailModel,
                                        regionDecoderKind = indexedRegionKind,
                                        transformStateStore = pageImageTransforms,
                                        coldTestMode = coldTestMode,
                                        onContentReadyChanged = onPageContentReady,
                                        onContentLoadFailed = onRestoredImageFailure,
                                        modifier = Modifier.fillMaxSize(),
                                        onClick = onImageClick,
                                    )
                                }
                            } else {
                                val tiledPlan = renderPlan as ViewerRenderPlan.Tiled
                                val sourceUri = remember(media.uri, media.path) {
                                    media.path.takeIf { it.isNotEmpty() && File(it).isFile }
                                        ?.let { Uri.fromFile(File(it)) }
                                        ?: Uri.parse(media.uri)
                                }
                                val previewModel = remember(tiledPlan.previewKind, sourceUri) {
                                    when (tiledPlan.previewKind) {
                                        ViewerPreviewKind.DEFAULT -> media.path.ifEmpty { media.uri }
                                        ViewerPreviewKind.SVG -> SvgImage(context, sourceUri)
                                        ViewerPreviewKind.TIFF -> TiffImage(context, sourceUri)
                                    }
                                }
                                val indexedFitPreviewModel = remember(
                                    tiledPlan.previewKind,
                                    media.path,
                                    media.sourceMimeType,
                                    media.width,
                                    media.height,
                                    media.sourceRotationDegrees,
                                    media.dateModifiedMillis,
                                    enableUltraHdr,
                                    mediaJpegIndexGeneration,
                                ) {
                                    val normalizedMime = media.sourceMimeType
                                        .substringBefore(';')
                                        .trim()
                                        .lowercase()
                                    val isPng = normalizedMime == MimeTypes.PNG ||
                                        media.path.endsWith(".png", ignoreCase = true)
                                    val isJpeg = normalizedMime == MimeTypes.JPEG ||
                                        media.path.endsWith(".jpg", ignoreCase = true) ||
                                        media.path.endsWith(".jpeg", ignoreCase = true)
                                    if (
                                        tiledPlan.previewKind == ViewerPreviewKind.DEFAULT &&
                                        media.path.isNotEmpty() &&
                                        media.width > 0 && media.height > 0
                                    ) {
                                        when {
                                            isPng -> IndexedPngScreenPreview(
                                                sourcePath = media.path,
                                                sourceWidth = media.width,
                                                sourceHeight = media.height,
                                                rotationDegrees = media.sourceRotationDegrees,
                                                dateModifiedMillis = media.dateModifiedMillis,
                                            )
                                            isJpeg && !enableUltraHdr -> IndexedJpegScreenPreview(
                                                sourcePath = media.path,
                                                sourceWidth = media.width,
                                                sourceHeight = media.height,
                                                rotationDegrees = media.sourceRotationDegrees,
                                                dateModifiedMillis = media.dateModifiedMillis,
                                                indexGeneration = mediaJpegIndexGeneration,
                                            )
                                            else -> null
                                        }
                                    } else {
                                        null
                                    }
                                }
                                SimpleSubsamplingImageView(
                                    uri = media.uri,
                                    filePath = media.path,
                                    contentId = media.contentId,
                                    orientationDegrees = media.sourceRotationDegrees,
                                    isActivePage = isActivePage,
                                    isPagerIdle = isPagerIdle,
                                    isPreviewVisible = isPreviewVisible,
                                    enableSubsampling = !metadataPending,
                                    dateModifiedMillis = media.dateModifiedMillis,
                                    sourceWidth = media.width,
                                    sourceHeight = media.height,
                                    enableUltraHdr = enableUltraHdr,
                                    previewModel = previewModel,
                                    indexedFitPreviewModel = indexedFitPreviewModel,
                                    intermediatePreviewModel = swipeThumbnailModel,
                                    metricsDetail = "id=${media.contentId} mime=${media.sourceMimeType} " +
                                        "bytes=${media.sizeBytes} source=${media.width}x${media.height} " +
                                        "rotation=${media.sourceRotationDegrees} modified=${media.dateModifiedMillis} " +
                                        "preview=${tiledPlan.previewKind} decoder=${tiledPlan.regionDecoderKind} " +
                                        "motionPending=$metadataPending",
                                    regionDecoderKind = tiledPlan.regionDecoderKind,
                                    indexCapabilityRevision = mediaIndexCapabilityRevision,
                                    coldTestMode = coldTestMode,
                                    transformStateStore = pageImageTransforms,
                                    onContentReadyChanged = onPageContentReady,
                                    onContentLoadFailed = onRestoredImageFailure,
                                    onUltraHdrAvailabilityChanged = { available ->
                                        ViewerLoadMetrics.event(
                                            "ULTRA_HDR_AVAILABILITY",
                                            "page=$page available=$available settled=${pagerState.settledPage}",
                                            imageKey = pageKey,
                                        )
                                        if (enableUltraHdr && pagerState.settledPage == page) {
                                            ultraHdrActive = available
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                    onClick = onImageClick
                                )
                            }
                        }
                        
                        if (isPlayingMotion && motionVideoFile != null) {
                            VideoPlayer(
                                uri = Uri.fromFile(motionVideoFile!!).toString(),
                                isMotionPhoto = true,
                                isActive = true, 
                                isForeground = isForeground,
                                shouldPrepare = true,
                                modifier = Modifier.fillMaxSize(),
                                onTap = { isPlayingMotion = false }
                            )
                        }
                    }
                    } // Content rotation never includes viewer chrome.
                }
            }
            }
        }

        ViewerOpeningPreview(opening)

        // Bottom Overlay
        AnimatedVisibility(
            visible = showUI && !inVideoPip,
            enter = fadeIn(animationSpec = tween(durationMillis = 150)) + slideInVertically(animationSpec = tween(durationMillis = 150)) { it },
            exit = fadeOut(animationSpec = tween(durationMillis = 150)) + slideOutVertically(animationSpec = tween(durationMillis = 150)) { it },
            modifier = Modifier.align(Alignment.BottomCenter)
                .graphicsLayer { alpha = dismissGesture.visual.chromeAlpha * opening.visual.chromeAlpha }
                .viewerRotationArea(rotationGesture, excluded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { bottomActionsHeightPx = it.height }
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))
                        )
                    )
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 16.dp, top = 24.dp)
                    .verticalRevealDrag(bottomActionsReveal, actionsRangePx, flingThresholdPx = actionsFlingThresholdPx),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ViewerAction(Icons.Outlined.Share, "Share", labelFraction = bottomActionsReveal.fraction) {
                        currentMedia?.let { media ->
                            shareMedia(context, listOf(media))
                        }
                    }
                    ViewerAction(Icons.Outlined.Edit, "Edit", enabled = !isCurrentReserved, labelFraction = bottomActionsReveal.fraction) {
                        currentMedia?.let { media ->
                            val intent = Intent(Intent.ACTION_EDIT).apply {
                                setDataAndType(Uri.parse(media.uri), media.sourceMimeType)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            try {
                                context.startActivity(Intent.createChooser(intent, "Edit Media"))
                            } catch (e: Exception) { }
                        }
                    }
                    Column(
                        modifier = Modifier.width(64.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier.size(48.dp).clip(CircleShape).combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(bounded = false, radius = 24.dp),
                                enabled = !isCurrentReserved,
                                role = Role.Button,
                                onLongClickLabel = if (allowLabels) editLabelsDescription else null,
                                onLongClick = if (allowLabels) {
                                    { currentMedia?.let { onEditLabels(setOf(it.contentId)) } }
                                } else null,
                                onClick = {
                                    currentMedia?.let {
                                        viewModel.toggleFavourite(it.contentId, isFavourite) { message ->
                                            messages.show(message, SnackbarDuration.Long)
                                        }
                                    }
                                }
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isFavourite || currentLabels.isNotEmpty()) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = stringResource(R.string.labels_favourites),
                                tint = (if (isFavourite) Color.Red else Color.White).copy(alpha = if (isCurrentReserved) 0.38f else 1f)
                            )
                        }
                        run {
                            Text(
                                text = "Favourite",
                                modifier = Modifier.revealHeight(bottomActionsReveal.fraction) { height ->
                                    if (actionLabelsHeight != height) actionLabelsHeight = height
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = if (isCurrentReserved) 0.38f else 0.9f),
                                maxLines = 1,
                            )
                        }
                    }
                    ViewerAction(Icons.Outlined.Info, "Info", labelFraction = bottomActionsReveal.fraction) {
                        showInfo = true
                    }
                    if (currentMedia?.isTrashed == true) {
                        ViewerAction(Icons.Outlined.RestoreFromTrash, "Restore", enabled = !isCurrentReserved, labelFraction = bottomActionsReveal.fraction) {
                            currentMedia?.let { media ->
                                viewModel.restoreMedia(media.contentId, media.uri)
                                onBack()
                            }
                        }
                    } else {
                        ViewerAction(Icons.Outlined.Delete, "Delete", enabled = !isCurrentReserved, labelFraction = bottomActionsReveal.fraction) {
                            showDeleteConfirm = true
                        }
                    }
                }
                BoxWithConstraints(Modifier.fillMaxWidth().revealHeight(bottomActionsReveal.fraction) { height ->
                    if (secondaryActionsHeight != height) secondaryActionsHeight = height
                }) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .widthIn(min = maxWidth)
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (allowTransfer) {
                            ViewerSecondaryAction(Icons.AutoMirrored.Outlined.DriveFileMove, "Move") {
                                currentMedia?.let(onRequestTransfer)
                            }
                        }
                        if (allowLabels) {
                            ViewerSecondaryAction(Icons.Outlined.Label, "Labels", enabled = !isCurrentReserved) {
                                currentMedia?.let { onEditLabels(setOf(it.contentId)) }
                            }
                        }
                        ViewerSecondaryAction(
                            if (allowUnlockFromVault) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                            stringResource(if (allowUnlockFromVault) R.string.unlock else R.string.lock),
                            enabled = !isCurrentReserved,
                        ) {
                            expandedBottomActions = false
                            currentMedia?.let { media ->
                                if (allowUnlockFromVault) {
                                    onUnlockFromVault(media)
                                } else {
                                    viewModel.moveToVault(media)
                                    onBack()
                                }
                            }
                        }
                        ViewerSecondaryAction(Icons.Outlined.Wallpaper, "Wallpaper") {
                            expandedBottomActions = false
                            currentMedia?.let { media ->
                                val intent = WallpaperManager.getInstance(context)
                                    .getCropAndSetWallpaperIntent(Uri.parse(media.uri))
                                context.startActivity(intent)
                            }
                        }
                        ViewerSecondaryAction(Icons.AutoMirrored.Outlined.OpenInNew, "Open with") {
                            expandedBottomActions = false
                            currentMedia?.let { media ->
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.parse(media.uri), media.sourceMimeType)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching {
                                    context.startActivity(Intent.createChooser(intent, "Open with..."))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isForeground && showInfo && currentMedia != null) {
            InfoBottomSheet(
                media = currentMedia,
                videoSize = toolbarVideo?.takeIf { it.uri == currentMedia.uri }?.videoSize,
                viewModel = viewModel,
                onDismiss = { showInfo = false },
                labels = currentLabels,
                labelIds = currentMedia.contentId.let(labelIdsForMedia),
                allowLabels = allowLabels,
                canEditLabels = !isCurrentReserved,
                onOpenLabel = onOpenLabel,
                onEditLabels = {
                    showInfo = false
                    onEditLabels(setOf(currentMedia.contentId))
                }
            )
        }

        DeleteConfirmDialog(
            visible = isForeground && showDeleteConfirm && !isCurrentReserved,
            onDismissRequest = { showDeleteConfirm = false },
            title = if (allowUnlockFromVault) "Delete permanently?" else "Move to Recycle Bin?",
            message = if (allowUnlockFromVault) "This action cannot be undone." else stringResource(R.string.dialog_restore),
            confirmLabel = if (allowUnlockFromVault) "Delete" else "Move to Bin",
            isDeletePermanently = allowUnlockFromVault,
            onConfirm = {
                currentMedia?.takeUnless { isCurrentReserved }?.let { media ->
                    if (allowUnlockFromVault) {
                        viewModel.deleteFromVaultBulk(listOf(media.contentId)) { result ->
                            if (media.contentId in result.deletedIds) onBack()
                            else messages.show("Could not delete locked file", SnackbarDuration.Long)
                        }
                    } else {
                        viewModel.moveToTrash(media.contentId, media.uri, media.path)
                        onBack()
                    }
                }
            }
        )

        com.pixel.gallery.ui.components.PopupPresence(imageIndexAction?.takeIf { isForeground }?.let { action ->
            currentIndexTarget?.let { target -> action to target }
        }) { (action, target) ->
            val formatName = target.format.displayName
            val isUpgrade = action == IndexedImageAction.REBUILD
            val isBuild = action != IndexedImageAction.DELETE
            GalleryDialog(
                onDismissRequest = { if (!imageIndexBusy) imageIndexAction = null },
                dismissEnabled = !imageIndexBusy,
                icon = if (isBuild) Icons.Outlined.Description else Icons.Outlined.DeleteOutline,
                title = { Text(stringResource(if (isBuild) R.string.dialog_build_index else R.string.dialog_delete_index, formatName)) },
                text = {
                    ConfirmationFact(stringResource(R.string.dialog_file), File(target.path).name, formatName)
                    if (target.detectedFromContent && isBuild) {
                        ConfirmationReminder(stringResource(R.string.dialog_format_detected, File(target.path).extension, formatName))
                    }
                    if (isBuild) {
                        val warning = when (target.format) {
                            IndexedImageFormat.JPEG -> R.string.dialog_index_jpeg_note
                            IndexedImageFormat.PNG -> R.string.dialog_index_png_note
                            IndexedImageFormat.WEBP -> R.string.dialog_index_webp_note
                            IndexedImageFormat.JXL -> R.string.dialog_index_jxl_note
                            else -> null
                        }
                        warning?.let { ConfirmationReminder(stringResource(it)) }
                        ConfirmationReminder(stringResource(R.string.dialog_original_unchanged), Icons.Default.Check)
                    } else {
                        ConfirmationReminder(stringResource(R.string.dialog_index_remove_body, formatName), Icons.Outlined.DeleteOutline)
                        ConfirmationReminder(stringResource(R.string.dialog_index_remove_decode))
                    }
                },
                confirmButton = {
                    Button(
                        enabled = !imageIndexBusy && !isCurrentReserved,
                        onClick = confirm@ {
                            if (com.pixel.gallery.BuildConfig.IMAGE_LOAD_NO_CACHE) return@confirm
                            val operationTarget = currentIndexTarget ?: return@confirm
                            imageIndexAction = null
                            imageIndexBusy = isBuild
                            viewerScope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        when (operationTarget.format) {
                                            IndexedImageFormat.JPEG -> if (isBuild) {
                                                jpegIndexStore.build(operationTarget.path)
                                            } else {
                                                check(jpegIndexStore.delete(operationTarget.path)) {
                                                    "Unable to delete the JPEG index"
                                                }
                                            }
                                            IndexedImageFormat.PNG -> if (isBuild) {
                                                pngIndexStore.build(operationTarget.path)
                                            } else {
                                                check(pngIndexStore.delete(operationTarget.path)) {
                                                    "Unable to delete the PNG index"
                                                }
                                            }
                                            IndexedImageFormat.TIFF -> if (isBuild) {
                                                tiffIndexStore.build(operationTarget.path)
                                            } else {
                                                check(tiffIndexStore.delete(operationTarget.path)) {
                                                    "Unable to delete the TIFF index"
                                                }
                                            }
                                            IndexedImageFormat.WEBP -> if (isBuild) {
                                                webpIndexStore.build(operationTarget.path)
                                            } else {
                                                check(webpIndexStore.delete(operationTarget.path)) {
                                                    "Unable to delete the WebP index"
                                                }
                                            }
                                            IndexedImageFormat.RAW -> if (isBuild) {
                                                rawIndexStore.build(operationTarget.path)
                                            } else {
                                                check(rawIndexStore.delete(operationTarget.path)) {
                                                    "Unable to delete the RAW index"
                                                }
                                            }
                                            IndexedImageFormat.HEIF -> if (isBuild) {
                                                heifIndexStore.build(operationTarget.path)
                                            } else {
                                                check(heifIndexStore.delete(operationTarget.path)) {
                                                    "Unable to delete the HEIF/AVIF index"
                                                }
                                            }
                                            IndexedImageFormat.BMP -> if (isBuild) {
                                                bmpIndexStore.build(operationTarget.path)
                                            } else {
                                                check(bmpIndexStore.delete(operationTarget.path)) {
                                                    "Unable to delete the BMP activation"
                                                }
                                            }
                                            IndexedImageFormat.JXL -> if (isBuild) {
                                                jxlIndexStore.build(operationTarget.path)
                                            } else {
                                                check(jxlIndexStore.delete(operationTarget.path)) {
                                                    "Unable to delete the JPEG XL index"
                                                }
                                            }
                                        }
                                        if (
                                            operationTarget.format == IndexedImageFormat.JPEG &&
                                            isBuild
                                        ) {
                                            when (jpegIndexStore.status(operationTarget.path)) {
                                                is IndexedJpegStatus.Ready -> Unit
                                                else -> error("The completed JPEG index could not be validated")
                                            }
                                        }
                                        "$formatName index ${if (isUpgrade) "upgraded" else if (isBuild) "built" else "deleted"}"
                                    }
                                }
                                if (result.isSuccess) {
                                    localIndexCapabilityRevision += 1L
                                }
                                if (currentIndexTarget == operationTarget) {
                                    imageIndexBusy = false
                                    val availabilityAfterOperation = withContext(Dispatchers.IO) {
                                        when (operationTarget.format) {
                                            IndexedImageFormat.JPEG -> {
                                                val status = jpegIndexStore.status(operationTarget.path)
                                                val ready = status as? IndexedJpegStatus.Ready
                                                IndexedImageAvailability(
                                                    ready = ready != null,
                                                    upgradeAvailable =
                                                        ready?.canUpgradeToAddressablePyramid == true,
                                                    jpegPyramidType = ready?.pyramidType,
                                                )
                                            }
                                            IndexedImageFormat.PNG -> IndexedImageAvailability(
                                                pngIndexStore.status(operationTarget.path) is IndexedPngStatus.Ready,
                                            )
                                            IndexedImageFormat.TIFF -> IndexedImageAvailability(
                                                tiffIndexStore.status(operationTarget.path) is IndexedTiffStatus.Ready,
                                            )
                                            IndexedImageFormat.WEBP -> IndexedImageAvailability(
                                                webpIndexStore.status(operationTarget.path) is IndexedWebpStatus.Ready,
                                            )
                                            IndexedImageFormat.RAW -> IndexedImageAvailability(
                                                rawIndexStore.status(operationTarget.path) is IndexedRawStatus.Ready,
                                            )
                                            IndexedImageFormat.HEIF -> IndexedImageAvailability(
                                                heifIndexStore.status(operationTarget.path) is IndexedHeifStatus.Ready,
                                            )
                                            IndexedImageFormat.BMP -> IndexedImageAvailability(
                                                bmpIndexStore.status(operationTarget.path) is IndexedBmpStatus.Ready,
                                            )
                                            IndexedImageFormat.JXL -> IndexedImageAvailability(
                                                jxlIndexStore.status(operationTarget.path) is IndexedJxlStatus.Ready,
                                            )
                                        }
                                    }
                                    imageIndexReady = availabilityAfterOperation.ready
                                    imageIndexUpgradeAvailable =
                                        availabilityAfterOperation.upgradeAvailable
                                    jpegIndexPyramidType =
                                        availabilityAfterOperation.jpegPyramidType
                                    if (
                                        isBuild && result.isSuccess &&
                                        availabilityAfterOperation.ready
                                    ) {
                                        IndexedImageFormatMemory.put(
                                            context.applicationContext,
                                            currentMediaCacheKey,
                                            operationTarget.format,
                                        )
                                    }
                                }
                                messages.show(
                                    result.getOrElse { it.message ?: "$formatName index operation failed" },
                                    SnackbarDuration.Long,
                                )
                            }
                        },
                    ) {
                        Text(
                            when {
                                isUpgrade -> "Upgrade index"
                                isBuild -> "Build index"
                                else -> "Delete index"
                            }
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !imageIndexBusy,
                        onClick = { imageIndexAction = null },
                    ) {
                        Text(stringResource(R.string.dialog_cancel))
                    }
                },
            )
        }

        com.pixel.gallery.ui.components.PopupPresence(unsupportedIndexFormat?.takeIf { isForeground }) { formatName ->
            GalleryDialog(
                onDismissRequest = { unsupportedIndexFormat = null },
                title = { Text(stringResource(R.string.dialog_unsupported_title, formatName)) },
                text = {
                    ConfirmationReminder(stringResource(R.string.dialog_unsupported_body, currentMedia?.path?.let(::File)?.extension ?: "", formatName))
                    ConfirmationReminder(stringResource(R.string.dialog_unsupported_view))
                },
                confirmButton = {
                    Button(onClick = { unsupportedIndexFormat = null }) { Text(stringResource(R.string.dialog_got_it)) }
                },
            )
        }
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InfoBottomSheet(
    media: MediaEntry,
    viewModel: PhotosViewModel,
    onDismiss: () -> Unit,
    labels: List<String> = emptyList(),
    labelIds: List<Long> = emptyList(),
    allowLabels: Boolean = false,
    canEditLabels: Boolean = true,
    onEditLabels: () -> Unit = {},
    onOpenLabel: (Long) -> Unit = {},
    videoSize: androidx.media3.common.VideoSize? = null,
) {
    val displayPath = media.vaultOriginalPath ?: media.path
    val metadata = remember(displayPath) { viewModel.getMediaMetadata(displayPath) }
    val coords = remember(displayPath) { viewModel.getCoordinates(displayPath) }
    val context = LocalContext.current
    val hasDatabaseSize = media.width > 0 && media.height > 0
    val playingSize = videoSize?.takeIf { it.width > 0 && it.height > 0 }
    val isVideo = media.sourceMimeType.startsWith("video/")
    val parsedSize by produceState<android.util.Size?>(null, media.uri, hasDatabaseSize, playingSize) {
        value = if (isVideo && !hasDatabaseSize && playingSize == null) withContext(Dispatchers.IO) {
            com.pixel.gallery.glide.SoftwareVideoPreview.dimensions(context, Uri.parse(media.uri), media.sourceMimeType)
        } else null
    }
    val dimensions = when {
        isVideo && playingSize != null -> "${playingSize.width} x ${playingSize.height}"
        hasDatabaseSize -> "${media.width} x ${media.height}"
        parsedSize != null -> "${parsedSize!!.width} x ${parsedSize!!.height}"
        else -> null
    }

    MaterialTheme(motionScheme = com.pixel.gallery.ui.components.GalleryPopupMotionScheme) {
    val sheetState = rememberModalBottomSheetState()
    val sheetScope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    fun dismissThen(action: () -> Unit) {
        if (closing) return
        closing = true
        sheetScope.launch {
            sheetState.hide()
            onDismiss()
            action()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = "Details",
                style = EmphasizedTypography.TitleLarge,
                modifier = Modifier.padding(bottom = 24.dp)
            )

            InfoRow(Icons.Outlined.Image, displayPath.substringAfterLast("/"),
                listOfNotNull(dimensions, "${media.sizeBytes / 1024} KB").joinToString(" • "))
            InfoRow(Icons.Outlined.Folder, "Storage Path", displayPath)
            // Sharing apps can strip EXIF while MediaStore still retains DATE_TAKEN.
            // Fall back through the timestamps already collected for this item.
            val dateTaken = metadata["Date Taken"]
                ?.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
                ?: media.sourceDateTakenMillis
                    ?.takeIf { it > 0L }
                    ?.let(::formatPhotoDateTime)
                ?: media.bestTimestamp
                    .takeIf { it > 0L }
                    ?.let(::formatPhotoDateTime)
                ?: "Unknown"
            InfoRow(Icons.Outlined.CalendarToday, "Date Taken", dateTaken)

            if (allowLabels) {
                Spacer(Modifier.height(16.dp))
                InfoRow(
                    icon = Icons.Outlined.Label,
                    title = stringResource(R.string.labels_title),
                    subtitle = when (labels.size) {
                        0 -> stringResource(R.string.labels_empty)
                        1 -> labels.first()
                        else -> stringResource(R.string.labels_attached_count, labels.size)
                    },
                    trailing = {
                        Text(stringResource(if (labels.isEmpty()) R.string.labels_add else R.string.label_edit))
                    },
                    onTrailingClick = { dismissThen(onEditLabels) },
                    trailingEnabled = canEditLabels,
                )
                if (labels.isNotEmpty()) FlowRow(
                    modifier = Modifier.padding(start = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    labels.forEachIndexed { index, name ->
                        SuggestionChip(
                            onClick = {
                                labelIds.getOrNull(index)?.let { id -> dismissThen { onOpenLabel(id) } }
                            },
                            enabled = canEditLabels,
                            label = { Text(name) }
                        )
                    }
                }
            }

            if (metadata["Model"] != "Unknown") {
                Spacer(Modifier.height(24.dp))
                Text("Camera Info", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(12.dp))
                InfoRow(Icons.Outlined.CameraAlt, "${metadata["Make"]} ${metadata["Model"]}", "${metadata["Aperture"]} • ${metadata["Exposure Time"]} • ISO ${metadata["ISO"]}")
            }

            if (coords != null) {
                Spacer(Modifier.height(24.dp))
                Text("Location", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    val context = LocalContext.current
                    AndroidView(
                        factory = { ctx ->
                            org.osmdroid.views.MapView(ctx).apply {
                                setTileSource(MapnikHttps)
                                setMultiTouchControls(true)
                                zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
                                controller.setZoom(15.0)
                                val point = org.osmdroid.util.GeoPoint(coords.first, coords.second)
                                controller.setCenter(point)
                                
                                val marker = org.osmdroid.views.overlay.Marker(this)
                                marker.position = point
                                marker.setAnchor(org.osmdroid.views.overlay.Marker.ANCHOR_CENTER, org.osmdroid.views.overlay.Marker.ANCHOR_BOTTOM)
                                overlays.add(marker)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

}

@Composable
fun InfoRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
    onTrailingClick: (() -> Unit)? = null,
    trailingEnabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) {
            if (onTrailingClick != null) {
                TextButton(onClick = onTrailingClick, enabled = trailingEnabled) { trailing() }
            } else {
                trailing()
            }
        }
    }
}

@OptIn(ExperimentalGlideComposeApi::class)
@Composable
internal fun VideoPlayer(
    uri: String, 
    filePath: String = "",
    sourceMimeType: String? = null,
    fallbackDurationMillis: Long = 0L,
    firstFrameModel: Any? = null,
    modifier: Modifier = Modifier,
    isMotionPhoto: Boolean = false,
    isActive: Boolean = true,
    isForeground: Boolean = true,
    shouldPrepare: Boolean = isActive,
    showUI: Boolean = true,
    onTap: () -> Unit = {},
    sourceVersion: Long = 0L,
    startOnOpen: Boolean = false,
    onSession: (VideoPlaybackSession?) -> Unit = {},
    onEnded: () -> Unit = {},
    rotationGesture: ViewerRotationGesture? = null,
    contentRotation: ViewerContentRotation? = null,
    controlsBottomPadding: Dp = 96.dp,
    videoViewModel: VideoSettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val settings by videoViewModel.settings.collectAsState()
    var session by remember(uri) { mutableStateOf<VideoPlaybackSession?>(null) }
    // This is the state of this open window, independent of the optional history
    // used when opening a file afresh. Content updates may replace the decoder.
    val windowState = rememberSaveable(uri, saver = VideoWindowState.Saver) { VideoWindowState() }
    val exoPlayer = session?.player
    val nativeVideoView = session?.native
    val useNativeFallback = nativeVideoView != null
    val hasRenderedFirstFrame = session?.firstFrame == true
    var hasPresentedVideoSurface by remember(uri) { mutableStateOf(false) }
    val host = context as? MainActivity
    val inPip = host?.isVideoPip == true
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var activityVisible by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    val latestEnded by rememberUpdatedState(onEnded)
    val latestSessionCallback by rememberUpdatedState(onSession)

    val minUserZoom = 0.333f
    val maxUserZoom = 10f
    val zoomSpec = remember {
        val spec = ZoomSpec(
            maxZoomFactor = maxUserZoom,
            preventOverOrUnderZoom = true
        )
        try {
            val zoomRangeClass = Class.forName("me.saket.telephoto.zoomable.ZoomRange")
            val customRange = zoomRangeClass
                .getDeclaredConstructor(Float::class.javaPrimitiveType, Float::class.javaPrimitiveType)
                .apply { isAccessible = true }
                .newInstance(minUserZoom, maxUserZoom)
            val rangeField = ZoomSpec::class.java.declaredFields.firstOrNull {
                it.name == "range" || it.type.name.contains("ZoomRange")
            }
            rangeField?.apply { isAccessible = true }?.set(spec, customRange)
        } catch (e: Exception) {
            android.util.Log.e("GalleryCompose", "Failed to patch VideoPlayer ZoomSpec range: $e")
        }
        spec
    }

    val zoomableState = key(uri) {
        rememberZoomableState(
            zoomSpec = zoomSpec,
            autoApplyTransformations = false
        )
    }

    var videoViewport by remember(uri) { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    LaunchedEffect(videoViewport, session) { session?.updatePipParams() }
    val zoomViewport = if ((contentRotation?.settledDegrees ?: 0) % 180 != 0)
        androidx.compose.ui.unit.IntSize(videoViewport.height, videoViewport.width) else videoViewport
    if (!isMotionPhoto) VideoZoomMemory(zoomableState, videoViewModel.repository, settings,
        "$uri:$sourceVersion", isActive && isForeground, zoomViewport, session)

    DisposableEffect(shouldPrepare, uri, sourceVersion, settings != null) {
        hasPresentedVideoSurface = false
        val value = if (shouldPrepare && settings != null) VideoPlaybackSession(
            host, context, uri, "$uri:$sourceVersion", videoViewModel.repository,
            settings!!.copy(autoplay = settings!!.autoplay || startOnOpen), isMotionPhoto, { latestEnded() },
            initialWindowState = if (isMotionPhoto) null else windowState.snapshot(uri),
            sourceMimeType = sourceMimeType,
        ) else null
        val readWindowState = value?.takeUnless { isMotionPhoto }?.let { player -> { player.windowSnapshot() } }
        if (readWindowState != null) windowState.attach(readWindowState)
        session = value
        onDispose {
            if (readWindowState != null) windowState.detach(readWindowState)
            value?.release()
            if (session === value) session = null
        }
    }
    DisposableEffect(session, isActive, isForeground) {
        val value = session
        if (value != null && isActive && isForeground && !isMotionPhoto) {
            host?.videoSession = value
            latestSessionCallback(value)
            value.updatePipParams()
        }
        onDispose {
            if (host?.videoSession === value) {
                host?.videoSession = null
                if (Build.VERSION.SDK_INT >= 31 && host?.packageManager?.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE) == true) {
                    host.setPictureInPictureParams(android.app.PictureInPictureParams.Builder().setAutoEnterEnabled(false).build())
                }
                latestSessionCallback(null)
            }
        }
    }
    LaunchedEffect(session, settings) {
        settings?.let { session?.updateSettings(it) }
    }
    DisposableEffect(session, lifecycle, isActive, isForeground, inPip) {
        fun updateVisibility() {
            val visible = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            activityVisible = visible
            // Resume decoding in the lifecycle callback, before the next layout/recomposition.
            session?.updateVisibility(isActive, isForeground, visible, inPip)
        }
        val observer = LifecycleEventObserver { _, _ -> updateVisibility() }
        lifecycle.addObserver(observer)
        updateVisibility()
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isActive, hasRenderedFirstFrame) {
        if (isActive && hasRenderedFirstFrame) {
            // Once a settled page has handed off to the real video surface, keep
            // showing that paused surface while it slides out. Switching it back
            // to the retriever-produced poster can cause an immediate color jump.
            hasPresentedVideoSurface = true
        }
    }

    val currentActive = rememberUpdatedState(isActive)
    val currentForeground = rememberUpdatedState(isForeground)
    val currentActivityVisible = rememberUpdatedState(activityVisible)
    val currentPresented = rememberUpdatedState(hasPresentedVideoSurface)
    val currentShowSurface = remember(session) {
        derivedStateOf { session?.firstFrame == true && currentPresented.value && session?.outputReadiness?.isBuffered == true }
    }
    DisposableEffect(session) {
        val value = session
        if (value == null) {
            onDispose { }
        } else {
            val frameKey = "video:${value.id}"
            val frameOwner = System.identityHashCode(context)
            ViewerLoadMetrics.registerFrameLayer(frameKey, frameOwner) {
                "session=${value.id} uri=$uri active=${currentActive.value} foreground=${currentForeground.value} " +
                    "activityVisible=${currentActivityVisible.value} firstFrame=${value.firstFrame} " +
                    "presented=${currentPresented.value} showSurface=${currentShowSurface.value} " +
                    "surfaceAlpha=${if (currentShowSurface.value) 1f else 0f} cover=${value.retainedFrame != null} " +
                    "${value.diagnosticsSnapshot()}"
            }
            ViewerLoadMetrics.event(
                "VIDEO_COMPOSE_ATTACH",
                "session=${value.id} uri=$uri active=${currentActive.value} foreground=${currentForeground.value} " +
                    "activityVisible=${currentActivityVisible.value} showSurface=${currentShowSurface.value}",
            )
            onDispose {
                ViewerLoadMetrics.event(
                    "VIDEO_COMPOSE_DISPOSE",
                    "session=${value.id} uri=$uri active=${currentActive.value} foreground=${currentForeground.value} " +
                        "activityVisible=${currentActivityVisible.value} showSurface=${currentShowSurface.value}",
                )
                ViewerLoadMetrics.unregisterFrameLayer(frameKey, frameOwner)
            }
        }
    }
    val videoRatio = session?.videoSize?.let { size ->
        val w = size.width
        val h = size.height
        if (w > 0 && h > 0) w.toFloat() * size.pixelWidthHeightRatio / h else 16f / 9f
    } ?: (16f / 9f)
    val surfaceTransition = rememberVideoSurfaceTransition(session,
        contentRotation?.let { it.busy || it.settledDegrees != 0 } == true)
    val rotatedOutput = surfaceTransition.texture
    LaunchedEffect(session, contentRotation?.settledDegrees) {
        session?.contentRotationDegrees = contentRotation?.settledDegrees ?: 0
        session?.updatePipParams()
    }
    val videoDismiss = LocalViewerDismissGesture.current
    val dismissFrame = rememberVideoDismissFrame(session, videoDismiss?.isRevealing == true)
    ViewerDismissImageEligibility(bounds = {
        val width = videoViewport.width.toFloat()
        val height = videoViewport.height.toFloat()
        val sourceWidth = nativeVideoView?.width ?: exoPlayer?.videoSize?.width ?: 0
        val sourceHeight = nativeVideoView?.height ?: exoPlayer?.videoSize?.height ?: 0
        if (width <= 0f || height <= 0f || sourceWidth <= 0 || sourceHeight <= 0) null else {
            val pixelRatio = session?.videoSize?.pixelWidthHeightRatio ?: 1f
            val rawRatio = sourceWidth.toFloat() * pixelRatio / sourceHeight
            val ratio = if ((contentRotation?.settledDegrees ?: 0) % 180 != 0) 1f / rawRatio else rawRatio
            val fitWidth = minOf(width, height * ratio)
            val fitHeight = fitWidth / ratio
            androidx.compose.ui.geometry.Rect((width - fitWidth) / 2f, (height - fitHeight) / 2f,
                (width + fitWidth) / 2f, (height + fitHeight) / 2f)
        }
    }) {
        val transform = zoomableState.contentTransformation
        isActive && isForeground && !inPip && !isMotionPhoto && currentShowSurface.value && contentRotation?.busy != true &&
            (!transform.isSpecified || kotlin.math.abs(transform.scaleMetadata.userZoom - 1f) < .02f)
    }

    LaunchedEffect(exoPlayer, nativeVideoView, isActive, useNativeFallback) {
        exoPlayer?.playWhenReady = isActive
        nativeVideoView?.let { view ->
            if (isActive) {
                if (!view.isPlaying) view.start()
            } else if (view.isPlaying) {
                view.pause()
            }
        }
    }

    LaunchedEffect(isActive, hasRenderedFirstFrame) {
        if (isActive && hasRenderedFirstFrame) {
            // Once a settled page has handed off to the real video surface, keep
            // showing that paused surface while it slides out. Switching it back
            // to the retriever-produced poster can cause an immediate color jump.
            hasPresentedVideoSurface = true
        }
    }

    val showVideoSurface = hasRenderedFirstFrame && hasPresentedVideoSurface

    Box(
        modifier = modifier
            .onSizeChanged { videoViewport = it }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (videoDismiss != null) Modifier.viewerDismissMotion(videoDismiss) else Modifier)
        ) {
        RotatingMediaLayer(
            if (rotatedOutput || surfaceTransition.cover != null) contentRotation else null,
            videoRatio, Modifier.fillMaxSize()
        ) {
        Box(Modifier.fillMaxSize().zoomable(
                state = zoomableState,
                onClick = { _ -> onTap() },
                onDoubleClick = DoubleClickToZoomListener { state, centroid ->
                    val userZoom = state.contentTransformation.scaleMetadata.userZoom
                    if (kotlin.math.abs(userZoom - 1f) < 0.05f) {
                        state.zoomTo(zoomFactor = 2f, centroid = centroid)
                    } else {
                        state.resetZoom()
                    }
                }
            )) {
        Box(Modifier.fillMaxSize()
                .graphicsLayer {
                    val transformation = zoomableState.contentTransformation
                    scaleX = transformation.scale.scaleX
                    scaleY = transformation.scale.scaleY
                    translationX = transformation.offset.x
                    translationY = transformation.offset.y
                    transformOrigin = transformation.transformOrigin
                }.graphicsLayer { alpha = if (dismissFrame != null) 0f else 1f }
        ) {
            VideoPresentation(session, firstFrameModel, hasPresentedVideoSurface, videoRatio,
                rotatedOutput, isActive && isForeground && activityVisible)
            surfaceTransition.cover?.let { bitmap ->
                Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().drawWithContent {
                        drawContent()
                        surfaceTransition.drawnCover = bitmap
                    })
            }
        }
        dismissFrame?.let { bitmap ->
            Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize())
        }
        }
        }
        }

        if (!isMotionPhoto && session?.error == true) {
            Text(
                text = stringResource(R.string.video_playback_failed),
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.65f), MaterialTheme.shapes.small)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        } else if (!isMotionPhoto) {
            val currentZoom = zoomableState.contentTransformation.takeIf { it.isSpecified }?.scaleMetadata?.userZoom ?: 1f
            VideoControls(
                player = exoPlayer,
                rotationGesture = rotationGesture,
                nativeVideoView = if (useNativeFallback) nativeVideoView else null,
                isVisible = showUI && isForeground && !inPip,
                isForeground = isForeground && activityVisible && isActive && !inPip,
                onPlayPause = { session?.togglePlay() },
                onSeekFinished = { session?.checkpoint() },
                currentZoom = currentZoom,
                fallbackDurationMillis = fallbackDurationMillis,
                bottomPadding = controlsBottomPadding,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    alpha = videoDismiss?.visual?.chromeAlpha ?: 1f
                }
            )
        }
    }
}

@Composable
fun VideoControls(
    player: Player?,
    rotationGesture: ViewerRotationGesture? = null,
    nativeVideoView: NativeVideoPlayback? = null,
    isVisible: Boolean,
    isForeground: Boolean = true,
    onPlayPause: (() -> Unit)? = null,
    onSeekFinished: () -> Unit = {},
    currentZoom: Float = 1f,
    fallbackDurationMillis: Long = 0L,
    bottomPadding: Dp = 96.dp,
    modifier: Modifier = Modifier
) {
    var isPlaying by remember { mutableStateOf(false) }
    var currentPosition by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var isDragging by remember { mutableStateOf(false) }
    var canSeek by remember(player, nativeVideoView) { mutableStateOf(false) }

    LaunchedEffect(player, nativeVideoView, isDragging, fallbackDurationMillis, isForeground, isVisible) {
        if (!isForeground || !isVisible) return@LaunchedEffect
        while (true) {
            try {
                if (nativeVideoView != null) {
                    isPlaying = nativeVideoView.isPlaying
                    canSeek = nativeVideoView.canSeek
                    if (!isDragging) {
                        currentPosition = nativeVideoView.currentPosition.toLong().coerceAtLeast(0L)
                    }
                    val nvDuration = nativeVideoView.duration.toLong()
                    duration = if (nvDuration > 0L) nvDuration else fallbackDurationMillis.coerceAtLeast(0L)
                } else if (player != null) {
                    isPlaying = player.isPlaying
                    canSeek = player.isCurrentMediaItemSeekable
                    if (!isDragging) {
                        currentPosition = player.currentPosition.coerceAtLeast(0L)
                    }
                    val pDuration = player.duration
                    duration = if (pDuration > 0L) pDuration else fallbackDurationMillis.coerceAtLeast(0L)
                }
            } catch (e: Exception) {
            }
            delay(300)
        }
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(animationSpec = tween(durationMillis = 150)),
        exit = fadeOut(animationSpec = tween(durationMillis = 150)),
        modifier = modifier
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val pauseButtonScale = minOf(currentZoom, 1.0f)
            IconButton(
                onClick = { 
                    try {
                        if (onPlayPause != null) {
                            onPlayPause()
                        } else if (nativeVideoView != null) {
                            if (nativeVideoView.isPlaying) {
                                nativeVideoView.pause()
                            } else {
                                nativeVideoView.start()
                            }
                        } else if (player != null) {
                            if (player.isPlaying) {
                                player.pause()
                            } else {
                                if (player.playbackState == Player.STATE_ENDED) {
                                    player.seekTo(0)
                                } else if (player.playbackState == Player.STATE_IDLE || player.playerError != null) {
                                    player.prepare()
                                }
                                player.play()
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("VideoPlayerDiag", "[PlayPauseClick] Exception: $e", e)
                    }
                },
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer {
                        scaleX = pauseButtonScale
                        scaleY = pauseButtonScale
                    }
                    .size(64.dp)
                    .viewerRotationArea(rotationGesture, excluded = true)
                    .background(Color.Black.copy(alpha = 0.4f), CircleShape)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(40.dp)
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomPadding)
                    .padding(horizontal = 24.dp)
                    .fillMaxWidth()
                    .viewerRotationArea(rotationGesture, excluded = true)
            ) {
                val progressColors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                )
                Slider(
                    value = if (duration > 0L) currentPosition.toFloat() else 0f,
                    onValueChange = { 
                        isDragging = true
                        currentPosition = it.toLong()
                    },
                    onValueChangeFinished = {
                        isDragging = false
                        try {
                            if (nativeVideoView != null) {
                                nativeVideoView.seekTo(currentPosition)
                            } else {
                                player?.seekTo(currentPosition)
                            }
                            onSeekFinished()
                        } catch (e: Exception) {}
                    },
                    valueRange = 0f..duration.toFloat().coerceAtLeast(1f),
                    enabled = canSeek && duration > 0,
                    colors = progressColors,
                    track = { state -> SliderDefaults.Track(
                        sliderState = state,
                        colors = progressColors,
                        drawStopIndicator = null,
                    ) },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTime(currentPosition),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                    Text(
                        text = if (duration > 0) formatTime(duration) else "—",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }
        }
    }
}

private fun formatTime(millis: Long): String {
    val seconds = (millis / 1000) % 60
    val minutes = (millis / (1000 * 60)) % 60
    val hours = millis / (1000 * 60 * 60)
    return if (hours > 0) {
        String.format("%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}

private fun formatPhotoDateTime(millis: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
        .format(java.util.Date(millis))

@Composable
fun ViewerAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    labelFraction: Float = 0f,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick, enabled = enabled) {
            Icon(icon, contentDescription = label, tint = Color.White.copy(alpha = if (enabled) 1f else .38f))
        }
        Text(text = label, style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = if (enabled) .9f else .38f), maxLines = 1,
            modifier = Modifier.revealHeight(labelFraction))
    }
}

@Composable
private fun ViewerSecondaryAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.width(72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconButton(onClick = onClick, enabled = enabled) {
            Icon(
                icon,
                contentDescription = label,
                tint = Color.White.copy(alpha = if (enabled) 1f else 0.38f),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = if (enabled) 0.9f else 0.38f),
            maxLines = 1,
        )
    }
}
