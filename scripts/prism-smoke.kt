import ru.mesh.expressive.shared.AuroraPrism
import kotlin.math.abs
fun main() {
    var count=0
    fun verify(ok:Boolean) { check(ok) { "Prism case ${count+1}" }; count++ }
    for (total in listOf(-1L,0L,1L,60L,2700L,Long.MAX_VALUE)) for (left in listOf(Long.MIN_VALUE,-1L,0L,1L,30L,60L,2700L,Long.MAX_VALUE)) {
        val expected = if(total<=0L) 0f else (1.0-left.coerceIn(0L,total).toDouble()/total.toDouble()).toFloat()
        verify(abs(AuroraPrism.elapsedFraction(left,total)-expected)<.00001f)
    }
    for (radius in listOf(-100f,0f,1f,12f,39f,40f,100f,Float.NaN,Float.POSITIVE_INFINITY)) for (extra in -5..50) {
        val base=if(radius.isFinite()) radius.coerceIn(0f,40f) else 0f
        verify(AuroraPrism.wallpaperBlur(base,extra)==(base+extra.coerceIn(0,40)).coerceAtMost(40f))
    }
    for (width in listOf(160f,319f,320f,340f,360f,600f,Float.NaN)) for(height in listOf(180f,310f,400f,600f,Float.NaN)) {
        val extent=AuroraPrism.radialExtent(width,height)
        verify(extent==null || (extent>=320f && extent<=360f && extent<=width && extent+56f<=height))
        verify((extent!=null)==(width.isFinite()&&height.isFinite()&&width>=320f&&height>=376f))
    }
    for(i in -30..130) {
        val p=i/100f
        val result=AuroraPrism.reveal(p)
        verify(result in 0f..1f)
        if(i in 1..99) verify(result>=p)
    }
    verify(AuroraPrism.reveal(Float.NaN)==0f)
    verify(AuroraPrism.reveal(0f)==0f)
    verify(AuroraPrism.reveal(1f)==1f)
    val stars = AuroraPrism.skyStars()
    verify(stars.size == 132)
    verify(stars == AuroraPrism.skyStars())
    verify(stars.toSet().size == stars.size)
    verify(stars.count { it.twinkle } in 8..24)
    for (star in stars) {
        verify(star.x in 0f..1f && star.y in 0f..1f)
        verify(star.brightness in 0f..1f)
        for (phase in listOf(-1f,0f,.25f,.5f,.75f,1f,2f,Float.NaN)) {
            val pulse = AuroraPrism.starOpacity(star,phase)
            verify(pulse.isFinite() && pulse in 0f..1f)
            if(!star.twinkle) verify(pulse==AuroraPrism.starOpacity(star,0f))
        }
        verify(AuroraPrism.starOpacity(star,0f)==AuroraPrism.starOpacity(star,1f))
    }
    println("Prism: $count checks passed")
}
