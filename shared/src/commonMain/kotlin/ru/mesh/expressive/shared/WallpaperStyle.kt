package ru.mesh.expressive.shared

/** Persist only local media names issued by the wallpaper importer. */
object WallpaperPolicy {
    private val namePattern = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|mp4)")
    fun validName(name: String): Boolean = namePattern.matches(name)
    internal fun bounded(value: Float, min: Float, max: Float, fallback: Float): Float =
        if (value.isFinite()) value.coerceIn(min, max) else fallback
}

data class WallpaperStyle(
    val name: String = "", val dim: Float = .42f, val blur: Float = 0f,
    val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f, val animated: Boolean = true, val preset: String = ""
) {
    fun sanitized(): WallpaperStyle = copy(
        name = name.takeIf(WallpaperPolicy::validName).orEmpty(),
        preset = if (WallpaperPolicy.validName(name)) "" else AuroraFluid.preset(preset),
        dim = WallpaperPolicy.bounded(dim, 0f, .85f, .42f),
        blur = WallpaperPolicy.bounded(blur, 0f, 20f, 0f),
        zoom = WallpaperPolicy.bounded(zoom, 1f, 2.5f, 1f),
        x = WallpaperPolicy.bounded(x, -1f, 1f, 0f),
        y = WallpaperPolicy.bounded(y, -1f, 1f, 0f)
    )
}
