package ru.mesh.expressive.data.repository

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import ru.mesh.expressive.data.model.CanteenComplex
import ru.mesh.expressive.data.model.CanteenDish
import ru.mesh.expressive.data.remote.MealComplexDTO
import ru.mesh.expressive.data.remote.MealEntryDTO

/**
 * Преобразование ответов МЭШ (/api/meals/v2/menu/complexes и /buffet)
 * в доменные модели экрана «Еда».
 */
object CanteenMenuMapper {

    fun classifyCategory(name: String?, kind: Int?): String {
        val lower = name.orEmpty().lowercase()
        return when {
            lower.contains("завтрак") -> "Завтрак"
            lower.contains("обед") -> "Обед"
            lower.contains("полдник") -> "Полдник"
            lower.contains("ужин") -> "Ужин"
            lower.contains("буфет") -> "Буфет"
            kind == 1 -> "Завтрак"
            kind == 2 -> "Обед"
            kind == 3 -> "Полдник"
            kind == 4 -> "Ужин"
            else -> "Комплекс"
        }
    }

    fun kopecksToRubles(rawPrice: Int?): Double {
        if (rawPrice == null || rawPrice <= 0) return 0.0
        return rawPrice.toDouble() / 100.0
    }

    fun mapDish(dto: MealEntryDTO): CanteenDish {
        return CanteenDish(
            id = dto.id,
            code = dto.code.orEmpty().trim(),
            name = dto.name.orEmpty().trim().ifBlank { "Блюдо" },
            priceRub = kopecksToRubles(dto.price),
            ingredients = dto.ingredients?.trim()?.takeIf { it.isNotBlank() },
            calories = dto.calories?.takeIf { it > 0.0 },
            weight = dto.weight?.trim()?.takeIf { it.isNotBlank() },
            protein = dto.protein?.takeIf { it >= 0.0 },
            fat = dto.fat?.takeIf { it >= 0.0 },
            carbohydrates = dto.carbohydrates?.takeIf { it >= 0.0 }
        )
    }

    fun mapComplexes(dtos: List<MealComplexDTO>): List<CanteenComplex> {
        val categoryOrder = mapOf(
            "Завтрак" to 0,
            "Обед" to 1,
            "Полдник" to 2,
            "Ужин" to 3,
            "Комплекс" to 4,
            "Буфет" to 5
        )
        return dtos.mapNotNull { dto ->
            val dishes = dto.items.map { mapDish(it) }.filter { it.name.isNotBlank() }
            val title = dto.name.orEmpty().trim()
            if (title.isBlank() && dishes.isEmpty()) return@mapNotNull null
            val category = classifyCategory(title, dto.kind)
            CanteenComplex(
                id = dto.id,
                name = title.ifBlank { category },
                category = category,
                priceRub = kopecksToRubles(dto.price),
                startDate = dto.startDate.orEmpty(),
                endDate = dto.endDate.orEmpty(),
                kind = dto.kind ?: 0,
                paymentType = dto.paymentType ?: 0,
                preorderAllowed = dto.preorderAllowed ?: false,
                allowSelectItems = dto.allowSelectItems ?: false,
                items = dishes
            )
        }.sortedWith(compareBy({ categoryOrder[it.category] ?: 10 }, { it.kind }, { it.name }))
    }

    /**
     * Гибкий парсер ответа /api/meals/v2/menu/buffet:
     * поддерживает массив блюд, {items:[...]}, {dishes:[...]} или вложенные группы.
     */
    fun parseBuffetJson(root: JsonElement): List<CanteenDish> {
        val out = mutableListOf<CanteenDish>()
        fun extractArray(el: JsonElement?) {
            if (el == null || el.isJsonNull) return
            when {
                el.isJsonArray -> {
                    el.asJsonArray.forEach { child ->
                        if (child.isJsonObject) {
                            val obj = child.asJsonObject
                            val nested = obj.get("items") ?: obj.get("dishes")
                            if (nested != null && nested.isJsonArray) {
                                extractArray(nested)
                            } else {
                                parseDishObject(obj)?.let { out.add(it) }
                            }
                        }
                    }
                }
                el.isJsonObject -> {
                    val obj = el.asJsonObject
                    val arr = obj.get("items") ?: obj.get("dishes") ?: obj.get("buffet") ?: obj.get("menu")
                    if (arr != null) extractArray(arr)
                }
            }
        }
        extractArray(root)
        return out.distinctBy { "${it.id}_${it.name}" }
    }

    private fun parseDishObject(obj: JsonObject): CanteenDish? {
        val name = obj.optString("name") ?: obj.optString("title") ?: return null
        if (name.isBlank()) return null
        val rawPrice = obj.optInt("price") ?: obj.optInt("cost")
        return CanteenDish(
            id = obj.optLong("id") ?: name.hashCode().toLong(),
            code = obj.optString("code").orEmpty(),
            name = name.trim(),
            priceRub = kopecksToRubles(rawPrice),
            ingredients = (obj.optString("ingredients") ?: obj.optString("composition"))?.trim()?.takeIf { it.isNotBlank() },
            calories = (obj.optDouble("calories") ?: obj.optDouble("kcal"))?.takeIf { it > 0.0 },
            weight = (obj.optString("weight") ?: obj.optString("portion"))?.trim()?.takeIf { it.isNotBlank() },
            protein = obj.optDouble("protein")?.takeIf { it >= 0.0 },
            fat = obj.optDouble("fat")?.takeIf { it >= 0.0 },
            carbohydrates = (obj.optDouble("carbohydrates") ?: obj.optDouble("carbs"))?.takeIf { it >= 0.0 }
        )
    }

    private fun JsonObject.optString(key: String): String? =
        get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asString

    private fun JsonObject.optInt(key: String): Int? =
        runCatching { get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asInt }.getOrNull()

    private fun JsonObject.optLong(key: String): Long? =
        runCatching { get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asLong }.getOrNull()

    private fun JsonObject.optDouble(key: String): Double? =
        runCatching { get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asDouble }.getOrNull()
}
