package au.org.claimly.documents

/** Bounded source-resolution regions for upright, unusually long receipts. */
internal object RegionOcrPlan {
    fun plan(width:Int,height:Int):List<ReceiptTiles.Tile> {
        if(width !in 1..4200 || height !in 4201..100000 || height.toLong() <= width.toLong()*3) return emptyList()
        val tiles=ReceiptTiles.plan(width,height)
        return if(tiles.size<=64) tiles else emptyList()
    }
}
