package com.pishkener.app.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pishkener.app.core.database.entity.VehicleCommandEntity
import com.pishkener.app.translation.tr
import com.pishkener.app.ui.theme.ErrorRedDark

/** Shows unverified badge and research citation for AI-imported OEM commands. */
@Composable
fun AiCommandProvenanceBlock(cmd: VehicleCommandEntity, modifier: Modifier = Modifier) {
    if (!cmd.isAiUnverified) return
    Spacer(modifier = Modifier.height(6.dp))
    AssistChip(
        onClick = {},
        enabled = false,
        label = {
            Text(
                tr("provenance.unverified_chip"),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        },
        colors = AssistChipDefaults.assistChipColors(
            disabledContainerColor = ErrorRedDark.copy(alpha = 0.18f),
            disabledLabelColor = ErrorRedDark
        ),
        modifier = modifier
    )
    cmd.researchSource?.takeIf { it.isNotBlank() }?.let { source ->
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = tr("common.source", "source" to source),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 4.dp)
        )
    }
}
