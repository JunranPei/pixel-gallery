package com.pixel.gallery.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.pixel.gallery.ui.viewer.ViewerMemoryDiagnostics
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

enum class VideoEndAction { STOP, LOOP, NEXT }
enum class VideoBackgroundAction { PAUSE, AUDIO, PIP }
enum class ViewerScreenDirection { SYSTEM, LOCK_CURRENT, LANDSCAPE, PORTRAIT }

data class ImageViewerSettings(
    val screenDirection: ViewerScreenDirection = ViewerScreenDirection.SYSTEM,
    val rememberDirection: Boolean = false,
    val rememberZoom: Boolean = true,
) {
    val rememberView: Boolean get() = rememberDirection || rememberZoom
}

data class SavedViewerZoom(val scale: Float, val centerX: Float, val centerY: Float,
    val baseFitScale: Float = 1f, val sourceWidth: Int = 0, val sourceHeight: Int = 0)

private const val VIEWER_MEMORY_LIMIT = 512
private const val VIEWER_MEMORY_TIME_PREFIX = "__viewer_memory_time:"
private const val VIEWER_MEMORY_MIGRATED = "__viewer_memory_ordered_v1"
private val viewerMemoryClock = AtomicLong()

internal fun nextViewerMemoryTime(): Long = viewerMemoryClock.updateAndGet { previous ->
    maxOf(System.currentTimeMillis(), previous + 1)
}

internal fun Map<String, *>.viewerMemoryRecords() = filterKeys { key ->
    key.startsWith("image:") || key.startsWith("video:")
}

private fun SavedViewerZoom.isDefaultZoom(isVideo: Boolean): Boolean =
    scale.isFinite() && scale > 0f && baseFitScale.isFinite() && baseFitScale > 0f &&
        abs(scale / baseFitScale - 1f) <= if (isVideo) 0.001f else 0.02f

data class VideoSettings(
    val autoplay: Boolean = true,
    val muted: Boolean = false,
    val endAction: VideoEndAction = VideoEndAction.STOP,
    val rememberPosition: Boolean = false,
    val rememberSpeed: Boolean = false,
    val lastSpeed: Float = 1f,
    val backgroundAction: VideoBackgroundAction = VideoBackgroundAction.PAUSE,
    val captureTree: String = "",
    val screenDirection: ViewerScreenDirection = ViewerScreenDirection.SYSTEM,
    val rememberDirection: Boolean = false,
    val rememberZoom: Boolean = false,
) {
    val rememberView: Boolean get() = rememberDirection || rememberZoom
}

val VideoPlaybackSpeeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

private val Context.videoDataStore by preferencesDataStore("video_playback")

@Singleton
class VideoSettingsRepository @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.videoDataStore
    private val history = context.getSharedPreferences("video_positions", Context.MODE_PRIVATE)
    private val viewerHistory = context.getSharedPreferences("viewer_memory", Context.MODE_PRIVATE)
    @Volatile private var videoMemoryPolicy: Pair<Boolean, Boolean>? = null
    @Volatile private var imageMemoryPolicy: Pair<Boolean, Boolean>? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gson = Gson()
    private val recentResets = LinkedHashMap<String, Long>()
    private val key = stringPreferencesKey("settings")
    private val imageKey = stringPreferencesKey("image_settings")
    private fun decodeImage(value: String?): ImageViewerSettings = runCatching {
        gson.fromJson(value, ImageViewerSettings::class.java) ?: ImageViewerSettings()
    }.getOrDefault(ImageViewerSettings())
    private fun decode(value: String?): VideoSettings = runCatching {
        gson.fromJson(value, VideoSettings::class.java) ?: VideoSettings()
    }.getOrDefault(VideoSettings())

    // Null prevents a cold-start autoplay before the user's preferences have loaded.
    val settings = store.data.map { decode(it[key]) }
        .stateIn(scope, SharingStarted.Eagerly, null)
    val imageSettings = store.data.map { decodeImage(it[imageKey]) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    init {
        val stored = viewerHistory.all
        val newest = stored.asSequence().filter { it.key.startsWith(VIEWER_MEMORY_TIME_PREFIX) }
            .mapNotNull { it.value as? Long }.maxOrNull() ?: 0L
        viewerMemoryClock.updateAndGet { maxOf(it, newest) }
        if (stored[VIEWER_MEMORY_MIGRATED] != true) {
            scope.launch { migrateViewerMemory() }
        }
    }

    fun update(transform: (VideoSettings) -> VideoSettings) {
        scope.launch { store.edit {
            val value = transform(decode(it[key]))
            videoMemoryPolicy = value.rememberView to value.rememberView
            if (!value.rememberView) clearMemory("video:")
            it[key] = gson.toJson(value)
        } }
    }

    fun updateImage(transform: (ImageViewerSettings) -> ImageViewerSettings) {
        scope.launch { store.edit {
            val value = transform(decodeImage(it[imageKey]))
            imageMemoryPolicy = value.rememberView to value.rememberView
            if (!value.rememberView) clearMemory("image:")
            it[imageKey] = gson.toJson(value)
        } }
    }

    @Synchronized
    private fun clearMemory(prefix: String) {
        val keys = viewerHistory.all.viewerMemoryRecords().keys.filter { it.startsWith(prefix) }
        if (keys.isNotEmpty()) viewerHistory.edit().also { edit ->
            keys.forEach { key ->
                edit.remove(key).remove(VIEWER_MEMORY_TIME_PREFIX + key)
            }
        }.apply()
        recentResets.keys.removeAll { it.startsWith(prefix) }
    }

    private fun memoryTime(key: String): Long = viewerHistory.getLong(VIEWER_MEMORY_TIME_PREFIX + key, 0L)

    @Synchronized
    private fun migrateViewerMemory() {
        if (viewerHistory.getBoolean(VIEWER_MEMORY_MIGRATED, false)) return
        val records = viewerHistory.all.viewerMemoryRecords()
        val defaults = records.filter { (key, value) ->
            key.contains(":zoom:") && value is String &&
                runCatching {
                    gson.fromJson(value, SavedViewerZoom::class.java)?.isDefaultZoom(key.startsWith("video:")) == true
                }
                    .getOrDefault(false)
        }.keys
        val remaining = records.keys - defaults
        val excess = if (remaining.size > VIEWER_MEMORY_LIMIT) {
            remaining.sortedWith(compareBy<String> { memoryTime(it) }.thenBy { it })
                .take(remaining.size - VIEWER_MEMORY_LIMIT)
        } else emptyList()
        viewerHistory.edit().also { edit ->
            (defaults + excess).forEach { key ->
                edit.remove(key).remove(VIEWER_MEMORY_TIME_PREFIX + key)
            }
            edit.putBoolean(VIEWER_MEMORY_MIGRATED, true)
        }.apply()
    }

    // Separate namespace: old ActivityInfo values must never become content angles.
    fun contentRotation(isVideo: Boolean, source: String): Int =
        viewerHistory.getString("${if (isVideo) "video" else "image"}:rotation:$source", null)
            ?.toIntOrNull()?.takeIf { it in listOf(0, 90, 180, 270) } ?: 0

    fun saveContentRotation(isVideo: Boolean, source: String, degrees: Int) {
        if (degrees in listOf(0, 90, 180, 270)) {
            writeMemory("${if (isVideo) "video" else "image"}:rotation:$source", degrees.toString(), nextViewerMemoryTime())
        }
    }

    fun zoom(isVideo: Boolean, source: String): SavedViewerZoom? = runCatching {
        gson.fromJson(viewerHistory.getString("${if (isVideo) "video" else "image"}:zoom:$source", null), SavedViewerZoom::class.java)
    }.getOrNull()?.takeIf { it.scale.isFinite() && it.scale > 0 && it.centerX.isFinite() && it.centerY.isFinite() && !it.isDefaultZoom(isVideo) }
        .also { value ->
            if (ViewerMemoryDiagnostics.isEnabled) ViewerMemoryDiagnostics.event(
                "VIEWER_MEMORY_READ",
                "video=$isVideo hit=${value != null} scale=${value?.scale} " +
                    "base=${value?.baseFitScale} sourceSize=${value?.sourceWidth}x${value?.sourceHeight} " +
                    "records=${viewerHistory.all.viewerMemoryRecords().size}",
                imageKey = source,
            )
        }

    fun saveZoom(isVideo: Boolean, source: String, value: SavedViewerZoom, changedAtMillis: Long = nextViewerMemoryTime()) {
        val allowed = if (isVideo) settings.value?.rememberView == true else imageSettings.value?.rememberView == true
        if (!allowed && ViewerMemoryDiagnostics.isEnabled) ViewerMemoryDiagnostics.event(
            "VIEWER_MEMORY_WRITE_BLOCKED",
            "video=$isVideo settingsLoaded=${if (isVideo) settings.value != null else imageSettings.value != null}",
            imageKey = source,
        )
        if (allowed) writeMemory(
            "${if (isVideo) "video" else "image"}:zoom:$source",
            if (value.isDefaultZoom(isVideo)) null else gson.toJson(value),
            changedAtMillis,
        )
    }

    @Synchronized
    private fun writeMemory(key: String, value: String?, changedAtMillis: Long) {
        val video = key.startsWith("video:")
        val policy = (if (video) videoMemoryPolicy else imageMemoryPolicy)
            ?: if (video) ((settings.value?.rememberView == true) to (settings.value?.rememberView == true))
            else ((imageSettings.value?.rememberView == true) to (imageSettings.value?.rememberView == true))
        val directionRecord = key.contains(":direction:") || key.contains(":rotation:")
        if (if (directionRecord) !policy.first else !policy.second) return
        migrateViewerMemory()
        val previous = viewerHistory.getString(key, null)
        if (changedAtMillis < maxOf(memoryTime(key), recentResets[key] ?: 0L)) return
        if (value == null) {
            if (video && previous == null) return
            recentResets.remove(key)
            recentResets[key] = changedAtMillis
            while (recentResets.size > VIEWER_MEMORY_LIMIT) recentResets.entries.iterator().run { next(); remove() }
            if (previous == null) return
            viewerHistory.edit().remove(key).remove(VIEWER_MEMORY_TIME_PREFIX + key).apply()
            if (ViewerMemoryDiagnostics.isEnabled) ViewerMemoryDiagnostics.event(
                "VIEWER_MEMORY_RESET",
                "previous=$previous changedAtMillis=$changedAtMillis records=${viewerHistory.all.viewerMemoryRecords().size}", imageKey = key,
            )
            return
        }
        if (previous == value) {
            // Images reach this method only after an actual unsaved gesture.
            // A recurring video checkpoint with the same value keeps its old age.
            if (key.startsWith("image:zoom:") && changedAtMillis > memoryTime(key)) {
                viewerHistory.edit().putLong(VIEWER_MEMORY_TIME_PREFIX + key, changedAtMillis).apply()
            }
            return
        }
        val edit = viewerHistory.edit()
        if (previous == null) {
            val entries = viewerHistory.all
            val records = entries.viewerMemoryRecords()
            if (records.size >= VIEWER_MEMORY_LIMIT) {
                fun recordedTime(source: String) = entries[VIEWER_MEMORY_TIME_PREFIX + source] as? Long ?: 0L
                val comparator = compareBy<String> { recordedTime(it) }.thenBy { it }
                val victims = if (records.size == VIEWER_MEMORY_LIMIT) {
                    listOf(records.keys.minWith(comparator))
                } else records.keys.sortedWith(comparator).take(records.size - VIEWER_MEMORY_LIMIT + 1)
                if (changedAtMillis < recordedTime(victims.last())) return
                victims.forEach { removed ->
                    if (ViewerMemoryDiagnostics.isEnabled) ViewerMemoryDiagnostics.event(
                        "VIEWER_MEMORY_EVICT",
                        "incoming=$key previous=${records[removed]} records=${records.size} " +
                            "removedAtMillis=${recordedTime(removed)} incomingAtMillis=$changedAtMillis",
                        imageKey = removed,
                    )
                    edit.remove(removed).remove(VIEWER_MEMORY_TIME_PREFIX + removed)
                }
            }
        }
        if (ViewerMemoryDiagnostics.isEnabled) ViewerMemoryDiagnostics.event(
            "VIEWER_MEMORY_WRITE",
            "previous=$previous next=$value records=${viewerHistory.all.viewerMemoryRecords().size} changedAtMillis=$changedAtMillis",
            imageKey = key,
        )
        recentResets.remove(key)
        edit.putString(key, value).putLong(VIEWER_MEMORY_TIME_PREFIX + key, changedAtMillis).apply()
    }

    fun position(sourceKey: String): Long = history.getLong(sourceKey, 0L).coerceAtLeast(0L)

    fun savePosition(sourceKey: String, position: Long) {
        val editor = history.edit()
        // Bound history without a timer or per-frame writes.
        if (!history.contains(sourceKey) && history.all.size >= 200) {
            history.all.keys.take(history.all.size - 199).forEach(editor::remove)
        }
        if (position <= 0) editor.remove(sourceKey) else editor.putLong(sourceKey, position)
        editor.apply()
    }
}

@HiltViewModel
class VideoSettingsViewModel @Inject constructor(val repository: VideoSettingsRepository) : ViewModel() {
    val settings = repository.settings
    val imageSettings = repository.imageSettings
    fun update(transform: (VideoSettings) -> VideoSettings) = repository.update(transform)
    fun updateImage(transform: (ImageViewerSettings) -> ImageViewerSettings) = repository.updateImage(transform)
}
