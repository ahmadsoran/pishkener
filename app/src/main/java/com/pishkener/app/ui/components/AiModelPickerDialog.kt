package com.pishkener.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.ai.AiProvider
import com.pishkener.app.ui.theme.ErrorRedDark
import kotlinx.coroutines.launch

/**
 * Lists the models fetched live from [provider]'s API for the saved key. Selecting a row saves the
 * model for that provider. Loads automatically when a key exists but nothing has been fetched yet.
 */
@Composable
fun ProviderModelSelector(
    repository: PishkenerRepository,
    provider: AiProvider,
    collapsedCount: Int = 8,
    onModelSelected: (String) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val fetched by repository.fetchedModels.collectAsState()
    val savedModelFlowValue = when (provider) {
        AiProvider.GEMINI -> repository.preferences.geminiModel
        AiProvider.OPENAI -> repository.preferences.openAiModel
        AiProvider.ANTHROPIC -> repository.preferences.anthropicModel
    }.collectAsState().value
    val keyFlow = when (provider) {
        AiProvider.GEMINI -> repository.preferences.geminiApiKey
        AiProvider.OPENAI -> repository.preferences.openAiApiKey
        AiProvider.ANTHROPIC -> repository.preferences.anthropicApiKey
    }.collectAsState().value

    val models = fetched[provider].orEmpty()
    var isLoading by remember(provider) { mutableStateOf(false) }
    var error by remember(provider) { mutableStateOf<String?>(null) }
    var query by remember(provider) { mutableStateOf("") }
    var showAll by remember(provider) { mutableStateOf(false) }

    fun load() {
        scope.launch {
            isLoading = true
            error = null
            val res = repository.refreshModelsForProvider(provider)
            isLoading = false
            res.onFailure { error = it.message ?: "Failed to load models" }
        }
    }

    LaunchedEffect(provider, keyFlow) {
        if (keyFlow.isNotBlank() && models.isEmpty()) load()
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Selected: $savedModelFlowValue",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (models.isEmpty()) "No models loaded yet" else "${models.size} models from ${provider.shortName} API",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                TextButton(onClick = { load() }, enabled = keyFlow.isNotBlank()) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Fetch models", fontSize = 12.sp)
                }
            }
        }

        if (keyFlow.isBlank()) {
            Text(
                text = "Enter and save your ${provider.displayName} API key to load its available models.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 6.dp)
            )
        }

        error?.let {
            Text(
                text = "⚠️ $it",
                style = MaterialTheme.typography.labelSmall,
                color = ErrorRedDark,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }

        if (models.size > collapsedCount) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Filter models...") },
                singleLine = true,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            )
        }

        val filtered = models.filter {
            query.isBlank() || it.modelId.contains(query, true) || it.displayName.contains(query, true)
        }
        val visible = if (showAll || query.isNotBlank()) filtered else filtered.take(collapsedCount)

        visible.forEach { option ->
            val selected = option.modelId == savedModelFlowValue
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        repository.saveAiProvider(provider)
                        repository.saveModelForProvider(provider, option.modelId)
                        onModelSelected(option.modelId)
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top
            ) {
                RadioButton(
                    selected = selected,
                    onClick = {
                        repository.saveAiProvider(provider)
                        repository.saveModelForProvider(provider, option.modelId)
                        onModelSelected(option.modelId)
                    }
                )
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f).padding(top = 10.dp)) {
                    Text(
                        text = option.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                    )
                    if (option.displayName != option.modelId) {
                        Text(
                            text = option.modelId,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (option.description.isNotBlank()) {
                        Text(
                            text = option.description,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2
                        )
                    }
                }
            }
        }

        if (!showAll && query.isBlank() && filtered.size > collapsedCount) {
            TextButton(onClick = { showAll = true }) {
                Text("Show all ${filtered.size} models")
            }
        }
    }
}

/** Chat-side picker: switch provider and pick one of its live-fetched models. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiModelPickerDialog(
    repository: PishkenerRepository,
    onDismiss: () -> Unit
) {
    val activeProvider by repository.preferences.aiProvider.collectAsState()
    var provider by remember { mutableStateOf(activeProvider) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.8f),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "AI Provider & Model",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiProvider.values().forEach { p ->
                        FilterChip(
                            selected = provider == p,
                            onClick = {
                                provider = p
                                repository.saveAiProvider(p)
                            },
                            label = { Text(p.shortName, fontSize = 11.sp, maxLines = 1) },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    ProviderModelSelector(
                        repository = repository,
                        provider = provider,
                        collapsedCount = 12,
                        onModelSelected = { onDismiss() }
                    )
                }
            }
        }
    }
}
