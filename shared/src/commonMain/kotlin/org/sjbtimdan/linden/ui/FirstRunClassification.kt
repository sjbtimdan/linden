package org.sjbtimdan.linden.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.classification_need
import org.sjbtimdan.linden.resources.classification_want
import org.sjbtimdan.linden.resources.first_run_classification_body
import org.sjbtimdan.linden.resources.first_run_classification_need_note
import org.sjbtimdan.linden.resources.first_run_classification_want_note

/**
 * Explains needs/wants before the first entries are logged: every category
 * defaults to a Want, categories can be re-marked in Settings, and a single
 * expense can be flipped on the entry screen.
 */
@Composable
internal fun FirstRunClassificationStep() {
    Text(
        text = stringResource(Res.string.first_run_classification_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("firstRunClassificationBody"),
    )
    Spacer(modifier = Modifier.height(20.dp))
    Column {
        Text(
            text = stringResource(Res.string.classification_want),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(Res.string.first_run_classification_want_note),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(Res.string.classification_need),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(Res.string.first_run_classification_need_note),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
