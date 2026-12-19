package ru.mesh.expressive.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.mesh.expressive.ui.screens.AccountTransferQrCodec

class SocialKeyFileStoreTest {
    private val sampleToken = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-AbCdE"
    private val sampleInvite = "https://diktan.ru/#$sampleToken"

    @Test
    fun encodeAndDecodeRoundtripEncryptsToken() {
        val payload = SocialKeyPayload(
            invite = sampleInvite,
            accountId = "usr_123456",
            label = "@soda",
            updatedAt = 1734620000000L,
        )
        val encoded = SocialKeyCodec.encode(payload)

        assertTrue(encoded.contains("\"schema\":\"remesh-key-v1\""))
        assertFalse("Raw token must never appear in plaintext", encoded.contains(sampleToken))

        val decoded = SocialKeyCodec.decode(encoded)
        assertEquals(sampleInvite, decoded.invite)
        assertEquals("usr_123456", decoded.accountId)
        assertEquals("@soda", decoded.label)
        assertEquals(1734620000000L, decoded.updatedAt)
    }

    @Test
    fun encodeUsesRandomIvEachTime() {
        val payload = SocialKeyPayload(invite = sampleInvite, label = "test")
        val first = SocialKeyCodec.encode(payload)
        val second = SocialKeyCodec.encode(payload)
        assertNotEquals(first, second)
        assertEquals(sampleInvite, SocialKeyCodec.decode(first).invite)
        assertEquals(sampleInvite, SocialKeyCodec.decode(second).invite)
    }

    @Test(expected = IllegalArgumentException::class)
    fun decodeRejectsTamperedCiphertext() {
        val encoded = SocialKeyCodec.encode(SocialKeyPayload(invite = sampleInvite))
        val idx = encoded.indexOf("\"cipher\":\"") + 10
        val flippedChar = if (encoded[idx] == 'A') 'B' else 'A'
        val tampered = encoded.substring(0, idx) + flippedChar + encoded.substring(idx + 1)
        SocialKeyCodec.decode(tampered)
    }

    @Test(expected = IllegalArgumentException::class)
    fun decodeRejectsUnknownSchema() {
        SocialKeyCodec.decode("""{"schema":"other-v1","iv":"AAAA","cipher":"BBBB"}""")
    }

    @Test
    fun accountTransferQrCodecRoundtripAndRejection() {
        val qrText = AccountTransferQrCodec.encode(sampleInvite)
        assertEquals("remesh:key:$sampleToken", qrText)
        assertEquals(sampleInvite, AccountTransferQrCodec.decodeToInvite(qrText))
        assertEquals(sampleInvite, AccountTransferQrCodec.decodeToInvite(sampleInvite))
        assertEquals(sampleInvite, AccountTransferQrCodec.decodeToInvite(sampleToken))
        assertNull(AccountTransferQrCodec.decodeToInvite("remesh:friend:abcdef123456"))
        assertNull(AccountTransferQrCodec.decodeToInvite("not-a-valid-key"))
    }
}
