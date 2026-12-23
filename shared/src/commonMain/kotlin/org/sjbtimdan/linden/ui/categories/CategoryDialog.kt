package org.sjbtimdan.linden.ui.categories

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.CategoryIcon
import org.sjbtimdan.linden.model.CategorySplit
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.categories_delete
import org.sjbtimdan.linden.resources.categories_delete_locked
import org.sjbtimdan.linden.resources.categories_edit
import org.sjbtimdan.linden.resources.categories_icon
import org.sjbtimdan.linden.resources.categories_new
import org.sjbtimdan.linden.resources.categories_type
import org.sjbtimdan.linden.resources.category_default_split
import org.sjbtimdan.linden.resources.category_icon_account_balance
import org.sjbtimdan.linden.resources.category_icon_car
import org.sjbtimdan.linden.resources.category_icon_favorite_border
import org.sjbtimdan.linden.resources.category_icon_flight
import org.sjbtimdan.linden.resources.category_icon_home
import org.sjbtimdan.linden.resources.category_icon_local_hospital
import org.sjbtimdan.linden.resources.category_icon_movie
import org.sjbtimdan.linden.resources.category_icon_pets
import org.sjbtimdan.linden.resources.category_icon_public_transport
import org.sjbtimdan.linden.resources.category_icon_restaurant
import org.sjbtimdan.linden.resources.category_icon_savings
import org.sjbtimdan.linden.resources.category_icon_school
import org.sjbtimdan.linden.resources.category_icon_shopping_bag
import org.sjbtimdan.linden.resources.category_icon_shopping_cart
import org.sjbtimdan.linden.resources.category_icon_spa
import org.sjbtimdan.linden.resources.category_split_always_need
import org.sjbtimdan.linden.resources.category_split_always_want
import org.sjbtimdan.linden.resources.category_split_fifty_fifty
import org.sjbtimdan.linden.resources.category_split_mostly_need
import org.sjbtimdan.linden.resources.category_split_mostly_want
import org.sjbtimdan.linden.resources.category_type_both
import org.sjbtimdan.linden.resources.category_type_both_row
import org.sjbtimdan.linden.resources.common_name
import org.sjbtimdan.linden.resources.common_save
import org.sjbtimdan.linden.resources.entry_type_expense
import org.sjbtimdan.linden.resources.entry_type_income
import org.sjbtimdan.linden.ui.ClearIconButton
import org.sjbtimdan.linden.ui.DialogCancelButton
import org.sjbtimdan.linden.ui.DialogDeleteButton
import org.sjbtimdan.linden.ui.theme.DialogShape

data class CategoryDialogState(
    val category: Category?,
    val name: String,
    val type: CategoryType,
    val icon: CategoryIcon? = null,
    val split: CategorySplit = CategorySplit.AlwaysWant,
    val nameError: String? = null,
)

@Composable
fun CategoryDialog(
    name: String,
    type: CategoryType,
    icon: CategoryIcon?,
    split: CategorySplit,
    nameError: String?,
    isEditing: Boolean,
    canDelete: Boolean,
    onNameChange: (String) -> Unit,
    onTypeChange: (CategoryType) -> Unit,
    onIconChange: (CategoryIcon?) -> Unit,
    onSplitChange: (CategorySplit) -> Unit,
    onDelete: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DialogShape,
        title = {
            Text(
                if (isEditing) {
                    stringResource(Res.string.categories_edit)
                } else {
                    stringResource(Res.string.categories_new)
                },
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = onNameChange,
                    label = { Text(stringResource(Res.string.common_name)) },
                    singleLine = true,
                    isError = nameError != null,
                    supportingText = nameError?.let { error -> { Text(error) } },
                    trailingIcon = if (name.isNotEmpty()) {
                        { ClearIconButton(onClear = { onNameChange("") }) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(Res.string.categories_icon),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                IconPicker(
                    selected = icon,
                    onSelect = onIconChange,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(Res.string.categories_type),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CategoryType.entries.forEachIndexed { index, ct ->
                        SegmentedButton(
                            selected = type == ct,
                            onClick = { onTypeChange(ct) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = CategoryType.entries.size,
                            ),
                        ) {
                            Text(ct.dialogLabel())
                        }
                    }
                }
                // Needs/wants only applies to spending: income-only categories
                // have nothing to classify, so the split picker stays hidden.
                if (type != CategoryType.Income) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(Res.string.category_default_split),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CategorySplit.entries.forEach { option ->
                            FilterChip(
                                selected = split == option,
                                onClick = { onSplitChange(option) },
                                label = { Text(option.displayName()) },
                                modifier = Modifier.testTag("categorySplit-${option.name}"),
                            )
                        }
                    }
                }
                if (isEditing) {
                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(8.dp))
                    if (!canDelete) {
                        Text(
                            text = stringResource(Res.string.categories_delete_locked),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    DialogDeleteButton(
                        label = stringResource(Res.string.categories_delete),
                        enabled = canDelete,
                        onDelete = onDelete,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onSave) {
                Text(stringResource(Res.string.common_save))
            }
        },
        dismissButton = { DialogCancelButton(onDismiss) },
    )
}

@Composable
private fun IconPicker(selected: CategoryIcon?, onSelect: (CategoryIcon?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CategoryIcon.entries.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { iconOption ->
                    val isSelected = iconOption == selected
                    val accent = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                },
                            )
                            .clickable(
                                role = Role.Button,
                                onClickLabel = iconOption.a11yLabel(),
                            ) {
                                onSelect(if (isSelected) null else iconOption)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = iconOption.imageVector(),
                            contentDescription = iconOption.a11yLabel(),
                            tint = accent,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                // Fill remaining space in incomplete rows
                repeat(4 - row.size) {
                    Spacer(modifier = Modifier.size(48.dp))
                }
            }
        }
    }
}

@Composable
fun CategoryType.displayName(): String = stringResource(
    when (this) {
        CategoryType.Expense -> Res.string.entry_type_expense
        CategoryType.Income -> Res.string.entry_type_income
        CategoryType.Both -> Res.string.category_type_both_row
    },
)

@Composable
fun CategoryType.dialogLabel(): String = stringResource(
    when (this) {
        CategoryType.Expense -> Res.string.entry_type_expense
        CategoryType.Income -> Res.string.entry_type_income
        CategoryType.Both -> Res.string.category_type_both
    },
)

@Composable
fun CategorySplit.displayName(): String = stringResource(
    when (this) {
        CategorySplit.AlwaysWant -> Res.string.category_split_always_want
        CategorySplit.MostlyWant -> Res.string.category_split_mostly_want
        CategorySplit.FiftyFifty -> Res.string.category_split_fifty_fifty
        CategorySplit.MostlyNeed -> Res.string.category_split_mostly_need
        CategorySplit.AlwaysNeed -> Res.string.category_split_always_need
    },
)

@Composable
fun CategoryIcon.a11yLabel(): String = stringResource(
    when (this) {
        CategoryIcon.Restaurant -> Res.string.category_icon_restaurant
        CategoryIcon.Movie -> Res.string.category_icon_movie
        CategoryIcon.ShoppingCart -> Res.string.category_icon_shopping_cart
        CategoryIcon.AccountBalance -> Res.string.category_icon_account_balance
        CategoryIcon.Savings -> Res.string.category_icon_savings
        CategoryIcon.ShoppingBag -> Res.string.category_icon_shopping_bag
        CategoryIcon.Home -> Res.string.category_icon_home
        CategoryIcon.LocalHospital -> Res.string.category_icon_local_hospital
        CategoryIcon.FavoriteBorder -> Res.string.category_icon_favorite_border
        CategoryIcon.Pets -> Res.string.category_icon_pets
        CategoryIcon.School -> Res.string.category_icon_school
        CategoryIcon.Flight -> Res.string.category_icon_flight
        CategoryIcon.Spa -> Res.string.category_icon_spa
        CategoryIcon.DirectionsCar -> Res.string.category_icon_car
        CategoryIcon.DirectionsBus -> Res.string.category_icon_public_transport
    },
)
