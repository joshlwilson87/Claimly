package au.org.claimly.documents

import java.util.Locale

/** Only collapse corroborated suffix/prefix overlap on adjacent Claimly capture pages. */
internal object SectionOverlap {
    data class Result(val lines: List<ReceiptLine>, val uncertain: Boolean)
    private fun normalized(line: ReceiptLine) =
        line.text.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun aligned(left: List<ReceiptLine>, right: List<ReceiptLine>): Boolean {
        fun centers(lines: List<ReceiptLine>): List<Double> = lines.mapNotNull { line ->
            line.regions.firstOrNull()?.let { (it.top + it.bottom) / 2 }
        }
        val from = centers(left)
        val to = centers(right)
        if (from.size != left.size || to.size != right.size) return false
        val fromHeight = from.last() - from.first()
        val toHeight = to.last() - to.first()
        if (fromHeight < .035 || toHeight < .035) return false
        val scale = toHeight / fromHeight
        if (scale !in .55..1.8) return false
        return from.indices.all { index ->
            val shifted = (from[index] - from.first()) * scale + to.first()
            kotlin.math.abs(shifted - to[index]) <= .055
        }
    }

    fun reconcile(pages: List<List<ReceiptLine>>): Result {
        val result = mutableListOf<ReceiptLine>()
        var previous = emptyList<ReceiptLine>()
        var uncertain = false
        pages.forEachIndexed { index, page ->
            val left = previous.map(::normalized)
            val right = page.map(::normalized)
            val matches = (3..minOf(24, left.size, right.size)).filter { count ->
                val suffix = left.takeLast(count)
                if (suffix != right.take(count) || suffix.distinct().size < 3) return@filter false
                // A receipt number/description by itself is insufficient. Require distinct context
                // unique to the candidate window and plausible vertical coverage on both pages.
                val context = suffix.count { line ->
                    line.any(Char::isLetter) && left.count { it == line } == 1 && right.count { it == line } == 1
                }
                context >= 2 && aligned(previous.takeLast(count), page.take(count)) &&
                    previous.lastOrNull()?.regions?.lastOrNull()?.bottom?.let { it > .48 } == true &&
                    page.firstOrNull()?.regions?.firstOrNull()?.top?.let { it < .52 } == true
            }
            val count = matches.singleOrNull() ?: 0
            if (count == 0 && index > 0) uncertain = true
            if (count > 0 && count <= result.size) {
                val start = result.size - count
                for (i in 0 until count) {
                    val line = result[start + i]
                    result[start + i] = line.copy(regions = (line.regions + page[i].regions).distinct())
                }
            }
            result.addAll(page.drop(count))
            previous = page
        }
        return Result(result, uncertain)
    }
}
