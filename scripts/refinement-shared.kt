import ru.mesh.expressive.shared.*

fun main() {
    var passed=0; var failed=0
    fun case(name:String, block:()->Unit) {try {block();passed++;println("PASS $name")} catch(e:Throwable){failed++;println("FAIL $name: ${e.message}")} }
    val id="01234567-89ab-cdef-0123-456789abcdef"
    for (name in listOf("../a.jpg","/tmp/a.mp4","x.jpg","$id.png","$id.jpg/evil","$id.MP4","-".repeat(36)+".jpg")) case("reject wallpaper filename $name") { check(!WallpaperPolicy.validName(name)); check(WallpaperStyle(name=name).sanitized().name=="") }
    for(name in listOf("$id.jpg","$id.mp4")) case("valid filename $name") {check(WallpaperPolicy.validName(name));check(WallpaperStyle(name=name).sanitized().name==name)}
    for (n in listOf(Float.NaN,Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY,-100f,0f,.5f,1f,2f,100f)) case("wallpaper bounds $n") {
        val v=WallpaperStyle("$id.jpg",dim=n,blur=n,zoom=n,x=n,y=n).sanitized()
        check(v.dim in 0f..0.85f && v.blur in 0f..20f && v.zoom in 1f..2.5f && v.x in -1f..1f && v.y in -1f..1f)
        check(v==v.sanitized())
    }
    case("valid customized wallpaper preserved") {val v=WallpaperStyle("$id.mp4",.25f,8f,1.5f,.3f,-.2f,false);check(v==v.sanitized())}
    for(i in 0..1000) case("best black/white contrast $i") {
        val luminance=i/1000f
        val black=(luminance+.05f)/.05f; val white=1.05f/(luminance+.05f)
        val chosen=if(AuroraGlass.useDarkText(luminance)) black else white
        check(chosen>=4.5f && chosen>=maxOf(black,white)-.01f)
    }
    for(n in listOf(Float.NaN,Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY,-1f,2f)) case("invalid luminance $n") { AuroraGlass.useDarkText(n) }
    println("TOTAL ${passed+failed} PASS $passed FAIL $failed");check(failed==0)
}
