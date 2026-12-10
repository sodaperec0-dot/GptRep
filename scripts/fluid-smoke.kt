import ru.mesh.expressive.shared.*
import kotlin.math.*
fun main() {
    var n=0
    fun verify(value:Boolean) { check(value) { "Fluid case ${n+1}" }; n++ }
    for (width in listOf(0f, 160f, 240f, 319f, 320f, 360f, 800f, Float.NaN)) {
        verify(AuroraFluid.radialAvailable(width,1f)==(width.isFinite()&&width>=320f))
        verify(!AuroraFluid.radialAvailable(width,1.6f))
    }
    for (i in 0..3) { val p=AuroraFluid.radialPoint(i); verify(abs(p.first*p.first+p.second*p.second-1)<.001f) }
    verify(AuroraFluid.radialPoint(0).second<0); verify(AuroraFluid.radialPoint(1).first>0)
    verify(AuroraFluid.radialPoint(2).second>0); verify(AuroraFluid.radialPoint(3).first<0)
    for (count in 2..4) for (i in 0 until count) {
        val (x,y)=AuroraFluid.radialPoint(i,count); verify(abs(x*x+y*y-1)<.001f)
        for (j in 0 until i) { val (a,b)=AuroraFluid.radialPoint(j,count); verify(hypot(x-a,y-b)>1.3f) }
    }
    verify(runCatching { AuroraFluid.radialPoint(-1,4) }.isFailure)
    verify(runCatching { AuroraFluid.radialPoint(2,2) }.isFailure)
    verify(runCatching { AuroraFluid.radialPoint(0,0) }.isFailure)
    for (offline in listOf(false,true)) for (refresh in listOf(false,true)) for (timer in listOf(false,true)) {
        val expected=when {offline->IslandMode.OFFLINE;refresh->IslandMode.SYNC;timer->IslandMode.TIMER;else->IslandMode.HIDDEN}
        verify(AuroraFluid.island(offline,refresh,timer)==expected)
    }
    for (offline in listOf(false,true)) for (refresh in listOf(false,true)) for (timer in listOf(false,true)) for (mark in listOf(false,true)) {
        val expected=when {offline->IslandMode.OFFLINE;refresh->IslandMode.SYNC;mark->IslandMode.MARK;timer->IslandMode.TIMER;else->IslandMode.HIDDEN}
        verify(AuroraFluid.island(offline,refresh,timer,mark)==expected)
    }
    for (account in listOf("", "1:2", "1:3")) for (time in listOf(-1L,999L,1000L,12999L,13000L,13001L,Long.MAX_VALUE)) {
        verify(AuroraFluid.recentMark("1:2",account,1000,time)==(account=="1:2"&&time in 1000..12999))
    }
    for (v in listOf(-1L,0L,1L,59L,60L,3600L,86400L,Long.MAX_VALUE)) {
        val clamped=v.coerceIn(0,86399); verify(AuroraFluid.clock(v)=="${(clamped/60).toString().padStart(2,'0')}:${(clamped%60).toString().padStart(2,'0')}")
    }
    for (value in listOf("", "space", "flow", "waves", "ambient", "../space", "SPACE", "unknown")) {
        verify(WallpaperStyle(preset=value).sanitized().preset==value.takeIf{it in listOf("space","flow","waves","ambient")}.orEmpty())
    }
    verify(WallpaperStyle(name="12345678-1234-1234-1234-123456789abc.jpg",preset="space").sanitized().preset.isEmpty())
    for (speed in -100..300) verify(AuroraFluid.duration(240,speed)==(24000/speed.coerceIn(50,150)))
    for (n in -100..200) {
        val safe = MotionTuning(n,n,n).sanitized()
        verify(safe.speed==n.coerceIn(50,150) && safe.spring==n.coerceIn(0,100) && safe.depth==n.coerceIn(0,100))
        verify(safe.sanitized()==safe)
    }
    verify(MotionTuning(150,0,0).pressedScale(.94f)==1f)
    verify(abs(MotionTuning(100,40,25).pressedScale(.94f)-.94f)<.00001f)
    verify(MotionTuning(150,100,100).pressedScale(.94f) in .9f..1f)
    for (key in listOf("space","flow","waves","ambient")) verify(AuroraFluid.wallpaperPalette(key).size==4)
    val order = listOf("SERVICES","HOMEWORK","DAY","VACATIONS","SCHEDULE","RECENT_MARKS","SUMMARY")
    verify(AuroraFluid.focusBlocks(order,false)==order)
    verify(AuroraFluid.focusBlocks(order,true)==listOf("HOMEWORK","DAY","SCHEDULE","SUMMARY"))
    verify(AuroraFluid.focusBlocks(emptyList(),true).isEmpty())
    verify(AuroraFluid.focusBlocks(listOf("CUSTOM"),true)==listOf("CUSTOM"))
    println("Fluid: $n checks passed")
}
