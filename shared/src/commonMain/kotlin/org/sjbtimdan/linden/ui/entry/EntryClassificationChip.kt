package org.sjbtimdan.linden.ui.entry

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.model.CategoryClassification
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.classification_need
import org.sjbtimdan.linden.resources.classification_want
import org.sjbtimdan.linden.resources.entry_classification

/** Localized label of a classification, e.g. "Need" / "Want". */
@Composable
fun CategoryClassification.displayName(): String = stringResource(
    when (this) {
        CategoryClassification.Need -> Res.string.classification_need
        CategoryClassification.Want -> Res.string.classification_want
    },
)

/**
 * The expense's NEED/WANT chip. [label] is what the entry will count as (Need,
 * Want, or "Split" while it follows the category), [note] names the category's
 * split or flags an override, and a tap cycles follow → Need → Want → follow.
 */
@Composable
internal fun EntryClassificationChip(
    label: String,
    note: String,
    overridden: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(Res.string.entry_classification),
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(modifier = Modifier.width(8.dp))
        FilterChip(
            selected = overridden,
            onClick = onToggle,
            label = { Text(label) },
            modifier = Modifier.testTag("entryClassificationChip"),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("entryClassificationNote"),
        )
    }
}
