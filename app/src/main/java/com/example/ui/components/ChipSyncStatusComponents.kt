package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.firebase.ChipSyncStatus
import com.example.data.firebase.CipDocument
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.AmberWarningBg
import com.example.ui.theme.BdsIceBlueBg
import com.example.ui.theme.BdsIceBlueBorder
import com.example.ui.theme.BdsNavyLight
import com.example.ui.theme.CoralError
import com.example.ui.theme.CoralErrorBg
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.EmeraldSuccessBg

private data class SyncStatusStyle(
    val bg: Color,
    val fg: Color,
    val border: Color,
    val icon: ImageVector
)

private fun syncStatusStyle(status: ChipSyncStatus): SyncStatusStyle = when (status) {
    ChipSyncStatus.SYNCED -> SyncStatusStyle(
        bg = EmeraldSuccessBg,
        fg = EmeraldSuccess,
        border = EmeraldSuccess.copy(alpha = 0.4f),
        icon = Icons.Filled.CloudDone
    )
    ChipSyncStatus.DIRTY -> SyncStatusStyle(
        bg = AmberWarningBg,
        fg = AmberWarning,
        border = AmberWarning.copy(alpha = 0.55f),
        icon = Icons.Filled.SyncProblem
    )
    ChipSyncStatus.PENDING -> SyncStatusStyle(
        bg = BdsIceBlueBg,
        fg = BdsNavyLight,
        border = BdsIceBlueBorder,
        icon = Icons.Filled.CloudUpload
    )
    ChipSyncStatus.ERROR -> SyncStatusStyle(
        bg = CoralErrorBg,
        fg = CoralError,
        border = CoralError.copy(alpha = 0.55f),
        icon = Icons.Filled.ErrorOutline
    )
}

@Composable
fun ChipSyncStatusBadge(
    status: ChipSyncStatus,
    modifier: Modifier = Modifier
) {
    val style = syncStatusStyle(status)
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = style.bg,
        border = BorderStroke(1.dp, style.border),
        modifier = modifier.testTag("chip_sync_status_badge_${status.rawValue}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = style.icon,
                contentDescription = null,
                tint = style.fg,
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = status.labelCs,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = style.fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun ChipSyncStatusDetailCard(
    cip: CipDocument,
    modifier: Modifier = Modifier
) {
    val status = cip.resolvedSyncStatus
    val style = syncStatusStyle(status)
    val lastSyncText = cip.formattedLastSyncedAt
    val errorText = cip.cleanSyncError

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = style.bg.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, style.border),
        modifier = modifier
            .fillMaxWidth()
            .testTag("chip_sync_status_detail_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = style.icon,
                    contentDescription = null,
                    tint = style.fg,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Synchronizace s kontroléry",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = status.labelCs,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = style.fg,
                        modifier = Modifier.testTag("chip_sync_status_detail_value")
                    )
                }
            }

            if (lastSyncText.isNotBlank()) {
                Text(
                    text = "Poslední synchronizace: $lastSyncText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (status == ChipSyncStatus.DIRTY) {
                Text(
                    text = "Změna se do kontrolérů nahraje až po potvrzení ve webovém BDS portálu.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            } else if (status == ChipSyncStatus.PENDING) {
                Text(
                    text = "Úkol čeká ve frontě na stažení a nahrání lokálním PC (VARNET / iCCard3000).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (status == ChipSyncStatus.ERROR && errorText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CoralErrorBg,
                    border = BorderStroke(1.dp, CoralError.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralError,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("chip_sync_error_text")
                    )
                }
            }
        }
    }
}
