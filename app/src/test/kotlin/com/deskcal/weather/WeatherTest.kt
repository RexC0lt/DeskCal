package com.deskcal.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherTest {

    private val sampleJson = """
        {
          "daily": {
            "time": ["2024-06-12", "2024-06-13"],
            "weathercode": [1, 61],
            "temperature_2m_max": [24.5, 19.2],
            "temperature_2m_min": [12.1, 10.4]
          }
        }
    """.trimIndent()

    @Test
    fun parsesOpenMeteoDailyResponse() {
        val info = WeatherFetcher().parse(sampleJson)!!
        assertEquals(1, info.todayCode)
        assertEquals(12, info.todayMin)
        assertEquals(24, info.todayMax)
        assertEquals(61, info.tomorrowCode)
        assertEquals(19, info.tomorrowMax)
    }

    @Test
    fun rejectsGarbageAndShortArrays() {
        assertNull(WeatherFetcher().parse("not json"))
        assertNull(WeatherFetcher().parse("""{"daily":{"weathercode":[0]}}"""))
    }

    @Test
    fun summaryContainsIconsAndTemps() {
        val info = WeatherFetcher().parse(sampleJson)!!
        val s = info.summary()
        assertEquals("🌤️ 24°/12° · 🌧️ tmrw 19°", s)
    }

    @Test
    fun weatherCodeLabels() {
        assertEquals("Clear sky", WeatherCode.label(0))
        assertEquals("Rain", WeatherCode.label(63))
        assertEquals("Thunderstorm with hail", WeatherCode.label(99))
        assertEquals("Unknown", WeatherCode.label(12345))
        assertEquals("⛈️", WeatherCode.icon(95))
    }
}
