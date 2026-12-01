package org.sjbtimdan.linden.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.data.SEEDED_CATEGORIES
import org.sjbtimdan.linden.data.SeededCategory
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.entry_type_expense
import org.sjbtimdan.linden.resources.entry_type_income
import org.sjbtimdan.linden.resources.first_run_categories_body

/** Sample-only categories step: lists the categories a fresh install starts with. */
@Composable
internal fun CategoriesStep() {
    Text(
        text = stringResource(Res.string.first_run_categories_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(16.dp))
    CategoryGroup(CategoryType.Expense, stringResource(Res.string.entry_type_expense))
    Spacer(modifier = Modifier.height(16.dp))
    CategoryGroup(CategoryType.Income, stringResource(Res.string.entry_type_income))
}

@Composable
private fun CategoryGroup(type: CategoryType, title: String) {
    Text(text = title, style = MaterialTheme.typography.titleSmall)
    Spacer(modifier = Modifier.height(8.dp))
    Card(modifier = Modifier.fillMaxWidth()) {
        SEEDED_CATEGORIES.filter { it.type == type }.forEach { category ->
            CategoryRow(category)
        }
    }
}

@Composable
private fun CategoryRow(category: SeededCategory) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("firstRunCategory-${category.name}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = category.icon.imageVector(),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = category.name,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}
