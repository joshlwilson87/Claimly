package au.org.claimly.documents
import au.org.claimly.contracts.PageRect
import kotlin.random.Random
fun revision12Checks() {
    val random=Random(12)
    repeat(10000) {
        val w=random.nextInt(1,4201); val h=random.nextInt(1,4201)
        val x=random.nextDouble(0.0,.999); val y=random.nextDouble(0.0,.999)
        val r=PageRect(0,x,y,random.nextDouble(x,1.0),random.nextDouble(y,1.0))
        val p=r.pixelMask(w,h)
        check(p.left in 0 until p.right && p.right<=w)
        check(p.top in 0 until p.bottom && p.bottom<=h)
        check(p.left<=r.left*w && p.right>=r.right*w)
        check(p.top<=r.top*h && p.bottom>=r.bottom*h)
    }
    println("10000 randomized mask coverage cases passed")
}
