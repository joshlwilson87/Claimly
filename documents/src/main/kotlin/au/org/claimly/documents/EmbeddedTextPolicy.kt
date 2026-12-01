package au.org.claimly.documents

/** Never prefer invisible PDF text over a successful visual OCR result. */
object EmbeddedTextPolicy {
    fun choose(page: Int, visual: List<ReceiptLine>, embedded: List<ReceiptLine>?): List<ReceiptLine> {
        if (visual.any { it.text.isNotBlank() }) return ReadingOrder.arrange(visual)
        val fallback = embedded.orEmpty().filter { line -> line.text.isNotBlank() && line.regions.isNotEmpty() && line.regions.all { it.page == page } }
        return ReadingOrder.arrange(fallback)
    }
}
