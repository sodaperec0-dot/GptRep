package ru.mesh.ios

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import kotlin.test.*

class ReMeshApiTest {
    private val token="a".repeat(43)
    @Test fun sameServerAndBearerNotQuery() = runTest {
        val http=HttpClient(MockEngine { req ->
            assertEquals("https://diktan.ru/v1/me",req.url.toString())
            assertEquals("Bearer $token",req.headers[HttpHeaders.Authorization])
            assertEquals(HttpMethod.Post,req.method)
            respond("""{"id":"0123456789ab","role":"member","plan":"pro"}""",HttpStatusCode.OK)
        })
        try { assertEquals("0123456789ab",ReMeshApi(http).me(token).str("id")) } finally { http.close() }
    }
    @Test fun walletUsesServerActionAndPromo() = runTest {
        val http=HttpClient(MockEngine { req ->
            assertEquals("/v1/social",req.url.encodedPath)
            val body=Json.parseToJsonElement((req.body as TextContent).text).jsonObject
            assertEquals("wallet_promo",body.str("action")); assertEquals("TEST",body.str("code"))
            respond("""{"test":true,"balance":50,"credited":true}""",HttpStatusCode.OK)
        })
        try { assertEquals("50",ReMeshApi(http).social(token,"wallet_promo",mapOf("code" to "TEST")).str("balance")) } finally { http.close() }
    }
    @Test fun rejectsInvalidCredentialsBeforeNetwork()=runTest {
        val http=HttpClient(MockEngine { error("Network must not be called") })
        try { assertFailsWith<IllegalArgumentException>{ ReMeshApi(http).me("wrong") } } finally { http.close() }
    }
}
