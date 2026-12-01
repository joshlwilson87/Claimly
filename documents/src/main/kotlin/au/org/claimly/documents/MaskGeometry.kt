package au.org.claimly.documents

import au.org.claimly.contracts.PageRect
import kotlin.math.floor
import kotlin.math.ceil

internal data class PixelMask(val left:Int,val top:Int,val right:Int,val bottom:Int)
internal fun PageRect.pixelMask(width:Int,height:Int):PixelMask {
    require(width>0 && height>0)
    return PixelMask(floor(left*width).toInt(),floor(top*height).toInt(),ceil(right*width).toInt(),ceil(bottom*height).toInt())
}

/** Outward rounding in final raster coordinates, after page placement. */
internal fun PageRect.outputMask(left:Double,top:Double,right:Double,bottom:Double,width:Int,height:Int):PixelMask {
    require(width>0 && height>0)
    require(listOf(left,top,right,bottom).all { it.isFinite() } && left>=0 && top>=0 && right<=width && bottom<=height && right>left && bottom>top)
    return PixelMask(floor(left+this.left*(right-left)).toInt(),floor(top+this.top*(bottom-top)).toInt(),ceil(left+this.right*(right-left)).toInt(),ceil(top+this.bottom*(bottom-top)).toInt())
}
