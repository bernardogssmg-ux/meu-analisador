package br.bernardo.meuanalisador.parser

import br.bernardo.meuanalisador.model.MediaType
import br.bernardo.meuanalisador.model.MessageKind
import java.util.Locale

data class ClassificationResult(
    val kind: MessageKind,
    val mediaType: MediaType = MediaType.NONE,
    val isDeletedBySelf: Boolean = false,
    val isGroupEvent: Boolean = false
)

object LineClassifier {

    private val DELETED_SELF_PATTERNS = listOf(
        "você apagou esta mensagem",
        "voce apagou esta mensagem",
        "você excluiu esta mensagem",
        "voce excluiu esta mensagem",
        "you deleted this message",
        "eliminaste este mensaje"
    )

    private val DELETED_OTHER_PATTERNS = listOf(
        "mensagem apagada",
        "esta mensagem foi apagada",
        "this message was deleted",
        "se eliminó este mensaje",
        "se elimino este mensaje"
    )

    private val SYSTEM_PATTERNS = listOf(
        "as mensagens e as ligações são protegidas com a criptografia de ponta a ponta",
        "as mensagens e chamadas são protegidas com a criptografia de ponta a ponta",
        "messages and calls are end-to-end encrypted",
        "los mensajes y las llamadas están cifrados de extremo a extremo",
        "criou o grupo",
        "created group",
        "creó el grupo",
        "adicionou",
        "added you",
        "added ",
        "añadió",
        "removeu",
        "removed ",
        "eliminó a",
        "saiu",
        "left",
        "salió",
        "entrou usando o link",
        "joined using this group's invite link",
        "mudou a imagem deste grupo",
        "mudou o nome do grupo",
        "mudou a descrição do grupo",
        "changed the subject",
        "changed this group's icon",
        "changed their phone number",
        "mudou de número",
        "código de segurança",
        "security code changed"
    )

    private val GROUP_EVENT_PATTERNS = listOf(
        "criou o grupo",
        "created group",
        "creó el grupo",
        "entrou usando o link",
        "joined using this group's invite link",
        "mudou a imagem deste grupo",
        "mudou o nome do grupo",
        "mudou a descrição do grupo",
        "changed the subject",
        "changed this group's icon",
        "adicionou",
        "added you",
        "saiu",
        "left"
    )

    private val CALL_PATTERNS = listOf(
        "chamada de voz perdida",
        "chamada de vídeo perdida",
        "chamada de video perdida",
        "ligação de voz perdida",
        "ligação de vídeo perdida",
        "chamada de voz",
        "chamada de vídeo",
        "chamada de video",
        "ligação de voz",
        "ligação de vídeo",
        "missed voice call",
        "missed video call",
        "voice call",
        "video call",
        "llamada de voz perdida",
        "videollamada perdida",
        "llamada perdida"
    )

    private val MEDIA_ATTACHED_REGEX = Regex(
        "^(?:<\\s*(?:anexado|attached|adjunto)\\s*:[^>]+>|.+\\((?:arquivo anexado|file attached|archivo adjunto)\\))$",
        RegexOption.IGNORE_CASE
    )

    fun classify(author: String?, body: String): ClassificationResult {
        val normalized = TimestampParser.stripInvisible(body).trim().lowercase(Locale.ROOT)

        if (author == null) {
            val isGroupEvt = GROUP_EVENT_PATTERNS.any { normalized.contains(it) }
            val isCall = CALL_PATTERNS.any { normalized == it || normalized.startsWith("$it ") }
            return if (isCall) {
                ClassificationResult(kind = MessageKind.CALL)
            } else {
                ClassificationResult(kind = MessageKind.SYSTEM, isGroupEvent = isGroupEvt)
            }
        }

        if (DELETED_SELF_PATTERNS.any { normalized == it || normalized.endsWith(it) }) {
            return ClassificationResult(kind = MessageKind.DELETED, isDeletedBySelf = true)
        }
        if (DELETED_OTHER_PATTERNS.any { normalized == it || normalized.endsWith(it) }) {
            return ClassificationResult(kind = MessageKind.DELETED, isDeletedBySelf = false)
        }

        if (CALL_PATTERNS.any { normalized == it }) {
            return ClassificationResult(kind = MessageKind.CALL)
        }

        val mediaType = detectMediaType(normalized)
        if (mediaType != MediaType.NONE) {
            return ClassificationResult(kind = MessageKind.MEDIA, mediaType = mediaType)
        }

        return ClassificationResult(kind = MessageKind.TEXT)
    }

    fun looksLikeSystemLine(text: String): Boolean {
        val normalized = TimestampParser.stripInvisible(text).trim().lowercase(Locale.ROOT)
        return SYSTEM_PATTERNS.any { normalized.contains(it) }
    }

    private fun detectMediaType(normalized: String): MediaType {
        return when {
            normalized == "<mídia oculta>" ||
                normalized == "<midia oculta>" ||
                normalized == "<arquivo de mídia oculto>" ||
                normalized == "<arquivo de midia oculto>" ||
                normalized == "<media omitted>" ||
                normalized == "<multimedia omitido>" -> MediaType.GENERIC

            normalized == "imagem ocultada" || normalized == "image omitted" || normalized == "imagen omitida" -> MediaType.IMAGE
            normalized == "vídeo ocultado" || normalized == "video ocultado" || normalized == "video omitted" || normalized == "video omitido" -> MediaType.VIDEO
            normalized == "áudio ocultado" || normalized == "audio ocultado" || normalized == "audio omitted" || normalized == "audio omitido" -> MediaType.AUDIO
            normalized == "figurinha ocultada" || normalized == "sticker omitted" || normalized == "sticker omitido" -> MediaType.STICKER
            normalized == "gif omitido" || normalized == "gif omitted" -> MediaType.GIF
            normalized == "documento ocultado" || normalized == "document omitted" || normalized == "documento omitido" -> MediaType.DOCUMENT
            normalized == "cartão de contato ocultado" || normalized == "cartao de contato ocultado" || normalized == "contact card omitted" -> MediaType.CONTACT
            normalized == "localização ocultada" || normalized == "localizacao ocultada" || normalized == "location omitted" -> MediaType.LOCATION
            normalized.startsWith("enquete:") || normalized.startsWith("poll:") -> MediaType.POLL
            MEDIA_ATTACHED_REGEX.matches(normalized) -> inferAttachedMediaType(normalized)
            else -> MediaType.NONE
        }
    }

    private fun inferAttachedMediaType(normalized: String): MediaType {
        return when {
            normalized.contains(".jpg") || normalized.contains(".jpeg") || normalized.contains(".png") || normalized.contains(".webp") && normalized.contains("img") -> MediaType.IMAGE
            normalized.contains(".webp") || normalized.contains("stk-") -> MediaType.STICKER
            normalized.contains(".mp4") || normalized.contains(".mov") -> MediaType.VIDEO
            normalized.contains(".opus") || normalized.contains(".ogg") || normalized.contains(".m4a") || normalized.contains(".mp3") -> MediaType.AUDIO
            normalized.contains(".gif") -> MediaType.GIF
            normalized.contains(".pdf") || normalized.contains(".doc") || normalized.contains(".txt") -> MediaType.DOCUMENT
            normalized.contains(".vcf") -> MediaType.CONTACT
            else -> MediaType.GENERIC
        }
    }
}
