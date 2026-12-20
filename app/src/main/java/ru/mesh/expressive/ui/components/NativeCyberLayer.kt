package ru.mesh.expressive.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import ru.mesh.expressive.data.local.ReMeshModStore
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// A marker lets new versions retain HTML fallback on older hosts.
internal val ActiveModHtmlLayer.isNativeCyber: Boolean
    get() = mod.id == "gaming-cyber-hud" &&
        (mod.version == "2.0.2" || html.startsWith("<!-- remesh-native:cyber-v1 -->"))

private data class CyberPalette(val primary: Color, val secondary: Color, val tag: String)
private val palettes = listOf(
    CyberPalette(Color(0xFF00F5D4), Color(0xFFFF2A85), "CYBER HUD"),
    CyberPalette(Color(0xFFFF5279), Color(0xFFFF9F1C), "CRIMSON"),
    CyberPalette(Color(0xFF00FF87), Color(0xFF00D4FF), "MATRIX"),
    CyberPalette(Color(0xFFFFD166), Color(0xFFFF8C40), "OVERDRIVE")
)

@Composable
internal fun NativeCyberLayer(layer: ActiveModHtmlLayer, overlay: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val revision by ReMeshModStore.storageRevision.collectAsState()
    val settings = remember(layer.mod, revision) { JSONObject(buildModSettingsJson(context, layer.mod)) }
    if (overlay && !settings.optBoolean("cyber_decor", true)) return
    val intensity = settings.optDouble("cyber_intensity", 0.82).toFloat().coerceIn(0f, 1f)
    if (!intensity.isFinite() || intensity < .01f) return
    val palette = palettes.getOrElse(settings.optInt("hud_preset")) { palettes.first() }
    val rain = !overlay && remember(layer.mod, revision) {
        ReMeshModStore.getStorageValue(context, layer.mod.id, "matrix_rain") == "1"
    }
    Box(modifier.fillMaxSize()) {
        if (overlay) CyberFrame(palette, intensity) else CyberHorizon(palette, intensity)
        CyberMotion(palette, intensity, overlay, rain)
    }
}

@Composable
private fun CyberFrame(palette: CyberPalette, strength: Float) {
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val x = 6.dp.toPx()
        val arm = 17.dp.toPx()
        val edge = palette.primary.copy(alpha = .44f * strength)
        val brackets = Path()
        for (sx in listOf(1, -1)) for (sy in listOf(1, -1)) {
            val left = if (sx > 0) x else size.width - x
            val top = if (sy > 0) x else size.height - x
            brackets.moveTo(left, top + sy * arm)
            brackets.lineTo(left, top)
            brackets.lineTo(left + sx * arm, top)
        }
        val stroke = Stroke(1.dp.toPx())
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = edge.toArgb()
            textSize = 8.dp.toPx()
            typeface = Typeface.MONOSPACE
        }
        val y = size.height - x
        onDrawBehind {
            drawPath(brackets, edge, style = stroke)
            drawIntoCanvas { it.nativeCanvas.drawText(palette.tag, x + arm * 2, y, label) }
        }
    })
}

@Composable
private fun CyberHorizon(palette: CyberPalette, strength: Float) {
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val w = size.width
        val h = size.height
        val horizon = Offset(w / 2, h * .48f)
        val light = palette.primary.copy(alpha = strength * .35f)
        val glow = Brush.radialGradient(
            listOf(palette.secondary.copy(alpha = strength * .22f), light.copy(alpha = strength * .09f), Color.Transparent),
            horizon, w.coerceAtLeast(1f) * .73f
        )
        val grid = Path().apply {
            for (i in -16..16) {
                moveTo(horizon.x + i * w / 32, horizon.y)
                lineTo(horizon.x + i * w / 6, h)
            }
            for (i in 0..14) {
                val t = i / 14f
                val y = horizon.y + (h - horizon.y) * t * t
                moveTo(0f, y)
                lineTo(w, y)
            }
        }
        val random = Random(231)
        val hexagons = Path().apply {
            repeat(14) {
                val x = random.nextFloat() * w
                val y = random.nextFloat() * horizon.y
                val r = (4 + random.nextInt(13)).dp.toPx()
                for (j in 0..5) {
                    val dx = x + r * cos(j * 1.047198f)
                    val dy = y + r * sin(j * 1.047198f)
                    if (j == 0) moveTo(dx, dy) else lineTo(dx, dy)
                }
                close()
            }
        }
        val stroke = Stroke(.65.dp.toPx())
        onDrawBehind {
            drawRect(Color(0xFF060B17))
            drawRect(glow)
            drawCircle(palette.secondary, w * .135f, horizon, alpha = strength * .11f)
            drawPath(hexagons, light, alpha = .46f, style = stroke)
            drawPath(grid, light, style = stroke)
            drawLine(palette.primary, Offset(0f, horizon.y), Offset(w, horizon.y), stroke.width * 2, alpha = strength * .65f)
        }
    })
}

@Composable
private fun CyberMotion(palette: CyberPalette, strength: Float, overlay: Boolean, rain: Boolean) {
    val phase = rememberDecorPhase(if (overlay) 3600 else 7200, LocalFluidEffectsAllowed.current && reMeshMotionEnabled())
    Spacer(Modifier.fillMaxSize().graphicsLayer().drawWithCache {
        val w = size.width
        val h = size.height
        val ink = palette.secondary.copy(alpha = strength * .66f)
        val digits = if (rain) Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0xFF00FF87).copy(alpha = .38f * strength).toArgb()
            textSize = 11.dp.toPx()
            typeface = Typeface.MONOSPACE
        } else null
        val radius = 1.6.dp.toPx()
        val margin = 6.dp.toPx()
        val tail = Offset(24.dp.toPx(), -10.dp.toPx())
        onDrawBehind {
            val t = phase.value
            if (overlay) {
                drawCircle(ink, radius, Offset(31.dp.toPx(), h - margin), alpha = .7f + .3f * sin(t * 6.2831855f))
                for (i in 0..3) {
                    val y = h * (.46f + i * .016f)
                    drawLine(ink, Offset(w - margin, y), Offset(w - margin, y + margin), radius, alpha = .6f + .4f * sin(t * 6.2831855f + i))
                }
            } else {
                for (i in 0..2) {
                    val u = (t + i * .37f) % 1f
                    val head = Offset(w * (1.14f - u * 1.4f), h * (.04f + i * .11f + u * .17f))
                    drawLine(ink, head, head + tail, radius, alpha = .65f)
                    drawCircle(palette.primary, radius, head, alpha = strength)
                }
                if (digits != null) drawIntoCanvas { canvas ->
                    for (i in 0..18) {
                        val y = ((t * (1 + i % 3) + i * .618f) % 1f) * h
                        canvas.nativeCanvas.drawText(if (i % 2 == 0) "1" else "0", w * i / 19f, y, digits)
                    }
                }
            }
        }
    })
}
