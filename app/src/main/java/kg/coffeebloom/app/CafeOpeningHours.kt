package kg.coffeebloom.app

import org.maplibre.android.style.expressions.Expression
import java.time.Instant

internal enum class CafeHoursStatus(val label: String) {
    Open("Открыто по расписанию"),
    Closed("Закрыто по расписанию"),
    Unknown("Часы неизвестны")
}

internal class CafeOpeningHours private constructor(private val spans: List<Span>) {
    private data class Span(val days: Set<Int>, val start: Int, val end: Int)

    fun statusAt(nowMillis: Long): CafeHoursStatus {
        val local = Instant.ofEpochMilli(nowMillis).atZone(shopZone)
        val day = local.dayOfWeek.ordinal
        val yesterday = (day + 6) % 7
        val minute = local.hour * 60 + local.minute
        val open = spans.any { span ->
            (day in span.days && minute >= span.start && minute < span.end) ||
                (yesterday in span.days && minute + DAY_MINUTES < span.end)
        }
        return if (open) CafeHoursStatus.Open else CafeHoursStatus.Closed
    }

    companion object {
        private const val DAY_MINUTES = 24 * 60
        private val weekdays = listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
        private val daySelector = Regex("(Mo|Tu|We|Th|Fr|Sa|Su)(?:\\s*-\\s*(Mo|Tu|We|Th|Fr|Sa|Su))?")
        private val rule = Regex("""(?:(.+?)\s+)?(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})""")

        // Decode the weekly schedule subset present in the snapshot. A rule we cannot
        // interpret may override every other rule, so the entire schedule is unknown.
        fun parse(hours: String): CafeOpeningHours? {
            val schedule = hours.trim()
            if (schedule == "24/7") return CafeOpeningHours(listOf(Span(weekdays.indices.toSet(), 0, DAY_MINUTES)))
            val spans = mutableListOf<Span>()
            val usedDays = mutableSetOf<Int>()
            for (part in schedule.split(';')) {
                val result = rule.matchEntire(part.trim()) ?: return null
                val (selector, openHour, openMinute, closeHour, closeMinute) = result.destructured
                val days = parseDays(selector) ?: return null
                if (days.any { it in usedDays }) return null
                usedDays += days
                val start = parseMinutes(openHour, openMinute, isEnd = false) ?: return null
                val end = parseMinutes(closeHour, closeMinute, isEnd = true) ?: return null
                if (start == end) return null
                spans += Span(days, start, if (end < start) end + DAY_MINUTES else end)
            }
            return CafeOpeningHours(spans)
        }

        private fun parseDays(selector: String): Set<Int>? {
            if (selector.isEmpty()) return weekdays.indices.toSet()
            val result = mutableSetOf<Int>()
            for (part in selector.split(',')) {
                val day = daySelector.matchEntire(part.trim()) ?: return null
                val start = weekdays.indexOf(day.groupValues[1])
                val end = if (day.groupValues[2].isEmpty()) start else weekdays.indexOf(day.groupValues[2])
                val range = if (start <= end) start..end else start..(end + weekdays.size)
                for (index in range) result += index % weekdays.size
            }
            return result
        }

        private fun parseMinutes(hourText: String, minuteText: String, isEnd: Boolean): Int? {
            val hour = hourText.toInt()
            val minute = minuteText.toInt()
            if (isEnd && hour == 24 && minute == 0) return DAY_MINUTES
            if (hour !in 0..23 || minute !in 0..59) return null
            return hour * 60 + minute
        }
    }
}

internal fun cafeLayerFilter(openIds: Set<String>?): Expression = when {
    openIds == null -> Expression.has("id")
    openIds.isEmpty() -> Expression.not(Expression.has("id"))
    else -> Expression.`in`(Expression.get("id"), Expression.literal(openIds.toTypedArray()))
}
