package com.cybai.musicplayer.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Small outlined action beside a heading. [description] says more for screen readers. */
@Composable
fun PillButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, description: String? = null) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 32.dp)
            .then(if (description == null) Modifier else Modifier.semantics { contentDescription = description }),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
    ) { Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
}

/** One of a row of choices. See-through when off, so it suits tinted backgrounds. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label) },
        shape = RoundedCornerShape(9.dp), border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.onSurface.copy(alpha = 0.12f), labelColor = colors.onSurface,
            selectedContainerColor = colors.onSurface, selectedLabelColor = colors.surface
        )
    )
}
