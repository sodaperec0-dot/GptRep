package ru.mesh.expressive.ui.screens

import org.junit.Assert.*
import org.junit.Test

class VipChatHistoryTest {
    private fun pair(text: String) = listOf(VipMessage("user",text),VipMessage("assistant",text))
    @Test fun recentPairsRemainInChronologicalOrder() {
        val all = (1..8).flatMap { pair("$it") }
        assertEquals(all.takeLast(12),vipContext(all,"новый вопрос"))
    }
    @Test fun russianUsesUtf8BytesNotCharacters() {
        assertEquals(2,"я".vipBytes())
        val all=pair("я".repeat(800))+pair("новый")
        val kept=vipContext(all,"я".repeat(1400))
        assertEquals(pair("новый"),kept)
        assertTrue(kept.sumOf { it.content.vipBytes() } + "я".repeat(1400).vipBytes() <= VIP_CONTEXT_BYTES)
    }
    @Test fun oversizedRecentPairIsNotPartiallyIncluded() { assertTrue(vipContext(pair("я".repeat(2000)),"вопрос").isEmpty()) }
    @Test fun appendPreservesSeparateChatsAndOrder() {
        val old=vipAppend(emptyList(),"a","first","answer",1)
        val both=vipAppend(old,"b","second","answer",2)
        val next=vipAppend(both,"a","follow-up","answer2",3)
        assertEquals(listOf("a","b"),next.map { it.id });assertEquals("first",next.first().title);assertEquals(4,next.first().messages.size)
    }
    @Test fun capsHistoryAndNumberOfChats() {
        var all=emptyList<VipChat>()
        for(i in 0..VIP_MAX_CHATS) all=vipAppend(all,"$i","q","a",i.toLong())
        assertEquals(VIP_MAX_CHATS,all.size)
        for(i in 0..VIP_MAX_MESSAGES) all=vipAppend(all,"last","q$i","a",i.toLong())
        assertEquals(VIP_MAX_MESSAGES,all.first().messages.size)
        assertEquals("user",all.first().messages.first().role)
    }
}
