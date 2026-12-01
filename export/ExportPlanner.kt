package au.org.claimly.export
import au.org.claimly.contracts.*
import au.org.claimly.core.Finance
import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit

sealed interface CellValue { data class Text(val value:String):CellValue; data class Number(val value:BigDecimal):CellValue }
data class WorkbookPlan(val cells: Map<String,CellValue>, val expenses: List<Expense>, val totals: Finance.Totals)
object ExportPlanner {
    fun plan(batch: Batch): List<WorkbookPlan> {
        require(batch.expenses.isNotEmpty())
        batch.expenses.forEach { Finance.validate(it); require((it.kind == ClaimKind.REIMBURSEMENT) == (batch.kind == BatchKind.REIMBURSEMENT)) }
        require(batch.expenses.map { it.id }.distinct().size == batch.expenses.size)
        val groups = batch.expenses.filter { it.kind == ClaimKind.VEHICLE }.groupBy { Finance.rate(it.businessPercent!!).stripTrailingZeros() }.toMutableMap()
        val standard = batch.expenses.filter { it.kind != ClaimKind.VEHICLE }
        if(groups.isEmpty()) groups[BigDecimal.ZERO] = emptyList()
        return groups.entries.flatMapIndexed { index,(rate,vehicles) ->
            val normal = if(index == 0) standard else emptyList()
            val ns = normal.chunked(if(batch.kind == BatchKind.REIMBURSEMENT) 31 else 240)
            val vs = vehicles.chunked(85)
            (0 until maxOf(ns.size,vs.size)).map { i ->
                val n = ns.getOrElse(i){emptyList()}; val v = vs.getOrElse(i){emptyList()}
                val cells = linkedMapOf<String,CellValue>()
                fun text(key:String,value:String) { cells[key]=CellValue.Text(value) }
                fun number(key:String,value:BigDecimal) { cells[key]=CellValue.Number(value) }
                fun money(key:String,cents:Long) = number(key,BigDecimal.valueOf(cents,2))
                fun date(key:String,value:String) { val d=LocalDate.parse(value); require(d >= LocalDate.of(1900,3,1)); number(key,BigDecimal.valueOf(ChronoUnit.DAYS.between(LocalDate.of(1899,12,30),d))) }
                if(batch.kind == BatchKind.MDBA) number("N9",rate)
                n.forEachIndexed { j,e ->
                    val r=j+if(batch.kind == BatchKind.REIMBURSEMENT) 14 else 15
                    date("A$r",e.date); text("B$r",e.description)
                    if(batch.kind == BatchKind.REIMBURSEMENT) { text("G$r",e.account!!); money("H$r",e.grossCents) }
                    else money("${if(e.kind == ClaimKind.PERSONAL) "G" else "H"}$r",e.grossCents)
                    money("I$r",if(e.kind == ClaimKind.PERSONAL) 0 else e.gstCents!!)
                }
                v.forEachIndexed { j,e -> val r=j+13; date("L$r",e.date); text("M$r",e.description); money("P$r",e.grossCents); money("Q$r",e.gstCents!!) }
                WorkbookPlan(cells,n+v,Finance.totals(n+v))
            }
        }
    }
}
