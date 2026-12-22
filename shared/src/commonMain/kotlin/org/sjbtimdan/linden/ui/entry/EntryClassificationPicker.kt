package org.sjbtimdan.linden.ui.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.model.CategorySplit
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.entry_classification
import org.sjbtimdan.linden.resources.entry_classification_following
import org.sjbtimdan.linden.resources.entry_classification_overridden
import org.sjbtimdan.linden.ui.categories.displayName

/**
 * The expense's NEED/WANT split picker: the full five-way label set, selected
 * to override the category's split. While no chip is selected the entry follows
 * the category's split (named in the note); tapping the chip that matches the
 * category clears the override and returns to following.
 */
@Composable
internal fun EntryClassificationPicker(
    split: CategorySplit?,
    categorySplit: CategorySplit,
    onSelect: (CategorySplit) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(Res.string.entry_classification),
            style = MaterialTheme.typography.titleSmall,
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CategorySplit.entries.forEach { option ->
                FilterChip(
                    selected = split == option,
                    onClick = { onSelect(option) },
                    label = { Text(option.displayName()) },
                    modifier = Modifier.testTag("entrySplit-${option.name}"),
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (split == null) {
                stringResource(Res.string.entry_classification_following, categorySplit.displayName())
            } else {
                stringResource(Res.string.entry_classification_overridden)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("entryClassificationNote"),
        )
    }
}
