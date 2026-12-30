package br.bernardo.meuanalisador.analytics

import br.bernardo.meuanalisador.model.ChatMessage
import br.bernardo.meuanalisador.model.MessageKind
import java.time.temporal.ChronoUnit

data class BasicParticipantCounts(
    val name: String,
    val messageCount: Int,
    val percentage: Double,
    val textCount: Int,
    val wordCount: Int,
    val charCount: Int,
    val avgWordsPerMessage: Double,
    val avgCharsPerMessage: Double,
    val longestMessageChars: Int,
    val longestMessagePreview: String,
    val mediaCount: Int,
    val deletedCount: Int,
    val deletedBySelfCount: Int,
    val callCount: Int
)

data class BasicChatCounts(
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
    val perParticipant: Map<String, BasicParticipantCounts>
)

object StatsCalculator {

    private val WHITESPACE = Regex("\\s+")

    fun compute(messages: List<ChatMessage>): BasicChatCounts {
        val systemMessages = messages.filter { it.kind == MessageKind.SYSTEM }
        val nonSystem = messages.filter { it.kind != MessageKind.SYSTEM && it.author != null }

        val totalMessages = nonSystem.size
        val totalText = nonSystem.count { it.kind == MessageKind.TEXT }
        val totalMedia = nonSystem.count { it.kind == MessageKind.MEDIA }
        val totalDeleted = nonSystem.count { it.kind == MessageKind.DELETED }
        val totalCalls = messages.count { it.kind == MessageKind.CALL }

        val firstMsg = nonSystem.minByOrNull { it.timestamp }
        val lastMsg = nonSystem.maxByOrNull { it.timestamp }
        val spanDays = if (firstMsg != null && lastMsg != null) {
            maxOf(1L, ChronoUnit.DAYS.between(firstMsg.timestamp.toLocalDate(), lastMsg.timestamp.toLocalDate()) + 1L)
        } else {
            0L
        }
        val activeDays = nonSystem.map { it.timestamp.toLocalDate() }.toSet().size

        val byAuthor = nonSystem.groupBy { it.author!! }
        val perParticipant = byAuthor.mapValues { (author, list) ->
            var textCount = 0
            var words = 0
            var chars = 0
            var longestChars = 0
            var longestPreview = ""
            var media = 0
            var deleted = 0
            var deletedSelf = 0
            var calls = 0

            for (msg in list) {
                when (msg.kind) {
                    MessageKind.TEXT -> {
                        textCount++
                        val trimmed = msg.text.trim()
                        val msgWords = if (trimmed.isEmpty()) 0 else trimmed.split(WHITESPACE).count { it.isNotEmpty() }
                        val msgChars = trimmed.length
                        words += msgWords
                        chars += msgChars
                        if (msgChars > longestChars) {
                            longestChars = msgChars
                            longestPreview = truncatePreview(trimmed, 120)
                        }
                    }
                    MessageKind.MEDIA -> media++
                    MessageKind.DELETED -> {
                        deleted++
                        if (msg.isDeletedBySelf) deletedSelf++
                    }
                    MessageKind.CALL -> calls++
                    MessageKind.SYSTEM -> Unit
                }
            }

            BasicParticipantCounts(
                name = author,
                messageCount = list.size,
                percentage = if (totalMessages > 0) (list.size * 100.0) / totalMessages else 0.0,
                textCount = textCount,
                wordCount = words,
                charCount = chars,
                avgWordsPerMessage = if (textCount > 0) words.toDouble() / textCount else 0.0,
                avgCharsPerMessage = if (textCount > 0) chars.toDouble() / textCount else 0.0,
                longestMessageChars = longestChars,
                longestMessagePreview = longestPreview,
                mediaCount = media,
                deletedCount = deleted,
                deletedBySelfCount = deletedSelf,
                callCount = calls
            )
        }

        return BasicChatCounts(
            totalMessages = totalMessages,
            totalTextMessages = totalText,
            totalMedia = totalMedia,
            totalDeleted = totalDeleted,
            totalCalls = totalCalls,
            totalSystem = systemMessages.size,
            firstMessageIso = firstMsg?.timestamp?.toString(),
            lastMessageIso = lastMsg?.timestamp?.toString(),
            firstMessageAuthor = firstMsg?.author,
            firstMessagePreview = firstMsg?.let { truncatePreview(it.text.trim(), 120) },
            spanDays = spanDays,
            activeDays = activeDays,
            perParticipant = perParticipant
        )
    }

    internal fun truncatePreview(text: String, maxLen: Int): String {
        val singleLine = text.replace('\n', ' ').replace(WHITESPACE, " ").trim()
        return if (singleLine.length <= maxLen) singleLine else singleLine.take(maxLen - 1) + "…"
    }
}
