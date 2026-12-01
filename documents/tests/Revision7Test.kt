package au.org.claimly.documents
import au.org.claimly.contracts.PageRect
fun revision7Checks() {
    fun line(s:String,x:Double,y:Double,p:Int=0)=ReceiptLine(s,listOf(PageRect(p,x,y,x+.1,y+.03)))
    val a=line("Item",.1,.2); val b=line("10.00",.8,.201); val c=line("Total",.1,.4)
    check(ReadingOrder.arrange(listOf(c,b,a))==listOf(a,b,c))
    check(ReadingOrder.arrange(listOf(line("next",.1,.1,1),a)).first()==a)
    val unknown=ReceiptLine("unknown"); check(ReadingOrder.arrange(listOf(c,unknown,a))==listOf(c,unknown,a))
    check(EmbeddedTextPolicy.choose(0,listOf(a),listOf(b))==listOf(a))
    check(EmbeddedTextPolicy.choose(0,emptyList(),listOf(b))==listOf(b))
    check(EmbeddedTextPolicy.choose(1,emptyList(),listOf(b,unknown)).isEmpty())
    println("6 revision 7 checks passed")
}
