package ru.mesh.expressive.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.browser.customtabs.CustomTabsIntent
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import ru.mesh.expressive.data.local.SessionManager
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.TimeUnit

class OAuthManager(
    private val sessionManager: SessionManager,
    okHttpClient: OkHttpClient? = null
) {
    private val gson = Gson()
    private val registerMutex = Mutex()
    private val refreshMutex = Mutex()

    private val defaultUserAgent: String by lazy {
        System.getProperty("http.agent")?.takeIf { it.isNotBlank() }
            ?: "Dalvik/2.1.0 (Linux; U; Android 14; Mobile)"
    }

    private val okHttpClient: OkHttpClient = okHttpClient ?: OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val original = chain.request()
            val req = original.newBuilder()
                .header("User-Agent", defaultUserAgent)
                .header("Accept-Language", "ru-RU,ru;q=0.9")
                .build()
            chain.proceed(req)
        }
        .build()

    companion object {
        const val REDIRECT_URI = "dnevnik-mes://oauth2redirect"
        const val REDIRECT_URI_PO = "diary-po://oauth2redirect"
        const val REGION_REDIRECT_URI = "dnevnik-mes://authRegionRedirect"
        const val REGION_OAUTH_REDIRECT_URI = "dnevnik-mes://oauth2redirect-region"
        const val AUTH_ENDPOINT = "https://login.mos.ru/sps/oauth/ae"
        const val TOKEN_ENDPOINT = "https://login.mos.ru/sps/oauth/te"
        const val REGISTER_ENDPOINT = "https://login.mos.ru/sps/oauth/register"
        const val MESH_AUTH_ENDPOINT = "https://school.mos.ru/v3/auth/sudir/auth"
        const val MESH_REFRESH_ENDPOINT = "https://school.mos.ru/v3/token/refresh"
        const val SCOPES = "birthday+contacts+openid+profile+snils+blitz_change_password+blitz_user_rights+blitz_qr_auth"
        const val SCOPES_PO = "birthday+contacts+openid+profile+snils+blitz_qr_auth"

        private const val INITIAL_ACCESS_TOKEN =
            "ZPw1bweVJlJAGrRzXRTjPpToF53DOWCr2c5hGSUJQZvuE9MtLEOuQXGSFAAmiT5NlAYyzTwUaWbsaXLg7s0Pvg"

        private const val SOFTWARE_STATEMENT =
            "eyJraWQiOiJkZWZhdWx0IiwidHlwIjoiSldUIiwiYmxpdHo6a2luZCI6IlNPRlRfU1RNIiwiYWxnIjoiUlMyNTYifQ.eyJncmFudF90eXBlcyI6WyJhdXRob3JpemF0aW9uX2NvZGUiLCJjbGllbnRfY3JlZGVudGlhbHMiLCJyZWZyZXNoX3Rva2VuIiwidXJuOmlldGY6cGFyYW1zOm9hdXRoOmdyYW50LXR5cGU6dG9rZW4tZXhjaGFuZ2UiXSwic2NvcGUiOiJiaXJ0aGRheSBibGl0el9jaGFuZ2VfcGFzc3dvcmQgYmxpdHpfcXJfYXV0aCBibGl0el91c2VyX3JpZ2h0cyBjb250YWN0cyBvcGVuaWQgcHJvZmlsZSBzbmlscyIsImp0aSI6ImZmZjkwZWQ1LTZiZGQtNDU3OC1hYTMyLTc3YzQ0NTIwY2YzNSIsInNvZnR3YXJlX2lkIjoiZG5ldm5pay1tZXMiLCJzb2Z0d2FyZV92ZXJzaW9uIjoiMyIsInJlc3BvbnNlX3R5cGVzIjpbImNvZGUiXSwiaWF0IjoxNzg1OTI1NTMwLCJpc3MiOiJodHRwczovL2xvZ2luLm1vcy5ydSIsInJlZGlyZWN0X3VyaXMiOlsiZG5ldm5pay1tZXM6LyJdLCJhdWQiOlsiZG5ldm5pay1tZXMiXX0.MdwxLwmvFsGHAYYrq7EVR-uiMy7w3-cVc4UXCi2dU1uQjSFucgvVju4hl_EXlFHKbj6WHn_RRIM9RTku2h7FXhr0SmEv1Dm47oDb3CPhtcipSjPdQ0xKLU1dymM_HTsAYHGtlwIFdUmsPnFE2BOHjQ6HOr6lzLJ0mk7WxRkZDqkYehxhhT2ZV3b9SplggJBP92UId6X1Ad2QpRLATiPEKqViRbd1coEpdD907jYOE0lMwJ8f2S5C2mAsUKdTZrqHR7rnPvm5LTlIN0yBd3d92jkUYmgHBSMwki8YQb7gb736iZv1XZf6eN2CQP1jNDsuQeggUaMx_jws1D7t1qRSJg"

        private const val INITIAL_ACCESS_TOKEN_PO =
            "0WiYJIAXFbFC7_Gf0FQKbP76zcSXiYEn1gZxwyymXUOYiQsk8E3BIlOf2f6tFKtcuh20MZ3Frh6Ik_E7IRNsGA"

        private const val SOFTWARE_STATEMENT_PO =
            "eyJ0eXAiOiJKV1QiLCJibGl0ejpraW5kIjoiU09GVF9TVE0iLCJhbGciOiJSUzI1NiJ9.eyJncmFudF90eXBlcyI6WyJhdXRob3JpemF0aW9uX2NvZGUiLCJjbGllbnRfY3JlZGVudGlhbHMiLCJyZWZyZXNoX3Rva2VuIl0sInNjb3BlIjoiYmlydGhkYXkgYmxpdHpfcXJfYXV0aCBjb250YWN0cyBvcGVuaWQgcHJvZmlsZSBzbmlscyIsImp0aSI6ImFhYTI1ZWU5LTM5YjAtNGExOC1hNGZjLTBlMjU4MjVhZGIwZCIsInNvZnR3YXJlX2lkIjoiZGlhcnktcG8iLCJzb2Z0d2FyZV92ZXJzaW9uIjoiMSIsInJlc3BvbnNlX3R5cGVzIjpbImNvZGUiXSwiaWF0IjoxNzIxMTI4MzU2LCJpc3MiOiJodHRwczovL2xvZ2luLm1vcy5ydSIsInJlZGlyZWN0X3VyaXMiOlsiZGlhcnktcG86LyJdLCJhdWQiOlsiZGlhcnktcG8iXX0.MjSC_9InwsAHJxPTELJyeAtgV0J_iC7JVGlYjjm-6DLokZRokyXR5hq1Bxf_e5RjeePbnYrxXpiqKZoPy0_-u-eolhUndJFakpoUy-rqE6QCia05Z5RLepvpiO2TGkNy8thUtbA0mf_IbFwIdjELbZLWEe5ipjT43TQOlI9Fh4zKBAQKxEP79pFy0Ljzqm67i17bO5QIUPw7aIE5n6D0ZoEHBMxa-nzYpuOE7eS0-rvlQvQ4vhHtSKvFBORW1XsPGCSupjcsKQtz0wMaIY-39ojK_NyqTN6lJs7F3TMQRZJGgTUGlzA9Az2opfsiifwIbS-luO-NEt83UPhwNE1Y1g"
    }

    private data class RegisterRequest(
        @SerializedName("software_id") val softwareId: String,
        @SerializedName("device_type") val deviceType: String,
        @SerializedName("software_statement") val softwareStatement: String
    )

    private data class RegisterResponse(
        @SerializedName("client_id") val clientId: String,
        @SerializedName("client_secret") val clientSecret: String,
        @SerializedName("registration_client_uri") val registrationClientUri: String?,
        @SerializedName("registration_access_token") val registrationAccessToken: String?
    )

    private data class MosTokenResponse(
        @SerializedName("access_token") val accessToken: String,
        @SerializedName("refresh_token") val refreshToken: String?,
        @SerializedName("expires_in") val expiresIn: Long?
    )

    private data class MeshAuthRequest(
        @SerializedName("user_authentication_for_mobile_request") val payload: MeshAuthPayload
    )

    private data class MeshAuthPayload(
        @SerializedName("mos_access_token") val mosAccessToken: String
    )

    private fun parseMeshAuthJson(json: String): Triple<String?, String?, String?> {
        return try {
            val root = com.google.gson.JsonParser.parseString(json).asJsonObject
            val nested = root.getAsJsonObject("user_authentication_for_mobile_response")
            val target = nested ?: root
            val token = target.get("mesh_access_token")?.takeIf { !it.isJsonNull }?.asString
                ?: target.get("token")?.takeIf { !it.isJsonNull }?.asString
                ?: target.get("access_token")?.takeIf { !it.isJsonNull }?.asString
            val refresh = target.get("mesh_refresh_token")?.takeIf { !it.isJsonNull }?.asString
                ?: target.get("refreshToken")?.takeIf { !it.isJsonNull }?.asString
                ?: target.get("refresh_token")?.takeIf { !it.isJsonNull }?.asString
            val profileId = target.get("profile_id")?.takeIf { !it.isJsonNull }?.asString
                ?: root.get("profile_id")?.takeIf { !it.isJsonNull }?.asString
            Triple(token, refresh, profileId)
        } catch (_: Exception) {
            Triple(null, null, null)
        }
    }

    suspend fun getOrRegisterClient(isCollege: Boolean = sessionManager.getActiveRegion().isCollege): Pair<String, String> = withContext(Dispatchers.IO) {
        registerMutex.withLock {
            val existingClientId = if (isCollege) sessionManager.oauthClientIdPo else sessionManager.oauthClientId
            val existingClientSecret = if (isCollege) sessionManager.oauthClientSecretPo else sessionManager.oauthClientSecret
            if (!existingClientId.isNullOrBlank() && !existingClientSecret.isNullOrBlank()) {
                return@withLock Pair(existingClientId, existingClientSecret)
            }

            val regBody = RegisterRequest(
                softwareId = if (isCollege) "diary-po" else "dnevnik-mes",
                deviceType = "mobile",
                softwareStatement = if (isCollege) SOFTWARE_STATEMENT_PO else SOFTWARE_STATEMENT
            )
            val initToken = if (isCollege) INITIAL_ACCESS_TOKEN_PO else INITIAL_ACCESS_TOKEN
            val jsonBody = gson.toJson(regBody).toRequestBody("application/json".toMediaType())
            val request = Request.Builder()
                .url(REGISTER_ENDPOINT)
                .post(jsonBody)
                .addHeader("Authorization", "Bearer $initToken")
                .addHeader("Content-Type", "application/json")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val respBody = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    throw IllegalStateException("Ошибка регистрации клиента OAuth: HTTP ${response.code} $respBody")
                }
                if (respBody.isBlank()) {
                    throw IllegalStateException("Пустой ответ от сервера регистрации")
                }
                val parsed = gson.fromJson(respBody, RegisterResponse::class.java)
                if (isCollege) {
                    sessionManager.oauthClientIdPo = parsed.clientId
                    sessionManager.oauthClientSecretPo = parsed.clientSecret
                } else {
                    sessionManager.oauthClientId = parsed.clientId
                    sessionManager.oauthClientSecret = parsed.clientSecret
                }

                Pair(parsed.clientId, parsed.clientSecret)
            }
        }
    }

    suspend fun buildAuthUrl(useEsia: Boolean = true): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val region = sessionManager.getActiveRegion()
            val state = UUID.randomUUID().toString()
            sessionManager.oauthState = state

            val authUrl = if (region.usesMosRuOAuth) {
                val isCollege = region.isCollege
                val (clientId, _) = getOrRegisterClient(isCollege)
                val codeVerifier = generateCodeVerifier()
                val codeChallenge = generateCodeChallenge(codeVerifier)
                sessionManager.oauthCodeVerifier = codeVerifier

                val scope = if (isCollege) "birthday contacts openid profile snils blitz_qr_auth"
                else "birthday contacts openid profile snils blitz_change_password blitz_user_rights blitz_qr_auth"
                val redirectUri = if (isCollege) REDIRECT_URI_PO else REDIRECT_URI

                Uri.parse(AUTH_ENDPOINT).buildUpon()
                    .appendQueryParameter("client_id", clientId)
                    .appendQueryParameter("response_type", "code")
                    .appendQueryParameter("scope", scope)
                    .appendQueryParameter("redirect_uri", redirectUri)
                    .appendQueryParameter("state", state)
                    .appendQueryParameter("code_challenge", codeChallenge)
                    .appendQueryParameter("code_challenge_method", "S256")
                    .build()
            } else {
                val authType = if (useEsia) "esia" else "kauth"
                val baseUrl = region.authBaseUrl.trimEnd('/')
                val scheme = region.deeplinkScheme.takeIf { it.isNotBlank() } ?: "dnevnik-mes"
                Uri.parse("$baseUrl/v3/auth/$authType/login").buildUpon()
                    .appendQueryParameter("redirect_url", "$scheme://authRegionRedirect")
                    .appendQueryParameter("state", state)
                    .build()
            }
            Result.success(authUrl)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun startAuthFlow(context: Context, useEsia: Boolean = true): Result<Unit> = withContext(Dispatchers.Main) {
        try {
            val authUrl = buildAuthUrl(useEsia).getOrElse { return@withContext Result.failure(it) }

            try {
                val customTabsIntent = CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .build()
                // Отдельный task нужен, чтобы на Xiaomi (MIUI/HyperOS) ResolverActivity
                // не терял первый deep link при возврате в singleTask MainActivity
                customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                customTabsIntent.launchUrl(context, authUrl)
            } catch (_: Exception) {
                // Fallback to standard browser Intent
                val browserIntent = Intent(Intent.ACTION_VIEW, authUrl).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(browserIntent)
            }

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun handleAuthRedirect(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val region = sessionManager.getActiveRegion()
            val expected = when {
                !region.usesMosRuOAuth -> AuthCallback.REGIONAL
                region.isCollege -> AuthCallback.COLLEGE
                else -> AuthCallback.MOSCOW
            }
            require(authCallback(uri) == expected) { "Ссылка возврата не соответствует выбранному способу входа" }
            val code = uri.getQueryParameter("code")
                ?: return@withContext Result.failure(IllegalArgumentException("Параметр 'code' отсутствует в ссылке возврата"))
            val returnedState = uri.getQueryParameter("state")
            val effectiveState = if (expected == AuthCallback.REGIONAL) {
                // Региональные серверы МЭШ могут не возвращать state в deep link authRegionRedirect,
                // но требуют параметр state в /v3/auth/token (иначе HTTP 499 request is invalid).
                val savedState = sessionManager.consumeRegionalOAuthSession()
                    ?: return@withContext Result.failure(IllegalStateException("Несовпадение параметра state (CSRF защита)"))
                returnedState?.takeIf { it.isNotBlank() } ?: savedState
            } else {
                if (!sessionManager.consumeOAuthState(returnedState)) {
                    return@withContext Result.failure(IllegalStateException("Несовпадение параметра state (CSRF защита)"))
                }
                returnedState ?: ""
            }

            if (expected == AuthCallback.REGIONAL) {
                val tokenUrl = Uri.parse("${region.apiSchoolUrl.trimEnd('/')}/v3/auth/token").buildUpon()
                    .appendQueryParameter("code", code)
                    .appendQueryParameter("state", effectiveState)
                    .build()
                    .toString()

                val req = Request.Builder()
                    .url(tokenUrl)
                    .get()
                    .build()

                val resp = okHttpClient.newCall(req).execute()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Ошибка авторизации региона (${region.shortName}): HTTP ${resp.code}"))
                }

                val respJson = resp.body?.string() ?: ""
                val (meshToken, meshRefreshToken, meshProfileId) = parseMeshAuthJson(respJson)
                if (meshToken.isNullOrBlank()) {
                    return@withContext Result.failure(IllegalStateException("Сервер региона не вернул токен"))
                }

                sessionManager.clearSessionIdentity(clearProfileId = true)
                sessionManager.authToken = meshToken
                if (!meshRefreshToken.isNullOrBlank()) {
                    sessionManager.meshRefreshToken = meshRefreshToken
                }
                if (!meshProfileId.isNullOrBlank()) {
                    sessionManager.profileId = meshProfileId
                }
                return@withContext Result.success(meshToken)
            }

            val codeVerifier = sessionManager.oauthCodeVerifier
                ?: return@withContext Result.failure(IllegalStateException("Параметр code_verifier отсутствует в сессии"))

            val isCollege = uri.scheme == "diary-po" || region.isCollege
            val (clientId, clientSecret) = getOrRegisterClient(isCollege)
            val effectiveRedirectUri = if (uri.scheme == "diary-po" || region.isCollege) REDIRECT_URI_PO else REDIRECT_URI

            // 1. Обмен кода авторизации на токен mos.ru
            val basicCredentials = Base64.encodeToString("$clientId:$clientSecret".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            val tokenRequestBody = FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", code)
                .add("redirect_uri", effectiveRedirectUri)
                .add("code_verifier", codeVerifier)
                .build()

            val tokenRequest = Request.Builder()
                .url(TOKEN_ENDPOINT)
                .post(tokenRequestBody)
                .addHeader("Authorization", "Basic $basicCredentials")
                .addHeader("Content-Type", "application/x-www-form-urlencoded")
                .build()

            val tokenResponse = okHttpClient.newCall(tokenRequest).execute()
            if (!tokenResponse.isSuccessful) {
                return@withContext Result.failure(IllegalStateException("Ошибка обмена кода mos.ru: HTTP ${tokenResponse.code}"))
            }

            val mosTokenJson = tokenResponse.body?.string() ?: ""
            val mosTokens = gson.fromJson(mosTokenJson, MosTokenResponse::class.java)
            sessionManager.mosAccessToken = mosTokens.accessToken
            sessionManager.mosRefreshToken = mosTokens.refreshToken

            // 2. Обмен токена mos.ru на JWT токен МЭШ (АУПД)
            val meshRequestBody = MeshAuthRequest(
                payload = MeshAuthPayload(mosAccessToken = mosTokens.accessToken)
            )
            val meshJsonBody = gson.toJson(meshRequestBody).toRequestBody("application/json".toMediaType())
            val meshRequest = Request.Builder()
                .url(MESH_AUTH_ENDPOINT)
                .post(meshJsonBody)
                .addHeader("Content-Type", "application/json")
                .build()

            val meshResponse = okHttpClient.newCall(meshRequest).execute()
            if (!meshResponse.isSuccessful) {
                return@withContext Result.failure(IllegalStateException("Ошибка авторизации в МЭШ: HTTP ${meshResponse.code}"))
            }

            val meshRespJson = meshResponse.body?.string() ?: ""
            val (meshToken, meshRefreshToken, meshProfileId) = parseMeshAuthJson(meshRespJson)
            if (meshToken.isNullOrBlank()) {
                return@withContext Result.failure(IllegalStateException("Сервер не вернул токен МЭШ"))
            }

            sessionManager.clearSessionIdentity(clearProfileId = true)
            sessionManager.oauthClientScopeIsCollege = isCollege
            sessionManager.authToken = meshToken
            if (!meshRefreshToken.isNullOrBlank()) {
                sessionManager.meshRefreshToken = meshRefreshToken
            }
            if (!meshProfileId.isNullOrBlank()) {
                sessionManager.profileId = meshProfileId
            }

            Result.success(meshToken)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshTokens(): Result<String> = withContext(Dispatchers.IO) {
        refreshMutex.withLock {
            try {
                val region = sessionManager.getActiveRegion()
                val refreshUrl = "${region.apiSchoolUrl.trimEnd('/')}/v3/token/refresh"

                // Попытка 1: Рефреш токена МЭШ / Моя школа напрямую по refresh_token
                val meshRefresh = sessionManager.meshRefreshToken
                if (!meshRefresh.isNullOrBlank()) {
                    val formBody = FormBody.Builder()
                        .add("refresh_token", meshRefresh)
                        .build()
                    val request = Request.Builder()
                        .url(refreshUrl)
                        .post(formBody)
                        .addHeader("Content-Type", "application/x-www-form-urlencoded")
                        .build()

                    okHttpClient.newCall(request).execute().use { response ->
                        val body = response.body?.string() ?: ""
                        if (response.isSuccessful) {
                            val (parsedToken, parsedRefresh, _) = parseMeshAuthJson(body)
                            if (!parsedToken.isNullOrBlank()) {
                                sessionManager.authToken = parsedToken
                                if (!parsedRefresh.isNullOrBlank()) {
                                    sessionManager.meshRefreshToken = parsedRefresh
                                }
                                return@withLock Result.success(parsedToken)
                            }
                        } else {
                            ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                                "TOKEN_REFRESH",
                                "v3/token/refresh -> HTTP ${response.code} ${body.take(160)}"
                            )
                            if (response.code == 400 || response.code == 401 || response.code == 403) {
                                // Не повторяем запросы с отозванным или протухшим refresh_token
                                sessionManager.meshRefreshToken = null
                            }
                        }
                    }
                }

                // Попытка 2: Рефреш токена mos.ru через refresh_token
                val mosRefresh = sessionManager.mosRefreshToken
                if (!mosRefresh.isNullOrBlank()) {
                    val clientOrder = listOf(
                        sessionManager.oauthClientScopeIsCollege,
                        !sessionManager.oauthClientScopeIsCollege
                    ).distinct()
                    var clearedByAuthRejection = false
                    for (clientIsCollege in clientOrder) {
                        val (clientId, clientSecret) = getOrRegisterClient(clientIsCollege)
                        val basicCredentials = Base64.encodeToString("$clientId:$clientSecret".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                        val tokenRequestBody = FormBody.Builder()
                            .add("grant_type", "refresh_token")
                            .add("refresh_token", mosRefresh)
                            .build()

                        val tokenRequest = Request.Builder()
                            .url(TOKEN_ENDPOINT)
                            .post(tokenRequestBody)
                            .addHeader("Authorization", "Basic $basicCredentials")
                            .addHeader("Content-Type", "application/x-www-form-urlencoded")
                            .build()

                        var shouldTryOtherClient = false
                        okHttpClient.newCall(tokenRequest).execute().use { tokenResponse ->
                            val mosTokenJson = tokenResponse.body?.string() ?: ""
                            if (tokenResponse.isSuccessful) {
                                val mosTokens = gson.fromJson(mosTokenJson, MosTokenResponse::class.java)
                                sessionManager.oauthClientScopeIsCollege = clientIsCollege
                                sessionManager.mosAccessToken = mosTokens.accessToken
                                if (!mosTokens.refreshToken.isNullOrBlank()) {
                                    sessionManager.mosRefreshToken = mosTokens.refreshToken
                                }

                                // Обмен обновленного токена mos.ru на токен МЭШ
                                val meshRequestBody = MeshAuthRequest(
                                    payload = MeshAuthPayload(mosAccessToken = mosTokens.accessToken)
                                )
                                val meshJsonBody = gson.toJson(meshRequestBody).toRequestBody("application/json".toMediaType())
                                val meshRequest = Request.Builder()
                                    .url(MESH_AUTH_ENDPOINT)
                                    .post(meshJsonBody)
                                    .addHeader("Content-Type", "application/json")
                                    .build()

                                okHttpClient.newCall(meshRequest).execute().use { meshResponse ->
                                    val meshRespJson = meshResponse.body?.string() ?: ""
                                    if (meshResponse.isSuccessful) {
                                        val (meshToken, meshRefreshToken, _) = parseMeshAuthJson(meshRespJson)
                                        if (!meshToken.isNullOrBlank()) {
                                            sessionManager.authToken = meshToken
                                            if (!meshRefreshToken.isNullOrBlank()) {
                                                sessionManager.meshRefreshToken = meshRefreshToken
                                            }
                                            return@withLock Result.success(meshToken)
                                        }
                                    } else {
                                        ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                                            "TOKEN_REFRESH",
                                            "v3/auth/sudir/auth -> HTTP ${meshResponse.code}"
                                        )
                                    }
                                }
                            } else {
                                ru.mesh.expressive.util.RegionDiagnosticsLog.log(
                                    "TOKEN_REFRESH",
                                    "oauth/te (po=$clientIsCollege) -> HTTP ${tokenResponse.code}"
                                )
                                if (mosTokenJson.contains("invalid_client", ignoreCase = true) ||
                                    mosTokenJson.contains("unauthorized_client", ignoreCase = true)
                                ) {
                                    if (clientIsCollege) {
                                        sessionManager.oauthClientIdPo = null
                                        sessionManager.oauthClientSecretPo = null
                                    } else {
                                        sessionManager.oauthClientId = null
                                        sessionManager.oauthClientSecret = null
                                    }
                                    shouldTryOtherClient = true
                                } else if (tokenResponse.code == 400 && mosTokenJson.contains("invalid_grant", ignoreCase = true)) {
                                    shouldTryOtherClient = true
                                    clearedByAuthRejection = true
                                } else if (tokenResponse.code == 400 || tokenResponse.code == 401 || tokenResponse.code == 403) {
                                    sessionManager.mosRefreshToken = null
                                    clearedByAuthRejection = true
                                }
                            }
                        }
                        if (!shouldTryOtherClient) break
                    }
                    if (clearedByAuthRejection) {
                        // Не спамим СУДИР повторно невалидным grant
                        sessionManager.mosRefreshToken = null
                    }
                }

                Result.failure(IllegalStateException("Не удалось обновить токен в фоне"))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun generateCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(hash, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }
}
