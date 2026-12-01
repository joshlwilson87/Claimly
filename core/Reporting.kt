package au.org.claimly.core

import au.org.claimly.contracts.*
import au.org.claimly.export.ExportPlanner
import java.time.LocalDate

/** Expense-date reporting, not a tax return or payment-date report. */
object Reporting {
    data class Year(val start: Int) {
        init { require(start in 1900..9998) }
        val from: LocalDate get() = LocalDate.of(start,7,1)
        val until: LocalDate get() = from.plusYears(1)
        fun contains(date: String): Boolean = LocalDate.parse(date).let { it >= from && it < until }
    }
    data class Summary(val byState: Map<BatchState, Finance.Totals>, val reimbursementAccounts: Map<String,Long>)
    fun summarize(year: Year, batches: List<Batch>): Summary {
        require(batches.map { it.id }.distinct().size == batches.size)
        val totals = BatchState.values().associateWith { state ->
            val parts = batches.filter { it.state == state && it.expenses.isNotEmpty() }.flatMap { batch ->
                // Allocate rounding in original workbook order before filtering dates.
                ExportPlanner.plan(batch).flatMap { plan ->
                    var gross = 0L; var tax = 0L; var business = 0L; var gst = 0L
                    plan.expenses.map { e ->
                        val t = if(e.kind != ClaimKind.VEHICLE) Finance.totals(listOf(e)) else {
                            gross = Math.addExact(gross,e.grossCents); tax = Math.addExact(tax,e.gstCents!!)
                            val rate = Finance.rate(e.businessPercent!!)
                            val b = Finance.portion(gross,rate); val g = Finance.portion(tax,rate)
                            Finance.Totals(e.grossCents,e.grossCents-(b-business),b-business,0,g-gst).also { business=b; gst=g }
                        }
                        e to t
                    }.filter { year.contains(it.first.date) }.map { it.second }
                }
            }
            Finance.Totals(Finance.sum(parts.map { it.gross }),Finance.sum(parts.map { it.personal }),Finance.sum(parts.map { it.employment }),Finance.sum(parts.map { it.reimbursement }),Finance.sum(parts.map { it.claimGst }))
        }
        val accounts = batches.flatMap { it.expenses }.filter { it.kind == ClaimKind.REIMBURSEMENT && year.contains(it.date) }.groupBy { requireNotNull(it.account) }.mapValues { (_,es) -> Finance.sum(es.map { it.grossCents }) }
        return Summary(totals,accounts)
    }
}
