package org.sjbtimdan.linden.ui.entry

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.model.CategorySplit
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.entry_split_use_category
import org.sjbtimdan.linden.ui.categories.displayName

/**
 * A compact chip showing the expense's NEED/WANT split — the category's split
 * until the user picks another — that opens a menu of the five presets plus
 * "Use category's split" to reset. Keeping it to one chip lets it sit inline
 * with the date and time.
 */
@Composable
internal fun EntryClassificationChip(
    split: CategorySplit?,
    categorySplit: CategorySplit,
    onSelect: (CategorySplit) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    AssistChip(
        onClick = { expanded = true },
        label = { Text((split ?: categorySplit).displayName()) },
        trailingIcon = {
            Icon(imageVector = Icons.Default.ArrowDropDown, contentDescription = null)
        },
        modifier = modifier.testTag("entrySplitChip"),
    )
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.entry_split_use_category)) },
            onClick = {
                onSelect(categorySplit)
                expanded = false
            },
        )
        CategorySplit.entries.forEach { option ->
            DropdownMenuItem(
                text = { Text(option.displayName()) },
                onClick = {
                    onSelect(option)
                    expanded = false
                },
            )
        }
    }
}
