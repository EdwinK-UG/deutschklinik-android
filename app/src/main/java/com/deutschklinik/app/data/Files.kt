package com.deutschklinik.app.data

import android.util.AtomicFile
import java.io.File
import java.io.IOException

/** Small files written completely or not at all: a stop in the middle keeps the previous version. */
class AtomicStore(private val dir: File) {
    init { dir.mkdirs() }

    private fun file(name: String) = File(dir, name)

    @Synchronized fun read(name: String): ByteArray? = try {
        AtomicFile(file(name)).readFully()
    } catch (_: IOException) { null }

    fun readText(name: String): String? = read(name)?.decodeToString()

    @Synchronized fun write(name: String, bytes: ByteArray) {
        val target = file(name)
        target.parentFile?.mkdirs()
        val atomic = AtomicFile(target)
        val out = atomic.startWrite()
        try { out.write(bytes); atomic.finishWrite(out) } catch (e: IOException) { atomic.failWrite(out); throw e }
    }

    fun writeText(name: String, text: String) = write(name, text.encodeToByteArray())

    @Synchronized fun delete(name: String) { AtomicFile(file(name)).delete() }

    @Synchronized fun deleteTree(name: String) { file(name).deleteRecursively() }

    fun exists(name: String): Boolean = file(name).exists()
    fun list(sub: String = ""): List<File> = (if (sub.isEmpty()) dir else file(sub)).listFiles()?.toList().orEmpty()
    fun path(name: String): File = file(name)
}
