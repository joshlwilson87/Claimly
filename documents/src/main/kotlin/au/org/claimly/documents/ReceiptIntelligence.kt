package au.org.claimly.documents

import au.org.claimly.contracts.*
import java.util.Locale

/** Offline interpretation provider. Optional remote providers operate on reviewed proposals separately. */
internal fun interface ReceiptIntelligence {
    fun interpret(lines: List<ReceiptLine>, warnings: List<String>): Extraction
}

internal object LocalReceiptIntelligence : ReceiptIntelligence {
    private val abn = Regex("(?i)\\bABN\\s*[:#]?\\s*([0-9][0-9 .-]{9,18}[0-9])")
    private val invoiceNumber = Regex("(?i)\\b(?:tax invoice|invoice|receipt|transaction)\\s*(?:no\\.?|number|#|:)\\s*[:#]?\\s*([A-Z0-9][A-Z0-9/-]{0,39})")
    private val subtotal = Regex("(?i)^sub\\s*total\\s*:?\\s*\\$?(-?[0-9,]+\\.[0-9]{2})$")
    private val quantity = Regex("(?i)([0-9]+(?:[.,][0-9]+)?)\\s*(L|kg|ea)?\\s*(?:x|@)\\s*\\$?([0-9]+(?:\\.[0-9]{1,4})?)")
    private val gstFree = Regex("(?i)\\b(?:GST[ -]?free|GST exempt|tax exempt)\\b")
    private val fuel = Regex("(?i)\\b(?:unleaded|diesel|petrol|fuel|E10|U91|ULP)\\b")
    private val likelyWork = Regex("(?i)\\b(?:stationery|office supplies|printer ink|work boots|safety gloves)\\b")
    private val payments = Regex("(?i)\\b(?:eftpos|visa|mastercard|amex|credit card|debit card|cash|paypal)\\b")
    private val isoDate = Regex("\\b20[0-9]{2}-[0-9]{2}-[0-9]{2}\\b")
    private val credit = Regex("(?i)\\s(\\$?[0-9,]+\\.[0-9]{2})\\s*(?:CR|-)\\s*$")
    private val fullyGstFree = Regex("(?i)^(?:GST[ -]free sale|GST exempt sale|all items (?:are )?GST[ -]free)[.!]?$")
    private val abnWeights = listOf(10, 1, 3, 5, 7, 9, 11, 13, 15, 17, 19)

    override fun interpret(lines: List<ReceiptLine>, warnings: List<String>): Extraction {
        val normalized = lines.map { line ->
            val found = credit.find(line.text)
            if (found == null) line else line.copy(text = line.text.substring(0, found.range.first) + " -" + found.groupValues[1])
        }
        val base = ReceiptParser.parse(normalized)
        val explicitZero = lines.filter { fullyGstFree.matches(it.text.trim()) }
        val taxes = if (base.taxes.isEmpty()) explicitZero.map { Candidate(0L, it.regions) } else base.taxes
        val dates = (base.dates + lines.flatMap { line ->
            isoDate.findAll(line.text).mapNotNull {
                runCatching { java.time.LocalDate.parse(it.value) }.getOrNull()?.let { date -> Candidate(date.toString(), line.regions) }
            }.toList()
        }).distinctBy { it.value }
        val notes = (base.warnings + warnings).toMutableSet()
        if (dates.size == 1) notes.remove("Date missing or ambiguous")
        if (taxes.map { it.value }.distinct().size == 1) notes.remove("GST missing or ambiguous; do not infer")
        if (explicitZero.isNotEmpty() && base.taxes.any { it.value != 0L }) notes.add("The GST-free statement conflicts with a GST amount.")
        val text = lines.map { it.text.trim() }
        val abns = text.mapNotNull { line -> abn.find(line)?.groupValues?.get(1)?.filter(Char::isDigit) }.distinct()
        val validAbns = abns.filter { value ->
            value.length == 11 && value.mapIndexed { index, digit ->
                (digit.digitToInt() - if (index == 0) 1 else 0) * abnWeights[index]
            }.sum() % 89 == 0
        }
        if (abns.isNotEmpty() && validAbns.size != 1) notes.add("ABN could not be verified. Check the receipt.")
        val numbers = text.mapNotNull { invoiceNumber.find(it)?.groupValues?.get(1) }.distinct()
        if (numbers.size > 1) notes.add("Several receipt numbers were found.")
        val subtotals = text.mapNotNull { subtotal.matchEntire(it)?.groupValues?.get(1) }.mapNotNull(::cents).distinct()
        if (subtotals.size > 1) notes.add("Several subtotals were found.")
        val summary = text.mapNotNull { line -> payments.find(line)?.value?.lowercase(Locale.ROOT) }.distinct()
        val items = base.items.map { item ->
            val match = quantity.find(item.description)
            val amount = match?.groupValues?.get(1)?.replace(',', '.')?.toBigDecimalOrNull()
            val unit = match?.groupValues?.get(3)?.toBigDecimalOrNull()
            if (amount != null && unit != null && !item.adjustment) {
                val expected = amount.multiply(unit).movePointRight(2)
                if (expected.subtract(item.grossCents.toBigDecimal()).abs() > java.math.BigDecimal.ONE) {
                    notes.add("A quantity and unit price do not match their line total.")
                }
            }
            val suggestion = when {
                fuel.containsMatchIn(item.description) -> ClaimKind.VEHICLE
                likelyWork.containsMatchIn(item.description) -> ClaimKind.EMPLOYMENT
                else -> null
            }
            item.copy(
                gstCents = if (gstFree.containsMatchIn(item.description) && !item.adjustment) 0 else item.gstCents,
                quantity = amount?.toPlainString(), unitPrice = unit?.toPlainString(),
                suggestedKind = suggestion
            )
        }
        val adjustments = items.filter { it.adjustment }.map { it.grossCents }
        val total = base.totals.map { it.value }.distinct().singleOrNull()
        val sub = subtotals.singleOrNull()
        val tax = taxes.map { it.value }.distinct().singleOrNull()
        if (total != null && sub != null) {
            val net = adjustments.fold(sub.toBigInteger()) { sum, value -> sum + value.toBigInteger() }
            val checks = listOf(sub.toBigInteger(), net) +
                (tax?.let { listOf(net + it.toBigInteger(), sub.toBigInteger() + it.toBigInteger()) } ?: emptyList())
            if (total.toBigInteger() !in checks) notes.add("Subtotal, adjustments, GST and final total do not reconcile.")
        }
        return base.copy(
            items = items, taxes = taxes, dates = dates, warnings = notes.toList(),
            details = ReceiptDetails(validAbns.singleOrNull(), numbers.singleOrNull(), sub, summary.singleOrNull())
        )
    }

    private fun cents(value: String): Long? = value.replace(",", "").replace(".", "").toLongOrNull()
}
