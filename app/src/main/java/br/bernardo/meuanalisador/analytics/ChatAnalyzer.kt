package br.bernardo.meuanalisador.analytics

import br.bernardo.meuanalisador.model.ChatMetrics
import br.bernardo.meuanalisador.model.CheckinDelta
import br.bernardo.meuanalisador.model.ParsedChat
import br.bernardo.meuanalisador.model.ParticipantStats
import br.bernardo.meuanalisador.model.SavedReport
import br.bernardo.meuanalisador.verdict.RuleBasedVerdict
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

object ChatAnalyzer {

    fun analyze(
        parsed: ParsedChat,
        selfParticipant: String? = null,
        titleOverride: String? = null,
        now: LocalDateTime = LocalDateTime.now()
    ): SavedReport {
        val basic = StatsCalculator.compute(parsed.messages)
        val timing = TimingCalculator.compute(parsed.messages)
        val words = WordFrequency.compute(parsed.messages)
        val series = TimeSeriesCalc.compute(parsed.messages)

        val participantStats = basic.perParticipant.values
            .map { b ->
                val t = timing.byParticipant[b.name]
                ParticipantStats(
                    name = b.name,
                    messageCount = b.messageCount,
                    percentage = b.percentage,
                    wordCount = b.wordCount,
                    avgWordsPerMessage = b.avgWordsPerMessage,
                    avgCharsPerMessage = b.avgCharsPerMessage,
                    longestMessageChars = b.longestMessageChars,
                    longestMessagePreview = b.longestMessagePreview,
                    mediaCount = b.mediaCount,
                    deletedCount = b.deletedCount,
                    deletedBySelfCount = b.deletedBySelfCount,
                    callCount = b.callCount,
                    medianReplySeconds = t?.medianReplySeconds,
                    avgReplySeconds = t?.avgReplySeconds,
                    replySamples = t?.replySamples ?: 0,
                    initiationsCount = t?.initiationsCount ?: 0,
                    initiationPercentage = t?.initiationPercentage ?: 0.0
                )
            }
            .sortedByDescending { it.messageCount }

        val groupMetrics = if (parsed.isGroup) {
            GroupCalculator.compute(parsed.messages, participantStats)
        } else {
            null
        }

        val metrics = ChatMetrics(
            totalMessages = basic.totalMessages,
            totalTextMessages = basic.totalTextMessages,
            totalMedia = basic.totalMedia,
            totalDeleted = basic.totalDeleted,
            totalCalls = basic.totalCalls,
            totalSystem = basic.totalSystem,
            firstMessageIso = basic.firstMessageIso,
            lastMessageIso = basic.lastMessageIso,
            firstMessageAuthor = basic.firstMessageAuthor,
            firstMessagePreview = basic.firstMessagePreview,
            spanDays = basic.spanDays,
            activeDays = basic.activeDays,
            participants = participantStats,
            leftOnReadEvents = timing.leftOnReadEvents,
            topWordsOverall = words.overall,
            topWordsByAuthor = words.byAuthor,
            topBigrams = words.bigrams,
            weeklySeries = series.weeklySeries,
            trend = series.trend,
            trendDeltaPercent = series.trendDeltaPercent,
            hourlyCounts = series.hourlyCounts,
            weekdayCounts = series.weekdayCounts,
            heatmap7x24 = series.heatmap7x24,
            peakHour = series.peakHour,
            peakWeekday = series.peakWeekday,
            groupMetrics = groupMetrics
        )

        val resolvedSelf = selfParticipant?.takeIf { s -> participantStats.any { it.name == s } }
            ?: participantStats.firstOrNull()?.name

        val verdict = RuleBasedVerdict.evaluate(
            metrics = metrics,
            isGroup = parsed.isGroup,
            selfParticipant = resolvedSelf
        )

        val title = titleOverride?.takeIf { it.isNotBlank() } ?: buildTitle(parsed, participantStats, resolvedSelf)

        return SavedReport(
            id = UUID.randomUUID().toString(),
            title = title,
            analyzedAtIso = now.toString(),
            sourceFileName = parsed.sourceFileName,
            isGroup = parsed.isGroup,
            selfParticipant = resolvedSelf,
            metrics = metrics,
            verdict = verdict
        )
    }

    private fun buildTitle(
        parsed: ParsedChat,
        participants: List<ParticipantStats>,
        selfParticipant: String?
    ): String {
        if (parsed.isGroup) {
            val fromFile = cleanFileName(parsed.sourceFileName)
            return fromFile ?: "Grupo (${participants.size} pessoas)"
        }
        val other = participants.firstOrNull { it.name != selfParticipant }?.name
        if (!other.isNullOrBlank()) return other
        return cleanFileName(parsed.sourceFileName) ?: participants.firstOrNull()?.name ?: "Conversa"
    }

    private fun cleanFileName(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val base = name.substringAfterLast('/').removeSuffix(".txt").removeSuffix(".zip").trim()
        if (base.equals("_chat", ignoreCase = true)) return null
        return base
            .replace(Regex("^(Conversa do WhatsApp com|WhatsApp Chat with|Chat de WhatsApp con)\\s*", RegexOption.IGNORE_CASE), "")
            .trim()
            .takeIf { it.isNotEmpty() }
    }
}

object CheckinComparator {

    fun compare(previous: SavedReport, current: SavedReport): CheckinDelta {
        val prevDate = runCatching { LocalDateTime.parse(previous.analyzedAtIso).toLocalDate() }.getOrNull()
        val currDate = runCatching { LocalDateTime.parse(current.analyzedAtIso).toLocalDate() }.getOrNull()
        val daysBetween = if (prevDate != null && currDate != null) {
            ChronoUnit.DAYS.between(prevDate, currDate).coerceAtLeast(0L)
        } else {
            0L
        }

        val targetName = current.metrics.participants
            .firstOrNull { it.name != current.selfParticipant }?.name
            ?: current.selfParticipant

        val prevReply = previous.metrics.participants.firstOrNull { it.name == targetName }?.medianReplySeconds
        val currReply = current.metrics.participants.firstOrNull { it.name == targetName }?.medianReplySeconds
        val deltaReply = if (prevReply != null && currReply != null) currReply - prevReply else null

        return CheckinDelta(
            previousAnalyzedAtIso = previous.analyzedAtIso,
            daysBetween = daysBetween,
            deltaMessages = current.metrics.totalMessages - previous.metrics.totalMessages,
            deltaScore = current.verdict.score - previous.verdict.score,
            deltaReplySeconds = deltaReply
        )
    }
}
