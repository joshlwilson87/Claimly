package au.org.claimly.documents
import au.org.claimly.contracts.PageRect
fun revision11Checks() {
    check(ReceiptTiles.plan(1000,1400).isEmpty())
    val tiles=ReceiptTiles.plan(500,4000)
    check(tiles.first().top==0 && tiles.last().bottom==4000)
    check(tiles.zipWithNext().all { (a,b)->a.ownBottom==b.ownTop && a.bottom>b.top })
    val line=ReceiptLine("Item 2.00",listOf(PageRect(2,0.1,0.1,0.9,0.2)))
    val t=tiles[1]
    val r=t.remap(line,4000,2)!!.regions.single()
    check(kotlin.math.abs(r.top-(t.top+0.1*(t.bottom-t.top))/4000)<1e-10)
    check(t.remap(line,4000,1)==null)
    check(t.remap(ReceiptLine("unknown"),4000,2)==null)
    val boundary=tiles.first().ownBottom
    fun at(tile:ReceiptTiles.Tile)=ReceiptLine("same",listOf(PageRect(2,0.1,(boundary-10.0-tile.top)/(tile.bottom-tile.top),0.9,(boundary+10.0-tile.top)/(tile.bottom-tile.top))))
    check(tiles.take(2).count { it.remap(at(it),4000,2)!=null }==1)
    println("7 R11 tile checks passed")
}
