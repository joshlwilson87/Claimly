package au.org.claimly.documents

import java.io.File
import java.io.IOException

/** Dedicated private scratch directory. Caller serializes operations in this process. */
internal class TemporaryDocuments(cache: File) {
    // Android may expose the app-provided private cache through a system path alias.
    private val directory = File(cache.canonicalFile, "claimly-document-scratch-v1")
    fun prepare(now: Long = System.currentTimeMillis()) {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Private scratch unavailable")
        if (directory.canonicalFile != directory.absoluteFile) throw IOException("Unexpected scratch path")
        val files = directory.listFiles() ?: throw IOException("Cannot enumerate scratch directory")
        for (file in files) {
            if (!file.name.matches(Regex("claimly-(source|export)-[0-9]+\\.(tmp|pdf)"))) continue
            if (file.canonicalFile != file.absoluteFile || !file.isFile) continue
            val modified = file.lastModified()
            if (modified > 0 && modified <= now && now - modified >= 24L * 60 * 60 * 1000) file.delete()
        }
    }
    fun create(export: Boolean): File {
        prepare()
        return File.createTempFile(if (export) "claimly-export-" else "claimly-source-", if (export) ".pdf" else ".tmp", directory)
    }
}
