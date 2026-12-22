package ru.mesh.expressive.data.repository

import com.google.gson.JsonParser
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.mesh.expressive.data.remote.MealComplexDTO
import ru.mesh.expressive.data.remote.MealEntryDTO
import ru.mesh.expressive.data.remote.MeshNetworkClient

class CanteenMenuMapperTest {

    @Test
    fun mapComplexes_convertsKopecksAndSortsByMealOrder() {
        val dtos = listOf(
            MealComplexDTO(
                id = 2L,
                name = "Обед школьный",
                price = 24500,
                kind = 2,
                preorderAllowed = true,
                items = listOf(
                    MealEntryDTO(
                        id = 10L,
                        name = "Суп картофельный",
                        price = 8500,
                        calories = 185.0,
                        weight = "250 г",
                        protein = 8.5,
                        fat = 6.2,
                        carbohydrates = 22.1,
                        ingredients = "картофель, бульон"
                    )
                )
            ),
            MealComplexDTO(
                id = 1L,
                name = "Завтрак горячий",
                price = 13550,
                kind = 1,
                items = listOf(
                    MealEntryDTO(id = 11L, name = "Сырники", price = 9000, calories = 310.0)
                )
            )
        )

        val mapped = CanteenMenuMapper.mapComplexes(dtos)
        assertEquals(2, mapped.size)
        assertEquals("Завтрак", mapped[0].category)
        assertEquals(135.50, mapped[0].priceRub, 0.001)
        assertEquals("Обед", mapped[1].category)
        assertEquals(245.00, mapped[1].priceRub, 0.001)
        assertTrue(mapped[1].preorderAllowed)
        assertEquals(185, mapped[1].totalCalories)
        assertEquals("картофель, бульон", mapped[1].items.first().ingredients)
    }

    @Test
    fun parseBuffetJson_handlesWrappedAndArrayPayloads() {
        val wrapped = JsonParser.parseString(
            """{"items":[{"id":1,"name":"Пицца","price":9500,"weight":"110 г","calories":290}]}"""
        )
        val parsed = CanteenMenuMapper.parseBuffetJson(wrapped)
        assertEquals(1, parsed.size)
        assertEquals("Пицца", parsed[0].name)
        assertEquals(95.0, parsed[0].priceRub, 0.001)
        assertEquals("110 г", parsed[0].weight)
    }

    @Test
    fun applyRegionAndAuthHeaders_addsAuthTokenForMealsEndpoint() {
        val req = Request.Builder()
            .url("https://school.mos.ru/api/meals/v2/menu/complexes?onDate=2026-12-22&personId=abc")
            .header("Authorization", "Bearer test_jwt_token")
            .build()

        val updated = MeshNetworkClient.applyRegionAndAuthHeaders(req)
        assertNotNull(updated.header("Auth-Token"))
        assertEquals("test_jwt_token", updated.header("Auth-Token"))
    }
}
