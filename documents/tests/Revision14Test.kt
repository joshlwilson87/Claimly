package au.org.claimly.documents
fun revision14Checks() {
    val tiles=RegionOcrPlan.plan(1000,12000)
    check(tiles.isNotEmpty()); check(tiles.first().top==0); check(tiles.last().bottom==12000)
    check(tiles.zipWithNext().all { (a,b)->a.ownBottom==b.ownTop && a.bottom>b.top })
    check(tiles.all { (it.bottom-it.top).toLong()*1000<=12_000_000 })
    check(RegionOcrPlan.plan(4201,20000).isEmpty())
    check(RegionOcrPlan.plan(100,100000).isEmpty())
    check(RegionOcrPlan.plan(1000,4200).isEmpty())
    println("8 R14 region planning checks passed")
}
