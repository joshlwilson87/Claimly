package au.org.claimly.ui
fun main() {
    check(normalizedMask(0,.8,.9,.2,.1)?.left==.2)
    check(normalizedMask(2,-1.0,-1.0,2.0,2.0)?.right==1.0)
    check(normalizedMask(0,.1,.1,.1,.8)==null)
    check(normalizedMask(-1,.1,.1,.9,.9)==null)
    check(normalizedMask(0,Double.NaN,.1,.9,.9)==null)
    check(normalizedMask(3,.1,.1,.9,.9)?.page==3)
    println("6 mask geometry checks passed")
}
