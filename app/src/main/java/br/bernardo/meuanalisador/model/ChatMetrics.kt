package br.bernardo.meuanalisador.model

import kotlinx.serialization.Serializable

@Serializable
data class ParticipantStats(
    val name: String,
    val messageCount: Int,
    val percentage: Double,
    val wordCount: Int,
    val avgWordsPerMessage: Double,
    val avgCharsPerMessage: Double,
    val longestMessageChars: Int,
    val longestMessagePreview: String,
    val mediaCount: Int,
    val deletedCount: Int,
    val deletedBySelfCount: Int,
    val callCount: Int,
    val medianReplySeconds: Long?,
    val avgReplySeconds: Long?,
    val replySamples: Int,
    val initiationsCount: Int,
    val initiationPercentage: Double
)

@Serializable
data class LeftOnReadEvent(
    val waitingAuthor: String,
    val responderAuthor: String,
    val delaySeconds: Long,
    val dateIso: String,
    val preview: String
)

@Serializable
data class WordCount(
    val word: String,
    val count: Int
)

@Serializable
data class WeeklyPoint(
    val weekStartIso: String,
    val count: Int
)

@Serializable
enum class TrendDirection {
    RISING,
    FALLING,
    STEADY
}

@Serializable
data class GroupGhost(
    val name: String,
    val messageCount: Int,
    val percentage: Double,
    val lastSeenIso: String,
    val daysInactive: Long
)

@Serializable
data class GroupMention(
    val name: String,
    val mentionCount: Int
)

@Serializable
data class GroupPairInteraction(
    val first: String,
    val second: String,
    val fastReplyCount: Int
)

@Serializable
data class GroupMetrics(
    val ranking: List<ParticipantStats>,
    val fastestResponders: List<ParticipantStats>,
    val ghosts: List<GroupGhost>,
    val mostMentioned: List<GroupMention>,
    val topPairs: List<GroupPairInteraction>
)

@Serializable
data class ChatMetrics(
    val totalMessages: Int,
    val totalTextMessages: Int,
    val totalMedia: Int,
    val totalDeleted: Int,
    val totalCalls: Int,
    val totalSystem: Int,
    val firstMessageIso: String?,
    val lastMessageIso: String?,
    val firstMessageAuthor: String?,
    val firstMessagePreview: String?,
    val spanDays: Long,
    val activeDays: Int,
    val participants: List<ParticipantStats>,
    val leftOnReadEvents: List<LeftOnReadEvent>,
    val topWordsOverall: List<WordCount>,
    val topWordsByAuthor: Map<String, List<WordCount>>,
    val topBigrams: List<WordCount>,
    val weeklySeries: List<WeeklyPoint>,
    val trend: TrendDirection,
    val trendDeltaPercent: Double,
    val hourlyCounts: List<Int>,
    val weekdayCounts: List<Int>,
    val heatmap7x24: List<List<Int>>,
    val peakHour: Int,
    val peakWeekday: Int,
    val groupMetrics: GroupMetrics? = null
)
