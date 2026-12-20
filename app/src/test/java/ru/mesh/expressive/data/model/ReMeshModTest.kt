package ru.mesh.expressive.data.model

import org.junit.Assert.*
import org.junit.Test
import ru.mesh.expressive.data.remote.GitHubModsCatalog
import ru.mesh.expressive.ui.components.resolveActiveModBackdropLayer
import ru.mesh.expressive.ui.components.resolveActiveModOverlayLayer
import ru.mesh.expressive.ui.components.resolveActiveModSkin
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

    @Test fun parsesAndRoundTripsSdkV4SkinLayersSlotsAndComponentShaders() {
        val raw = """
            {
              "id": "aurora.universal.v4",
              "name": "Universal v4 Mod",
              "version": "4.0.0",
              "placement": "schedule_top",
              "slots": ["dashboard_top", "schedule_top", "homework_top", "marks_top", "unknown_slot"],
              "permissions": ["theme.override", "shader.effect", "settings.ui"],
              "backdropHtml": "<canvas id='bg'></canvas>",
              "backdropOnlyWhenNoWallpaper": false,
              "backdropKey": "show_bg",
              "overlayHtml": "<div id='ov'></div>",
              "skin": {
                "topBar": { "containerHex": "#101820", "contentHex": "#f4f6f8", "alpha": 0.85, "radiusDp": 16, "borderHex": "#33ffffff", "borderWidthDp": 1.5 },
                "dock": { "containerHex": "#111927", "activeHex": "#7dd3fc", "inactiveHex": "#94a3b8", "lensHex": "#223344", "alpha": 0.9, "radiusDp": 28, "borderHex": "#447dd3fc", "borderWidthDp": 1.0 },
                "card": { "containerHex": "#182230", "featuredContainerHex": "#1e3a5f", "contentHex": "#f8fafc", "borderHex": "#38bdf8", "borderWidthDp": 1.2, "radiusDp": 22, "alpha": 0.88, "elevationDp": 6.0 },
                "button": { "containerHex": "#0ea5e9", "contentHex": "#082f49", "borderHex": "#bae6fd", "borderWidthDp": 1.0, "radiusDp": 14 },
                "typography": { "fontScaleMultiplier": 1.45, "letterSpacingDelta": 0.4, "boldHeadings": true }
              },
              "shader": {
                "cardAgsl": "uniform shader content; half4 main(float2 p){ return content.eval(p); }",
                "dockAgsl": "uniform shader content; half4 main(float2 p){ return content.eval(p); }",
                "topBarAgsl": "uniform shader content; half4 main(float2 p){ return content.eval(p); }",
                "intensityKey": "fx_power",
                "defaultIntensity": 0.65
              }
            }
        """.trimIndent()

        val parsed = ReMeshModParser.parse(raw.toByteArray(StandardCharsets.UTF_8), "universal.remeshmod")
        assertTrue(parsed is ModParseResult.Success)
        val mod = (parsed as ModParseResult.Success).mod
        assertEquals(ModPlacement.SCHEDULE_TOP, mod.placement)
        assertEquals(
            setOf(ModSlot.DASHBOARD_TOP, ModSlot.SCHEDULE_TOP, ModSlot.HOMEWORK_TOP, ModSlot.MARKS_TOP),
            mod.slots
        )
        assertTrue(mod.targetsSlot(ModSlot.DASHBOARD_TOP))
        assertTrue(mod.targetsSlot(ModSlot.MARKS_TOP))
        assertFalse(mod.targetsSlot(ModSlot.DASHBOARD_CARD))
        assertEquals("<canvas id='bg'></canvas>", mod.backdropHtml)
        assertFalse(mod.backdropOnlyWhenNoWallpaper)
        assertEquals("show_bg", mod.backdropKey)
        assertEquals("<div id='ov'></div>", mod.overlayHtml)
        // fontScaleMultiplier safely clamped to 0.85..1.25
        assertEquals(1.25f, mod.skin?.typography?.fontScaleMultiplier ?: 0f, 0.001f)
        assertEquals(0.4f, mod.skin?.typography?.letterSpacingDelta ?: 0f, 0.001f)
        assertEquals(true, mod.skin?.typography?.boldHeadings)
        assertEquals("#101820", mod.skin?.topBar?.containerHex)
        assertEquals("#F4F6F8", mod.skin?.topBar?.contentHex)
        assertEquals("#7DD3FC", mod.skin?.dock?.activeHex)
        assertEquals("#223344", mod.skin?.dock?.lensHex)
        assertEquals("#1E3A5F", mod.skin?.card?.featuredContainerHex)
        assertEquals("#0EA5E9", mod.skin?.button?.containerHex)
        assertTrue(mod.shader?.cardAgsl?.contains("content.eval") == true)
        assertTrue(mod.shader?.dockAgsl?.contains("content.eval") == true)
        assertTrue(mod.shader?.topBarAgsl?.contains("content.eval") == true)

        val serialized = ReMeshModParser.toJsonString(mod)
        assertTrue(serialized.contains("\"remeshmod-v4\""))
        val roundTrip = ReMeshModParser.parse(serialized.toByteArray(StandardCharsets.UTF_8))
        assertTrue(roundTrip is ModParseResult.Success)
        val rtMod = (roundTrip as ModParseResult.Success).mod
        assertEquals(mod.skin, rtMod.skin)
        assertEquals(mod.backdropHtml, rtMod.backdropHtml)
        assertEquals(mod.backdropOnlyWhenNoWallpaper, rtMod.backdropOnlyWhenNoWallpaper)
        assertEquals(mod.backdropKey, rtMod.backdropKey)
        assertEquals(mod.overlayHtml, rtMod.overlayHtml)
        assertEquals(mod.slots, rtMod.slots)
        assertEquals(mod.shader, rtMod.shader)
    }

    @Test fun parsesZipSdkV4FilesAndResolvesActiveSkinAndLayers() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(
                """
                {
                  "id": "zip.sdk.v4",
                  "name": "Zip v4",
                  "permissions": ["theme.override", "shader.effect"],
                  "backdropKey": "bg_on",
                  "skin": { "card": { "radiusDp": 26, "containerHex": "#123456" } }
                }
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("backdrop.html"))
            zos.write("<canvas id='aurora'></canvas>".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("overlay.html"))
            zos.write("<canvas id='snow'></canvas>".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("card.agsl"))
            zos.write("uniform shader content; half4 main(float2 p){ return content.eval(p); }".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("dock.agsl"))
            zos.write("uniform shader content; half4 main(float2 p){ return content.eval(p); }".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("topbar.agsl"))
            zos.write("uniform shader content; half4 main(float2 p){ return content.eval(p); }".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }
        val parsed = ReMeshModParser.parse(baos.toByteArray(), "zipv4.remeshmod")
        assertTrue(parsed is ModParseResult.Success)
        val modA = (parsed as ModParseResult.Success).mod
        assertEquals("<canvas id='aurora'></canvas>", modA.backdropHtml)
        assertEquals("<canvas id='snow'></canvas>", modA.overlayHtml)
        assertTrue(modA.shader?.cardAgsl?.isNotEmpty() == true)
        assertTrue(modA.shader?.dockAgsl?.isNotEmpty() == true)
        assertTrue(modA.shader?.topBarAgsl?.isNotEmpty() == true)

        val modB = ReMeshModPackage(
            id = "zip.override",
            name = "Override",
            version = "1.0.0",
            author = "Tester",
            description = "",
            placement = ModPlacement.THEME_OVERRIDE,
            permissions = setOf(ModPermission.THEME_OVERRIDE),
            skin = ReMeshModSkin(
                card = ModCardSkin(containerHex = "#654321"),
                dock = ModDockSkin(lensHex = "#ABCDEF")
            )
        )
        val installed = listOf(
            InstalledReMeshMod(modA, enabled = true, installedAtMillis = 1L),
            InstalledReMeshMod(modB, enabled = true, installedAtMillis = 2L)
        )
        val resolved = resolveActiveModSkin(installed) { _, _ -> null }
        assertNotNull(resolved)
        // modB overrides card.containerHex while preserving modA's card.radiusDp and shaders
        assertEquals("#654321", resolved?.card?.containerHex)
        assertEquals(26, resolved?.card?.radiusDp)
        assertEquals("#ABCDEF", resolved?.dock?.lensHex)
        assertEquals("zip.sdk.v4", resolved?.cardAgsl?.modId)
        assertEquals("zip.sdk.v4", resolved?.dockAgsl?.modId)
        assertEquals("zip.sdk.v4", resolved?.topBarAgsl?.modId)
        // Pre-parsed skin objects are materialized once on ActiveModSkin
        assertNotNull(resolved?.resolvedCard?.containerColor)
        assertNotNull(resolved?.resolvedCard?.shape)
        assertNotNull(resolved?.resolvedDock?.lensColor)

        // Backdrop respects wallpaper default and backdropKey toggle
        assertNotNull(resolveActiveModBackdropLayer(installed, hasWallpaper = false) { _, _ -> "true" })
        assertNull(resolveActiveModBackdropLayer(installed, hasWallpaper = true) { _, _ -> "true" })
        assertNull(resolveActiveModBackdropLayer(installed, hasWallpaper = false) { _, _ -> "false" })
        assertNotNull(resolveActiveModOverlayLayer(installed))

        // Disabling restores null skin & layers
        val off = installed.map { it.copy(enabled = false) }
        assertNull(resolveActiveModSkin(off) { _, _ -> null })
        assertNull(resolveActiveModBackdropLayer(off, hasWallpaper = false) { _, _ -> "true" })
        assertNull(resolveActiveModOverlayLayer(off))
    }

    @Test fun clampsTypographyScaleFloorAndChecksEmptySkinRejection() {
        val raw = """
            {
              "id": "typo.floor",
              "name": "Typo Floor",
              "permissions": ["theme.override"],
              "skin": {
                "typography": { "fontScaleMultiplier": 0.4, "letterSpacingDelta": -9.0, "boldHeadings": false }
              }
            }
        """.trimIndent()
        val parsed = ReMeshModParser.parse(raw.toByteArray(StandardCharsets.UTF_8))
        assertTrue(parsed is ModParseResult.Success)
        val ty = (parsed as ModParseResult.Success).mod.skin?.typography
        assertEquals(0.85f, ty?.fontScaleMultiplier ?: 0f, 0.001f)
        assertEquals(-2f, ty?.letterSpacingDelta ?: 0f, 0.001f)
        assertEquals(false, ty?.boldHeadings)

        val emptySkin = """{"id":"empty.skin","name":"Empty Skin","skin":{}}"""
        assertTrue(ReMeshModParser.parse(emptySkin.toByteArray(StandardCharsets.UTF_8)) is ModParseResult.Error)

        val legacyPlacement = ReMeshModPackage(
            id = "legacy.card",
            name = "Legacy",
            version = "1.0.0",
            author = "A",
            description = "",
            placement = ModPlacement.DASHBOARD_CARD,
            permissions = emptySet(),
            html = "<div>ok</div>"
        )
        assertTrue(legacyPlacement.targetsSlot(ModSlot.DASHBOARD_CARD))
        assertFalse(legacyPlacement.targetsSlot(ModSlot.DASHBOARD_TOP))
        assertTrue(ReMeshModParser.toJsonString(legacyPlacement).contains("\"remeshmod-v2\""))
    }
}
