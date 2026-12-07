package com.xingheyuzhuan.shiguangschedule.data.weather

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** 一天的预报。 */
internal data class DayForecast(
    val date: String,
    val max: Int,
    val min: Int,
    val rainChance: Int,
    val code: Int,
) {
    val text: String get() = weatherText(code)
    val label: String get() = when (date.takeLast(5)) {
        else -> date.substring(5).replace("-", "/")
    }
}

/** 未来 12 小时的降水概率。 */
internal data class HourPoint(val hour: String, val rainChance: Int)

internal data class Weather(
    val temp: Int,
    val code: Int,
    val todayMax: Int,
    val todayMin: Int,
    val rainChance: Int,
    val hourly: List<HourPoint>,
    val days: List<DayForecast>,
) {
    val text: String get() = weatherText(code)
    val isRaining: Boolean get() = code in 51..67 || code in 80..82 || code in 95..99
    val isSnowing: Boolean get() = code in 71..77 || code in 85..86

    val outfit: String
        get() = buildString {
            when {
                temp >= 30 -> append("短袖短裤，防晒，别在正午晒")
                temp >= 25 -> append("短袖，教室空调可能冷，带件薄外套")
                temp >= 18 -> append("长袖或薄卫衣，早晚凉")
                temp >= 10 -> append("卫衣加外套，风大的话再加一层")
                temp >= 3 -> append("厚外套或羽绒，里面穿毛衣")
                else -> append("羽绒服加围巾手套，出门注意保暖")
            }
            if (rainChance >= 50 || isRaining) append("；记得带伞")
            if (todayMax - todayMin >= 10) append("；早晚温差大，穿脱方便点")
        }
}

internal fun weatherText(code: Int): String = when (code) {
    0 -> "晴"
    1, 2 -> "多云"
    3 -> "阴"
    45, 48 -> "雾"
    in 51..57 -> "毛毛雨"
    in 61..67 -> "下雨"
    in 71..77 -> "下雪"
    in 80..82 -> "阵雨"
    95 -> "雷阵雨"
    in 96..99 -> "雷雨冰雹"
    else -> "阴"
}

internal object WeatherApi {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun url(days: Int) =
        "https://api.open-meteo.com/v1/forecast" +
            "?latitude=34.26&longitude=108.95" +
            "&current=temperature_2m,weather_code" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code" +
            "&hourly=precipitation_probability" +
            "&timezone=Asia%2FShanghai&forecast_days=$days"

    suspend fun fetch(client: HttpClient, days: Int = 7): Weather? {
        val text = runCatching { client.get(url(days)) { }.bodyAsText() }.getOrNull() ?: return null
        return parse(text)
    }

    fun parse(text: String): Weather? = runCatching {
        val root = json.parseToJsonElement(text).jsonObject
        val current = root["current"]!!.jsonObject
        val daily = root["daily"]!!.jsonObject
        val hourly = root["hourly"]?.jsonObject

        val maxList = daily["temperature_2m_max"]!!.jsonArray
        val minList = daily["temperature_2m_min"]!!.jsonArray
        val rainList = daily["precipitation_probability_max"]!!.jsonArray
        val codeList = daily["weather_code"]?.jsonArray
        val dateList = daily["time"]?.jsonArray

        val days = maxList.indices.map { i ->
            DayForecast(
                date = dateList?.getOrNull(i)?.jsonPrimitive?.content ?: "",
                max = maxList[i].jsonPrimitive.content.toDouble().toInt(),
                min = minList[i].jsonPrimitive.content.toDouble().toInt(),
                rainChance = rainList.getOrNull(i)?.jsonPrimitive?.content
                    ?.toDoubleOrNull()?.toInt() ?: 0,
                code = codeList?.getOrNull(i)?.jsonPrimitive?.content
                    ?.toDoubleOrNull()?.toInt() ?: 3,
            )
        }

        val hourlyPoints = runCatching {
            val times = hourly!!["time"]!!.jsonArray
            val rains = hourly["precipitation_probability"]!!.jsonArray
            val nowHour = kotlin.time.Clock.System.now()
                .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault()).hour
            times.indices
                .filter { times[it].jsonPrimitive.content.substringAfter('T').take(2).toIntOrNull()?.let { h -> h >= nowHour } == true }
                .take(12)
                .map { i ->
                    HourPoint(
                        hour = times[i].jsonPrimitive.content.substringAfter('T').take(5),
                        rainChance = rains.getOrNull(i)?.jsonPrimitive?.content
                            ?.toDoubleOrNull()?.toInt() ?: 0,
                    )
                }
        }.getOrDefault(emptyList())

        Weather(
            temp = current["temperature_2m"]!!.jsonPrimitive.content.toDouble().toInt(),
            code = current["weather_code"]!!.jsonPrimitive.content.toDouble().toInt(),
            todayMax = days.firstOrNull()?.max ?: 0,
            todayMin = days.firstOrNull()?.min ?: 0,
            rainChance = days.firstOrNull()?.rainChance ?: 0,
            hourly = hourlyPoints,
            days = days,
        )
    }.getOrNull()
}
