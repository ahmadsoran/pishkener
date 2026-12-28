package com.pishkener.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.database.entity.VehicleEntity
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.domain.ai.AiProvider
import com.pishkener.app.domain.ai.VehicleProfileGenerationResult
import com.pishkener.app.translation.LtrContent
import com.pishkener.app.translation.TranslationManager
import com.pishkener.app.translation.currentLanguage
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.theme.LocalPishkenerColors
import kotlinx.coroutines.launch

private val FUEL_OPTIONS = listOf("GASOLINE", "DIESEL", "HYBRID", "LPG")

/**
 * Clean 1-page first-run vehicle setup screen.
 * Persists immediately to Room SQLite and supports 1-tap continuation if cars already exist.
 */
@Composable
fun ForcedInitialCarProfileSetupScreen(
    repository: PishkenerRepository,
    onProfileConfirmed: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current
    val vehicles by repository.allVehicles.collectAsState(initial = emptyList())
    val availableLanguages by TranslationManager.availableLanguages.collectAsState()
    val activeLang = currentLanguage()
    var showLangMenu by remember { mutableStateOf(false) }

    var make by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var yearStr by remember { mutableStateOf("2018") }
    var trim by remember { mutableStateOf("") }
    var engine by remember { mutableStateOf("") }
    var displacementStr by remember { mutableStateOf("2.0") }
    var fuelType by remember { mutableStateOf("GASOLINE") }
    var notes by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    val errMakeModel = tr("initial_setup.err_make_model")
    val errYear = tr("initial_setup.err_year")
    val errDisp = tr("initial_setup.err_displacement")
    val errSave = tr("initial_setup.err_save")

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ScreenHeader(
                title = tr("initial_setup.title"),
                subtitle = tr("initial_setup.subtitle"),
                icon = Icons.Rounded.DirectionsCar,
                trailing = {
                    if (availableLanguages.isNotEmpty()) {
                        FilterChip(
                            selected = false,
                            onClick = { showLangMenu = true },
                            leadingIcon = { Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text(activeLang.title, fontSize = 11.sp, maxLines = 1) }
                        )
                        DropdownMenu(expanded = showLangMenu, onDismissRequest = { showLangMenu = false }) {
                            availableLanguages.forEach { lang ->
                                DropdownMenuItem(
                                    text = { Text(lang.title) },
                                    onClick = {
                                        showLangMenu = false
                                        TranslationManager.selectLanguage(lang)
                                    }
                                )
                            }
                        }
                    }
                }
            )

            if (vehicles.isNotEmpty()) {
                SectionLabel(tr("initial_setup.saved_vehicles"))
                DiagnosticCard(padding = 8.dp) {
                    vehicles.forEachIndexed { idx, v ->
                        if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        repository.selectActiveVehicle(v.id)
                                        onProfileConfirmed()
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${v.year} ${v.make} ${v.model} ${v.trim}", style = MaterialTheme.typography.titleSmall)
                                Text("${v.engineCode} · ${v.engineDisplacementLiters}L ${v.fuelType}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(tr("initial_setup.continue"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            DiagnosticCard(padding = 14.dp) {
                SectionLabel(tr("initial_setup.vehicle_details"))
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(value = make, onValueChange = { make = it }, label = { Text(tr("initial_setup.make_required")) }, placeholder = { Text(tr("initial_setup.make_placeholder")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text(tr("initial_setup.model_required")) }, placeholder = { Text(tr("initial_setup.model_placeholder")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = yearStr,
                        onValueChange = { yearStr = it.filter(Char::isDigit).take(4) },
                        label = { Text(tr("initial_setup.year_required")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(value = trim, onValueChange = { trim = it }, label = { Text(tr("initial_setup.trim")) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = engine, onValueChange = { engine = it }, label = { Text(tr("initial_setup.engine")) }, placeholder = { Text(tr("initial_setup.engine_placeholder")) }, singleLine = true, modifier = Modifier.weight(2f))
                    OutlinedTextField(
                        value = displacementStr,
                        onValueChange = { displacementStr = it },
                        label = { Text(tr("initial_setup.liters")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FUEL_OPTIONS.forEach { fuel ->
                        FilterChip(
                            selected = fuelType == fuel,
                            onClick = { fuelType = fuel },
                            label = { Text(tr("vehicle_dialog.fuel_${fuel.lowercase()}"), fontSize = 11.sp, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(tr("initial_setup.notes_optional")) }, modifier = Modifier.fillMaxWidth(), minLines = 2)

                errorMessage?.let {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = sem.fault)
                }

                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = {
                        val parsedYear = yearStr.toIntOrNull()
                        val parsedDisp = displacementStr.toDoubleOrNull()
                        when {
                            make.isBlank() || model.isBlank() -> { errorMessage = errMakeModel; return@Button }
                            parsedYear == null || parsedYear !in 1980..2030 -> { errorMessage = errYear; return@Button }
                            parsedDisp == null || parsedDisp <= 0.0 -> { errorMessage = errDisp; return@Button }
                        }
                        isSaving = true
                        errorMessage = null
                        scope.launch {
                            val res = repository.saveCarProfile(
                                make = make,
                                model = model,
                                year = parsedYear,
                                trim = trim,
                                engine = engine,
                                displacementLiters = parsedDisp,
                                fuelType = fuelType,
                                notes = notes
                            )
                            isSaving = false
                            if (res.isSuccess) onProfileConfirmed()
                            else errorMessage = res.exceptionOrNull()?.message ?: errSave
                        }
                    },
                    enabled = !isSaving,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isSaving) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("initial_setup.save_continue"))
                }
            }
        }
    }
}

@Composable
fun VehicleProfileDialog(
    repository: PishkenerRepository,
    initialShowCreateForm: Boolean = false,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current
    val vehicles by repository.allVehicles.collectAsState(initial = emptyList())
    val activeVehicle by repository.activeVehicle.collectAsState()
    val driveTestState by repository.driveTestState.collectAsState()
    val isDriveBusy = driveTestState.isInProgress

    var showEditor by remember { mutableStateOf(initialShowCreateForm) }
    var editingVehicle by remember { mutableStateOf<VehicleEntity?>(null) }
    var detailVehicle by remember { mutableStateOf<VehicleEntity?>(null) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val commandCounts = remember { mutableStateMapOf<Long, Pair<Int, Int>>() }
    LaunchedEffect(vehicles) {
        vehicles.forEach { v -> commandCounts[v.id] = repository.getCommandCountsForVehicle(v.id) }
    }

    PishkenerDialog(
        title = tr("vehicle_dialog.garage_title"),
        subtitle = tr(if (vehicles.size == 1) "vehicle_dialog.profiles_one" else "vehicle_dialog.profiles_other", "count" to vehicles.size),
        icon = Icons.Rounded.DirectionsCar,
        onDismissRequest = onDismiss,
        maxHeightFraction = 0.85f,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text(tr("common.close")) }
                Button(
                    onClick = { editingVehicle = null; showEditor = true },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("vehicle_dialog.add_car"))
                }
            }
        }
    ) {
        feedback?.let { (msg, isErr) ->
            Text(msg, style = MaterialTheme.typography.labelMedium, color = if (isErr) sem.fault else sem.live, modifier = Modifier.padding(bottom = 10.dp))
        }

        if (vehicles.isEmpty()) {
            Text(tr("vehicle_dialog.no_vehicles"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                vehicles.forEach { v ->
                    val isActive = v.id == activeVehicle?.id
                    val counts = commandCounts[v.id]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .clickable { detailVehicle = v }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${v.year} ${v.make} ${v.model}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                tr("vehicle_dialog.oem_cmds_summary", "trim" to v.trim, "engine" to v.engineCode, "count" to (counts?.second ?: 0)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isActive) StatusPill(text = tr("common.active"), color = sem.live, modifier = Modifier.padding(end = 6.dp))
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    detailVehicle?.let { v ->
        val counts = commandCounts[v.id]
        val activeFmt = tr("vehicle_dialog.active_feedback", "vehicle" to "${v.year} ${v.make} ${v.model}")
        val removedFmt = tr("vehicle_dialog.removed")
        val cannotDeleteFmt = tr("vehicle_dialog.cannot_delete")
        PishkenerDialog(
            title = "${v.year} ${v.make} ${v.model}",
            subtitle = "${v.trim} · ${v.engineCode}",
            icon = Icons.Rounded.DirectionsCar,
            onDismissRequest = { detailVehicle = null },
            footer = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (v.id != activeVehicle?.id) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val res = repository.selectActiveVehicle(v.id)
                                    feedback = if (res.isSuccess) activeFmt to false
                                    else (res.exceptionOrNull()?.message ?: TranslationManager.t("common.error")) to true
                                    detailVehicle = null
                                }
                            },
                            enabled = !isDriveBusy,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) { Text(tr("vehicle_dialog.set_active")) }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { detailVehicle = null; editingVehicle = v; showEditor = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("common.edit"))
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val res = repository.deleteVehicleProfile(v.id)
                                    feedback = if (res.isSuccess) removedFmt to false
                                    else (res.exceptionOrNull()?.message ?: cannotDeleteFmt) to true
                                    detailVehicle = null
                                }
                            },
                            enabled = vehicles.size > 1 && !isDriveBusy,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(15.dp), tint = if (vehicles.size > 1 && !isDriveBusy) sem.fault else MaterialTheme.colorScheme.outline)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("common.delete"), color = if (vehicles.size > 1 && !isDriveBusy) sem.fault else MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SpecLine(tr("vehicle_dialog.spec_powertrain"), "${v.engineDisplacementLiters}L ${v.fuelType} (${v.engineCode})")
                SpecLine(tr("vehicle_dialog.spec_protocol"), v.preferredProtocol ?: tr("vehicle_dialog.auto_protocol"))
                SpecLine(tr("vehicle_dialog.spec_header"), v.targetHeader ?: tr("vehicle_dialog.auto_header"))
                SpecLine(tr("vehicle_dialog.spec_commands"), tr("vehicle_dialog.spec_commands_val", "std" to (counts?.first ?: 0), "oem" to (counts?.second ?: 0)))
                if (!v.notes.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    SectionLabel(tr("vehicle_dialog.spec_notes"))
                    Text(v.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (showEditor) {
        VehicleEditorDialog(
            repository = repository,
            initialVehicle = editingVehicle,
            onDismiss = { showEditor = false },
            onSaved = { v ->
                showEditor = false
                feedback = TranslationManager.t("vehicle_dialog.saved_feedback", "vehicle" to "${v.year} ${v.make} ${v.model}") to false
                scope.launch { commandCounts[v.id] = repository.getCommandCountsForVehicle(v.id) }
            },
            onAiGenerated = { res ->
                showEditor = false
                feedback = TranslationManager.t("vehicle_dialog.ai_saved_feedback", "count" to (res.supportedLivePidsCount + res.supportedModuleDiagnosticsCount)) to false
                scope.launch { commandCounts[res.vehicle.id] = repository.getCommandCountsForVehicle(res.vehicle.id) }
            }
        )
    }
}

@Composable
private fun SpecLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun VehicleEditorDialog(
    repository: PishkenerRepository,
    initialVehicle: VehicleEntity?,
    onDismiss: () -> Unit,
    onSaved: (VehicleEntity) -> Unit,
    onAiGenerated: (VehicleProfileGenerationResult) -> Unit
) {
    val scope = rememberCoroutineScope()
    val sem = LocalPishkenerColors.current
    val activeProvider by repository.preferences.aiProvider.collectAsState()
    val savedKey = repository.preferences.getApiKeyForProvider(activeProvider)

    var make by remember(initialVehicle) { mutableStateOf(initialVehicle?.make.orEmpty()) }
    var model by remember(initialVehicle) { mutableStateOf(initialVehicle?.model.orEmpty()) }
    var yearStr by remember(initialVehicle) { mutableStateOf(initialVehicle?.year?.toString() ?: "2018") }
    var trim by remember(initialVehicle) { mutableStateOf(initialVehicle?.trim.orEmpty()) }
    var engine by remember(initialVehicle) { mutableStateOf(initialVehicle?.engineCode.orEmpty()) }
    var dispStr by remember(initialVehicle) { mutableStateOf(initialVehicle?.engineDisplacementLiters?.toString() ?: "2.0") }
    var fuelType by remember(initialVehicle) { mutableStateOf(initialVehicle?.fuelType ?: "GASOLINE") }
    // Preserve existing notes when editing! (Fixes old bug that reset notes to "" on every edit.)
    var notes by remember(initialVehicle) { mutableStateOf(initialVehicle?.notes.orEmpty()) }

    var showKeyField by remember { mutableStateOf(false) }
    var keyDraft by remember(savedKey) { mutableStateOf(savedKey) }
    var isSaving by remember { mutableStateOf(false) }
    var isGenerating by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val errMakeModel = tr("vehicle_dialog.err_make_model")
    val errYear = tr("vehicle_dialog.err_year")
    val errDisp = tr("vehicle_dialog.err_displacement")
    val errSaveFailed = tr("vehicle_dialog.err_save_failed")
    val errAiKey = tr("vehicle_dialog.err_ai_key", "provider" to activeProvider.localizedShortName())
    val errAiFailed = tr("vehicle_dialog.err_ai_failed")

    PishkenerDialog(
        title = tr(if (initialVehicle != null) "vehicle_dialog.edit_title" else "vehicle_dialog.new_title"),
        subtitle = tr("vehicle_dialog.editor_subtitle"),
        icon = if (initialVehicle != null) Icons.Rounded.Edit else Icons.Rounded.Add,
        dismissible = !isSaving && !isGenerating,
        onDismissRequest = { if (!isSaving && !isGenerating) onDismiss() },
        footer = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val yr = yearStr.toIntOrNull()
                        val disp = dispStr.toDoubleOrNull()
                        when {
                            make.isBlank() || model.isBlank() -> { errorMsg = errMakeModel; return@Button }
                            yr == null || yr !in 1980..2030 -> { errorMsg = errYear; return@Button }
                            disp == null || disp <= 0.0 -> { errorMsg = errDisp; return@Button }
                        }
                        isSaving = true
                        errorMsg = null
                        scope.launch {
                            val res = repository.saveCarProfile(
                                make = make,
                                model = model,
                                year = yr,
                                trim = trim,
                                engine = engine,
                                displacementLiters = disp,
                                fuelType = fuelType,
                                notes = notes,
                                existingVehicleId = initialVehicle?.id
                            )
                            isSaving = false
                            if (res.isSuccess) onSaved(res.getOrThrow())
                            else errorMsg = res.exceptionOrNull()?.message ?: errSaveFailed
                        }
                    },
                    enabled = !isSaving && !isGenerating,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (isSaving) CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr("vehicle_dialog.save_vehicle"))
                }
                OutlinedButton(
                    onClick = {
                        val yr = yearStr.toIntOrNull() ?: 2018
                        val keyToUse = keyDraft.trim().ifBlank { savedKey.trim() }
                        if (make.isBlank() || model.isBlank()) { errorMsg = errMakeModel; return@OutlinedButton }
                        if (keyToUse.isBlank()) {
                            showKeyField = true
                            errorMsg = errAiKey
                            return@OutlinedButton
                        }
                        if (keyDraft.isNotBlank() && keyDraft != savedKey) {
                            repository.saveApiKeyForProvider(activeProvider, keyDraft.trim())
                        }
                        isGenerating = true
                        errorMsg = null
                        scope.launch {
                            val res = repository.generateCarProfileWithAi(make, model, yr, trim, engine, notes, initialVehicle?.id)
                            isGenerating = false
                            if (res.isSuccess) onAiGenerated(res.getOrThrow())
                            else errorMsg = res.exceptionOrNull()?.message ?: errAiFailed
                        }
                    },
                    enabled = !isSaving && !isGenerating,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (isGenerating) CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr(if (isGenerating) "vehicle_dialog.searching_oem" else "vehicle_dialog.find_oem_ai"))
                }
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = make, onValueChange = { make = it }, label = { Text(tr("vehicle_dialog.field_make")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text(tr("vehicle_dialog.field_model")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = yearStr,
                    onValueChange = { yearStr = it.filter(Char::isDigit).take(4) },
                    label = { Text(tr("vehicle_dialog.field_year")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(value = trim, onValueChange = { trim = it }, label = { Text(tr("vehicle_dialog.field_trim")) }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = engine, onValueChange = { engine = it }, label = { Text(tr("vehicle_dialog.field_engine")) }, singleLine = true, modifier = Modifier.weight(2f))
                OutlinedTextField(
                    value = dispStr,
                    onValueChange = { dispStr = it },
                    label = { Text(tr("vehicle_dialog.field_liters")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FUEL_OPTIONS.forEach { fuel ->
                    FilterChip(
                        selected = fuelType == fuel,
                        onClick = { fuelType = fuel },
                        label = { Text(tr("vehicle_dialog.fuel_${fuel.lowercase()}"), fontSize = 10.5.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(tr("vehicle_dialog.field_notes")) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            if (showKeyField) {
                LtrContent {
                    OutlinedTextField(
                        value = keyDraft,
                        onValueChange = { keyDraft = it },
                        label = { Text(tr("settings.api_key_label", "provider" to activeProvider.localizedShortName())) },
                        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            errorMsg?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = sem.fault) }
        }
    }
}
