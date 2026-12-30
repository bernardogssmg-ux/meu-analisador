package br.bernardo.meuanalisador.verdict

import br.bernardo.meuanalisador.analytics.ChatAnalyzer
import br.bernardo.meuanalisador.model.ChatMessage
import br.bernardo.meuanalisador.model.MessageKind
import br.bernardo.meuanalisador.model.ParsedChat
import br.bernardo.meuanalisador.storage.ReportRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDateTime

class RuleBasedVerdictTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun balancedChatScoresHigh() {
        val base = LocalDateTime.of(2026, 8, 1, 10, 0)
        val msgs = mutableListOf<ChatMessage>()
        for (day in 0L..9L) {
            val starter = if (day % 2 == 0L) "Ana" else "Bruno"
            val other = if (starter == "Ana") "Bruno" else "Ana"
            val d = base.plusDays(day)
            msgs.add(ChatMessage(d, starter, "Oi tudo bem como foi o dia hoje", MessageKind.TEXT))
            msgs.add(ChatMessage(d.plusMinutes(4), other, "Tudo ótimo por aqui obrigado por perguntar", MessageKind.TEXT))
            msgs.add(ChatMessage(d.plusMinutes(8), starter, "Que bom vamos combinar algo sexta", MessageKind.TEXT))
            msgs.add(ChatMessage(d.plusMinutes(12), other, "Com certeza vamos marcar sim", MessageKind.TEXT))
        }
        val report = ChatAnalyzer.analyze(
            ParsedChat(msgs, listOf("Ana", "Bruno"), isGroup = false),
            selfParticipant = "Ana"
        )

        assertTrue("Expected score >= 75, got ${report.verdict.score}", report.verdict.score >= 75)
        assertEquals(5, report.verdict.criteria.size)
        assertTrue(report.verdict.highlights.isNotEmpty())
    }

    @Test
    fun unbalancedSlowChatScoresMuchLower() {
        val base = LocalDateTime.of(2026, 8, 1, 10, 0)
        val msgs = mutableListOf<ChatMessage>()
        for (day in 0L..4L) {
            val d = base.plusDays(day)
            msgs.add(ChatMessage(d, "Ana", "Oi tudo bem como foi sua semana tentando puxar assunto $day", MessageKind.TEXT))
            msgs.add(ChatMessage(d.plusMinutes(2), "Ana", "Lembrei de uma coisa super legal pra te contar hoje", MessageKind.TEXT))
            msgs.add(ChatMessage(d.plusMinutes(4), "Ana", "Me avisa quando conseguir ver as mensagens tá bom", MessageKind.TEXT))
            msgs.add(ChatMessage(d.plusHours(5), "Bruno", "ok", MessageKind.TEXT))
            msgs.add(ChatMessage(d.plusHours(5).plusMinutes(1), "Ana", "Tranquilo qualquer coisa conversamos melhor depois", MessageKind.TEXT))
        }

        val report = ChatAnalyzer.analyze(
            ParsedChat(msgs, listOf("Ana", "Bruno"), isGroup = false),
            selfParticipant = "Ana"
        )

        assertTrue("Expected low score < 45, got ${report.verdict.score}", report.verdict.score < 45)
    }

    @Test
    fun groupVerdictProducesValidScoreAndCriteria() {
        val base = LocalDateTime.of(2026, 9, 1, 12, 0)
        val msgs = listOf(
            ChatMessage(base, "Ana", "Pessoal bora jogar?", MessageKind.TEXT),
            ChatMessage(base.plusMinutes(3), "Bruno", "Bora!", MessageKind.TEXT),
            ChatMessage(base.plusMinutes(5), "Carla", "Topo sim", MessageKind.TEXT),
            ChatMessage(base.plusDays(1), "Bruno", "Hoje 20h?", MessageKind.TEXT),
            ChatMessage(base.plusDays(1).plusMinutes(4), "Carla", "Fechado", MessageKind.TEXT),
            ChatMessage(base.plusDays(1).plusMinutes(6), "Ana", "Estarei lá", MessageKind.TEXT)
        )
        val report = ChatAnalyzer.analyze(
            ParsedChat(msgs, listOf("Ana", "Bruno", "Carla"), isGroup = true),
            selfParticipant = "Ana"
        )

        assertTrue(report.verdict.score in 0..100)
        assertEquals(4, report.verdict.criteria.size)
        assertNotNull(report.metrics.groupMetrics)
    }

    @Test
    fun reportRepositoryRoundTripsWithoutStoringFullRawChat() {
        val secretLine = "SEGREDO_UNICO_NAO_PERSISTIR_CORPO_COMPLETO_12345"
        val base = LocalDateTime.of(2026, 10, 1, 9, 0)
        val msgs = listOf(
            ChatMessage(base, "Ana", "Mensagem inicial longa", MessageKind.TEXT),
            ChatMessage(base.plusMinutes(2), "Bruno", "Outra msg $secretLine com bastante texto antes e depois para não ser a maior ou primeira", MessageKind.TEXT),
            ChatMessage(base.plusMinutes(5), "Ana", "Beleza combinado!", MessageKind.TEXT)
        )
        val dir = tempFolder.newFolder("reports")
        val repo = ReportRepository(dir)
        val report = ChatAnalyzer.analyze(
            ParsedChat(msgs, listOf("Ana", "Bruno"), isGroup = false),
            selfParticipant = "Ana",
            now = LocalDateTime.of(2026, 10, 2, 10, 0)
        )
        // Save a second match first to verify findPreviousMatch
        val older = report.copy(id = "older-id", analyzedAtIso = "2026-10-01T10:00")
        repo.save(older)
        repo.save(report)

        val listed = repo.listAll()
        assertEquals(2, listed.size)
        assertEquals(report.id, listed.first().id)

        val match = repo.findPreviousMatch(report)
        assertNotNull(match)
        assertEquals("older-id", match!!.id)

        // Confirm raw JSON stores summary only (full arbitrary chat history is never dumped as messages[])
        val rawJson = File(dir, "${report.id}.json").readText(Charsets.UTF_8)
        assertFalse(rawJson.contains("\"messages\":["))

        assertTrue(repo.delete("older-id"))
        assertEquals(1, repo.listAll().size)
    }
}
