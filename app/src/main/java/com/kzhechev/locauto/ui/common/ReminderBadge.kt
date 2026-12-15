package com.kzhechev.locauto.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kzhechev.locauto.core.calc.ReminderState

/** Icon shape and text carry the state, color only supports it. */
@Composable
fun ReminderBadge(state: ReminderState, text: String, modifier: Modifier = Modifier) {
    val color = when (state) {
        ReminderState.OVERDUE -> MaterialTheme.colorScheme.error
        ReminderState.DUE_SOON -> MaterialTheme.colorScheme.primary
        ReminderState.OK -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(
            when (state) {
                ReminderState.OVERDUE -> Icons.Filled.Error
                ReminderState.DUE_SOON -> Icons.Filled.Notifications
                ReminderState.OK -> Icons.Filled.Event
            },
            null, Modifier.size(18.dp), tint = color,
        )
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}
