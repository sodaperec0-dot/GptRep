package ru.mesh.expressive.ui.screens

internal const val VIP_CONTEXT_BYTES = 4096
internal const val VIP_QUESTION_BYTES = 3000
internal const val VIP_MAX_CHATS = 30
internal const val VIP_MAX_MESSAGES = 80
internal data class VipMessage(val role: String, val content: String, val diary: Boolean = false)
internal data class VipChat(val id: String, val title: String, val updated: Long, val messages: List<VipMessage>)

internal fun String.vipBytes(): Int = toByteArray(Charsets.UTF_8).size

/** Send only complete, recent pairs that fit the server's UTF-8 budget. */
internal fun vipContext(messages: List<VipMessage>, question: String, allowDiary: Boolean = false): List<VipMessage> {
    var remaining = VIP_CONTEXT_BYTES - question.trim().vipBytes()
    val out = mutableListOf<VipMessage>()
    for (pair in messages.chunked(2).takeLast(6).asReversed()) {
        if (pair.size != 2 || pair[0].role != "user" || pair[1].role != "assistant") break
        if (!allowDiary && pair.any { it.diary }) break
        val size = pair.sumOf { it.content.vipBytes() }
        if (size > remaining) break
        remaining -= size
        out.addAll(0, pair)
    }
    return out
}

internal fun vipAppend(chats: List<VipChat>, id: String, question: String, answer: String, now: Long, diary: Boolean = false): List<VipChat> {
    val old = chats.firstOrNull { it.id == id }
    val updated = VipChat(id, old?.title ?: question.trim().replace(Regex("\\s+"), " ").take(56), now,
        (old?.messages.orEmpty() + listOf(VipMessage("user", question, diary), VipMessage("assistant", answer, diary))).takeLast(VIP_MAX_MESSAGES))
    return (listOf(updated) + chats.filterNot { it.id == id }).take(VIP_MAX_CHATS)
}

internal const val VIP_PRO = "deepseek-v4-pro"
internal const val VIP_FLASH = "deepseek-flash"
internal fun vipModelLabel(model: String) = when(model) { VIP_PRO -> "DeepSeek V4 Pro"; VIP_FLASH -> "DeepSeek V4.1 Flash"; else -> model }
internal fun vipNumber(value: Int): String = java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("ru-RU")).format(value)
/** Rough UI-only estimate; the provider's usage determines the actual charge. */
internal fun vipEstimate(text: String): Int = (text.trim().codePointCount(0, text.trim().length) + 2) / 3

/** Record real local result, not a speculative success from the model. */
internal fun vipRecordAction(chats: List<VipChat>, id: String, result: String): List<VipChat> = chats.map { chat ->
    val last=chat.messages.lastOrNull()
    if(chat.id==id && last?.role=="assistant" && last.diary) chat.copy(messages=chat.messages.dropLast(1)+last.copy(content=last.content+"\n\nРезультат: "+result)) else chat
}
