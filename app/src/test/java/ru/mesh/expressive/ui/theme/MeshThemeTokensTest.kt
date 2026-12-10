package ru.mesh.expressive.ui.theme

import org.junit.Assert.*
import org.junit.Test

class MeshThemeTokensTest {
    @Test fun emptyUsesDefaults() { assertEquals(MeshThemeTokens(), MeshThemeTokens.parse("").getOrThrow()) }
    @Test fun acceptsSupportedTokens() {
        val t = MeshThemeTokens.parse(":root { --accent: #326AD2; --background: #F1F5FA; --surface: #FFFFFF; --card-radius: 24dp; --glass-opacity: 0.85; }").getOrThrow()
        assertEquals(0xFF326AD2L, t.accent)
        assertEquals(0xFFF1F5FAL, t.background)
        assertEquals(0xFFFFFFFFL, t.surface)
        assertEquals(24, t.cardRadius)
        assertEquals(0.85f, t.glassOpacity!!, 0.0001f)
    }
    @Test fun supportsReferenceGlass() { assertEquals(.65f, MeshThemeTokens.parse(":root { --glass-opacity: 0.65; }").getOrThrow().glassOpacity!!, .0001f) }
    @Test fun rejectsDuplicate() { assertTrue(MeshThemeTokens.parse(":root { --accent: #abcdef; --accent: #123456; }").isFailure) }
    @Test fun rejectsRemoteResources() { assertTrue(MeshThemeTokens.parse(":root { --background: url(https://example.com); }").isFailure) }
    @Test fun rejectsInvalidBounds() {
        assertTrue(MeshThemeTokens.parse(":root { --card-radius: 99dp; }").isFailure)
        assertTrue(MeshThemeTokens.parse(":root { --glass-opacity: NaN; }").isFailure)
        assertTrue(MeshThemeTokens.parse(":root { --glass-opacity: 0.4; }").isFailure)
    }
    @Test fun rejectsOtherSelectors() { assertTrue(MeshThemeTokens.parse("body { --accent: #ffffff; }").isFailure) }
    @Test fun rejectsOversizedInput() { assertTrue(MeshThemeTokens.parse(" ".repeat(4097)).isFailure) }
}
