package au.org.claimly.core

import au.org.claimly.contracts.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

object Finance {
    fun rate(value: String): BigDecimal = value.toBigDecimal().also { require(it >= BigDecimal.ZERO && it <= BigDecimal(100)) }.movePointLeft(2)
    fun sum(values: Iterable<Long>): Long = values.fold(0L) { a,b -> Math.addExact(a,b) }
    fun portion(cents: Long, rate: BigDecimal): Long = BigDecimal.valueOf(cents).multiply(rate).setScale(0,RoundingMode.HALF_UP).longValueExact()
    fun validate(e: Expense) {
        require(e.id.isNotBlank() && e.invoiceId.isNotBlank() && e.description.isNotBlank())
        LocalDate.parse(e.date)
        require(e.grossCents > 0)
        require(e.gstCents == null || e.gstCents in 0..e.grossCents)
        require(e.kind == ClaimKind.PERSONAL || e.gstCents != null)
        if(e.kind == ClaimKind.VEHICLE) rate(requireNotNull(e.businessPercent))
        if(e.kind == ClaimKind.REIMBURSEMENT) require(!e.account.isNullOrBlank())
        if(e.allocations.isNotEmpty()) {
            require(e.allocations.map { it.itemId }.distinct().size == e.allocations.size)
            e.allocations.forEach { require(it.itemId.isNotBlank() && it.grossCents > 0 && (it.gstCents == null || it.gstCents in 0..it.grossCents)) }
            require(sum(e.allocations.map { it.grossCents }) == e.grossCents)
            if(e.gstCents != null) require(e.allocations.all { it.gstCents != null } && sum(e.allocations.map { it.gstCents!! }) == e.gstCents)
        }
    }
    fun validateInvoice(invoice: Invoice, expenses: List<Expense>) {
        require(invoice.grossCents > 0 && (invoice.gstCents == null || invoice.gstCents in 0..invoice.grossCents))
        expenses.forEach { validate(it); require(it.invoiceId == invoice.id) }
        require(sum(expenses.map { it.grossCents }) <= invoice.grossCents) { "Invoice overclaimed" }
        invoice.gstCents?.let { require(sum(expenses.map { it.gstCents ?: 0 }) <= it) { "Invoice GST overallocated" } }
    }
    data class Totals(val gross: Long, val personal: Long, val employment: Long, val reimbursement: Long, val claimGst: Long)
    fun totals(expenses: List<Expense>): Totals {
        expenses.forEach(::validate)
        val vehicle = expenses.filter { it.kind == ClaimKind.VEHICLE }.groupBy { rate(it.businessPercent!!).stripTrailingZeros() }
        val business = sum(vehicle.map { (r, es) -> portion(sum(es.map { it.grossCents }),r) })
        val vehicleGross = sum(vehicle.values.flatten().map { it.grossCents })
        val personal = Math.addExact(sum(expenses.filter { it.kind == ClaimKind.PERSONAL }.map { it.grossCents }), vehicleGross-business)
        val employment = Math.addExact(sum(expenses.filter { it.kind == ClaimKind.EMPLOYMENT }.map { it.grossCents }),business)
        val reimbursement = sum(expenses.filter { it.kind == ClaimKind.REIMBURSEMENT }.map { it.grossCents })
        val gst = Math.addExact(sum(vehicle.map { (r,es) -> portion(sum(es.map { it.gstCents!! }),r) }),sum(expenses.filter { it.kind == ClaimKind.EMPLOYMENT || it.kind == ClaimKind.REIMBURSEMENT }.map { it.gstCents!! }))
        return Totals(sum(expenses.map { it.grossCents }),personal,employment,reimbursement,gst)
    }
}
