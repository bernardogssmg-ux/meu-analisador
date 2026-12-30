package br.bernardo.meuanalisador.model

import kotlinx.serialization.Serializable

@Serializable
data class ScoreCriterion(
    val label: String,
    val points: Int,
    val maxPoints: Int,
    val detail: String
)

@Serializable
data class VerdictReport(
    val score: Int,
    val label: String,
    val summary: String,
    val criteria: List<ScoreCriterion>,
    val highlights: List<String>
)

@Serializable
data class CheckinDelta(
    val previousAnalyzedAtIso: String,
    val daysBetween: Long,
    val deltaMessages: Int,
    val deltaScore: Int,
    val deltaReplySeconds: Long?
)

@Serializable
data class SavedReport(
    val id: String,
    val title: String,
    val analyzedAtIso: String,
    val sourceFileName: String?,
    val isGroup: Boolean,
    val selfParticipant: String?,
    val metrics: ChatMetrics,
    val verdict: VerdictReport
)
