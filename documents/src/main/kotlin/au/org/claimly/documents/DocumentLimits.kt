package au.org.claimly.documents

import java.io.OutputStream
import java.io.IOException

/** Bounds bytes written, including buffered writes, without closing the caller's stream early. */
internal class BoundedOutput(private val target: OutputStream, private val limit: Long, private val limitMessage: String = "Document storage limit exceeded"): OutputStream() {
    init { require(limit >= 0) }
    private var count = 0L
    private fun reserve(n: Int) { if (n.toLong() > limit-count) throw IOException(limitMessage) }
    override fun write(b: Int) { reserve(1); target.write(b); count++ }
    override fun write(b: ByteArray, off: Int, len: Int) {
        require(off >= 0 && len >= 0 && off <= b.size-len)
        reserve(len); target.write(b,off,len); count+=len
    }
    override fun flush() = target.flush()
    override fun close() = target.close()
}
