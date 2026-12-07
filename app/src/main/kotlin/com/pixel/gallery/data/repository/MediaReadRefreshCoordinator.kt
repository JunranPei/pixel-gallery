package com.pixel.gallery.data.repository

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

/** Batch presentation reads, never the durable per-file database writes. */
@Singleton
class MediaReadRefreshCoordinator @Inject constructor() {
    private data class Window(val holders: Int = 0, val revision: Long = 0, val labelRevision: Long = 0)
    private val window = MutableStateFlow(Window())
    private val lock = Any()
    val isHeld: Boolean get() = window.value.holders > 0

    fun hold(): AutoCloseable {
        synchronized(lock) { window.value = window.value.copy(holders = window.value.holders + 1) }
        return object : AutoCloseable {
            private var closed = false
            override fun close() = synchronized(lock) {
                if (!closed) {
                    closed = true
                    window.value = window.value.copy(holders = window.value.holders - 1)
                }
            }
        }
    }

    fun publish() = synchronized(lock) { window.value = window.value.copy(revision = window.value.revision + 1) }

    fun publishLabels() = synchronized(lock) { window.value = window.value.copy(labelRevision = window.value.labelRevision + 1) }

    suspend fun awaitIdle() { window.first { it.holders == 0 } }

    fun refreshes(changes: Flow<*>, includeLabelEdits: Boolean = false): Flow<Unit> = flow {
        var initial = true
        var revision = -1L
        val relevantWindow = window.map { if (includeLabelEdits) it else it.copy(labelRevision = 0) }.distinctUntilChanged()
        combine(changes, relevantWindow) { _, state -> state }.collect { state ->
            val nextRevision = state.revision + state.labelRevision
            if (initial || state.holders == 0 || nextRevision != revision) {
                initial = false
                revision = nextRevision
                emit(Unit)
            }
        }
    }.conflate()
}
