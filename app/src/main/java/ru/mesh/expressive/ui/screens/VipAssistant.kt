package ru.mesh.expressive.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import ru.mesh.expressive.data.local.SessionManager
import java.util.Locale
import java.util.concurrent.TimeUnit

private val vipClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .retryOnConnectionFailure(false).callTimeout(70, TimeUnit.SECONDS).build()

@Composable
internal fun VipAssistant(session: SessionManager, initial: String, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var invite by remember { mutableStateOf(session.vipInvite) }
    val url = invite.trim().toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.encodedPath == "/" && it.query == null && it.username.isEmpty() && it.password.isEmpty() &&
            it.fragment.orEmpty().matches(Regex("[A-Za-z0-9_-]{43}"))
    }
    var question by remember { mutableStateOf(initial.take(6000)) }
    var answer by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var speaker by remember { mutableStateOf<TextToSpeech?>(null) }
    var ready by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val tts = TextToSpeech(context.applicationContext) { status -> ready = status == TextToSpeech.SUCCESS }
        speaker = tts
        onDispose { tts.stop(); tts.shutdown() }
    }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()?.let { question = it.take(6000) }
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("ReMesh VIP · бета") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (url == null) Text("Вставьте личную ссылку-приглашение, полученную от владельца ReMesh.")
            OutlinedTextField(invite, { invite = it.trim() }, enabled = !busy, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), label = { Text("Приглашение") })
            if (url != null) Text("Текст вопроса получит сервер ${url.host}, затем DeepSeek.")
            OutlinedTextField(question, { question = it.take(6000) }, label = { Text("Условие или вопрос") },
                enabled = !busy, minLines = 2, maxLines = 6)
            TextButton(enabled = !busy, onClick = {
                try {
                    voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU"))
                } catch (_: android.content.ActivityNotFoundException) { message = "На устройстве нет службы диктовки." }
            }) { Text("Продиктовать вопрос") }
            if (busy) LinearProgressIndicator()
            if (message.isNotBlank()) Text(message)
            if (answer.isNotBlank()) {
                Text(answer)
                TextButton(enabled = ready, onClick = {
                    val tts = speaker ?: return@TextButton
                    if (tts.isSpeaking) tts.stop() else if (tts.setLanguage(Locale.forLanguageTag("ru-RU")) >= 0) {
                        tts.stop()
                        answer.chunked(TextToSpeech.getMaxSpeechInputLength()).forEachIndexed { index, part ->
                            tts.speak(part, TextToSpeech.QUEUE_ADD, null, "vip-$index")
                        }
                    } else message = "Русский голос недоступен на устройстве."
                }) { Text("Прочитать / остановить") }
            }
        }
    }, confirmButton = {
        TextButton(enabled = url != null && question.isNotBlank() && !busy, onClick = {
            val origin = url ?: return@TextButton
            busy = true
            answer = ""
            message = ""
            val request = Request.Builder().url(origin.newBuilder().fragment(null).addPathSegments("v1/assist").build())
                .header("Authorization", "Bearer ${origin.fragment}")
                .post(JSONObject().put("question", question.trim()).toString().toRequestBody("application/json".toMediaType())).build()
            scope.launch {
                try {
                    answer = withContext(Dispatchers.IO) {
                        vipClient.newCall(request).execute().use { result ->
                            check(result.isSuccessful) { when (result.code) {
                                403 -> "Приглашение недействительно или истекло."
                                429 -> "Дневной лимит исчерпан."
                                else -> "Сервис временно недоступен (HTTP ${result.code})."
                            } }
                            JSONObject(result.body!!.string()).getString("answer")
                        }
                    }
                    session.vipInvite = invite
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { message = e.localizedMessage ?: "Не удалось получить ответ." }
                finally { busy = false }
            }
        }) { Text("Спросить") }
    }, dismissButton = { TextButton(onClick = dismiss) { Text("Закрыть") } })
}
