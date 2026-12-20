package ru.mesh.expressive.data.model

import java.io.File
import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.ui.components.isNativeCyber
import ru.mesh.expressive.ui.components.resolveActiveModBackdropLayer
import ru.mesh.expressive.ui.components.resolveActiveModOverlayLayer

class OfficialModPackagesTest {
    @Test fun bundledPackagesKeepSettingsAndSelectExpectedLayers() {
        val root = listOf(File("../mods"), File("mods")).first { it.isDirectory }
        val keys = mapOf(
            "gaming-cyber-hud" to setOf("cyber_decor", "cyber_bg", "hud_preset", "cyber_intensity", "lighting_filter"),
            "winter-frost" to setOf("snow_caps", "winter_bg", "frost_fog", "frost_intensity", "lighting_filter")
        )
        for ((id, expected) in keys) {
            val file = File(root, "$id.remeshmod")
            val result = ReMeshModParser.parse(file.readBytes(), file.name)
            assertTrue((result as? ModParseResult.Error)?.message ?: id, result is ModParseResult.Success)
            val mod = (result as ModParseResult.Success).mod
            assertEquals(id, mod.id)
            assertEquals(expected, mod.settingsItems.map { it.key }.toSet())
            val installed = listOf(InstalledReMeshMod(mod, enabled = true, installedAtMillis = 1L))
            val bg = resolveActiveModBackdropLayer(installed, false) { _, _ -> null }
            val fg = resolveActiveModOverlayLayer(installed)
            if (id == "gaming-cyber-hud") {
                assertTrue(bg?.isNativeCyber == true)
                assertTrue(fg?.isNativeCyber == true)
                assertNull(resolveActiveModBackdropLayer(installed, true) { _, _ -> null })
                assertNull(resolveActiveModBackdropLayer(installed, false) { _, _ -> "false" })
            } else {
                assertNull(bg)
                assertNull(fg)
            }
        }
    }
}
