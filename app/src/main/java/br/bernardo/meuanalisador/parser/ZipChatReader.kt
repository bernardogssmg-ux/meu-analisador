package br.bernardo.meuanalisador.parser

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

data class ChatSource(
    val text: String,
    val fileName: String?
)

object ZipChatReader {

    private val ZIP_MAGIC = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    fun read(inputStream: InputStream, fileName: String? = null): ChatSource {
        val bytes = inputStream.readBytes()
        return readBytes(bytes, fileName)
    }

    fun readBytes(bytes: ByteArray, fileName: String? = null): ChatSource {
        val isZip = hasZipMagic(bytes) || fileName?.lowercase()?.endsWith(".zip") == true
        return if (isZip) {
            readZip(bytes)
        } else {
            ChatSource(
                text = decodeUtf8AndNormalize(bytes),
                fileName = fileName
            )
        }
    }

    private fun readZip(bytes: ByteArray): ChatSource {
        data class TxtCandidate(val name: String, val content: ByteArray)

        val candidates = mutableListOf<TxtCandidate>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                val lower = name.lowercase()
                if (!entry.isDirectory && !lower.startsWith("__macosx/") && lower.endsWith(".txt")) {
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var read = zis.read(buffer)
                    while (read > 0) {
                        out.write(buffer, 0, read)
                        read = zis.read(buffer)
                    }
                    candidates.add(TxtCandidate(name, out.toByteArray()))
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (candidates.isEmpty()) {
            throw IllegalArgumentException("O arquivo .zip não contém nenhum arquivo .txt de conversa.")
        }

        val chosen = pickBestTxt(candidates) { it.name to it.content.size }
        return ChatSource(
            text = decodeUtf8AndNormalize(chosen.content),
            fileName = chosen.name.substringAfterLast('/')
        )
    }

    private fun <T> pickBestTxt(items: List<T>, info: (T) -> Pair<String, Int>): T {
        return items.maxWith(compareBy<T>(
            { item ->
                val base = info(item).first.substringAfterLast('/').lowercase()
                when {
                    base == "_chat.txt" -> 3
                    base.contains("whatsapp") || base.contains("conversa") || base.contains("chat") -> 2
                    else -> 1
                }
            },
            { item -> info(item).second }
        ))
    }

    private fun hasZipMagic(bytes: ByteArray): Boolean {
        if (bytes.size < ZIP_MAGIC.size) return false
        for (i in ZIP_MAGIC.indices) {
            if (bytes[i] != ZIP_MAGIC[i]) return false
        }
        return true
    }

    private fun decodeUtf8AndNormalize(bytes: ByteArray): String {
        val raw = String(bytes, StandardCharsets.UTF_8)
        return raw
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
    }
}
