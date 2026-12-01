package au.org.claimly.documents

import java.nio.file.Files
import java.io.File

fun revision6Checks() {
    val root = Files.createTempDirectory("claimly-r6").toFile()
    try {
        val scratch = TemporaryDocuments(root)
        val old = scratch.create(false)
        val recent = scratch.create(true)
        val unrelated = File(old.parentFile, "keep.tmp").apply { writeText("keep") }
        val outside = File(root, "claimly-source-123.tmp").apply { writeText("keep") }
        val now = System.currentTimeMillis()
        check(old.setLastModified(now - 90_000_000))
        check(unrelated.setLastModified(now - 90_000_000))
        scratch.prepare(now)
        check(!old.exists()); check(recent.exists()); check(unrelated.exists()); check(outside.exists())
        println("6 scratch checks passed")
    } finally { root.deleteRecursively() }
}
