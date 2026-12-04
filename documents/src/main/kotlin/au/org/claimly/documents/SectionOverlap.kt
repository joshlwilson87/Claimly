package au.org.claimly.documents

import java.util.Locale

/** Only collapse corroborated suffix/prefix overlap on adjacent Claimly capture pages. */
internal object SectionOverlap {
    data class Result(val lines: List<ReceiptLine>, val uncertain: Boolean)
    private fun normalized(line: ReceiptLine) =
        line.text.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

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
                context >= 2 &&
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
