package ru.mesh.expressive.data.model

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.remote.GitHubModsCatalog
import ru.mesh.expressive.ui.components.resolveModAppearance
import ru.mesh.expressive.ui.theme.UiCustomization
import ru.mesh.expressive.ui.theme.UiOption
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

    @Test fun roundTripsEcoAndShaderModsAndAppliesAppearanceNonDestructively() {
        val eco = ReMeshModParser.sampleEcoModeMod()
        val ecoParsed = ReMeshModParser.parse(ReMeshModParser.toJsonString(eco).toByteArray(StandardCharsets.UTF_8))
        assertTrue(ecoParsed is ModParseResult.Success)
        val ecoMod = (ecoParsed as ModParseResult.Success).mod
        assertTrue(ecoMod.themeOverride?.disableGlass == true)
        assertTrue(ecoMod.themeOverride?.disableAnimations == true)
        assertEquals(2, ecoMod.settingsItems.size)

        val warm = ReMeshModParser.sampleWarmShaderMod()
        val warmParsed = ReMeshModParser.parse(ReMeshModParser.toJsonString(warm).toByteArray(StandardCharsets.UTF_8))
        assertTrue(warmParsed is ModParseResult.Success)
        val warmMod = (warmParsed as ModParseResult.Success).mod
        assertTrue(warmMod.shader?.agsl?.contains("uniform shader content") == true)

        val installed = listOf(
            InstalledReMeshMod(ecoMod, enabled = true, installedAtMillis = 1L),
            InstalledReMeshMod(warmMod, enabled = true, installedAtMillis = 2L)
        )
        val resolved = resolveModAppearance(
            baseCustomization = UiCustomization(),
            baseGlassEnabled = true,
            baseGlassOpacity = 0.72f,
            baseSpringPhysics = true,
            baseCss = "",
            installedMods = installed,
            readModStorage = { modId, key ->
                when {
                    modId == ecoMod.id && key == "eco_density" -> "1"
                    modId == warmMod.id && key == "warm_intensity" -> "0.80"
                    else -> null
                }
            }
        )
        assertFalse(resolved.glassEnabled)
        assertFalse(resolved.springPhysicsEnabled)
        assertEquals(3, resolved.customization[UiOption.TRANSITION_STYLE])
        assertEquals(1, resolved.customization[UiOption.GLASS_QUALITY])
        assertEquals(1, resolved.customization[UiOption.DENSITY])
        assertNotNull(resolved.activeShader)
        assertEquals(0.80f, resolved.activeShader!!.intensity, 0.001f)

        // Disabling mods restores original user appearance completely.
        val disabled = resolveModAppearance(
            baseCustomization = UiCustomization(),
            baseGlassEnabled = true,
            baseGlassOpacity = 0.72f,
            baseSpringPhysics = true,
            baseCss = "",
            installedMods = installed.map { it.copy(enabled = false) },
            readModStorage = { _, _ -> null }
        )
        assertTrue(disabled.glassEnabled)
        assertTrue(disabled.springPhysicsEnabled)
        assertEquals(0, disabled.customization[UiOption.TRANSITION_STYLE])
        assertNull(disabled.activeShader)
    }

    @Test fun parsesZipRemeshModPackageWithShader() {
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
                  "permissions": ["diary.read", "storage", "shader.effect", "unknown.perm"],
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
            zos.putNextEntry(ZipEntry("shader.agsl"))
            zos.write("uniform shader content; half4 main(float2 p){ return content.eval(p); }".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        val parsed = ReMeshModParser.parse(baos.toByteArray(), "demo.remeshmod")
        assertTrue(parsed is ModParseResult.Success)
        val mod = (parsed as ModParseResult.Success).mod
        assertEquals("demo.zip.mod", mod.id)
        assertEquals(ModPlacement.FULLSCREEN_APP, mod.placement)
        assertEquals(setOf(ModPermission.DIARY_READ, ModPermission.STORAGE, ModPermission.SHADER_EFFECT), mod.permissions)
        assertEquals("<div id='app'>Hi</div>", mod.html)
        assertTrue(mod.script.contains("Ready"))
        assertTrue(mod.shader?.agsl?.contains("content.eval") == true)
        assertEquals("#11816A", mod.themeOverride?.accentHex)
        assertEquals(24, mod.themeOverride?.cardRadiusDp)
    }

    @Test fun parsesGitHubCatalogIndexAndEnforcesHttps() {
        assertEquals(
            "https://raw.githubusercontent.com/user/repo/mods-catalog/index.json",
            GitHubModsCatalog.resolveIndexUrl("user/repo")
        )
        assertEquals(
            "https://raw.githubusercontent.com/user/repo/main/index.json",
            GitHubModsCatalog.resolveIndexUrl("user/repo", "main")
        )
        assertEquals(
            "https://example.com/mods/index.json",
            GitHubModsCatalog.resolveIndexUrl("https://example.com/mods/index.json")
        )

        assertTrue(GitHubModsCatalog.builtInStarterCatalog().isEmpty())
        val emptyIndex = GitHubModsCatalog.sampleIndexJson("sodaperec0-dot/GptRep", "mods-catalog")
        assertTrue(GitHubModsCatalog.parseIndexJson(emptyIndex).isEmpty())

        val populated = GitHubModsCatalog.serializeIndexJson(
            listOf(
                ru.mesh.expressive.data.remote.CatalogModEntry(
                    id = "remesh.test.mod",
                    name = "Test Mod",
                    version = "1.0.0",
                    author = "Author",
                    description = "Desc",
                    category = "Сообщество",
                    placement = ModPlacement.DASHBOARD_CARD,
                    permissions = setOf(ModPermission.STORAGE),
                    downloadUrl = "https://raw.githubusercontent.com/sodaperec0-dot/GptRep/mods-catalog/mods/remesh.test.mod.remeshmod",
                    sha256 = "a".repeat(64)
                )
            )
        )
        val parsed = GitHubModsCatalog.parseIndexJson(populated)
        assertEquals(1, parsed.size)
        assertTrue(parsed.all { it.downloadUrl?.startsWith("https://") == true })
        assertTrue(parsed.all { it.sha256?.length == 64 })

        val insecure = """{"mods":[{"id":"bad","name":"HTTP","downloadUrl":"http://evil.example/a.remeshmod"}]}"""
        assertTrue(GitHubModsCatalog.parseIndexJson(insecure).isEmpty())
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

    @Test fun parsesAndRoundTripsModDecorSdkV3() {
        val raw = """
            {
              "id": "winter-frost",
              "name": "Winter Frost",
              "permissions": ["theme.override", "shader.effect"],
              "decor": {
                "topCapStyle": "snow",
                "topCapColorHex": "#FFFFFF",
                "cornerPattern": "frost",
                "wipeable": true,
                "randomizePerSession": true,
                "screenBorderPattern": "frost_lace",
                "topLightsHex": ["#FFE08A", "#9BE8FF"],
                "intensityKey": "frost_intensity",
                "enabledKey": "snow_caps",
                "defaultIntensity": 0.72
              }
            }
        """.trimIndent()
        val parsed = ReMeshModParser.parse(raw.toByteArray())
        assertTrue(parsed is ModParseResult.Success)
        val mod = (parsed as ModParseResult.Success).mod
        assertNotNull(mod.decor)
        assertEquals("snow", mod.decor?.topCapStyle)
        assertEquals("frost", mod.decor?.cornerPattern)
        assertEquals("frost_lace", mod.decor?.screenBorderPattern)
        assertTrue(mod.decor?.wipeable == true)
        assertEquals(2, mod.decor?.topLightsHex?.size)

        val roundTrip = ReMeshModParser.parse(ReMeshModParser.toJsonString(mod).toByteArray())
        assertTrue(roundTrip is ModParseResult.Success)
        assertEquals(mod.decor, (roundTrip as ModParseResult.Success).mod.decor)
    }
}
