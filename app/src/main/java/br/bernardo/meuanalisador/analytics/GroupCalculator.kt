package br.bernardo.meuanalisador.analytics

import br.bernardo.meuanalisador.model.ChatMessage
import br.bernardo.meuanalisador.model.GroupGhost
import br.bernardo.meuanalisador.model.GroupMention
import br.bernardo.meuanalisador.model.GroupMetrics
import br.bernardo.meuanalisador.model.GroupPairInteraction
import br.bernardo.meuanalisador.model.MessageKind
import br.bernardo.meuanalisador.model.ParticipantStats
import java.time.Duration
import java.time.temporal.ChronoUnit
import java.util.Locale

object GroupCalculator {

    private const val FAST_PAIR_WINDOW_SECONDS = 10L * 60L
    private const val GHOST_DAYS_THRESHOLD = 14L
    private const val GHOST_PERCENT_THRESHOLD = 2.0

    fun compute(
        messages: List<ChatMessage>,
        rankedParticipants: List<ParticipantStats>
    ): GroupMetrics {
        val nonSystem = messages
            .filter { it.kind != MessageKind.SYSTEM && it.author != null }
            .sortedBy { it.timestamp }

        // Fastest responders podium (prefer participants with >= 3 samples)
        val withMinSamples = rankedParticipants.filter { it.replySamples >= 3 && it.medianReplySeconds != null }
        val responderPool = if (withMinSamples.isNotEmpty()) {
            withMinSamples
        } else {
            rankedParticipants.filter { it.replySamples >= 1 && it.medianReplySeconds != null }
        }
        val fastest = responderPool
            .sortedBy { it.medianReplySeconds!! }
            .take(3)

        // Ghosts (inactive >= 14 days OR < 2% of total messages)
        val lastChatDate = nonSystem.maxByOrNull { it.timestamp }?.timestamp?.toLocalDate()
        val lastByAuthor = nonSystem
            .groupBy { it.author!! }
            .mapValues { (_, list) -> list.maxOf { it.timestamp } }

        val ghosts = if (lastChatDate == null) {
            emptyList()
        } else {
            rankedParticipants.mapNotNull { stats ->
                val lastSeen = lastByAuthor[stats.name] ?: return@mapNotNull null
                val daysInactive = maxOf(0L, ChronoUnit.DAYS.between(lastSeen.toLocalDate(), lastChatDate))
                if (daysInactive >= GHOST_DAYS_THRESHOLD || stats.percentage < GHOST_PERCENT_THRESHOLD) {
                    GroupGhost(
                        name = stats.name,
                        messageCount = stats.messageCount,
                        percentage = stats.percentage,
                        lastSeenIso = lastSeen.toLocalDate().toString(),
                        daysInactive = daysInactive
                    )
                } else {
                    null
                }
            }.sortedWith(compareByDescending<GroupGhost> { it.daysInactive }.thenBy { it.messageCount })
        }

        // Mentions (@name or first-name word boundary in other people's messages)
        val mentionRegexByName = rankedParticipants.mapNotNull { stats ->
            val firstName = stats.name.trim().split(Regex("\\s+")).firstOrNull()?.lowercase(Locale("pt", "BR"))
            if (firstName.isNullOrEmpty() || firstName.length < 3) {
                null
            } else {
                val pattern = Regex("(?<!\\p{L})@?${Regex.escape(firstName)}(?!\\p{L})", RegexOption.IGNORE_CASE)
                stats.name to pattern
            }
        }
        val mentionCounts = mutableMapOf<String, Int>()
        for (msg in nonSystem) {
            if (msg.kind != MessageKind.TEXT) continue
            for ((targetName, regex) in mentionRegexByName) {
                if (targetName == msg.author) continue
                val count = regex.findAll(msg.text).count()
                if (count > 0) {
                    mentionCounts[targetName] = (mentionCounts[targetName] ?: 0) + count
                }
            }
        }
        val mostMentioned = mentionCounts.entries
            .sortedByDescending { it.value }
            .take(5)
            .map { GroupMention(it.key, it.value) }

        // Fast back-and-forth pairs (<= 10 minutes between different authors)
        val pairCounts = mutableMapOf<Pair<String, String>, Int>()
        for (i in 1 until nonSystem.size) {
            val prev = nonSystem[i - 1]
            val curr = nonSystem[i]
            val a = prev.author!!
            val b = curr.author!!
            if (a == b) continue
            val gap = Duration.between(prev.timestamp, curr.timestamp).seconds
            if (gap in 0..FAST_PAIR_WINDOW_SECONDS) {
                val key = if (a <= b) a to b else b to a
                pairCounts[key] = (pairCounts[key] ?: 0) + 1
            }
        }
        val topPairs = pairCounts.entries
            .sortedByDescending { it.value }
            .take(5)
            .map { GroupPairInteraction(it.key.first, it.key.second, it.value) }

        return GroupMetrics(
            ranking = rankedParticipants,
            fastestResponders = fastest,
            ghosts = ghosts,
            mostMentioned = mostMentioned,
            topPairs = topPairs
        )
    }
}
