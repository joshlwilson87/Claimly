package au.org.claimly.ui

import au.org.claimly.contracts.*
import java.util.Locale

enum class ReceiptStatus { ALL, UNALLOCATED, PARTIAL, ALLOCATED }

internal data class ReceiptAllocation(val status: ReceiptStatus, val remaining: Long)

internal fun receiptAllocations(invoices: List<Invoice>, batches: List<Batch>): Map<String, ReceiptAllocation> {
    val expenses = batches.flatMap { it.expenses }.groupBy { it.invoiceId }
    return invoices.associate { invoice ->
        val allocated = expenses[invoice.id].orEmpty().fold(java.math.BigInteger.ZERO) { sum, expense ->
            sum + expense.grossCents.toBigInteger()
        }
        val gross = invoice.grossCents.toBigInteger()
        val status = when {
            allocated.signum() <= 0 -> ReceiptStatus.UNALLOCATED
            allocated < gross -> ReceiptStatus.PARTIAL
            else -> ReceiptStatus.ALLOCATED
        }
        val remaining = (gross - allocated.max(java.math.BigInteger.ZERO)).max(java.math.BigInteger.ZERO)
        invoice.id to ReceiptAllocation(status, remaining.toLong())
    }
}

fun filterReceipts(invoices: List<Invoice>, batches: List<Batch>, query: String, status: ReceiptStatus): List<Invoice> =
    filterReceipts(invoices, receiptAllocations(invoices, batches), query, status)

internal fun filterReceipts(
    invoices: List<Invoice>,
    allocations: Map<String, ReceiptAllocation>,
    query: String,
    status: ReceiptStatus
): List<Invoice> {
    val terms = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
    return invoices.filter { invoice ->
        val searchable = "${invoice.merchant} ${invoice.date} ${decimal(invoice.grossCents)}".lowercase(Locale.ROOT)
        (status == ReceiptStatus.ALL || status == allocations.getValue(invoice.id).status) &&
            terms.all { it in searchable }
    }.sortedWith(compareByDescending<Invoice> { it.date }.thenBy { it.merchant }.thenBy { it.id })
}
