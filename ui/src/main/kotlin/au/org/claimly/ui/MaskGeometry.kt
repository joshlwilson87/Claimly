package au.org.claimly.ui
import au.org.claimly.contracts.PageRect
internal fun normalizedMask(page:Int,x1:Double,y1:Double,x2:Double,y2:Double):PageRect? {
    if(page<0 || listOf(x1,y1,x2,y2).any{!it.isFinite()}) return null
    val l=minOf(x1,x2).coerceIn(0.0,1.0); val r=maxOf(x1,x2).coerceIn(0.0,1.0)
    val t=minOf(y1,y2).coerceIn(0.0,1.0); val b=maxOf(y1,y2).coerceIn(0.0,1.0)
    return if(r-l<0.005 || b-t<0.005) null else PageRect(page,l,t,r,b)
}
