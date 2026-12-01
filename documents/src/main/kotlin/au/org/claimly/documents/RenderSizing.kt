package au.org.claimly.documents

import kotlin.math.*

/** Bound both dimensions and total allocation before requesting native bitmaps. */
internal object RenderSizing {
    fun pdf(width: Int, height: Int, ocr: Boolean): Pair<Int, Int> {
        require(width > 0 && height > 0) { "Invalid PDF page dimensions" }
        val edge = if (ocr) 4200.0 else 3000.0
        val pixels = if (ocr) 12_000_000.0 else 9_000_000.0
        val scale = minOf(if (ocr) 4.0 else 2.5, edge / max(width,height), sqrt(pixels / (width.toDouble()*height)))
        return max(1, floor(width*scale).toInt()) to max(1, floor(height*scale).toInt())
    }
    fun imageSample(width: Int, height: Int, ocr: Boolean): Int {
        require(width > 0 && height > 0) { "Invalid image dimensions" }
        val edge = if (ocr) 4200L else 3000L
        val pixels = if (ocr) 12_000_000L else 9_000_000L
        var sample = 1
        while (true) {
            val w = (width.toLong()+sample-1)/sample
            val h = (height.toLong()+sample-1)/sample
            if (max(w,h)<=edge && w*h<=pixels) return sample
            sample *= 2
        }
    }
}
