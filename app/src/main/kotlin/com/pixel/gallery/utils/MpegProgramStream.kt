package com.pixel.gallery.utils

import android.content.res.AssetFileDescriptor
import android.system.ErrnoException
import android.system.Os

internal fun AssetFileDescriptor.startsWithMpegPack(): Boolean {
    val header = ByteArray(5)
    return try {
        Os.pread(fileDescriptor, header, 0, header.size, startOffset) == header.size &&
            header[0] == 0.toByte() && header[1] == 0.toByte() &&
            header[2] == 1.toByte() && header[3] == 0xBA.toByte() &&
            (header[4].toInt() and 0xF0 == 0x20 || header[4].toInt() and 0xC0 == 0x40)
    } catch (_: ErrnoException) {
        false
    }
}
