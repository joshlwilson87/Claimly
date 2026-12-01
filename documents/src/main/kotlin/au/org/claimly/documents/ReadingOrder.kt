package au.org.claimly.documents

/** Conservative row ordering for single-column receipts. Preserve unknown geometry. */
object ReadingOrder {
    fun arrange(lines: List<ReceiptLine>): List<ReceiptLine> {
        if (lines.any { it.regions.size != 1 }) return lines
        val result = mutableListOf<ReceiptLine>()
        for ((_, page) in lines.groupBy { it.regions.single().page }.toSortedMap()) {
            val sorted = page.sortedBy { it.regions.single().top }
            var i = 0
            while (i < sorted.size) {
                val anchor = sorted[i].regions.single()
                var j = i + 1
                while (j < sorted.size) {
                    val r = sorted[j].regions.single()
                    val overlap = minOf(anchor.bottom,r.bottom)-maxOf(anchor.top,r.top)
                    if (overlap < 0.65 * minOf(anchor.bottom-anchor.top,r.bottom-r.top)) break
                    j++
                }
                result.addAll(sorted.subList(i,j).sortedBy { it.regions.single().left })
                i = j
            }
        }
        return result
    }
}
