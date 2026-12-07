package com.pixel.gallery.ui.viewer

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean

/** Bootstrap only: no library, server, worker or probes until explicitly opened by ADB. */
internal object DynamicDiagnostics {
    private var handle = 0L
    private var loaderLoaded = false
    private var token: String? = null
    private val closing = AtomicBoolean()
    private var failure: String? = null
    private var port = 0
    private external fun loadNative(path: String): Long
    private external fun closeNative(handle: Long)

    @Synchronized fun status(context: Context): JSONObject = JSONObject()
        .put("available", File(context.applicationInfo.nativeLibraryDir, "libgallery_agent.so").isFile &&
            File(context.applicationInfo.nativeLibraryDir, "libgallery_diag_loader.so").isFile)
        .put("version", "17.26.3")
        .put("loaded", handle != 0L).put("closing", closing.get())
        .put("error", failure ?: JSONObject.NULL)

    @Synchronized fun open(context: Context): JSONObject {
        check(!closing.get()) { "Dynamic engine is still closing" }
        if (handle == 0L) {
            val source = File(context.applicationInfo.nativeLibraryDir, "libgallery_agent.so")
            check(source.isFile) { "Prepare the dynamic listener native libraries before building" }
            val folder = File(context.codeCacheDir, "gallery-diagnostics").apply { mkdirs() }
            val library = File(folder, source.name)
            source.copyTo(library, overwrite = true)
            token = UUID.randomUUID().toString()
            port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
            File(folder, "libgallery_agent.config.so").writeText(JSONObject()
                .put("interaction", JSONObject().put("type", "listen").put("address", "127.0.0.1")
                    .put("port", port).put("on_port_conflict", "fail").put("on_load", "resume").put("token", token))
                .put("teardown", "full").put("runtime", "qjs").toString())
            if (!loaderLoaded) { System.loadLibrary("gallery_diag_loader"); loaderLoaded = true }
            try { handle = loadNative(library.absolutePath); failure = null }
            catch (error: Throwable) { token = null; failure = error.toString(); throw error }
        }
        return status(context).put("port", port).put("token", token)
    }

    /** Call from a request worker after the host has detached its scripts. */
    @Synchronized fun close(context: Context): JSONObject {
        closeEngine()
        return status(context)
    }

    @Synchronized private fun closeEngine() {
        if (handle != 0L) {
            try { closeNative(handle); handle = 0L; token = null; failure = null }
            catch (error: Throwable) { failure = error.toString(); throw error }
        }
    }

    fun closeAsync() {
        if (!closing.compareAndSet(false, true)) return
        Thread({
            try { closeEngine() } catch (_: Throwable) { /* status retains the failure */ }
            finally { closing.set(false) }
        }, "gallery-diagnostic-close").start()
    }
}
