package ru.mesh.expressive.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class DiaryTransportPolicyTest {
    private val moscow = RegionConfig(1, "Москва", "Москва",
        "https://school.mos.ru", "https://dnevnik.mos.ru")

    @Test fun sendsCredentialsOnlyToSelectedHttpsEndpoints() {
        fun allowed(url: String) = RegionRegistry.canSendDiaryCredentials(url.toHttpUrl(), moscow)
        assertTrue(allowed("https://school.mos.ru/file"))
        assertTrue(allowed("https://dnevnik.mos.ru/file"))
        assertFalse(allowed("http://school.mos.ru/file"))
        assertFalse(allowed("https://school.mos.ru:8443/file"))
        assertFalse(allowed("https://education.admoblkaluga.ru/file"))
        assertFalse(allowed("https://school.mos.ru.example.org/file"))
    }

    @Test fun legacyCustomHostIsUpgradedAndUserInfoIsRejected() {
        assertEquals("https://school.example.org", RegionRegistry.normalizeBaseUrl("http://school.example.org"))
        assertNull(RegionRegistry.normalizeBaseUrl("https://name@school.example.org"))
    }
}
