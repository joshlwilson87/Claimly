package au.org.claimly.core
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Pure scheduling logic; no automatic financial claims. */
data class ExpenseReminder(val id: String, val label: String, val anchor: LocalDate, val everyMonths: Int, val enabled: Boolean = true, val acknowledgedThrough: LocalDate? = null) {
    init { require(id.isNotBlank() && label.isNotBlank() && everyMonths in 1..120) }
    fun nextDue(): LocalDate? {
        if(!enabled) return null
        val ack = acknowledgedThrough ?: return anchor
        if(ack < anchor) return anchor
        val months = ChronoUnit.MONTHS.between(YearMonth.from(anchor),YearMonth.from(ack))
        val index = months / everyMonths
        val candidate = anchor.plusMonths(index * everyMonths)
        return if(candidate > ack) candidate else anchor.plusMonths((index+1)*everyMonths)
    }
    fun acknowledge(occurrence: LocalDate): ExpenseReminder {
        require(occurrence == nextDue()) { "Stale or invalid occurrence" }
        return copy(acknowledgedThrough=occurrence)
    }
    fun isDue(today: LocalDate): Boolean = nextDue()?.let { it <= today } ?: false
}
