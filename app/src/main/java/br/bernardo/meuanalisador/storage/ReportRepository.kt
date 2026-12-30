package br.bernardo.meuanalisador.storage

import br.bernardo.meuanalisador.model.SavedReport
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class ReportRepository(private val storageDir: File) {

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
    }

    init {
        if (!storageDir.exists()) {
            storageDir.mkdirs()
        }
    }

    fun save(report: SavedReport) {
        if (!storageDir.exists()) storageDir.mkdirs()
        val safeId = report.id.replace(Regex("[^a-zA-Z0-9_-]"), "")
        require(safeId.isNotEmpty()) { "ID de relatório inválido" }
        val file = File(storageDir, "$safeId.json")
        file.writeText(json.encodeToString(report), Charsets.UTF_8)
    }

    fun listAll(): List<SavedReport> {
        if (!storageDir.exists()) return emptyList()
        return storageDir.listFiles { f -> f.isFile && f.extension.lowercase() == "json" }
            .orEmpty()
            .mapNotNull { file ->
                runCatching { json.decodeFromString<SavedReport>(file.readText(Charsets.UTF_8)) }.getOrNull()
            }
            .sortedByDescending { it.analyzedAtIso }
    }

    fun delete(id: String): Boolean {
        val safeId = id.replace(Regex("[^a-zA-Z0-9_-]"), "")
        val file = File(storageDir, "$safeId.json")
        return file.exists() && file.delete()
    }

    fun findPreviousMatch(report: SavedReport): SavedReport? {
        val targetParticipants = report.metrics.participants.map { it.name }.toSet()
        return listAll().firstOrNull { existing ->
            existing.id != report.id &&
                existing.isGroup == report.isGroup &&
                (existing.metrics.participants.map { it.name }.toSet() == targetParticipants ||
                    existing.title.equals(report.title, ignoreCase = true))
        }
    }
}
