package au.org.claimly.documents

import au.org.claimly.contracts.*
import java.time.LocalDate
import java.util.Locale

data class ReceiptLine(val text: String, val regions: List<PageRect> = emptyList())
object ReceiptParser {
    private val price = Regex("(?<!\\S)(-?\\$?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2})\\s*$")
    private val date = Regex("\\b(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4}|\\d{2})\\b")
    private val total = Regex("(?:grand total|total(?: amount)?(?: incl\\.? gst)?|amount paid|invoice total)")
    private val tax = Regex("(?:gst|total gst|includes gst|gst included|gst amount)")
    private val meta = Regex("^(?:sub\\s*total|grand total|total\\b|gst\\b|tax\\b|amount\\b|balance\\b|change\\b|cash\\b|card\\b|eftpos\\b|visa\\b|mastercard\\b|rounding\\b|payment\\b|includes gst\\b|invoice total\\b|abn\\b|receipt\\b|date\\b)", RegexOption.IGNORE_CASE)
    private val end = Regex("^(?:sub\\s*total|grand total|total\\b|invoice total)", RegexOption.IGNORE_CASE)
    private val quantityDetail = Regex("^\\s*\\d+(?:[.,]\\d+)?\\s*(?:x|@|kg|g|ea)\\s*.*$", RegexOption.IGNORE_CASE)
    private val header = Regex("^(?:description|item|qty|quantity|unit price|page)\\b.*", RegexOption.IGNORE_CASE)
    private val adjustment = Regex("\\b(discount|saving|coupon|voucher|refund|credit)\\b", RegexOption.IGNORE_CASE)
    fun parse(lines: List<ReceiptLine>): Extraction {
        val totals = mutableListOf<Candidate<Long>>(); val taxes = mutableListOf<Candidate<Long>>()
        val dates = mutableListOf<Candidate<String>>(); val items = mutableListOf<ItemCandidate>()
        val warnings = linkedSetOf<String>(); var pending: ReceiptLine? = null; var ended = false; var currentPage: Int? = null
        val merchants = lines.take(4).filter { it.text.any(Char::isLetter) && !meta.containsMatchIn(it.text.trim()) && !price.containsMatchIn(it.text) && !date.containsMatchIn(it.text) }.map { Candidate(it.text.trim(), it.regions) }
        lines.forEachIndexed { index, line ->
            val page = line.regions.firstOrNull()?.page
            if (page != null && currentPage != null && page != currentPage) { pending = null; ended = false }
            if (page != null) currentPage = page
            val s = line.text.trim(); if (s.isBlank()) { pending = null; return@forEachIndexed }
            if (header.matches(s) && !price.containsMatchIn(s)) { pending = null; return@forEachIndexed }
            val m = price.find(s)
            val cents = m?.value?.trim()?.replace("$", "")?.replace(",", "")?.replace(".", "")?.toLongOrNull()
            var label = if (m != null) s.substring(0,m.range.first).trim(' ', ':', '$') else s
            val preceding = pending
            if (m != null && label.isBlank() && preceding != null) label = preceding.text.trim()
            val evidence = if (m != null && s.substring(0,m.range.first).isBlank()) preceding?.regions.orEmpty()+line.regions else line.regions
            if (m != null && cents == null) warnings.add("Amount out of range on line ${index+1}")
            if (cents != null && cents >= 0) {
                if (total.matches(label.lowercase(Locale.ROOT))) totals.add(Candidate(cents,evidence))
                if (tax.matches(label.lowercase(Locale.ROOT))) taxes.add(Candidate(cents,evidence))
            }
            date.findAll(s).forEach { d ->
                val y = d.groupValues[3].toInt(); runCatching { LocalDate.of(if(y<100) y+2000 else y,d.groupValues[2].toInt(),d.groupValues[1].toInt()) }.getOrNull()?.let { dates.add(Candidate(it.toString(),line.regions)) }
            }
            if (meta.containsMatchIn(label)) { if(end.containsMatchIn(label)) ended=true; pending=if(m==null && (total.matches(label.lowercase(Locale.ROOT)) || tax.matches(label.lowercase(Locale.ROOT)))) line else null; return@forEachIndexed }
            if (ended) { pending = null; return@forEachIndexed }
            if (cents == null) { pending=if(s.any(Char::isLetter) && !date.containsMatchIn(s)) line else null; return@forEachIndexed }
            val previous = pending; pending=null
            val quantityContinuation = quantityDetail.matches(label) && previous != null
            val description = if (quantityContinuation) previous!!.text.trim() + " (" + label + ")" else label.ifBlank { previous?.text?.trim().orEmpty() }
            if (!description.any(Char::isLetter)) { warnings.add("Unresolved priced line ${index+1}"); return@forEachIndexed }
            val adj = cents<0 || adjustment.containsMatchIn(description)
            if (adj && cents > 0) warnings.add("Positive adjustment amount; verify sign")
            if(adj) warnings.add("Adjustment requires allocation review")
            items.add(ItemCandidate("line-$index",description,cents,null,(if(label.isBlank() || quantityContinuation) previous?.regions.orEmpty()+line.regions else evidence),adj))
        }
        val t=totals.map { it.value }.distinct().singleOrNull(); val g=taxes.map { it.value }.distinct().singleOrNull()
        if(t==null) warnings.add("Total missing or ambiguous")
        if(g==null) warnings.add("GST missing or ambiguous; do not infer")
        if(t!=null && g!=null && g>t) warnings.add("GST exceeds total")
        if(dates.map { it.value }.distinct().size!=1) warnings.add("Date missing or ambiguous")
        val sum=runCatching { items.fold(0L) { a,b -> Math.addExact(a,b.grossCents) } }.getOrNull()
        if(t==null || items.isEmpty() || sum!=t) warnings.add("Item candidates do not reconcile with invoice total")
        return Extraction(totals,taxes,dates,merchants,items,warnings.toList())
    }
}
