package au.org.claimly.documents

import au.org.claimly.contracts.PageRect

/** Overlapping vertical crops of an already oriented receipt. Ownership bands
 * prevent duplicate lines without discarding identical purchases at different heights. */
internal object ReceiptTiles {
    data class Tile(val top:Int,val bottom:Int,val ownTop:Int,val ownBottom:Int) {
        fun remap(line:ReceiptLine,height:Int,page:Int):ReceiptLine? {
            if(line.regions.isEmpty() || line.regions.any { it.page != page }) return null
            val center=top+(line.regions.minOf { it.top }+line.regions.maxOf { it.bottom })/2*(bottom-top)
            if(center<ownTop || center>=ownBottom) return null
            return line.copy(regions=line.regions.map { r -> PageRect(page,r.left,(top+r.top*(bottom-top))/height,r.right,(top+r.bottom*(bottom-top))/height) })
        }
    }
    fun plan(width:Int,height:Int):List<Tile> {
        require(width>0 && height>0)
        if(height.toLong()<=width.toLong()*3 || height<=1600) return emptyList()
        val span=(width.toLong()*2).coerceIn(800,2000).toInt()
        val overlap=span/4
        val result=mutableListOf<Tile>()
        var top=0
        while(top<height) {
            val bottom=minOf(height.toLong(),top.toLong()+span).toInt()
            result.add(Tile(top,bottom,if(top==0) 0 else top+overlap/2,if(bottom==height) height else bottom-overlap/2))
            if(bottom==height) break
            top=bottom-overlap
        }
        return result
    }
}
