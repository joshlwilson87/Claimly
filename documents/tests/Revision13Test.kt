package au.org.claimly.documents
import au.org.claimly.contracts.PageRect
import kotlin.random.Random
fun revision13Checks() {
    val random=Random(13)
    repeat(10000) {
        val l=random.nextDouble(0.0,500.0); val t=random.nextDouble(0.0,500.0)
        val r=random.nextDouble(l+1,1190.0); val b=random.nextDouble(t+1,1684.0)
        val x=random.nextDouble(0.0,.999); val y=random.nextDouble(0.0,.999)
        val mask=PageRect(0,x,y,random.nextDouble(x,1.0),random.nextDouble(y,1.0))
        val q=mask.outputMask(l,t,r,b,1190,1684)
        check(q.left<=l+x*(r-l) && q.right>=l+mask.right*(r-l))
        check(q.top<=t+y*(b-t) && q.bottom>=t+mask.bottom*(b-t))
        check(q.left in 0 until q.right && q.right<=1190 && q.top in 0 until q.bottom && q.bottom<=1684)
    }
    check(PageRect(0,.5,.5,.50001,.50001).outputMask(10.2,20.2,110.2,120.2,1190,1684)==PixelMask(60,70,61,71))
    println("10001 output mask cases passed")
}
