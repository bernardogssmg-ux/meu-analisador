package br.bernardo.meuanalisador

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.bernardo.meuanalisador.ui.HomeScreen
import br.bernardo.meuanalisador.ui.PickSelfDialog
import br.bernardo.meuanalisador.ui.ReportScreen
import br.bernardo.meuanalisador.ui.theme.MeuAnalisadorTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importUri(contentResolver, uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            MeuAnalisadorTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val state by viewModel.uiState.collectAsState()
                    when (val s = state) {
                        is AppUiState.Home -> HomeScreen(
                            reports = s.reports,
                            onImportClick = {
                                openDocumentLauncher.launch(
                                    arrayOf("text/plain", "application/zip", "application/x-zip-compressed", "*/*")
                                )
                            },
                            onOpenReport = viewModel::openSavedReport,
                            onDeleteReport = viewModel::deleteSavedReport
                        )

                        is AppUiState.Loading -> Column(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(16.dp))
                            Text(s.message, style = MaterialTheme.typography.bodyLarge)
                        }

                        is AppUiState.PickSelf -> {
                            HomeScreen(
                                reports = s.fallbackReports,
                                onImportClick = {},
                                onOpenReport = viewModel::openSavedReport,
                                onDeleteReport = viewModel::deleteSavedReport
                            )
                            PickSelfDialog(
                                participants = s.parsed.participants,
                                onSelect = viewModel::confirmSelfParticipant,
                                onDismiss = viewModel::goHome
                            )
                        }

                        is AppUiState.Report -> {
                            ReportScreen(
                                report = s.report,
                                checkinDelta = s.checkinDelta,
                                canSwitchSelf = s.canSwitchSelf,
                                onSwitchSelfClick = { viewModel.toggleSwitchSelfDialog(true) },
                                onBack = viewModel::goHome
                            )
                            if (s.showSwitchDialog) {
                                PickSelfDialog(
                                    participants = s.report.metrics.participants.map { it.name },
                                    currentSelection = s.report.selfParticipant,
                                    onSelect = { name ->
                                        viewModel.toggleSwitchSelfDialog(false)
                                        viewModel.confirmSelfParticipant(name)
                                    },
                                    onDismiss = { viewModel.toggleSwitchSelfDialog(false) }
                                )
                            }
                        }

                        is AppUiState.Error -> Column(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Não foi possível analisar",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = s.message,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(20.dp))
                            Button(onClick = viewModel::goHome) {
                                Text("Voltar")
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE && action != Intent.ACTION_VIEW) {
            return
        }

        val uri = extractSharedUri(intent)
        Log.d("MeuAnalisador", "Incoming intent action=$action type=${intent.type} scheme=${uri?.scheme}")

        if (uri != null) {
            viewModel.importUri(contentResolver, uri)
        } else {
            viewModel.showError(
                "O arquivo compartilhado não pôde ser lido. Tente exportar pelo botão 'Importar conversa'."
            )
        }
    }

    private fun extractSharedUri(intent: Intent): Uri? {
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (streamUri != null) return streamUri
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
                if (!uris.isNullOrEmpty()) {
                    val preferred = uris.firstOrNull { u ->
                        val s = u.toString().lowercase()
                        s.endsWith(".zip") || s.endsWith(".txt")
                    }
                    return preferred ?: uris.firstOrNull()
                }
            }
        }

        val clip = intent.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                val itemUri = clip.getItemAt(i)?.uri
                if (itemUri != null) return itemUri
            }
        }

        return intent.data
    }
}
