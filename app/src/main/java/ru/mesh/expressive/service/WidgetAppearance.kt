package ru.mesh.expressive.service

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.util.SizeF
import ru.mesh.expressive.shared.WidgetGeometry
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import org.json.JSONObject
import ru.mesh.expressive.R
import ru.mesh.expressive.ui.theme.UiCustomization

internal data class WidgetAppearance(
    val style: Int = 0, val format: Int = 1, val opacity: Int = 100, val radius: Int = 24,
    val border: Int = 1, val padding: Int = 12, val size: Int = 21, val direction: Int = 0,
    val background: Int = 0xff14332d.toInt(), val end: Int = 0xff1f6251.toInt(),
    val middle: Int = 0xff243c56.toInt(), val text: Int = Color.WHITE,
    val accent: Int = 0xff9eebcb.toInt(), val outline: Int = 0xff527f73.toInt(),
    val icon: Int = 0xff9eebcb.toInt(), val contrast: Boolean = true, val showLabel: Boolean = true,
    val showDetail: Boolean = true, val showIcon: Boolean = true
) {
    val colors get() = when (style) {
        0 -> intArrayOf(0xff14332d.toInt(), 0xff1f6251.toInt())
        1 -> intArrayOf(0xff264851.toInt(), 0xff506a80.toInt())
        2 -> intArrayOf(Color.BLACK)
        3 -> intArrayOf(0xff25272b.toInt())
        4 -> intArrayOf(background)
        5 -> intArrayOf(background, middle, end)
        else -> intArrayOf(background, end)
    }
    val foreground get() = if (!contrast) text else {
        val sample = ColorUtils.blendARGB(colors.first(), colors.last(), .5f)
        if (ru.mesh.expressive.shared.AuroraGlass.useDarkText(ColorUtils.calculateLuminance(sample).toFloat())) Color.BLACK else Color.WHITE
    }
    fun encode() = JSONObject()
        .put("style",style).put("format",format).put("opacity",opacity).put("radius",radius)
        .put("border",border).put("padding",padding).put("size",size).put("direction",direction)
        .put("background",background).put("end",end).put("middle",middle).put("text",text)
        .put("accent",accent).put("outline",outline).put("icon",icon).put("contrast",contrast)
        .put("showLabel",showLabel).put("showDetail",showDetail).put("showIcon",showIcon)

    companion object {
        fun decode(json: JSONObject) = with(json) {
            val base = WidgetAppearance()
            WidgetAppearance(optInt("style").coerceIn(0,6), optInt("format",1).coerceIn(0,3),
                optInt("opacity",100).coerceIn(20,100), optInt("radius",24).coerceIn(0,42),
                optInt("border",1).coerceIn(0,5), optInt("padding",12).coerceIn(4,32),
                optInt("size",21).coerceIn(12,36), optInt("direction").coerceIn(0,2),
                optInt("background",base.background), optInt("end",base.end),optInt("middle",base.middle),
                optInt("text",base.text), optInt("accent",base.accent), optInt("outline",base.outline),
                optInt("icon",base.icon),optBoolean("contrast",true),optBoolean("showLabel",true),
                optBoolean("showDetail",true),optBoolean("showIcon",true))
        }
    }
}

internal object WidgetAppearanceStore {
    fun flag(context: Context, provider: String, id: Int, option: String): Boolean {
        val prefs = prefs(context)
        return prefs.getBoolean("$provider/$id/$option", prefs.getBoolean("$provider/0/$option",false))
    }
    fun prefs(context: Context) = context.getSharedPreferences("remesh_widget_studio", Context.MODE_PRIVATE)
    fun read(context: Context, provider: String, id: Int, dark: Boolean): WidgetAppearance? {
        val prefs = prefs(context)
        val value = prefs.getString("$provider/$id/$dark",null) ?: prefs.getString("$provider/0/$dark",null)
        return value?.let { runCatching { WidgetAppearance.decode(JSONObject(it)) }.getOrNull() }
    }
    fun write(context: Context, provider: String, id: Int, dark: Boolean, data: WidgetAppearance?) {
        prefs(context).edit().putString("$provider/$id/$dark",data?.encode()?.toString()).apply()
    }
    fun remove(context: Context, provider: String, ids: IntArray) {
        val editor = prefs(context).edit()
        ids.forEach { editor.remove("$provider/$it/true").remove("$provider/$it/false").remove("$provider/$it/private").remove("$provider/$it/end") }
        editor.apply()
    }
}

/** Choose the actual sizes reported by the launcher, not the editor's visual format. */
internal fun sizedWidgetViews(manager: AppWidgetManager, id: Int, create: (Int, Int) -> RemoteViews): RemoteViews {
    val host = manager.getAppWidgetOptions(id)
    if (Build.VERSION.SDK_INT >= 31) {
        @Suppress("DEPRECATION")
        val sizes = host.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
            .orEmpty().filter { it.width.isFinite() && it.height.isFinite() && it.width > 0 && it.height > 0 }.distinct().take(8)
        if (sizes.isNotEmpty()) return RemoteViews(sizes.associateWith { create(it.width.toInt().coerceAtLeast(1), it.height.toInt().coerceAtLeast(1)) })
    }
    val minWidth = host.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 180).coerceAtLeast(1)
    val minHeight = host.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 98).coerceAtLeast(1)
    val maxWidth = host.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minWidth).coerceAtLeast(minWidth)
    val maxHeight = host.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minHeight).coerceAtLeast(minHeight)
    return if (minWidth == maxWidth && minHeight == maxHeight) create(minWidth, minHeight)
        else RemoteViews(create(maxWidth, minHeight), create(minWidth, maxHeight))
}

internal fun RemoteViews.applyStudio(context: Context, provider: String,
    id: Int, options: UiCustomization, actualWidth: Int, actualHeight: Int) {
    val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val saved = WidgetAppearanceStore.read(context,provider,id,dark)
    val look = saved ?: WidgetAppearance()
    val width = actualWidth.coerceIn(40, 1000)
    val height = actualHeight.coerceIn(32, 1000)
    val geometry = WidgetGeometry.calculate(width,height,look.padding,look.size,look.format)
    val dp = context.resources.displayMetrics.density
    val padding = (geometry.padding * dp).toInt()
    setViewPadding(R.id.widget_content,padding,padding,padding,padding)
    setInt(R.id.widget_title, "setMaxLines", if (height < 80 || width < 140) 1 else 2)
    setTextViewTextSize(R.id.widget_title,TypedValue.COMPLEX_UNIT_SP,geometry.title.toFloat())
    setTextViewTextSize(R.id.widget_clock,TypedValue.COMPLEX_UNIT_SP,geometry.clock.toFloat())
    setViewVisibility(R.id.widget_label,if(look.showLabel && geometry.showLabel) View.VISIBLE else View.GONE)
    setViewVisibility(R.id.widget_icon,if(look.showIcon && geometry.showLabel) View.VISIBLE else View.GONE)
    setViewVisibility(R.id.widget_detail,if(look.showDetail && geometry.showDetail) View.VISIBLE else View.GONE)
    if (saved == null) {
        styleWidget(options)
        setImageViewResource(R.id.widget_art, 0)
        setTextColor(R.id.widget_title,Color.WHITE)
        setTextColor(R.id.widget_clock,0xffd6f6b7.toInt())
        setTextColor(R.id.widget_label,0xffbcf5dd.toInt())
        setTextColor(R.id.widget_detail,0xffe7f3ed.toInt())
        setInt(R.id.widget_icon,"setColorFilter",Color.WHITE)
        return
    }
    // Keep RemoteViews well below the launcher bitmap memory allowance.
    val w = width.coerceAtMost(360)
    val h = (w * height / width).coerceIn(32, 260)
    val bitmap = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val colors = look.colors.map { ColorUtils.setAlphaComponent(it,look.opacity * 255 / 100) }.toIntArray()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colors.first()
        if(colors.size > 1) shader = LinearGradient(0f, 0f,
            if (look.direction == 2) 0f else w.toFloat(), if (look.direction == 0) 0f else h.toFloat(),
            colors,null,Shader.TileMode.CLAMP)
    }
    val stroke = look.border * w.toFloat() / width
    val inset = stroke / 2
    val radius = look.radius * w.toFloat() / width
    canvas.drawRoundRect(inset,inset,w-inset,h-inset,radius,radius,paint)
    if(stroke > 0) {
        paint.shader = null
        paint.color = look.outline
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        canvas.drawRoundRect(inset,inset,w-inset,h-inset,radius,radius,paint)
    }
    setInt(R.id.widget_root,"setBackgroundColor",Color.TRANSPARENT)
    setImageViewBitmap(R.id.widget_art,bitmap)
    setTextColor(R.id.widget_title,look.foreground)
    setTextColor(R.id.widget_detail,look.foreground)
    setTextColor(R.id.widget_label,look.accent)
    setTextColor(R.id.widget_clock,look.foreground)
    setInt(R.id.widget_icon,"setColorFilter",look.icon)
}
