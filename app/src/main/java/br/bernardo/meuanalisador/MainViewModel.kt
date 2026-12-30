package br.bernardo.meuanalisador

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.bernardo.meuanalisador.analytics.ChatAnalyzer
import br.bernardo.meuanalisador.analytics.CheckinComparator
import br.bernardo.meuanalisador.model.CheckinDelta
import br.bernardo.meuanalisador.model.ParsedChat
import br.bernardo.meuanalisador.model.SavedReport
import br.bernardo.meuanalisador.parser.WhatsAppParser
import br.bernardo.meuanalisador.storage.ReportRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface AppUiState {
    data class Home(val reports: List<SavedReport>) : AppUiState
    data class Loading(val message: String) : AppUiState
    data class PickSelf(val parsed: ParsedChat, val fallbackReports: List<SavedReport>) : AppUiState
    data class Report(
        val report: SavedReport,
        val checkinDelta: CheckinDelta?,
        val canSwitchSelf: Boolean,
        val showSwitchDialog: Boolean = false
    ) : AppUiState
    data class Error(val message: String) : AppUiState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ReportRepository(File(application.filesDir, "reports"))

    private val _uiState = MutableStateFlow<AppUiState>(AppUiState.Home(emptyList()))
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private var activeParsedChat: ParsedChat? = null
    private var activeReportId: String? = null
    private var historyJob: Job? = null
    private var importJob: Job? = null

    init {
        refreshHistory(forceHome = false)
    }

    fun refreshHistory(forceHome: Boolean = false) {
        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { repository.listAll() }
            if (forceHome || _uiState.value is AppUiState.Home) {
                _uiState.value = AppUiState.Home(list)
            }
        }
    }

    fun importUri(contentResolver: ContentResolver, uri: Uri) {
        historyJob?.cancel()
        importJob?.cancel()
        _uiState.value = AppUiState.Loading("Lendo e analisando conversa…")

        importJob = viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    val fileName = resolveDisplayName(contentResolver, uri)
                    val stream = contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("Não foi possível abrir o arquivo selecionado.")
                    val parsed = stream.use { WhatsAppParser.parseStream(it, fileName) }
                    if (parsed.messages.isEmpty()) {
                        throw IllegalArgumentException("Nenhuma mensagem válida foi reconhecida nesse arquivo.")
                    }
                    parsed
                }
            }

            result.onSuccess { parsed ->
                activeParsedChat = parsed
                activeReportId = null
                if (parsed.participants.size >= 2) {
                    val existing = withContext(Dispatchers.IO) { repository.listAll() }
                    _uiState.value = AppUiState.PickSelf(parsed, existing)
                } else {
                    finalizeAnalysis(parsed, parsed.participants.firstOrNull())
                }
            }.onFailure { err ->
                _uiState.value = AppUiState.Error(err.message ?: "Erro ao ler o arquivo.")
            }
        }
    }

    fun showError(message: String) {
        historyJob?.cancel()
        importJob?.cancel()
        _uiState.value = AppUiState.Error(message)
    }

    fun confirmSelfParticipant(selfName: String) {
        val current = _uiState.value
        val parsed = when (current) {
            is AppUiState.PickSelf -> current.parsed
            is AppUiState.Report -> activeParsedChat
            else -> activeParsedChat
        } ?: return

        viewModelScope.launch {
            _uiState.value = AppUiState.Loading("Calculando estatísticas locais…")
            finalizeAnalysis(parsed, selfName)
        }
    }

    fun openSavedReport(report: SavedReport) {
        historyJob?.cancel()
        activeParsedChat = null
        activeReportId = report.id
        viewModelScope.launch {
            val previous = withContext(Dispatchers.IO) { repository.findPreviousMatch(report) }
            val delta = previous?.let { CheckinComparator.compare(it, report) }
            _uiState.value = AppUiState.Report(
                report = report,
                checkinDelta = delta,
                canSwitchSelf = false
            )
        }
    }

    fun deleteSavedReport(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.delete(id) }
            refreshHistory(forceHome = true)
        }
    }

    fun toggleSwitchSelfDialog(show: Boolean) {
        val current = _uiState.value
        if (current is AppUiState.Report) {
            _uiState.value = current.copy(showSwitchDialog = show)
        }
    }

    fun goHome() {
        importJob?.cancel()
        refreshHistory(forceHome = true)
    }

    private suspend fun finalizeAnalysis(parsed: ParsedChat, selfName: String?) {
        val previousId = activeReportId
        val report = withContext(Dispatchers.Default) {
            ChatAnalyzer.analyze(parsed = parsed, selfParticipant = selfName)
        }
        val delta = withContext(Dispatchers.IO) {
            if (previousId != null) {
                repository.delete(previousId)
            }
            val match = repository.findPreviousMatch(report)
            repository.save(report)
            match?.let { CheckinComparator.compare(it, report) }
        }
        activeReportId = report.id
        _uiState.value = AppUiState.Report(
            report = report,
            checkinDelta = delta,
            canSwitchSelf = true
        )
    }

    private fun resolveDisplayName(resolver: ContentResolver, uri: Uri): String? {
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
    }
}
