package org.sjbtimdan.linden.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.data.AccountSeed
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.accounts_currency
import org.sjbtimdan.linden.resources.accounts_initial_balance
import org.sjbtimdan.linden.resources.common_invalid_amount
import org.sjbtimdan.linden.resources.common_name
import org.sjbtimdan.linden.resources.first_run_accounts_body
import org.sjbtimdan.linden.resources.first_run_accounts_hint
import org.sjbtimdan.linden.ui.entry.filterAmountInput
import org.sjbtimdan.linden.ui.entry.parseAmount

/** One editable account row of the wizard; a null currency follows the wizard's default currency. */
internal data class AccountDraft(
    val name: String,
    val currency: Currency?,
    val balanceInput: String,
)

/** Encode/decode used by the saver; also directly testable without a Compose scope. */
internal fun List<AccountDraft>.flatten(): List<String> = flatMap { draft ->
    listOf(draft.name, draft.currency?.name.orEmpty(), draft.balanceInput)
}

internal fun List<String>.toAccountDrafts(): List<AccountDraft> = chunked(3).map { fields ->
    AccountDraft(
        name = fields[0],
        currency = fields[1].takeIf { it.isNotEmpty() }?.let(Currency::fromCode),
        balanceInput = fields[2],
    )
}

/** Flat-string saver so a rotation keeps names, currencies and half-typed balances. */
internal val accountDraftListSaver: Saver<MutableState<List<AccountDraft>>, Any> =
    listSaver<MutableState<List<AccountDraft>>, String>(
        save = { state -> state.value.flatten() },
        restore = { saved -> mutableStateOf(saved.toAccountDrafts()) },
    )

/** Turns the editable rows into the seeds the fresh database is created with. */
internal fun List<AccountDraft>.toAccountSeeds(defaultCurrency: Currency): List<AccountSeed> = map { draft ->
    val currency = draft.currency ?: defaultCurrency
    AccountSeed(
        name = draft.name.trim(),
        currency = currency,
        initialBalance = parseAmount(draft.balanceInput, currency.decimalDigits) ?: 0,
    )
}

/** Guards Continue on the accounts step: every row needs a name and a valid balance. */
internal fun List<AccountDraft>.isValidForSetup(defaultCurrency: Currency): Boolean = isNotEmpty() && all { draft ->
    val currency = draft.currency ?: defaultCurrency
    draft.name.isNotBlank() &&
        (draft.balanceInput.isEmpty() || parseAmount(draft.balanceInput, currency.decimalDigits) != null)
}

internal fun defaultAccountDrafts(currentName: String, savingsName: String): List<AccountDraft> = listOf(
    AccountDraft(currentName, null, ""),
    AccountDraft(savingsName, null, ""),
)

@Composable
internal fun AccountsStep(
    defaultCurrency: Currency,
    drafts: List<AccountDraft>,
    onDraftsChange: (List<AccountDraft>) -> Unit,
) {
    Text(
        text = stringResource(Res.string.first_run_accounts_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(16.dp))
    drafts.forEachIndexed { index, draft ->
        AccountDraftCard(
            draft = draft,
            currency = draft.currency ?: defaultCurrency,
            index = index,
            onName = { value -> onDraftsChange(drafts.replace(index, draft.copy(name = value))) },
            onCurrency = { value -> onDraftsChange(drafts.replace(index, draft.copy(currency = value))) },
            onBalance = {
                onDraftsChange(drafts.replace(index, draft.copy(balanceInput = filterAmountInput(it))))
            },
        )
        Spacer(modifier = Modifier.height(12.dp))
    }
    Text(
        text = stringResource(Res.string.first_run_accounts_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun AccountDraftCard(
    draft: AccountDraft,
    currency: Currency,
    index: Int,
    onName: (String) -> Unit,
    onCurrency: (Currency) -> Unit,
    onBalance: (String) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            OutlinedTextField(
                value = draft.name,
                onValueChange = onName,
                label = { Text(stringResource(Res.string.common_name)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("firstRunAccountName-$index"),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(Res.string.accounts_currency),
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Currency.entries.forEach { entry ->
                    FilterChip(
                        selected = currency == entry,
                        onClick = { onCurrency(entry) },
                        label = { Text(entry.name) },
                        modifier = Modifier.testTag("firstRunAccountCurrency-$index-${entry.name}"),
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            val invalidBalance = draft.balanceInput.isNotEmpty() &&
                parseAmount(draft.balanceInput, currency.decimalDigits) == null
            OutlinedTextField(
                value = draft.balanceInput,
                onValueChange = onBalance,
                label = { Text(stringResource(Res.string.accounts_initial_balance)) },
                suffix = { Text(currency.symbol) },
                singleLine = true,
                isError = invalidBalance,
                supportingText = if (invalidBalance) {
                    { Text(stringResource(Res.string.common_invalid_amount)) }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("firstRunAccountBalance-$index"),
            )
        }
    }
}

private fun <T> List<T>.replace(index: Int, value: T): List<T> = toMutableList().also { it[index] = value }
