package org.sjbtimdan.linden.ui.entry

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.stringResource
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.resources.Res
import org.sjbtimdan.linden.resources.entry_implied_rate

/**
 * One muted line stating the rate a transfer implies, e.g. "1 CHF = 1.0736 EUR".
 * Rendered as the received amount's supporting text so it stays small; nothing
 * is shown until both amounts are positive.
 */
@Composable
internal fun ImpliedRateCaption(
    sent: Long?,
    received: Long?,
    from: Account?,
    to: Account?,
    modifier: Modifier = Modifier,
) {
    if (from == null || to == null) return
    val rate = impliedRate(sent, received, from.currency, to.currency) ?: return
    Text(
        text = stringResource(
            Res.string.entry_implied_rate,
            rate.base.symbol,
            rate.value,
            rate.quote.symbol,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.testTag("impliedRate"),
    )
}
