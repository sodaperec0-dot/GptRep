package ru.mesh.expressive.ui.screens

import android.widget.TextView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.ext.latex.JLatexMathPlugin

@Composable
internal fun AiMarkdown(text: String) {
    val clipboard = LocalClipboardManager.current
    val blocks = remember(text) { Regex("(?s)```([^\n]*)\n(.*?)```").findAll(text).toList() }
    var start = 0
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        blocks.forEach { match ->
            if(match.range.first>start) MarkdownText(text.substring(start,match.range.first))
            Surface(shape=MaterialTheme.shapes.medium,color=MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Row {
                        Text(match.groupValues[1].ifBlank{"Код"},Modifier.weight(1f),style=MaterialTheme.typography.labelSmall)
                        TextButton(onClick={clipboard.setText(AnnotatedString(match.groupValues[2]))}){Text("Копировать код")}
                    }
                    Text(match.groupValues[2],Modifier.horizontalScroll(rememberScrollState()),fontFamily=FontFamily.Monospace)
                }
            }
            start=match.range.last+1
        }
        if(start<text.length) MarkdownText(text.substring(start))
    }
}

@Composable
private fun MarkdownText(text: String) {
    val ink=MaterialTheme.colorScheme.onSurface.toArgb()
    val size=MaterialTheme.typography.bodyLarge.fontSize.value
    AndroidView(modifier=Modifier.fillMaxWidth(),factory={context->
        TextView(context).apply { setTextIsSelectable(true); setTextSize(size) }
    },update={view->
        view.setTextColor(ink)
        val tagged = view.tag as? Pair<*, *>
        val markwon=(tagged?.takeIf { it.first==ink }?.second as? Markwon) ?: Markwon.builder(view.context)
            .usePlugin(TablePlugin.create(view.context))
            .usePlugin(MarkwonInlineParserPlugin.create())
            .usePlugin(JLatexMathPlugin.create(view.textSize) { builder -> builder.inlinesEnabled(true); builder.theme().textColor(ink) })
            .build().also {view.tag=ink to it}
        val normalized = Regex("""(?<![\\$])\$(?!\$)([^$\n]+)\$(?!\$)""").replace(text) {
            "\$\$" + it.groupValues[1] + "\$\$"
        }
        markwon.setMarkdown(view,normalized.replace("\\[","$$\n").replace("\\]","\n$$").replace("\\(","$$").replace("\\)","$$"))
    })
}
