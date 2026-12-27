package com.deskcal.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class WeatherInfo(
    val todayCode: Int,
    val todayMin: Int,
    val todayMax: Int,
    val tomorrowCode: Int,
    val tomorrowMax: Int,
) {
    fun summary(): String =
        "${WeatherCode.icon(todayCode)} ${todayMax}°/${todayMin}° · " +
            "${WeatherCode.icon(tomorrowCode)} tmrw ${tomorrowMax}°"
}

object WeatherCode {
    fun label(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2 -> "Mainly clear"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55, 56, 57 -> "Drizzle"
        61, 63, 65, 66, 67 -> "Rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Rain showers"
        85, 86 -> "Snow showers"
        95 -> "Thunderstorm"
        96, 99 -> "Thunderstorm with hail"
        else -> "Unknown"
    }

    fun icon(code: Int): String = when (code) {
        0 -> "☀️"
        1, 2 -> "🌤️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️"
        71, 73, 75, 77, 85, 86 -> "🌨️"
        95, 96, 99 -> "⛈️"
        else -> "🌡️"
    }
}

class WeatherFetcher(private val client: OkHttpClient = OkHttpClient()) {

    suspend fun fetch(latitude: Double, longitude: Double): WeatherInfo? =
        withContext(Dispatchers.IO) {
            try {
                val url = "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=$latitude&longitude=$longitude" +
                    "&daily=weathercode,temperature_2m_max,temperature_2m_min" +
                    "&forecast_days=2&timezone=auto"
                val request = Request.Builder().url(url).get().build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    parse(resp.body?.string().orEmpty())
                }
            } catch (_: Exception) {
                null
            }
        }

    fun parse(json: String): WeatherInfo? {
        try {
            val daily = JSONObject(json).getJSONObject("daily")
            val codes = daily.getJSONArray("weathercode")
            val maxT = daily.getJSONArray("temperature_2m_max")
            val minT = daily.getJSONArray("temperature_2m_min")
            if (codes.length() < 2 || maxT.length() < 2 || minT.length() < 2) return null
            return WeatherInfo(
                todayCode = codes.getInt(0),
                todayMin = minT.getInt(0),
                todayMax = maxT.getInt(0),
                tomorrowCode = codes.getInt(1),
                tomorrowMax = maxT.getInt(1),
            )
        } catch (_: Exception) {
            return null
        }
    }
}
