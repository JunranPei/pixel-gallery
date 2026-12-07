package com.pixel.gallery.data.repository

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** The source stays locked until the verified copy has been published and committed. */
internal suspend fun copyVaultRestoreFile(source: File, staging: File) {
    val size = source.length()
    val modified = source.lastModified()
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(128 * 1024)
    if (!staging.createNewFile()) throw IOException("Restore staging file already exists")
    var copied = 0L
    source.inputStream().use { input ->
        staging.outputStream().use { output ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
                output.write(buffer, 0, count)
                copied += count
            }
            output.fd.sync()
        }
    }
    currentCoroutineContext().ensureActive()
    val expected = digest.digest()
    if (copied != size || staging.length() != size) throw IOException("Restored file size changed")
    staging.inputStream().use { input ->
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    if (source.length() != size || source.lastModified() != modified ||
        !MessageDigest.isEqual(expected, digest.digest())) {
        throw IOException("Restored file failed content verification")
    }
    if (modified > 0 && !staging.setLastModified(modified)) {
        throw IOException("Restored file could not retain its modification time")
    }
}
