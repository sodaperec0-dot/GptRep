package ru.mesh.expressive.data.model

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ReMeshModTest {

    @Test fun recognizesRemeshModExtensionCaseInsensitively() {
        assertTrue(ReMeshModParser.isRemeshModFileName("pomodoro.remeshmod"))
        assertTrue(ReMeshModParser.isRemeshModFileName("my.cool.MOD.REMESHMOD"))
        assertFalse(ReMeshModParser.isRemeshModFileName("mod.zip"))
        assertFalse(ReMeshModParser.isRemeshModFileName("mod.json"))
        assertFalse(ReMeshModParser.isRemeshModFileName(null))
    }

    @Test fun roundTripsSampleJsonMod() {
        val sample = ReMeshModParser.sampleFocusTrackerMod()
        val serialized = ReMeshModParser.toJsonString(sample)
        val parsed = ReMeshModParser.parse(serialized.toByteArray(StandardCharsets.UTF_8), "pomodoro.remeshmod")
        assertTrue(parsed is ModParseResult.Success)
        val mod = (parsed as ModParseResult.Success).mod
        assertEquals(sample.id, mod.id)
        assertEquals(sample.name, mod.name)
        assertEquals(sample.version, mod.version)
        assertEquals(sample.placement, mod.placement)
        assertEquals(sample.permissions, mod.permissions)
        assertTrue(mod.html.contains("clock"))
        assertTrue(mod.script.contains("remesh.storage"))
    }

    @Test fun parsesZipRemeshModPackage() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(
                """
                {
                  "id": "demo.zip.mod",
                  "name": "ZIP Mod",
                  "version": "2.1.0",
                  "author": "Tester",
                  "placement": "fullscreen_app",
                  "permissions": ["diary.read", "storage", "unknown.perm"],
                  "theme": { "accentHex": "#11816A", "cardRadiusDp": 24 }
                }
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("ui.html"))
            zos.write("<div id='app'>Hi</div>".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("script.js"))
            zos.write("document.getElementById('app').textContent = 'Ready';".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        val parsed = ReMeshModParser.parse(baos.toByteArray(), "demo.remeshmod")
        assertTrue(parsed is ModParseResult.Success)
        val mod = (parsed as ModParseResult.Success).mod
        assertEquals("demo.zip.mod", mod.id)
        assertEquals(ModPlacement.FULLSCREEN_APP, mod.placement)
        assertEquals(setOf(ModPermission.DIARY_READ, ModPermission.STORAGE), mod.permissions)
        assertEquals("<div id='app'>Hi</div>", mod.html)
        assertTrue(mod.script.contains("Ready"))
        assertEquals("#11816A", mod.themeOverride?.accentHex)
        assertEquals(24, mod.themeOverride?.cardRadiusDp)
    }

    @Test fun rejectsInvalidOrOversizedMods() {
        assertTrue(ReMeshModParser.parse(ByteArray(0)) is ModParseResult.Error)
        assertTrue(ReMeshModParser.parse(ByteArray(MAX_MOD_FILE_BYTES + 1)) is ModParseResult.Error)
        assertTrue(ReMeshModParser.parse("not json".toByteArray()) is ModParseResult.Error)

        val badId = """{"id":"../evil","name":"Bad","script":"alert(1)"}"""
        assertTrue(ReMeshModParser.parse(badId.toByteArray()) is ModParseResult.Error)

        val emptyCode = """{"id":"valid.id","name":"Empty"}"""
        assertTrue(ReMeshModParser.parse(emptyCode.toByteArray()) is ModParseResult.Error)
    }
}
