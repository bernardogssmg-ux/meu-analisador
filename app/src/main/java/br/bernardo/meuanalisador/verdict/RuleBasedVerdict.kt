package br.bernardo.meuanalisador.verdict

import br.bernardo.meuanalisador.model.ChatMetrics
import br.bernardo.meuanalisador.model.ScoreCriterion
import br.bernardo.meuanalisador.model.TrendDirection
import br.bernardo.meuanalisador.model.VerdictReport
import kotlin.math.abs
import kotlin.math.roundToInt

object RuleBasedVerdict {

    fun evaluate(
        metrics: ChatMetrics,
        isGroup: Boolean,
        selfParticipant: String?
    ): VerdictReport {
        if (metrics.totalMessages == 0 || metrics.participants.isEmpty()) {
            return VerdictReport(
                score = 0,
                label = "Sem dados suficientes",
                summary = "Nenhuma mensagem válida encontrada para calcular a pontuação.",
                criteria = emptyList(),
                highlights = emptyList()
            )
        }

        return if (isGroup || metrics.participants.size > 2) {
            evaluateGroup(metrics, selfParticipant)
        } else {
            evaluateDirect(metrics, selfParticipant)
        }
    }

    private fun evaluateDirect(
        metrics: ChatMetrics,
        selfParticipant: String?
    ): VerdictReport {
        val self = metrics.participants.firstOrNull { it.name == selfParticipant }
            ?: metrics.participants.first()
        val other = metrics.participants.firstOrNull { it.name != self.name }

        if (other == null) {
            return VerdictReport(
                score = 0,
                label = "Apenas 1 participante",
                summary = "Foram encontradas mensagens de somente uma pessoa.",
                criteria = emptyList(),
                highlights = listOf("${self.name} enviou todas as ${self.messageCount} mensagens.")
            )
        }

        // 1. Equilíbrio de mensagens (0-25)
        val selfShare = self.percentage / 100.0
        val msgBalancePts = (25.0 * (1.0 - abs(selfShare - 0.5) * 2.0)).roundToInt().coerceIn(0, 25)
        val msgBalanceDetail = "${self.name}: ${formatPct(self.percentage)} · ${other.name}: ${formatPct(other.percentage)}"

        // 2. Equilíbrio de iniciativa (0-20)
        val totalSessions = self.initiationsCount + other.initiationsCount
        val initPts = if (totalSessions >= 2) {
            val initShare = self.initiationsCount.toDouble() / totalSessions
            (20.0 * (1.0 - abs(initShare - 0.5) * 2.0)).roundToInt().coerceIn(0, 20)
        } else {
            12
        }
        val initDetail = if (totalSessions >= 2) {
            "${self.name} iniciou ${self.initiationsCount}x (${formatPct(self.initiationsCount * 100.0 / totalSessions)}) · ${other.name} iniciou ${other.initiationsCount}x"
        } else {
            "Poucas sessões distintas para medir iniciativa"
        }

        // 3. Velocidade e simetria de resposta (0-25)
        val mSelf = self.medianReplySeconds
        val mOther = other.medianReplySeconds
        val replyPts: Int
        val replyDetail: String
        if (mSelf != null && mOther != null && self.replySamples >= 1 && other.replySamples >= 1) {
            val avgMedian = (mSelf + mOther) / 2.0
            val speedPts = when {
                avgMedian <= 5 * 60 -> 13
                avgMedian <= 15 * 60 -> 11
                avgMedian <= 45 * 60 -> 9
                avgMedian <= 2 * 3600 -> 6
                avgMedian <= 6 * 3600 -> 3
                else -> 1
            }
            val minM = minOf(mSelf, mOther).coerceAtLeast(1L).toDouble()
            val maxM = maxOf(mSelf, mOther).coerceAtLeast(1L).toDouble()
            val symPts = (12.0 * (minM / maxM)).roundToInt().coerceIn(0, 12)
            replyPts = (speedPts + symPts).coerceIn(0, 25)
            replyDetail = "Mediana ${self.name}: ${shortDuration(mSelf)} · ${other.name}: ${shortDuration(mOther)}"
        } else {
            replyPts = 12
            replyDetail = "Amostras insuficientes de tempo de resposta"
        }

        // 4. Constância e tendência recente (0-20)
        val density = if (metrics.spanDays > 0) metrics.activeDays.toDouble() / metrics.spanDays else 0.0
        val densityPts = (density.coerceAtMost(1.0) * 12.0).roundToInt().coerceIn(0, 12)
        val trendPts = when (metrics.trend) {
            TrendDirection.RISING -> 8
            TrendDirection.STEADY -> 5
            TrendDirection.FALLING -> 2
        }
        val constPts = (densityPts + trendPts).coerceIn(0, 20)
        val trendText = when (metrics.trend) {
            TrendDirection.RISING -> "em alta"
            TrendDirection.STEADY -> "estável"
            TrendDirection.FALLING -> "em queda"
        }
        val constDetail = "${metrics.activeDays}/${metrics.spanDays} dias ativos · tendência $trendText (${signedPct(metrics.trendDeltaPercent)})"

        // 5. Profundidade e poucos vácuos (0-10)
        val depthPts = if (self.avgWordsPerMessage > 0 && other.avgWordsPerMessage > 0) {
            val minW = minOf(self.avgWordsPerMessage, other.avgWordsPerMessage)
            val maxW = maxOf(self.avgWordsPerMessage, other.avgWordsPerMessage)
            (6.0 * (minW / maxW)).roundToInt().coerceIn(0, 6)
        } else {
            3
        }
        val longWaits = metrics.leftOnReadEvents.count { it.delaySeconds >= 24L * 3600L }
        val waitPts = (4 - longWaits).coerceIn(0, 4)
        val effortPts = (depthPts + waitPts).coerceIn(0, 10)
        val effortDetail = "Média de palavras ${formatOne(self.avgWordsPerMessage)} vs ${formatOne(other.avgWordsPerMessage)} · $longWaits vácuo(s) ≥ 24h"

        val totalScore = (msgBalancePts + initPts + replyPts + constPts + effortPts).coerceIn(0, 100)
        val label = when {
            totalScore >= 80 -> "Muito equilibrada"
            totalScore >= 65 -> "Equilibrada"
            totalScore >= 45 -> "Assimetria moderada"
            totalScore >= 25 -> "Desequilibrada"
            else -> "Baixa reciprocidade"
        }
        val summary = "Pontuação calculada por 5 regras locais transparentes, sem IA externa."

        val highlights = buildList {
            if (totalSessions >= 2) {
                val initiator = if (self.initiationsCount >= other.initiationsCount) self else other
                val share = initiator.initiationsCount * 100.0 / totalSessions
                add("${initiator.name} iniciou ${formatPct(share)} das conversas (${initiator.initiationsCount} de $totalSessions).")
            }
            if (mSelf != null && mOther != null) {
                add("Tempo mediano de resposta: ${self.name} em ${shortDuration(mSelf)}, ${other.name} em ${shortDuration(mOther)}.")
            }
            add("Volume recente $trendText (${signedPct(metrics.trendDeltaPercent)}).")
            val deletedTotal = self.deletedCount + other.deletedCount
            if (deletedTotal > 0) {
                add("$deletedTotal mensagem(ns) apagada(s) registrada(s) no período.")
            }
            if (longWaits > 0) {
                add("$longWaits intervalo(s) sem resposta de 24h ou mais.")
            }
        }

        return VerdictReport(
            score = totalScore,
            label = label,
            summary = summary,
            criteria = listOf(
                ScoreCriterion("Equilíbrio de mensagens", msgBalancePts, 25, msgBalanceDetail),
                ScoreCriterion("Iniciativa de conversa", initPts, 20, initDetail),
                ScoreCriterion("Resposta e simetria", replyPts, 25, replyDetail),
                ScoreCriterion("Constância e tendência", constPts, 20, constDetail),
                ScoreCriterion("Profundidade e vácuos", effortPts, 10, effortDetail)
            ),
            highlights = highlights
        )
    }

    private fun evaluateGroup(
        metrics: ChatMetrics,
        selfParticipant: String?
    ): VerdictReport {
        val count = metrics.participants.size.coerceAtLeast(1)
        val topShare = (metrics.participants.firstOrNull()?.percentage ?: 100.0) / 100.0
        val distPts = (30.0 * (1.0 - ((topShare - (1.0 / count)).coerceAtLeast(0.0) / (1.0 - (1.0 / count)).coerceAtLeast(0.01))))
            .roundToInt().coerceIn(0, 30)

        val density = if (metrics.spanDays > 0) metrics.activeDays.toDouble() / metrics.spanDays else 0.0
        val trendBonus = when (metrics.trend) {
            TrendDirection.RISING -> 10
            TrendDirection.STEADY -> 6
            TrendDirection.FALLING -> 2
        }
        val rhythmPts = ((density.coerceAtMost(1.0) * 15.0).roundToInt() + trendBonus).coerceIn(0, 25)

        val medians = metrics.participants.mapNotNull { it.medianReplySeconds }
        val speedPts = if (medians.isNotEmpty()) {
            val avg = medians.average()
            when {
                avg <= 10 * 60 -> 25
                avg <= 30 * 60 -> 20
                avg <= 2 * 3600 -> 14
                avg <= 6 * 3600 -> 9
                else -> 4
            }
        } else {
            12
        }

        val ghostsCount = metrics.groupMetrics?.ghosts?.size ?: 0
        val activeRatio = ((count - ghostsCount).coerceAtLeast(0)).toDouble() / count
        val activePts = (activeRatio * 20.0).roundToInt().coerceIn(0, 20)

        val totalScore = (distPts + rhythmPts + speedPts + activePts).coerceIn(0, 100)
        val label = when {
            totalScore >= 80 -> "Grupo muito ativo"
            totalScore >= 60 -> "Grupo ativo"
            totalScore >= 40 -> "Movimento moderado"
            else -> "Grupo esfriando"
        }

        val highlights = buildList {
            metrics.participants.firstOrNull()?.let { leader ->
                add("${leader.name} lidera com ${formatPct(leader.percentage)} das mensagens (${leader.messageCount}).")
            }
            if (selfParticipant != null) {
                val rankIndex = metrics.participants.indexOfFirst { it.name == selfParticipant }
                if (rankIndex >= 0) {
                    val me = metrics.participants[rankIndex]
                    add("Você (${me.name}) está em #${rankIndex + 1} com ${formatPct(me.percentage)} das mensagens.")
                }
            }
            if (ghostsCount > 0) {
                add("$ghostsCount participante(s) com baixa atividade ou inatividade recente.")
            }
            add("Tendência recente: ${if (metrics.trend == TrendDirection.RISING) "em alta" else if (metrics.trend == TrendDirection.FALLING) "em queda" else "estável"} (${signedPct(metrics.trendDeltaPercent)}).")
        }

        return VerdictReport(
            score = totalScore,
            label = label,
            summary = "Índice local de vitalidade do grupo, calculado com 4 regras transparentes.",
            criteria = listOf(
                ScoreCriterion("Distribuição de falas", distPts, 30, "Maior participação: ${formatPct(topShare * 100.0)}"),
                ScoreCriterion("Ritmo e tendência", rhythmPts, 25, "${metrics.activeDays}/${metrics.spanDays} dias ativos (${signedPct(metrics.trendDeltaPercent)})"),
                ScoreCriterion("Agilidade de resposta", speedPts, 25, if (medians.isNotEmpty()) "Mediana média: ${shortDuration(medians.average().toLong())}" else "Sem amostras suficientes"),
                ScoreCriterion("Membros ativos", activePts, 20, "${count - ghostsCount} de $count ativos")
            ),
            highlights = highlights
        )
    }

    private fun formatPct(value: Double): String = "${value.roundToInt()}%"
    private fun signedPct(value: Double): String = (if (value > 0) "+" else "") + "${value.roundToInt()}%"
    private fun formatOne(value: Double): String = String.format("%.1f", value)

    private fun shortDuration(seconds: Long): String {
        return when {
            seconds < 60 -> "${seconds}s"
            seconds < 3600 -> "${seconds / 60} min"
            seconds < 86400 -> {
                val h = seconds / 3600
                val m = (seconds % 3600) / 60
                if (m == 0L) "${h}h" else "${h}h ${m}m"
            }
            else -> "${seconds / 86400}d ${(seconds % 86400) / 3600}h"
        }
    }
}
