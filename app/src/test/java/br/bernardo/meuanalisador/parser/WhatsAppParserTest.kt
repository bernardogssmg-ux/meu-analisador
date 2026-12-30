package br.bernardo.meuanalisador.parser

import br.bernardo.meuanalisador.model.DateOrder
import br.bernardo.meuanalisador.model.MediaType
import br.bernardo.meuanalisador.model.MessageKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WhatsAppParserTest {

    @Test
    fun parsesAndroidDmy24hAndColonsInText() {
        val chat = """
            27/12/2026 19:05 - As mensagens e as ligações são protegidas com a criptografia de ponta a ponta.
            27/12/2026 19:06 - Ana: Oi! Reunião às 20:30, link: https://example.org/a:b
            27/12/2026 19:07 - Bruno: Fechado, até lá.
        """.trimIndent()

        val result = WhatsAppParser.parseText(chat)

        assertEquals(DateOrder.DMY, result.dateOrder)
        assertFalse(result.isGroup)
        assertEquals(listOf("Ana", "Bruno"), result.participants)
        assertEquals(3, result.messages.size)

        val sys = result.messages[0]
        assertEquals(MessageKind.SYSTEM, sys.kind)
        assertNull(sys.author)

        val m1 = result.messages[1]
        assertEquals(LocalDateTime.of(2026, 12, 27, 19, 6), m1.timestamp)
        assertEquals("Ana", m1.author)
        assertEquals("Oi! Reunião às 20:30, link: https://example.org/a:b", m1.text)
        assertEquals(MessageKind.TEXT, m1.kind)
    }

    @Test
    fun parsesIphoneBracket2DigitYearWithInvisibleUnicodeChars() {
        val lrm = "\u200E"
        val nnbsp = "\u202F"
        val chat = "\uFEFF" + listOf(
            "${lrm}[15/03/26, 09:12:45] Carla: Bom dia!",
            "${lrm}[15/03/26, 09:15:02${nnbsp}AM] Diego: Tudo certo?",
            "${lrm}[15/03/26, 02:30:10${nnbsp}PM] Carla: Sim!"
        ).joinToString("\n")

        val result = WhatsAppParser.parseText(chat)

        assertEquals(DateOrder.DMY, result.dateOrder)
        assertEquals(3, result.messages.size)
        assertEquals(LocalDateTime.of(2026, 3, 15, 9, 12, 45), result.messages[0].timestamp)
        assertEquals("Carla", result.messages[0].author)
        assertEquals(LocalDateTime.of(2026, 3, 15, 9, 15, 2), result.messages[1].timestamp)
        assertEquals("Diego", result.messages[1].author)
        assertEquals(LocalDateTime.of(2026, 3, 15, 14, 30, 10), result.messages[2].timestamp)
    }

    @Test
    fun detectsMdyAndHandlesAmPmNoonAndMidnight() {
        val chat = """
            12/25/25, 12:05 AM - Alex: Meia-noite!
            12/25/25, 12:30 PM - Sam: Meio-dia!
            12/25/25, 9:45 p.m. - Alex: Boa noite!
        """.trimIndent()

        val result = WhatsAppParser.parseText(chat)

        assertEquals(DateOrder.MDY, result.dateOrder)
        assertEquals(LocalDateTime.of(2025, 12, 25, 0, 5), result.messages[0].timestamp)
        assertEquals(LocalDateTime.of(2025, 12, 25, 12, 30), result.messages[1].timestamp)
        assertEquals(LocalDateTime.of(2025, 12, 25, 21, 45), result.messages[2].timestamp)
    }

    @Test
    fun resolvesAmbiguousDatesByChronologicalOrder() {
        // Under MDY: 01/05 -> Jan 5, 01/06 -> Jan 6, 01/07 -> Jan 7 (0 inversions)
        // Under DMY: 01/05 -> May 1, 01/06 -> Jun 1, 01/07 -> Jul 1 (also 0 inversions -> defaults to DMY)
        // Now test one that breaks DMY: 01/02 -> Feb 1, 01/03 -> Mar 1, 01/04 -> Apr 1...
        // Better: 03/01, 03/02, 03/03 -> under MDY: Mar 1, Mar 2, Mar 3 (0 inversions)
        //                               under DMY: Jan 3, Feb 3, Mar 3 (0 inversions)
        // Use wrap back: 02/10, 02/11, 02/12, 03/01 ->
        //   MDY: Feb 10 -> Feb 11 -> Feb 12 -> Mar 1 (0 inversions!)
        //   DMY: Oct 2 -> Nov 2 -> Dec 2 -> Jan 3 (1 inversion!)
        val chat = """
            02/10/2026, 10:00 - Lia: Msg 1
            02/11/2026, 10:00 - Bia: Msg 2
            02/12/2026, 10:00 - Lia: Msg 3
            03/01/2026, 10:00 - Bia: Msg 4
        """.trimIndent()

        val result = WhatsAppParser.parseText(chat)

        assertEquals(DateOrder.MDY, result.dateOrder)
        assertEquals(LocalDateTime.of(2026, 2, 10, 10, 0), result.messages[0].timestamp)
        assertEquals(LocalDateTime.of(2026, 3, 1, 10, 0), result.messages[3].timestamp)
    }

    @Test
    fun joinsMultilineMessagesCorrectly() {
        val chat = """
            18/08/2026, 14:00 - João: Primeira linha
            Segunda linha com hora: 15:00

            Quarta linha após linha em branco
            18/08/2026, 14:02 - Maria: Entendi!
        """.trimIndent()

        val result = WhatsAppParser.parseText(chat)

        assertEquals(2, result.messages.size)
        assertEquals(
            "Primeira linha\nSegunda linha com hora: 15:00\n\nQuarta linha após linha em branco",
            result.messages[0].text
        )
        assertEquals("Maria", result.messages[1].author)
    }

    @Test
    fun classifiesMediaOmittedAndAttached() {
        val chat = """
            20/08/2026, 10:00 - Ana: <Mídia oculta>
            20/08/2026, 10:01 - Bruno: <Media omitted>
            20/08/2026, 10:02 - Ana: imagem ocultada
            20/08/2026, 10:03 - Bruno: áudio ocultado
            20/08/2026, 10:04 - Ana: sticker omitted
            20/08/2026, 10:05 - Bruno: IMG-20260820-WA0001.jpg (arquivo anexado)
            20/08/2026, 10:06 - Ana: <anexado: 00000012-AUDIO-2026.opus>
        """.trimIndent()

        val result = WhatsAppParser.parseText(chat)

        assertEquals(7, result.messages.size)
        result.messages.forEach { assertEquals(MessageKind.MEDIA, it.kind) }
        assertEquals(MediaType.GENERIC, result.messages[0].mediaType)
        assertEquals(MediaType.GENERIC, result.messages[1].mediaType)
        assertEquals(MediaType.IMAGE, result.messages[2].mediaType)
        assertEquals(MediaType.AUDIO, result.messages[3].mediaType)
        assertEquals(MediaType.STICKER, result.messages[4].mediaType)
        assertEquals(MediaType.IMAGE, result.messages[5].mediaType)
        assertEquals(MediaType.AUDIO, result.messages[6].mediaType)
    }

    @Test
    fun classifiesDeletedMessagesForSelfAndOther() {
        val chat = """
            21/08/2026, 11:00 - Ana: Você apagou esta mensagem
            21/08/2026, 11:01 - Bruno: Mensagem apagada
            21/08/2026, 11:02 - Ana: You deleted this message
            21/08/2026, 11:03 - Bruno: This message was deleted
        """.trimIndent()

        val result = WhatsAppParser.parseText(chat)

        assertEquals(4, result.messages.size)
        assertEquals(MessageKind.DELETED, result.messages[0].kind)
        assertTrue(result.messages[0].isDeletedBySelf)
        assertEquals(MessageKind.DELETED, result.messages[1].kind)
        assertFalse(result.messages[1].isDeletedBySelf)
        assertTrue(result.messages[2].isDeletedBySelf)
        assertFalse(result.messages[3].isDeletedBySelf)
    }

    @Test
    fun classifiesSystemLinesCallsAndGroups() {
        val chat = """
            22/08/2026, 08:00 - Rui criou o grupo "Viagem"
            22/08/2026, 08:01 - Rui adicionou Bia
            22/08/2026, 08:02 - Rui: Galera, bora?
            22/08/2026, 08:03 - Bia: Bora!
            22/08/2026, 08:04 - Leo: Chamada de voz perdida
            22/08/2026, 08:05 - Leo: Fechado
            22/08/2026, 08:10 - Leo saiu
        """.trimIndent()

        val result = WhatsAppParser.parseText(chat)

        assertTrue(result.isGroup)
        assertEquals(listOf("Rui", "Bia", "Leo"), result.participants)
        assertEquals(MessageKind.SYSTEM, result.messages[0].kind)
        assertEquals(MessageKind.SYSTEM, result.messages[1].kind)
        assertEquals(MessageKind.CALL, result.messages[4].kind)
        assertEquals(MessageKind.SYSTEM, result.messages[6].kind)
    }

    @Test
    fun readsZipInMemoryPreferringChatTxt() {
        val chatContent = """
            23/08/2026, 18:00 - Sofia: Oi do zip!
            23/08/2026, 18:01 - Lucas: Chegou!
        """.trimIndent()
        val zipBytes = buildZip(
            mapOf(
                "__MACOSX/._chat.txt" to "lixo".toByteArray(),
                "notas.txt" to "qualquer coisa".toByteArray(),
                "foto.jpg" to byteArrayOf(1, 2, 3),
                "_chat.txt" to chatContent.toByteArray(StandardCharsets.UTF_8)
            )
        )

        val result = WhatsAppParser.parseBytes(zipBytes, fileName = "export.zip")

        assertEquals("_chat.txt", result.sourceFileName)
        assertEquals(2, result.messages.size)
        assertEquals("Oi do zip!", result.messages[0].text)
        assertFalse(result.isGroup)
    }

    @Test
    fun readsNamedPortugueseChatTxtInsideZip() {
        val chatContent = "24/08/2026, 09:00 - Eva: Teste\n24/08/2026, 09:01 - Otto: Ok"
        val zipBytes = buildZip(
            mapOf("Conversa do WhatsApp com Eva.txt" to chatContent.toByteArray(StandardCharsets.UTF_8))
        )

        val result = WhatsAppParser.parseBytes(zipBytes, fileName = "backup.zip")

        assertEquals("Conversa do WhatsApp com Eva.txt", result.sourceFileName)
        assertEquals(2, result.messages.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsZipWithoutTxt() {
        val zipBytes = buildZip(mapOf("foto.jpg" to byteArrayOf(1, 2, 3, 4)))
        WhatsAppParser.parseBytes(zipBytes, fileName = "sem_txt.zip")
    }

    private fun buildZip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
