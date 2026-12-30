package br.bernardo.meuanalisador.parser

import br.bernardo.meuanalisador.model.DateOrder
import java.time.DateTimeException
import java.time.LocalDateTime

data class RawDate(
    val first: Int,
    val second: Int,
    val year: Int
)

data class RawTime(
    val hour: Int,
    val minute: Int,
    val second: Int,
    val meridiem: String?
)

object TimestampParser {

    private val DATE_SPLIT_REGEX = Regex("[/.\\-]")
    private val TIME_PARTS_REGEX = Regex("^(\\d{1,2}):(\\d{2})(?::(\\d{2}))?(?:\\s*([AaPp])\\.?\\s*[Mm]\\.?)?$")
    private val INVISIBLE_REGEX = Regex("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]")
    private val SPECIAL_SPACES_REGEX = Regex("[\\u202F\\u00A0]")

    fun stripInvisible(input: String): String {
        return input
            .replace(INVISIBLE_REGEX, "")
            .replace(SPECIAL_SPACES_REGEX, " ")
    }

    fun parseRawDate(raw: String): RawDate? {
        val parts = raw.trim().split(DATE_SPLIT_REGEX)
        if (parts.size != 3) return null
        val p1 = parts[0].toIntOrNull() ?: return null
        val p2 = parts[1].toIntOrNull() ?: return null
        val yRaw = parts[2].toIntOrNull() ?: return null
        val year = normalizeYear(yRaw)
        return RawDate(first = p1, second = p2, year = year)
    }

    fun parseRawTime(raw: String): RawTime? {
        val cleaned = stripInvisible(raw).trim()
        val match = TIME_PARTS_REGEX.matchEntire(cleaned) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        val second = match.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
        val meridiemLetter = match.groupValues[4].lowercase().takeIf { it.isNotEmpty() }
        return RawTime(
            hour = hour,
            minute = minute,
            second = second,
            meridiem = meridiemLetter
        )
    }

    fun detectDateOrder(
        rawDates: List<RawDate>,
        defaultOrder: DateOrder = DateOrder.DMY
    ): DateOrder {
        var dmyVotes = 0
        var mdyVotes = 0
        for (date in rawDates) {
            if (date.first > 12 && date.second in 1..12) dmyVotes++
            if (date.second > 12 && date.first in 1..12) mdyVotes++
        }
        if (dmyVotes != mdyVotes) {
            return if (dmyVotes > mdyVotes) DateOrder.DMY else DateOrder.MDY
        }

        // Tie-breaker for ambiguous dates (all values <= 12): prefer fewer chronological inversions.
        val dmyInversions = countChronologicalInversions(rawDates, DateOrder.DMY)
        val mdyInversions = countChronologicalInversions(rawDates, DateOrder.MDY)
        return when {
            dmyInversions < mdyInversions -> DateOrder.DMY
            mdyInversions < dmyInversions -> DateOrder.MDY
            else -> defaultOrder
        }
    }

    fun buildLocalDateTime(
        rawDate: RawDate,
        rawTime: RawTime,
        order: DateOrder
    ): LocalDateTime? {
        val day = if (order == DateOrder.DMY) rawDate.first else rawDate.second
        val month = if (order == DateOrder.DMY) rawDate.second else rawDate.first
        val hour24 = to24Hour(rawTime.hour, rawTime.meridiem) ?: return null
        if (rawTime.minute !in 0..59 || rawTime.second !in 0..59) return null
        return try {
            LocalDateTime.of(rawDate.year, month, day, hour24, rawTime.minute, rawTime.second)
        } catch (_: DateTimeException) {
            null
        }
    }

    private fun countChronologicalInversions(dates: List<RawDate>, order: DateOrder): Int {
        var inversions = 0
        var previous: LocalDateTime? = null
        for (d in dates) {
            val day = if (order == DateOrder.DMY) d.first else d.second
            val month = if (order == DateOrder.DMY) d.second else d.first
            val current = try {
                LocalDateTime.of(d.year, month, day, 0, 0)
            } catch (_: DateTimeException) {
                return Int.MAX_VALUE
            }
            if (previous != null && current.isBefore(previous)) {
                inversions++
            }
            previous = current
        }
        return inversions
    }

    private fun to24Hour(hour: Int, meridiem: String?): Int? {
        return when (meridiem) {
            "a" -> if (hour in 1..12) hour % 12 else null
            "p" -> if (hour in 1..12) (hour % 12) + 12 else null
            null -> if (hour in 0..23) hour else null
            else -> null
        }
    }

    private fun normalizeYear(y: Int): Int {
        return when {
            y in 0..69 -> 2000 + y
            y in 70..99 -> 1900 + y
            else -> y
        }
    }
}
