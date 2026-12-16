package com.peppeosmio.lockate.utils

import java.io.File
import java.time.Instant

// a post every 2 s in a car fills 2 MB in about 8 hours
class SendLoopLog(private val file: File, private val maxBytes: Long = 2 * 1024 * 1024) {

    @Synchronized
    fun log(message: String) {
        try {
            file.parentFile?.mkdirs()
            if (file.length() > maxBytes) {
                val backup = File(file.path + ".1")
                backup.delete()
                file.renameTo(backup)
            }
            file.appendText("${Instant.now()} $message\n")
        } catch (_: Exception) {}
    }
}
