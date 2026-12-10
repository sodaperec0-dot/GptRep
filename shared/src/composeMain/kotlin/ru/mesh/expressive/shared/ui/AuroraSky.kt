package ru.mesh.expressive.shared.ui

import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import ru.mesh.expressive.shared.AuroraFluid
import ru.mesh.expressive.shared.AuroraPrism

/** Same offline artwork on both platforms. Host decides whether continuous motion is allowed. */
@Composable
fun AuroraSky(preset: String, animated: Boolean, modifier: Modifier = Modifier) {
    val colors = remember(preset) { AuroraFluid.wallpaperPalette(preset).map { Color(it) } }
    val stars = remember { AuroraPrism.skyStars() }
    val phase = if (animated) rememberInfiniteTransition(label="auroraSky").animateFloat(
        initialValue=0f, targetValue=1f,
        animationSpec=infiniteRepeatable(tween(24_000,easing=EaseInOutSine),RepeatMode.Reverse),
        label="skyPhase"
    ) else null
    Box(modifier.clipToBounds().drawWithCache {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val r = maxOf(w,h)
        val base = Brush.verticalGradient(listOf(colors[0],colors[1],colors[0]))
        fun glow(x: Float,y: Float, radius: Float,color: Color, strength: Float): Brush =
            Brush.radialGradient(listOf(color.copy(alpha=strength),color.copy(alpha=strength*.38f),color.copy(alpha=0f)),Offset(x*w,y*h),radius)
        val purple = glow(.73f,.24f,r*.63f,colors[2],.80f)
        val teal = glow(.14f,.74f,r*.56f,colors[3],.72f)
        val bottom = glow(.9f,.96f,r*.46f,colors[2],.38f)
        val nebula = List(5) { i ->
            val k=i.toFloat()
            glow(.13f+k*.19f,.81f-k*.14f,r*(.27f+k*.015f),if(i%2==0) colors[2] else colors[3],.24f)
        }
        val vignette = Brush.radialGradient(listOf(Color.Transparent,Color.Transparent,colors[0].copy(alpha=.54f)),Offset(w*.5f,h*.48f),r*.75f)
        val ribbon = Brush.horizontalGradient(listOf(Color.Transparent,colors[2].copy(alpha=.28f),colors[3].copy(alpha=.32f),Color.Transparent))
        val ribbonLight = Brush.horizontalGradient(listOf(Color.Transparent,Color(0xFFE6DBFF).copy(alpha=.16f),colors[3].copy(alpha=.09f),Color.Transparent))
        val ribbons = List(4) { i ->
            val shift=(i*.105f)*h
            Path().apply {
                moveTo(-w*.26f,h*.45f+shift)
                cubicTo(w*.08f,h*.05f+shift,w*.41f,h*.07f+shift,w*.57f,h*.40f+shift)
                cubicTo(w*.77f,h*.77f+shift,w*.94f,h*.83f+shift,w*1.25f,h*.48f+shift)
            }
        }
        val starSize=(w/400f).coerceIn(.75f,2f)
        onDrawBehind {
            // Phase is read in draw, not in composition or the geometry cache.
            val t=phase?.value ?: .45f
            drawRect(base)
            val dx=w*(t-.5f)*.10f
            val dy=h*(t-.5f)*.07f
            translate(dx,-dy) { drawRect(purple,topLeft=Offset(-dx,dy),size=size) }
            translate(-dx,dy) { drawRect(teal,topLeft=Offset(dx,-dy),size=size) }
            drawRect(bottom)
            when(preset) {
                "space" -> {
                    translate(dx*.45f,dy*.4f) { nebula.forEach { drawRect(it,topLeft=Offset(-dx*.45f,-dy*.4f),size=size) } }
                    stars.forEachIndexed { index,star ->
                        val alpha=AuroraPrism.starOpacity(star,t)
                        val point=Offset(star.x*w,star.y*h)
                        val radius=(.48f+1.6f*star.brightness)*starSize
                        val tint=if(index%5==0) Color(0xFFB7DFFF) else if(index%7==0) Color(0xFFE2C9FF) else Color.White
                        if(star.twinkle && star.brightness>.45f) {
                            drawCircle(tint.copy(alpha=alpha*.11f),radius*3.4f,point)
                            drawLine(tint.copy(alpha=alpha*.32f),point-Offset(radius*2.7f,0f),point+Offset(radius*2.7f,0f),.65f*starSize)
                            drawLine(tint.copy(alpha=alpha*.32f),point-Offset(0f,radius*2.7f),point+Offset(0f,radius*2.7f),.65f*starSize)
                        }
                        drawCircle(tint.copy(alpha=alpha),radius,point)
                    }
                }
                "flow", "waves" -> {
                    val flow = if(preset=="flow") 1f else .7f
                    ribbons.forEachIndexed { index,path ->
                        val shift=dy*(if(index%2==0) 1f else -.65f)
                        translate(dx*.5f,shift) {
                            drawPath(path,ribbon,style=Stroke(width=w*(.23f-index*.025f)*flow))
                            drawPath(path,ribbonLight,style=Stroke(width=w*(.085f-index*.012f)*flow))
                            drawPath(path,ribbonLight,style=Stroke(width=w*.0025f))
                        }
                    }
                }
            }
            drawRect(vignette)
        }
    })
}
