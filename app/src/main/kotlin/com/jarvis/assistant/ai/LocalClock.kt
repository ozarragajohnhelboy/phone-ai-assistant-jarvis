package com.jarvis.assistant.ai

import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Device-local time and date, spoken without a network call. */
class LocalClock(
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    fun spokenTime(filipino: Boolean): String {
        val stamp = ZonedDateTime.now(zone).format(TIME)
        return if (filipino) "Ang oras ngayon ay $stamp." else "It's $stamp."
    }

    fun spokenDate(filipino: Boolean): String {
        val stamp = ZonedDateTime.now(zone).format(DATE)
        return if (filipino) "Ngayon ay $stamp." else "Today is $stamp."
    }

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)
    }
}
