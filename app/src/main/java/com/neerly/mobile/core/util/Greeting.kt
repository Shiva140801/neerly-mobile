package com.neerly.mobile.core.util

/** Part of the day for the Home greeting (India time). */
enum class DayPart { MORNING, AFTERNOON, EVENING, NIGHT }

/**
 * 5–11 morning, 12–16 afternoon, 17–21 evening, 22–4 night. "Hour before noon = morning"
 * greeted people with "Good morning" at 12:48 AM (user report).
 */
fun dayPart(hour: Int): DayPart = when (hour) {
    in 5..11 -> DayPart.MORNING
    in 12..16 -> DayPart.AFTERNOON
    in 17..21 -> DayPart.EVENING
    else -> DayPart.NIGHT
}
