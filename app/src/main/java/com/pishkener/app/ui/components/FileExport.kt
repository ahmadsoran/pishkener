package com.pishkener.app.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pishkener.app.translation.TranslationManager
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.theme.CleanGreenDark
import com.pishkener.app.ui.theme.ErrorRedDark
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ExportFormat(val mimeType: String, val extension: String) {
    PDF("application/pdf", "pdf"),
    CSV("text/csv", "csv")
}

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Writing(val fileName: String) : ExportUiState
    data class Done(val uri: Uri, val fileName: String, val format: ExportFormat) : ExportUiState
    data class Failed(val message: String) : ExportUiState
}

private class PendingExport(val format: ExportFormat, val producer: suspend () -> ByteArray)

/**
 * Lets the user pick where an export goes. [export] opens the system "save as" sheet (browse any
 * folder, rename the file), writes the file to the chosen location, then exposes [state] so
 * [ExportResultHost] can show "Export done" with an Open button.
 */
@Stable
class FileExporter internal constructor(
    private val context: Context,
    private val scope: CoroutineScope
) {
    var state: ExportUiState by mutableStateOf(ExportUiState.Idle)
        private set

    private var pending: PendingExport? = null
    internal var launchers: Map<ExportFormat, (String) -> Unit> = emptyMap()

    fun export(format: ExportFormat, suggestedName: String, producer: suspend () -> ByteArray) {
        if (state is ExportUiState.Writing) return
        pending = PendingExport(format, producer)
        val fileName = if (suggestedName.endsWith(".${format.extension}")) suggestedName else "$suggestedName.${format.extension}"
        val launcher = launchers[format]
        if (launcher == null) {
            state = ExportUiState.Failed(TranslationManager.t("export.picker_error"))
            return
        }
        runCatching { launcher(fileName) }.onFailure {
            pending = null
            state = ExportUiState.Failed(TranslationManager.t("export.no_file_manager"))
        }
    }

    internal fun onLocationPicked(uri: Uri?) {
        val request = pending
        pending = null
        if (uri == null || request == null) return // user cancelled the picker
        val displayName = queryDisplayName(uri) ?: "export.${request.format.extension}"
        state = ExportUiState.Writing(displayName)
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = request.producer()
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                        ?: error(TranslationManager.t("export.write_error"))
                }
            }
            state = result.fold(
                onSuccess = { ExportUiState.Done(uri, displayName, request.format) },
                onFailure = { ExportUiState.Failed(it.message ?: TranslationManager.t("export.failed")) }
            )
        }
    }

    fun dismiss() {
        if (state !is ExportUiState.Writing) state = ExportUiState.Idle
    }

    fun openExported(done: ExportUiState.Done) {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(done.uri, done.format.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                TranslationManager.t("export.no_viewer", "ext" to done.format.extension.uppercase()),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}

@Composable
fun rememberFileExporter(): FileExporter {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exporter = remember { FileExporter(context.applicationContext, scope) }
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.PDF.mimeType)) {
        exporter.onLocationPicked(it)
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.CSV.mimeType)) {
        exporter.onLocationPicked(it)
    }
    exporter.launchers = mapOf(
        ExportFormat.PDF to { name: String -> pdfLauncher.launch(name) },
        ExportFormat.CSV to { name: String -> csvLauncher.launch(name) }
    )
    return exporter
}

/** Renders the "writing" and "export done" / "failed" dialogs for [exporter]. Place once per screen. */
@Composable
fun ExportResultHost(exporter: FileExporter) {
    when (val s = exporter.state) {
        ExportUiState.Idle -> Unit
        is ExportUiState.Writing -> PishkenerDialog(
            onDismissRequest = {},
            icon = Icons.Default.FileOpen,
            title = tr("export.exporting_title"),
            dismissible = false,
            actions = {},
            content = {
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(s.fileName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        )
        is ExportUiState.Done -> {
            val openFocus = remember { FocusRequester() }
            LaunchedEffect(s) { runCatching { openFocus.requestFocus() } }
            PishkenerDialog(
                onDismissRequest = exporter::dismiss,
                icon = Icons.Default.CheckCircle,
                iconTint = CleanGreenDark,
                title = tr("export.done_title"),
                subtitle = tr("export.done_subtitle"),
                actions = {
                    OutlinedButton(onClick = exporter::dismiss) { Text(tr("common.close")) }
                    Button(
                        onClick = {
                            exporter.openExported(s)
                            exporter.dismiss()
                        },
                        modifier = Modifier.focusRequester(openFocus)
                    ) {
                        Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("common.open"))
                    }
                },
                content = {
                    Text(
                        text = s.fileName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = tr("export.done_body"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
        }
        is ExportUiState.Failed -> PishkenerDialog(
            onDismissRequest = exporter::dismiss,
            icon = Icons.Default.ErrorOutline,
            iconTint = ErrorRedDark,
            title = tr("export.failed_title"),
            actions = { Button(onClick = exporter::dismiss) { Text(tr("common.ok")) } },
            content = {
                Text(s.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
        )
    }
}

