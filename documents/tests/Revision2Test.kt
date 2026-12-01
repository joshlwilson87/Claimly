package au.org.claimly.documents
import au.org.claimly.contracts.*
fun revision2Checks() {
    fun line(s:String,p:Int)=ReceiptLine(s,listOf(PageRect(p,0.1,0.1,0.9,0.2)))
    val x=ReceiptParser.parse(listOf(line("Item 10.00",0),line("Subtotal 10.00",0),line("Other 5.00",1),line("Total",1),line("15.00",1),line("GST",1),line("1.36",1)))
    check(x.items.sumOf { it.grossCents }==1500L)
    check(x.totals.single().value==1500L)
    check(x.totals.single().regions.size==2)
    check(x.taxes.single().value==136L)
    check(x.taxes.single().regions.size==2)
    check(x.items.all { it.gstCents==null })
    check(PageRect(0,.11,.21,.89,.91).pixelMask(10,10)==PixelMask(1,2,9,10))
    check(PageRect(0,0.0,0.0,1.0,1.0).pixelMask(1,1)==PixelMask(0,0,1,1))
    println("8 revision 2 checks passed")
}
