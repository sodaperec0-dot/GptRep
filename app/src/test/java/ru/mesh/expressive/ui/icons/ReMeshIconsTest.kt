package ru.mesh.expressive.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReMeshIconsTest {
    @Test
    fun everySymbolBuildsAndUsesTheSameCanvas() {
        val symbols = ReMeshIcons.javaClass.methods.filter { it.returnType == ImageVector::class.java }
        assertTrue(symbols.size > 100)
        val icons = symbols.map { it.invoke(ReMeshIcons) as ImageVector }
        assertEquals(icons.size, icons.map { it.name }.distinct().size)
        icons.forEach {
            assertEquals(24f, it.viewportWidth, 0f)
            assertEquals(24f, it.viewportHeight, 0f)
        }
    }
}
