import au.org.claimly.documents.revision3Checks
import au.org.claimly.documents.revision2Checks
import au.org.claimly.documents.*
import au.org.claimly.contracts.*
fun main() {
    fun parse(vararg s:String)=ReceiptParser.parse(s.map { ReceiptLine(it) })
    val a=parse("Shop","01/12/2026","Item 10.00","Discount -2.00","Total 8.00","GST 0.73")
    check(a.totals.single().value==800L); check(a.taxes.single().value==73L); check(a.items.sumOf { it.grossCents }==800L); check(a.items.last().adjustment); check(a.items.all { it.gstCents==null }); check(a.dates.single().value=="2026-12-01")
    check(parse("Total 1.00","Total 2.00").warnings.any { "ambiguous" in it }); check(parse("Total 1.00").taxes.isEmpty()); check(parse("31/02/2026").dates.isEmpty()); check(parse("Total 1.00","GST 2.00").warnings.contains("GST exceeds total")); check(parse("Subtotal 1.00").totals.isEmpty()); check(parse("Total 999999999999999999999.00").totals.isEmpty())
    val r=PageRect(0,0.0,0.0,1.0,1.0); check(ReceiptParser.parse(listOf(ReceiptLine("Total 1.00",listOf(r)))).totals.single().regions==listOf(r))
    println("13 parser checks passed")
    revision2Checks()
    revision3Checks()
    revision4Checks()
    revision5Checks()
    revision6Checks()
    revision7Checks()
    revision8Checks()
    revision11Checks()
    revision12Checks()
    revision13Checks()
    revision14Checks()
}
