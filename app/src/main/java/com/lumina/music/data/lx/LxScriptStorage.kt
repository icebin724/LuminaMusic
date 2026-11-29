package com.lumina.music.data.lx

import java.io.File

/**
 * Persists LX Music custom source `.js` script bodies on disk outside DataStore Preferences,
 * so multi-megabyte bundled scripts (like 2 MB CCNET.js) never bloat or slow down DataStore writes.
 */
class LxScriptStorage(
    private val baseDir: File,
) {
    private val scriptsDir: File
        get() = File(baseDir, "lx_scripts").apply { if (!exists()) mkdirs() }

    private fun fileFor(sourceId: String): File {
        val safeName = sourceId.replace(Regex("""[^a-zA-Z0-9._-]"""), "_").ifBlank { "script" }
        return File(scriptsDir, "$safeName.js")
    }

    fun saveScript(sourceId: String, scriptContent: String) {
        val target = fileFor(sourceId)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(scriptContent, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(scriptContent, Charsets.UTF_8)
            tmp.delete()
        }
    }

    fun readScript(sourceId: String): String? {
        val f = fileFor(sourceId)
        if (!f.exists() || f.length() == 0L) return null
        return runCatching { f.readText(Charsets.UTF_8) }.getOrNull()
    }

    fun hasScript(sourceId: String): Boolean {
        val f = fileFor(sourceId)
        return f.exists() && f.length() > 40L
    }

    fun scriptSizeBytes(sourceId: String): Long {
        val f = fileFor(sourceId)
        return if (f.exists()) f.length() else 0L
    }

    fun deleteScript(sourceId: String) {
        val f = fileFor(sourceId)
        if (f.exists()) f.delete()
    }
}
