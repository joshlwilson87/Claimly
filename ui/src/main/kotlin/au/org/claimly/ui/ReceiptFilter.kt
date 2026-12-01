package au.org.claimly.ui

import au.org.claimly.contracts.*
import java.util.Locale

enum class ReceiptStatus { ALL, UNALLOCATED, PARTIAL, ALLOCATED }

fun filterReceipts(invoices: List<Invoice>, batches: List<Batch>, query: String, status: ReceiptStatus): List<Invoice> {
    val expenses = batches.flatMap { it.expenses }.groupBy { it.invoiceId }
    val terms = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
    return invoices.filter { invoice ->
        val allocated = expenses[invoice.id].orEmpty().fold(java.math.BigInteger.ZERO) { sum, expense -> sum + expense.grossCents.toBigInteger() }
        val actual = when {
            allocated.signum() <= 0 -> ReceiptStatus.UNALLOCATED
            allocated < invoice.grossCents.toBigInteger() -> ReceiptStatus.PARTIAL
            else -> ReceiptStatus.ALLOCATED
        }
        val searchable = "${invoice.merchant} ${invoice.date} ${decimal(invoice.grossCents)}".lowercase(Locale.ROOT)
        (status == ReceiptStatus.ALL || status == actual) && terms.all { it in searchable }
    }.sortedWith(compareByDescending<Invoice> { it.date }.thenBy { it.merchant }.thenBy { it.id })
}
