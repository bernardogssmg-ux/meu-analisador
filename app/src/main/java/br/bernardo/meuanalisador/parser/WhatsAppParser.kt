package br.bernardo.meuanalisador.parser

import br.bernardo.meuanalisador.model.ChatMessage
import br.bernardo.meuanalisador.model.DateOrder
import br.bernardo.meuanalisador.model.MessageKind
import br.bernardo.meuanalisador.model.ParsedChat
import java.io.InputStream

object WhatsAppParser {

    // iPhone format: [dd/MM/yy, HH:mm:ss] Author: message
    private val IPHONE_HEADER_REGEX = Regex(
        "^\\[\\s*(\\d{1,2}[/.\\-]\\d{1,2}[/.\\-]\\d{2,4})[\\s,]+(\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[AaPp]\\.?\\s*[Mm]\\.?)?)\\s*\\]\\s*(.*)$"
    )

    // Android format: dd/MM/yyyy, HH:mm - Author: message
    private val ANDROID_HEADER_REGEX = Regex(
        "^(\\d{1,2}[/.\\-]\\d{1,2}[/.\\-]\\d{2,4})[\\s,]+(\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[AaPp]\\.?\\s*[Mm]\\.?)?)\\s*[\\-\u2013\u2014]\\s*(.*)$"
    )

    private class RawEntry(
        val rawDate: RawDate,
        val rawTime: RawTime,
        val payloadLines: MutableList<String>
    )

    fun parseStream(
        inputStream: InputStream,
        fileName: String? = null,
        defaultDateOrder: DateOrder = DateOrder.DMY
    ): ParsedChat {
        val source = ZipChatReader.read(inputStream, fileName)
        return parseText(source.text, source.fileName, defaultDateOrder)
    }

    fun parseBytes(
        bytes: ByteArray,
        fileName: String? = null,
        defaultDateOrder: DateOrder = DateOrder.DMY
    ): ParsedChat {
        val source = ZipChatReader.readBytes(bytes, fileName)
        return parseText(source.text, source.fileName, defaultDateOrder)
    }

    fun parseText(
        rawText: String,
        sourceFileName: String? = null,
        defaultDateOrder: DateOrder = DateOrder.DMY
    ): ParsedChat {
        val normalizedText = rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        val lines = normalizedText.split('\n')
        val rawEntries = mutableListOf<RawEntry>()

        for (rawLine in lines) {
            val cleanedLine = TimestampParser.stripInvisible(rawLine)
            val match = matchHeader(cleanedLine)
            if (match != null) {
                val rawDate = TimestampParser.parseRawDate(match.first)
                val rawTime = TimestampParser.parseRawTime(match.second)
                if (rawDate != null && rawTime != null) {
                    rawEntries.add(
                        RawEntry(
                            rawDate = rawDate,
                            rawTime = rawTime,
                            payloadLines = mutableListOf(match.third)
                        )
                    )
                    continue
                }
            }
            if (rawEntries.isNotEmpty()) {
                rawEntries.last().payloadLines.add(cleanedLine)
            }
        }

        val detectedOrder = TimestampParser.detectDateOrder(
            rawDates = rawEntries.map { it.rawDate },
            defaultOrder = defaultDateOrder
        )

        val messages = mutableListOf<ChatMessage>()
        val participants = linkedSetOf<String>()
        var hasGroupEvent = false

        for (entry in rawEntries) {
            val timestamp = TimestampParser.buildLocalDateTime(
                rawDate = entry.rawDate,
                rawTime = entry.rawTime,
                order = detectedOrder
            ) ?: continue

            val fullPayload = entry.payloadLines.joinToString("\n").trimEnd()
            val (author, body) = splitAuthorAndBody(fullPayload)
            val classification = LineClassifier.classify(author, body)

            if (classification.isGroupEvent) {
                hasGroupEvent = true
            }
            if (author != null && classification.kind != MessageKind.SYSTEM) {
                participants.add(author)
            }

            messages.add(
                ChatMessage(
                    timestamp = timestamp,
                    author = author,
                    text = body,
                    kind = classification.kind,
                    mediaType = classification.mediaType,
                    isDeletedBySelf = classification.isDeletedBySelf
                )
            )
        }

        return ParsedChat(
            messages = messages,
            participants = participants.toList(),
            isGroup = participants.size > 2 || hasGroupEvent,
            sourceFileName = sourceFileName,
            dateOrder = detectedOrder,
            totalRawLines = lines.size
        )
    }

    private fun matchHeader(line: String): Triple<String, String, String>? {
        val trimmed = line.trimStart()
        val iphone = IPHONE_HEADER_REGEX.matchEntire(trimmed)
        if (iphone != null) {
            return Triple(iphone.groupValues[1], iphone.groupValues[2], iphone.groupValues[3])
        }
        val android = ANDROID_HEADER_REGEX.matchEntire(trimmed)
        if (android != null) {
            return Triple(android.groupValues[1], android.groupValues[2], android.groupValues[3])
        }
        return null
    }

    private fun splitAuthorAndBody(payload: String): Pair<String?, String> {
        val separatorIndex = payload.indexOf(": ")
        if (separatorIndex > 0) {
            val candidateAuthor = payload.substring(0, separatorIndex).trim()
            if (!candidateAuthor.contains('\n') && !LineClassifier.looksLikeSystemLine(candidateAuthor)) {
                val body = payload.substring(separatorIndex + 2)
                return candidateAuthor to body
            }
        }
        if (payload.endsWith(":") && !payload.contains('\n')) {
            val candidateAuthor = payload.dropLast(1).trim()
            if (candidateAuthor.isNotEmpty() && !LineClassifier.looksLikeSystemLine(candidateAuthor)) {
                return candidateAuthor to ""
            }
        }
        return null to payload.trim()
    }
}
