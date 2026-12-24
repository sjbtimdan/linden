package org.sjbtimdan.linden.ui.ledger

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.MutableStateFlow
import org.sjbtimdan.linden.domain.ledger.EssentialBreakdown
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.ui.onTestMain

@OptIn(ExperimentalTestApi::class)
class EssentialBreakdownDialogTest : StringSpec({

    "shows the essential/wants breakdown and the surplus if only essentials were bought" {
        onTestMain {
            runComposeUiTest {
                val breakdown = MutableStateFlow(
                    EssentialBreakdown(
                        essentialMinor = 3_000,
                        wantMinor = 4_000,
                        expenseMinor = 7_000,
                        incomeMinor = 11_000,
                        netMinor = 4_000,
                        essentialsOnlySurplusMinor = 8_000,
                    ),
                )
                var dismissed = false
                setContent {
                    EssentialBreakdownDialog(
                        breakdown = breakdown,
                        currency = Currency.CHF,
                        onDismiss = { dismissed = true },
                    )
                }

                onNodeWithText("Essentials and Wants").assertIsDisplayed()
                onNodeWithText("− 30.00 CHF").assertIsDisplayed()
                onNodeWithText("Wants").assertIsDisplayed()
                onNodeWithText("− 40.00 CHF").assertIsDisplayed()
                onNodeWithText("Total Expenses").assertIsDisplayed()
                onNodeWithText("− 70.00 CHF").assertIsDisplayed()
                onNodeWithText("110.00 CHF").assertIsDisplayed()
                onNodeWithText("+ 40.00 CHF").assertIsDisplayed()
                onNodeWithText("If you only spent on essentials").assertIsDisplayed()
                onNodeWithText("+ 80.00 CHF").assertIsDisplayed()

                onNodeWithText("OK").performClick()

                dismissed shouldBe true
            }
        }
    }

    "shows a minus sign on a negative essentials-only result and dashes for missing rates" {
        onTestMain {
            runComposeUiTest {
                setContent {
                    EssentialBreakdownDialog(
                        breakdown = MutableStateFlow(
                            EssentialBreakdown(null, null, null, null, null, -2_000),
                        ),
                        currency = Currency.CHF,
                        onDismiss = {},
                    )
                }

                onNodeWithText("− 20.00 CHF").assertIsDisplayed()
                onAllNodesWithText("–").assertCountEquals(5)
            }
        }
    }
})
