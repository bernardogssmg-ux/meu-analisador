package br.bernardo.meuanalisador.model

import java.time.LocalDateTime

enum class MessageKind {
    TEXT,
    MEDIA,
    DELETED,
    CALL,
    SYSTEM
}

enum class MediaType {
    NONE,
    IMAGE,
    VIDEO,
    AUDIO,
    STICKER,
    GIF,
    DOCUMENT,
    CONTACT,
    LOCATION,
    POLL,
    GENERIC
}

data class ChatMessage(
    val timestamp: LocalDateTime,
    val author: String?,
    val text: String,
    val kind: MessageKind,
    val mediaType: MediaType = MediaType.NONE,
    val isDeletedBySelf: Boolean = false
)
