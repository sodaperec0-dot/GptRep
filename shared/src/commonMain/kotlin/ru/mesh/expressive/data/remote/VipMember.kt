package ru.mesh.expressive.data.remote

data class VipMember(val id: String, val role: String, val plan: String, val expires: Long, val dailyLimit: Int, val unit: String = "messages", val dailyRemaining: Int = 0, val periodLimit: Int = 0, val periodRemaining: Int = 0, val bonusTokens: Int = 0, val resetAt: Long = 0, val banned: Boolean = false) {
    val canAdminister get() = !banned && (role == "owner" || role == "admin")
    val displayRole get() = when (role) { "owner" -> "Владелец"; "admin" -> "Администратор"; else -> "Участник" }
    val displayPlan get() = when (plan) { "pro" -> "Про"; "ultra" -> "Ультра"; "beta" -> "Бета"; else -> "Без подписки" }
}
