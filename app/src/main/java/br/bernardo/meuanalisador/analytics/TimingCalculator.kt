package br.bernardo.meuanalisador.analytics

import br.bernardo.meuanalisador.model.ChatMessage
import br.bernardo.meuanalisador.model.LeftOnReadEvent
import br.bernardo.meuanalisador.model.MessageKind
import java.time.Duration

data class ReplyTimingStats(
    val medianReplySeconds: Long?,
    val avgReplySeconds: Long?,
    val replySamples: Int,
    val initiationsCount: Int,
    val initiationPercentage: Double
)

data class TimingSummary(
    val byParticipant: Map<String, ReplyTimingStats>,
    val leftOnReadEvents: List<LeftOnReadEvent>
)

object TimingCalculator {

    const val MAX_REPLY_WINDOW_SECONDS = 12L * 3600L
    const val SESSION_GAP_SECONDS = 6L * 3600L
    const val LEFT_ON_READ_THRESHOLD_SECONDS = 4L * 3600L

    fun compute(
        messages: List<ChatMessage>,
        sessionGapSeconds: Long = SESSION_GAP_SECONDS,
        maxReplyWindowSeconds: Long = MAX_REPLY_WINDOW_SECONDS,
        leftOnReadThresholdSeconds: Long = LEFT_ON_READ_THRESHOLD_SECONDS
    ): TimingSummary {
        val nonSystem = messages
            .filter { it.kind != MessageKind.SYSTEM && it.author != null }
            .sortedBy { it.timestamp }

        if (nonSystem.isEmpty()) {
            return TimingSummary(emptyMap(), emptyList())
        }

        val replyDurations = mutableMapOf<String, MutableList<Long>>()
        val initiations = mutableMapOf<String, Int>()
        val leftOnRead = mutableListOf<LeftOnReadEvent>()

        val firstAuthor = nonSystem.first().author!!
        initiations[firstAuthor] = 1

        for (i in 1 until nonSystem.size) {
            val prev = nonSystem[i - 1]
            val curr = nonSystem[i]
            val prevAuthor = prev.author!!
            val currAuthor = curr.author!!
            val gapSeconds = Duration.between(prev.timestamp, curr.timestamp).seconds
            if (gapSeconds < 0) continue

            if (gapSeconds >= sessionGapSeconds) {
                initiations[currAuthor] = (initiations[currAuthor] ?: 0) + 1
            }

            if (currAuthor != prevAuthor) {
                if (gapSeconds in 1..maxReplyWindowSeconds) {
                    replyDurations.getOrPut(currAuthor) { mutableListOf() }.add(gapSeconds)
                }
                if (gapSeconds >= leftOnReadThresholdSeconds) {
                    leftOnRead.add(
                        LeftOnReadEvent(
                            waitingAuthor = prevAuthor,
                            responderAuthor = currAuthor,
                            delaySeconds = gapSeconds,
                            dateIso = prev.timestamp.toString(),
                            preview = StatsCalculator.truncatePreview(prev.text, 80)
                        )
                    )
                }
            }
        }

        val totalInitiations = initiations.values.sum()
        val authors = nonSystem.mapNotNull { it.author }.toSet()
        val byParticipant = authors.associateWith { author ->
            val samples = replyDurations[author].orEmpty().sorted()
            val median = if (samples.isNotEmpty()) computeMedian(samples) else null
            val avg = if (samples.isNotEmpty()) samples.average().toLong() else null
            val initCount = initiations[author] ?: 0
            ReplyTimingStats(
                medianReplySeconds = median,
                avgReplySeconds = avg,
                replySamples = samples.size,
                initiationsCount = initCount,
                initiationPercentage = if (totalInitiations > 0) (initCount * 100.0) / totalInitiations else 0.0
            )
        }

        val topLeftOnRead = leftOnRead
            .sortedByDescending { it.delaySeconds }
            .take(5)

        return TimingSummary(
            byParticipant = byParticipant,
            leftOnReadEvents = topLeftOnRead
        )
    }

    private fun computeMedian(sorted: List<Long>): Long {
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2L
        }
    }
}
