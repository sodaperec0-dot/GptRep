package ru.mesh.expressive.ui.components

import ru.mesh.expressive.ui.icons.ReMeshIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.mesh.expressive.ui.theme.ExpressiveCardShape

@Composable
fun ExpressiveEmptyState(
    title: String = "Здесь ничего нет",
    subtitle: String = "Данные пока отсутствуют или сервер не вернул записей",
    icon: ImageVector = ReMeshIcons.Inbox,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BookEmptyIllustration(icon)

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun BookEmptyIllustration(icon: ImageVector) {
    val cover = MaterialTheme.colorScheme.primary
    val mint = MaterialTheme.colorScheme.primaryContainer
    val cream = MaterialTheme.colorScheme.secondaryContainer
    Box(Modifier.size(width = 112.dp, height = 76.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawOval(mint.copy(alpha = .42f), topLeft = Offset(w * .08f, 0f),
                size = androidx.compose.ui.geometry.Size(w * .84f, h * .94f))
            fun page(right: Boolean, padding: Float): Path {
                val edge = if (right) .86f - padding else .14f + padding
                val control = if (right) .70f else .30f
                return Path().apply {
                    moveTo(w * .5f, h * .33f)
                    quadraticBezierTo(w * control, h * (.10f + padding), w * edge, h * (.25f + padding))
                    lineTo(w * edge, h * (.83f - padding))
                    quadraticBezierTo(w * control, h * (.70f - padding), w * .5f, h * (.88f - padding))
                    close()
                }
            }
            drawPath(page(false, 0f), cover)
            drawPath(page(true, 0f), cover)
            drawPath(page(false, .045f), cream)
            drawPath(page(true, .045f), mint)
            listOf(.42f, .52f, .62f).forEach { y ->
                drawLine(cover.copy(alpha = .34f), Offset(w * .25f, h * y), Offset(w * .43f, h * (y + .04f)), 1.5.dp.toPx())
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp).size(30.dp)
                .clip(CircleShape).background(cover),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(17.dp))
        }
    }
}
