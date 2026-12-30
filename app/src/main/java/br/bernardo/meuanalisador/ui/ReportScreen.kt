package br.bernardo.meuanalisador.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import br.bernardo.meuanalisador.model.CheckinDelta
import br.bernardo.meuanalisador.model.SavedReport
import br.bernardo.meuanalisador.model.TrendDirection
import br.bernardo.meuanalisador.ui.components.Heatmap7x24Canvas
import br.bernardo.meuanalisador.ui.components.ScoreRingCanvas
import br.bernardo.meuanalisador.ui.components.SplitBarCanvas
import br.bernardo.meuanalisador.ui.components.WeeklyBarChartCanvas
import br.bernardo.meuanalisador.ui.components.formatDurationSeconds
import br.bernardo.meuanalisador.ui.components.formatIsoDateBr
import br.bernardo.meuanalisador.ui.components.weekdayName
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(
    report: SavedReport,
    checkinDelta: CheckinDelta?,
    canSwitchSelf: Boolean,
    onSwitchSelfClick: () -> Unit,
    onBack: () -> Unit
) {
    val tabs = remember(report.isGroup) {
        buildList {
            add("Resumo")
            add("Tempo")
            add("Palavras")
            add("Veredito")
            if (report.isGroup) add("Grupo")
        }
    }
    var selectedTab by remember(report.id) { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(report.title, maxLines = 1)
                        if (report.selfParticipant != null) {
                            Text(
                                text = "Você: ${report.selfParticipant}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
                actions = {
                    if (canSwitchSelf && report.metrics.participants.size >= 2) {
                        IconButton(onClick = onSwitchSelfClick) {
                            Icon(Icons.Default.Person, contentDescription = "Trocar pessoa")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title) }
                    )
                }
            }
            when (tabs[selectedTab]) {
                "Resumo" -> SummaryTab(report, checkinDelta)
                "Tempo" -> TimingTab(report)
                "Palavras" -> WordsTab(report)
                "Veredito" -> VerdictTab(report)
                "Grupo" -> GroupTab(report)
            }
        }
    }
}

@Composable
private fun SummaryTab(report: SavedReport, delta: CheckinDelta?) {
    val m = report.metrics
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (delta != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Comparação com análise anterior (${delta.daysBetween}d atrás)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        val msgSign = if (delta.deltaMessages >= 0) "+" else ""
                        val scoreSign = if (delta.deltaScore >= 0) "+" else ""
                        Text(
                            text = "Mensagens: $msgSign${delta.deltaMessages} · Pontuação: $scoreSign${delta.deltaScore}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        delta.deltaReplySeconds?.let { diff ->
                            val status = when {
                                diff < -60 -> "mais rápido (${formatDurationSeconds(-diff)})"
                                diff > 60 -> "mais lento (${formatDurationSeconds(diff)})"
                                else -> "sem mudança relevante"
                            }
                            Text(
                                text = "Tempo de resposta: $status",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Visão geral", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricMini("Mensagens", "${m.totalMessages}")
                        MetricMini("Dias ativos", "${m.activeDays}")
                        MetricMini("Duração", "${m.spanDays}d")
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricMini("Mídias", "${m.totalMedia}")
                        MetricMini("Apagadas", "${m.totalDeleted}")
                        MetricMini("Chamadas", "${m.totalCalls}")
                    }
                    if (m.firstMessageIso != null) {
                        Text(
                            text = "Primeira msg: ${formatIsoDateBr(m.firstMessageIso)} (${m.firstMessageAuthor ?: "—"})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Proporção de mensagens", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    SplitBarCanvas(m.participants.map { it.name to it.percentage })
                }
            }
        }

        items(m.participants.size) { index ->
            val p = m.participants[index]
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (p.name == report.selfParticipant) "${p.name} (você)" else p.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text("${p.messageCount} mensagens (${p.percentage.roundToInt()}%) · ${p.wordCount} palavras", style = MaterialTheme.typography.bodyMedium)
                    Text("Média: ${String.format("%.1f", p.avgWordsPerMessage)} palavras/msg · ${p.mediaCount} mídias · ${p.deletedCount} apagadas · ${p.callCount} chamadas", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (p.longestMessageChars > 0) {
                        Text("Maior msg (${p.longestMessageChars} carac.): \"${p.longestMessagePreview}\"", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun TimingTab(report: SavedReport) {
    val m = report.metrics
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tempo de resposta", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    m.participants.take(6).forEach { p ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(p.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                text = "med ${formatDurationSeconds(p.medianReplySeconds)} · méd ${formatDurationSeconds(p.avgReplySeconds)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Quem inicia conversas (pausa ≥ 6h)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(10.dp))
                    SplitBarCanvas(m.participants.map { it.name to it.initiationPercentage })
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val trendLabel = when (m.trend) {
                        TrendDirection.RISING -> "Em alta (+${m.trendDeltaPercent.roundToInt()}%)"
                        TrendDirection.FALLING -> "Em queda (${m.trendDeltaPercent.roundToInt()}%)"
                        TrendDirection.STEADY -> "Estável (${m.trendDeltaPercent.roundToInt()}%)"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Evolução semanal", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        AssistChip(onClick = {}, label = { Text(trendLabel) })
                    }
                    WeeklyBarChartCanvas(m.weeklySeries)
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Horários de pico", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Pico: ${weekdayName(m.peakWeekday)} às ${m.peakHour}h",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Heatmap7x24Canvas(m.heatmap7x24)
                }
            }
        }

        if (m.leftOnReadEvents.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Maiores esperas (≥ 4h)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        m.leftOnReadEvents.forEach { ev ->
                            Column {
                                Text(
                                    text = "${ev.waitingAuthor} esperou ${formatDurationSeconds(ev.delaySeconds)} por ${ev.responderAuthor} (${formatIsoDateBr(ev.dateIso)})",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                if (ev.preview.isNotBlank()) {
                                    Text(
                                        text = "\"${ev.preview}\"",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordsTab(report: SavedReport) {
    val m = report.metrics
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Palavras mais usadas (geral)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    if (m.topWordsOverall.isEmpty()) {
                        Text("Sem palavras suficientes após filtros.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            m.topWordsOverall.forEach { wc ->
                                AssistChip(onClick = {}, label = { Text("${wc.word} (${wc.count})") })
                            }
                        }
                    }
                }
            }
        }

        m.topWordsByAuthor.forEach { (author, list) ->
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(author, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        if (list.isEmpty()) {
                            Text("Poucas palavras válidas.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                list.forEach { wc ->
                                    AssistChip(onClick = {}, label = { Text("${wc.word} (${wc.count})") })
                                }
                            }
                        }
                    }
                }
            }
        }

        if (m.topBigrams.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Expressões mais repetidas", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            m.topBigrams.forEach { bg ->
                                AssistChip(onClick = {}, label = { Text("${bg.word} (${bg.count})") })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VerdictTab(report: SavedReport) {
    val v = report.verdict
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ScoreRingCanvas(v.score)
                    Spacer(Modifier.height(12.dp))
                    Text(v.label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = v.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Como a nota foi calculada", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    v.criteria.forEach { c ->
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(c.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text("${c.points}/${c.maxPoints}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { if (c.maxPoints > 0) c.points.toFloat() / c.maxPoints else 0f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(c.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        if (v.highlights.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Destaques", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        v.highlights.forEach { h ->
                            Text("• $h", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupTab(report: SavedReport) {
    val g = report.metrics.groupMetrics ?: return
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Ranking de participação", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    g.ranking.forEachIndexed { idx, p ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("#${idx + 1} ${p.name}", style = MaterialTheme.typography.bodyMedium)
                            Text("${p.messageCount} (${p.percentage.roundToInt()}%)", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        if (g.fastestResponders.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Pódio de resposta mais rápida", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        g.fastestResponders.forEachIndexed { idx, p ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("#${idx + 1} ${p.name}", style = MaterialTheme.typography.bodyMedium)
                                Text(formatDurationSeconds(p.medianReplySeconds), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        if (g.ghosts.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Baixa atividade / inativos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        g.ghosts.forEach { ghost ->
                            Text(
                                text = "${ghost.name}: ${ghost.messageCount} msgs · última em ${formatIsoDateBr(ghost.lastSeenIso)} (${ghost.daysInactive}d)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }

        if (g.mostMentioned.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Mais mencionados", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        g.mostMentioned.forEach { item ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(item.name, style = MaterialTheme.typography.bodyMedium)
                                Text("${item.mentionCount}x", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        if (g.topPairs.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Pares que mais interagem (≤ 10 min)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        g.topPairs.forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${pair.first} & ${pair.second}", style = MaterialTheme.typography.bodyMedium)
                                Text("${pair.fastReplyCount} trocas", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricMini(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
