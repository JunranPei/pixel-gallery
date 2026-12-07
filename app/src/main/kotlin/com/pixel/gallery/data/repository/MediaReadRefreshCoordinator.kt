package com.pixel.gallery.data.repository

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/** Batch presentation reads, never the durable per-file database writes. */
@Singleton
class MediaReadRefreshCoordinator @Inject constructor() {
    private data class Window(
        val holders: Int = 0,
        val revision: Long = 0,
        val labelRevision: Long = 0,
        val favouriteRevision: Long = 0,
    )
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

    fun publishLabels(favouritesChanged: Boolean = false) = synchronized(lock) {
        val current = window.value
        if (current.holders != 0 || favouritesChanged) {
            window.value = current.copy(
                // Room already wakes the membership observer outside a batch.
                labelRevision = current.labelRevision + if (current.holders != 0) 1 else 0,
                favouriteRevision = current.favouriteRevision + if (favouritesChanged) 1 else 0,
            )
        }
    }

    suspend fun awaitIdle() { window.first { it.holders == 0 } }

    fun refreshes(
        changes: Flow<*>,
        includeLabelEdits: Boolean = false,
        includeFavouriteEdits: Boolean = false,
    ): Flow<Unit> = flow {
        var initial = true
        var revision = -1L
        val relevantWindow = window.map {
            it.copy(
                labelRevision = if (includeLabelEdits) it.labelRevision else 0,
                favouriteRevision = if (includeFavouriteEdits) it.favouriteRevision else 0,
            )
        }.distinctUntilChanged()
        combine(changes, relevantWindow) { _, state -> state }.collect { state ->
            val nextRevision = state.revision + state.labelRevision + state.favouriteRevision
            if (initial || state.holders == 0 || nextRevision != revision) {
                initial = false
                revision = nextRevision
                emit(Unit)
            }
        }
    }.conflate()
}
