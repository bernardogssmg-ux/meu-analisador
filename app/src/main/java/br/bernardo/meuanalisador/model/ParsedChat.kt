package br.bernardo.meuanalisador.model

enum class DateOrder {
    DMY,
    MDY
}

data class ParsedChat(
    val messages: List<ChatMessage>,
    val participants: List<String>,
    val isGroup: Boolean,
    val sourceFileName: String? = null,
    val dateOrder: DateOrder = DateOrder.DMY,
    val totalRawLines: Int = 0
)
