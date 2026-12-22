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
import org.sjbtimdan.linden.resources.entry_classification_category_default
import org.sjbtimdan.linden.resources.entry_classification_overridden

/** Localized label of a classification, e.g. "Need" / "Want". */
@Composable
fun CategoryClassification.displayName(): String = stringResource(
    when (this) {
        CategoryClassification.Need -> Res.string.classification_need
        CategoryClassification.Want -> Res.string.classification_want
    },
)

/**
 * The expense's NEED/WANT chip. Shows the classification that will be
 * recorded — the category default unless overridden — and flips it on a tap;
 * the note next to it makes an explicit override visible so a category-level
 * change is not mistaken for the default.
 */
@Composable
internal fun EntryClassificationChip(
    classification: CategoryClassification,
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
            label = { Text(classification.displayName()) },
            modifier = Modifier.testTag("entryClassificationChip"),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(
                if (overridden) {
                    Res.string.entry_classification_overridden
                } else {
                    Res.string.entry_classification_category_default
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("entryClassificationNote"),
        )
    }
}
