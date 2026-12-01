package au.org.claimly.documents
fun revision8Checks() {
    check(RenderSizing.pdf(595,842,true)==(2380 to 3368))
    check(RenderSizing.pdf(595,842,false)==(1487 to 2105))
    val (w,h)=RenderSizing.pdf(100000,100000,true)
    check(w.toLong()*h<=12_000_000 && w==h)
    check(RenderSizing.pdf(1,Int.MAX_VALUE,true).first==1)
    check(RenderSizing.imageSample(4000,3000,true)==1)
    check(RenderSizing.imageSample(4000,3000,false)==2)
    check(RenderSizing.imageSample(Int.MAX_VALUE,Int.MAX_VALUE,true)>1)
    check(runCatching { RenderSizing.pdf(0,1,true) }.isFailure)
    check(runCatching { RenderSizing.imageSample(-1,1,false) }.isFailure)
    println("9 revision 8 sizing checks passed")
}
