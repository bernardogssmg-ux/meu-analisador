package br.bernardo.meuanalisador.analytics

import br.bernardo.meuanalisador.model.ChatMessage
import br.bernardo.meuanalisador.model.MessageKind
import br.bernardo.meuanalisador.model.TrendDirection
import br.bernardo.meuanalisador.model.WeeklyPoint
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

data class TimeSeriesSummary(
    val weeklySeries: List<WeeklyPoint>,
    val trend: TrendDirection,
    val trendDeltaPercent: Double,
    val hourlyCounts: List<Int>,
    val weekdayCounts: List<Int>,
    val heatmap7x24: List<List<Int>>,
    val peakHour: Int,
    val peakWeekday: Int
)

object TimeSeriesCalc {

    fun compute(messages: List<ChatMessage>): TimeSeriesSummary {
        val nonSystem = messages.filter { it.kind != MessageKind.SYSTEM && it.author != null }
        val hourly = IntArray(24)
        val weekday = IntArray(7)
        val heatmap = Array(7) { IntArray(24) }
        val weeklyMap = mutableMapOf<LocalDate, Int>()

        for (msg in nonSystem) {
            val ts = msg.timestamp
            val hour = ts.hour
            val dowIndex = ts.dayOfWeek.value - 1 // Monday=0 .. Sunday=6
            hourly[hour]++
            weekday[dowIndex]++
            heatmap[dowIndex][hour]++

            val weekStart = ts.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            weeklyMap[weekStart] = (weeklyMap[weekStart] ?: 0) + 1
        }

        val weeklySeries = if (weeklyMap.isEmpty()) {
            emptyList()
        } else {
            val firstWeek = weeklyMap.keys.min()
            val lastWeek = weeklyMap.keys.max()
            val points = mutableListOf<WeeklyPoint>()
            var cursor = firstWeek
            while (!cursor.isAfter(lastWeek)) {
                points.add(WeeklyPoint(weekStartIso = cursor.toString(), count = weeklyMap[cursor] ?: 0))
                cursor = cursor.plusWeeks(1)
            }
            points
        }

        val (trend, deltaPct) = computeTrend(weeklySeries)
        val peakHour = hourly.indices.maxByOrNull { hourly[it] } ?: 0
        val peakWeekday = weekday.indices.maxByOrNull { weekday[it] } ?: 0

        return TimeSeriesSummary(
            weeklySeries = weeklySeries,
            trend = trend,
            trendDeltaPercent = deltaPct,
            hourlyCounts = hourly.toList(),
            weekdayCounts = weekday.toList(),
            heatmap7x24 = heatmap.map { it.toList() },
            peakHour = peakHour,
            peakWeekday = peakWeekday
        )
    }

    private fun computeTrend(series: List<WeeklyPoint>): Pair<TrendDirection, Double> {
        if (series.size < 2) return TrendDirection.STEADY to 0.0

        val (recentAvg, previousAvg) = if (series.size >= 8) {
            val recent = series.takeLast(4).map { it.count }.average()
            val previous = series.dropLast(4).takeLast(4).map { it.count }.average()
            recent to previous
        } else {
            val mid = series.size / 2
            val previous = series.take(mid).map { it.count }.average()
            val recent = series.drop(mid).map { it.count }.average()
            recent to previous
        }

        if (previousAvg <= 0.0) {
            return if (recentAvg > 0.0) TrendDirection.RISING to 100.0 else TrendDirection.STEADY to 0.0
        }

        val deltaPct = ((recentAvg - previousAvg) / previousAvg) * 100.0
        val direction = when {
            deltaPct > 15.0 -> TrendDirection.RISING
            deltaPct < -15.0 -> TrendDirection.FALLING
            else -> TrendDirection.STEADY
        }
        return direction to deltaPct
    }
}
