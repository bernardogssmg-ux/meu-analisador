package br.bernardo.meuanalisador.analytics

import br.bernardo.meuanalisador.model.ChatMessage
import br.bernardo.meuanalisador.model.MediaType
import br.bernardo.meuanalisador.model.MessageKind
import br.bernardo.meuanalisador.model.ParsedChat
import br.bernardo.meuanalisador.model.TrendDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class AnalyticsCalculatorsTest {

    @Test
    fun statsCalculatorComputesTotalsWordsLongestAndKinds() {
        val base = LocalDateTime.of(2026, 5, 1, 10, 0)
        val messages = listOf(
            ChatMessage(base, null, "Criptografia ponta a ponta", MessageKind.SYSTEM),
            ChatMessage(base.plusMinutes(1), "Ana", "Oi tudo bem?", MessageKind.TEXT),
            ChatMessage(base.plusMinutes(2), "Bruno", "Tudo ótimo por aqui, e com você hoje?", MessageKind.TEXT),
            ChatMessage(base.plusDays(2), "Ana", "<Mídia oculta>", MessageKind.MEDIA, MediaType.GENERIC),
            ChatMessage(base.plusDays(2).plusMinutes(1), "Bruno", "Mensagem apagada", MessageKind.DELETED, isDeletedBySelf = false)
        )

        val stats = StatsCalculator.compute(messages)

        assertEquals(4, stats.totalMessages)
        assertEquals(2, stats.totalTextMessages)
        assertEquals(1, stats.totalMedia)
        assertEquals(1, stats.totalDeleted)
        assertEquals(1, stats.totalSystem)
        assertEquals(3L, stats.spanDays)
        assertEquals(2, stats.activeDays)
        assertEquals("Ana", stats.firstMessageAuthor)
        assertEquals(50.0, stats.perParticipant["Ana"]!!.percentage, 0.01)
        assertEquals(3, stats.perParticipant["Ana"]!!.wordCount)
        assertEquals(8, stats.perParticipant["Bruno"]!!.wordCount)
        assertTrue(stats.perParticipant["Bruno"]!!.longestMessageChars > stats.perParticipant["Ana"]!!.longestMessageChars)
    }

    @Test
    fun timingCalculatorMeasuresRepliesInitiationsAndLeftOnRead() {
        val t0 = LocalDateTime.of(2026, 6, 1, 9, 0)
        val messages = listOf(
            ChatMessage(t0, "Ana", "Bom dia", MessageKind.TEXT),                  // init #1 (Ana)
            ChatMessage(t0.plusMinutes(10), "Bruno", "Oi!", MessageKind.TEXT),    // reply Bruno = 600s
            ChatMessage(t0.plusMinutes(14), "Ana", "Como vai?", MessageKind.TEXT), // reply Ana = 240s
            // 5h later -> Bruno replies (leftOnRead >= 4h, reply <= 12h, NOT new session < 6h)
            ChatMessage(t0.plusHours(5).plusMinutes(14), "Bruno", "Corrido aqui", MessageKind.TEXT),
            // 20h later -> Ana starts new session (> 12h so ignored in reply median)
            ChatMessage(t0.plusHours(25).plusMinutes(14), "Ana", "E aí?", MessageKind.TEXT)
        )

        val timing = TimingCalculator.compute(messages)

        val ana = timing.byParticipant["Ana"]!!
        val bruno = timing.byParticipant["Bruno"]!!
        assertEquals(2, ana.initiationsCount)
        assertEquals(0, bruno.initiationsCount)
        assertEquals(100.0, ana.initiationPercentage, 0.01)
        assertEquals(240L, ana.medianReplySeconds)
        assertEquals(1, ana.replySamples) // 20h gap ignored for reply window
        assertEquals(2, bruno.replySamples) // 600s and 18000s
        assertEquals(9300L, bruno.medianReplySeconds) // (600 + 18000) / 2
        assertEquals(2, timing.leftOnReadEvents.size)
        assertEquals("Bruno", timing.leftOnReadEvents.first().waitingAuthor) // 20h wait first
    }

    @Test
    fun wordFrequencyRemovesStopwordsUrlsAndBuildsBigrams() {
        val t0 = LocalDateTime.of(2026, 7, 1, 12, 0)
        val messages = listOf(
            ChatMessage(t0, "Ana", "Vamos tomar café especial https://example.com kkkk", MessageKind.TEXT),
            ChatMessage(t0.plusMinutes(1), "Bruno", "Quero café especial também haha", MessageKind.TEXT),
            ChatMessage(t0.plusMinutes(2), "Ana", "Amanha café especial na padaria", MessageKind.TEXT)
        )

        val freq = WordFrequency.compute(messages)
        val words = freq.overall.map { it.word }

        assertEquals("café", freq.overall.first().word)
        assertEquals(3, freq.overall.first().count)
        assertTrue("especial" in words)
        assertTrue("https" !in words)
        assertTrue("kkkk" !in words)
        assertTrue("vamos" !in words)
        assertEquals("café especial", freq.bigrams.first().word)
        assertEquals(3, freq.bigrams.first().count)
    }

    @Test
    fun timeSeriesDetectsRisingTrendAndHeatmapPeak() {
        val startMonday = LocalDateTime.of(2026, 1, 5, 20, 0) // Monday 20:00
        val messages = mutableListOf<ChatMessage>()
        // 4 early weeks: 2 msgs/week
        for (w in 0..3) {
            repeat(2) { i ->
                messages.add(ChatMessage(startMonday.plusWeeks(w.toLong()).plusMinutes(i.toLong()), "Ana", "oi", MessageKind.TEXT))
            }
        }
        // 4 recent weeks: 6 msgs/week
        for (w in 4..7) {
            repeat(6) { i ->
                messages.add(ChatMessage(startMonday.plusWeeks(w.toLong()).plusMinutes(i.toLong()), "Bruno", "oi", MessageKind.TEXT))
            }
        }

        val ts = TimeSeriesCalc.compute(messages)

        assertEquals(8, ts.weeklySeries.size)
        assertEquals(TrendDirection.RISING, ts.trend)
        assertEquals(200.0, ts.trendDeltaPercent, 0.1)
        assertEquals(20, ts.peakHour)
        assertEquals(0, ts.peakWeekday) // Monday
        assertEquals(32, ts.heatmap7x24[0][20])
    }

    @Test
    fun groupCalculatorComputesFastestGhostsMentionsAndPairs() {
        val t0 = LocalDateTime.of(2026, 3, 1, 10, 0)
        val messages = listOf(
            ChatMessage(t0, "Ana", "Oi @Bruno tudo certo?", MessageKind.TEXT),
            ChatMessage(t0.plusMinutes(2), "Bruno", "Oi Ana! Cade o Carlos?", MessageKind.TEXT),
            ChatMessage(t0.plusMinutes(4), "Ana", "Carlos sumiu", MessageKind.TEXT),
            ChatMessage(t0.plusMinutes(5), "Bruno", "Verdade Ana", MessageKind.TEXT),
            ChatMessage(t0.plusMinutes(6), "Carlos", "Voltei!", MessageKind.TEXT),
            // 20 days later only Ana and Bruno talk -> Carlos becomes ghost
            ChatMessage(t0.plusDays(20), "Ana", "Bora sair Bruno", MessageKind.TEXT),
            ChatMessage(t0.plusDays(20).plusMinutes(3), "Bruno", "Bora!", MessageKind.TEXT)
        )
        val parsed = ParsedChat(messages, listOf("Ana", "Bruno", "Carlos"), isGroup = true)
        val report = ChatAnalyzer.analyze(parsed, selfParticipant = "Ana")
        val group = report.metrics.groupMetrics

        assertNotNull(group)
        assertEquals("Ana", group!!.ranking.first().name)
        assertTrue(group.fastestResponders.isNotEmpty())
        assertTrue(group.ghosts.any { it.name == "Carlos" && it.daysInactive >= 14 })
        assertTrue(group.mostMentioned.any { it.name == "Bruno" })
        assertTrue(group.mostMentioned.any { it.name == "Carlos" })
        assertEquals("Ana", group.topPairs.first().first)
        assertEquals("Bruno", group.topPairs.first().second)
    }

    @Test
    fun checkinComparatorComputesDeltas() {
        val t0 = LocalDateTime.of(2026, 4, 1, 10, 0)
        val oldChat = ParsedChat(
            listOf(
                ChatMessage(t0, "Ana", "oi", MessageKind.TEXT),
                ChatMessage(t0.plusMinutes(20), "Bruno", "oi", MessageKind.TEXT)
            ),
            listOf("Ana", "Bruno"),
            isGroup = false
        )
        val newChat = ParsedChat(
            listOf(
                ChatMessage(t0, "Ana", "oi", MessageKind.TEXT),
                ChatMessage(t0.plusMinutes(5), "Bruno", "oi", MessageKind.TEXT),
                ChatMessage(t0.plusMinutes(7), "Ana", "tudo bem", MessageKind.TEXT)
            ),
            listOf("Ana", "Bruno"),
            isGroup = false
        )

        val r1 = ChatAnalyzer.analyze(oldChat, "Ana", now = LocalDateTime.of(2026, 4, 2, 10, 0))
        val r2 = ChatAnalyzer.analyze(newChat, "Ana", now = LocalDateTime.of(2026, 4, 7, 10, 0))
        val delta = CheckinComparator.compare(r1, r2)

        assertEquals(5L, delta.daysBetween)
        assertEquals(1, delta.deltaMessages)
        assertEquals(-900L, delta.deltaReplySeconds) // Bruno got 15 min faster
    }
}
