package au.org.claimly.documents
import au.org.claimly.contracts.*
fun revision3Checks() {
    fun parse(vararg s:String)=ReceiptParser.parse(s.map { ReceiptLine(it) })
    val a=parse("Shop", "01/12/2026", "Apples", "2 kg @ 3.00 6.00", "Total 6.00")
    check(a.items.single().grossCents==600L)
    check(a.items.single().description.startsWith("Apples"))
    check(a.items.single().gstCents==null)
    check(parse("Milk", "3.50", "Total 3.50").items.single().description=="Milk")
    check(parse("Item 5.00", "Discount 1.00", "Total 4.00").warnings.any { "verify sign" in it })
    check(parse("Item 5.00", "Total 5.00", "EFTPOS 5.00").items.size==1)
    check(parse("Item 5.00", "Total 5.00", "GST 0.00").taxes.single().value==0L)
    check(parse("Item 5.00", "Total 5.00", "GST 0.45", "GST 0.50").warnings.any { "GST missing or ambiguous" in it })
    println("8 revision 3 checks passed")
}
