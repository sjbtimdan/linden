package org.sjbtimdan.linden

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.flow.first
import org.sjbtimdan.linden.capture.PendingCapture
import org.sjbtimdan.linden.data.FakeFxRatesSource
import org.sjbtimdan.linden.data.seed
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.EntryType
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.time.TEST_NOW
import org.sjbtimdan.linden.ui.capture.NotificationAccess
import org.sjbtimdan.linden.ui.ledger.LedgerPeriod
import org.sjbtimdan.linden.ui.withApp

private const val SETUP_COMPLETE =
    "Setup complete. You can change the language, currency and theme any time in Settings."

@OptIn(ExperimentalTestApi::class)
class AppTest : StringSpec({
    "starts on the entry screen" {
        withApp { dependencies ->
            setContent { App(dependencies) }
            onNodeWithText("Add").assertExists()
        }
    }

    "the first-run shortcut opens payment capture and back returns to entry" {
        withApp { dependencies ->
            setContent { App(dependencies, startInCaptureSettings = true) }

            onNodeWithText("Payment capture").assertExists()

            // Entry, not Settings: finishing setup leads to the start screen.
            onNodeWithContentDescription("Back").performClick()
            onNodeWithText("Add").assertExists()
        }
    }

    "finishing setup confirms it on the entry screen" {
        withApp { dependencies ->
            setContent { App(dependencies, setupComplete = true) }

            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText(SETUP_COMPLETE).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    "the setup confirmation waits until the user leaves payment capture" {
        withApp { dependencies ->
            setContent { App(dependencies, startInCaptureSettings = true, setupComplete = true) }

            onNodeWithText("Payment capture").assertExists()
            onAllNodesWithText(SETUP_COMPLETE).assertCountEquals(0)

            onNodeWithContentDescription("Back").performClick()

            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText(SETUP_COMPLETE).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    "a captured payment alert shows on the entry screen, not the ledger" {
        withApp { dependencies ->
            dependencies.captureRepository.addPending(
                PendingCapture(
                    packageName = "com.example.bank",
                    amountMinor = 2450,
                    currency = Currency.CHF,
                    description = "COOP",
                    type = EntryType.Expense,
                    capturedAtMillis = 1L,
                ),
            )
            setContent { App(dependencies) }

            onNodeWithTag("capturedPaymentsBar").assertExists()
            onNodeWithText("1 payment to review").performClick()
            onNodeWithTag("capturedPaymentsCard").assertExists()
            onNodeWithText("COOP").assertExists()

            onNodeWithText("Ledger").performClick()
            waitForIdle()

            onAllNodesWithTag("capturedPaymentsBar").assertCountEquals(0)
            onAllNodesWithTag("capturedPaymentsCard").assertCountEquals(0)

            onNodeWithText("Entry").performClick()
            onNodeWithTag("capturedPaymentsBar").assertExists()
            onNodeWithText("1 payment to review").performClick()
            onNodeWithTag("capturedPaymentsCard").assertExists()
        }
    }

    "a saved captured payment disappears from the entry alert" {
        withApp { dependencies ->
            val (main, groceries) = seed(dependencies.accountDao, dependencies.categoryDao)

            // Teach a template for this wording so the alert's Add prefills a
            // complete draft, as a repeat notification would.
            val learned = dependencies.captureRepository.addPending(
                PendingCapture(
                    packageName = "com.example.bank",
                    amountMinor = 2450,
                    currency = Currency.CHF,
                    description = "COOP",
                    type = EntryType.Expense,
                    capturedAtMillis = 1L,
                ),
            )
            dependencies.captureRepository.completeCapture(
                learned.id,
                ExpenseEntry(0, groceries, "COOP", main, 2450, createdAt = TEST_NOW),
            )
            dependencies.captureRepository.templatesFlow().first { it.isNotEmpty() }
            val pending = dependencies.captureRepository.addPending(
                PendingCapture(
                    packageName = "com.example.bank",
                    amountMinor = 2450,
                    currency = Currency.CHF,
                    description = "COOP",
                    type = EntryType.Expense,
                    capturedAtMillis = 2L,
                ),
            )

            setContent { App(dependencies) }

            onNodeWithText("1 payment to review").performClick()
            onNodeWithTag("capturedPaymentsCard").assertExists()
            onNodeWithTag("capturedPaymentAdd-${pending.id}").performClick()
            onNodeWithTag("saveEntry").performClick()
            waitForIdle()

            dependencies.captureRepository.pending().shouldBeEmpty()
            onNodeWithTag("capturedPaymentsBar").assertDoesNotExist()
            onNodeWithTag("capturedPaymentsCard").assertDoesNotExist()
        }
    }

    "bottom navigation switches screens" {
        withApp { dependencies ->
            setContent { App(dependencies) }

            onNodeWithText("Ledger").performClick()
            // A brand-new dataset is guided to its first entry.
            onNodeWithText("No entries yet.").assertExists()
            onNodeWithText("Add your first entry").assertExists()

            onNodeWithText("Settings").performClick()
            onNodeWithText("Import from Ivy").assertExists()

            onNodeWithText("Entry").performClick()
            onNodeWithText("Add").assertExists()
        }
    }

    "the ledger keeps its entry dialog while it is the screen in front" {
        withApp { dependencies ->
            val (main, groceries) = seed(dependencies.accountDao, dependencies.categoryDao)
            dependencies.entryDao.create(ExpenseEntry(0, groceries, "COOP", main, 2450, createdAt = TEST_NOW))
            // The fixture is dated in the past: show every period so the row is
            // on screen whatever today is.
            dependencies.ledgerViewModel.setPeriod(LedgerPeriod.All)

            setContent { App(dependencies) }

            onNodeWithText("Ledger").performClick()
            waitForIdle()
            onNodeWithText("COOP").performClick()

            onNodeWithTag("dialogTypePicker").assertExists()
            dependencies.ledgerViewModel.dialogState.value.shouldNotBeNull()
        }
    }

    "the ledger view model is created only when the ledger is shown" {
        withApp { dependencies ->
            dependencies.ledgerViewModelIfCreated().shouldBeNull()

            setContent { App(dependencies) }
            waitForIdle()

            dependencies.ledgerViewModelIfCreated().shouldBeNull()

            onNodeWithText("Ledger").performClick()
            waitForIdle()

            dependencies.ledgerViewModelIfCreated().shouldNotBeNull()
        }
    }

    "a ledger entry dialog left open does not show once the ledger is not the screen" {
        withApp { dependencies ->
            val (main, groceries) = seed(dependencies.accountDao, dependencies.categoryDao)
            // The dialog's draft lives in the app-lifetime ledger ViewModel, so it
            // can outlive the screen that showed it; the app starts on Entry.
            dependencies.ledgerViewModel.openEditDialog(
                ExpenseEntry(0, groceries, "COOP", main, 2450, createdAt = TEST_NOW),
            )

            setContent { App(dependencies) }
            waitForIdle()

            dependencies.ledgerViewModel.dialogState.value.shouldBeNull()
            onAllNodesWithTag("dialogTypePicker").assertCountEquals(0)
        }
    }

    "settings navigates to each sub-screen and back" {
        withApp { dependencies ->
            setContent { App(dependencies) }

            onNodeWithText("Settings").performClick()

            listOf(
                "Categories" to "No categories yet.",
                "Accounts" to "New Account",
                "Currency rates" to "Refresh",
            ).forEach { (row, marker) ->
                onNodeWithText(row).performClick()
                onNodeWithText(marker).assertExists()

                onNodeWithContentDescription("Back").performClick()
                onNodeWithText("Import from Ivy").assertExists()
            }
        }
    }

    "startup shows a rates warning and navigates to rates when the fetch fails with no cached rates" {
        withApp(fxRatesSource = FakeFxRatesSource { error("network") }, ratesSeen = true) { dependencies ->
            setContent { App(dependencies) }

            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("No exchange rates available. You can set them manually.")
                    .fetchSemanticsNodes().isNotEmpty()
            }

            onNodeWithText("Set rates").performClick()
            onNodeWithText("Refresh").assertExists()
        }
    }

    "system back from a sub-screen returns to the screen it was opened from" {
        withApp(fxRatesSource = FakeFxRatesSource { error("network") }, ratesSeen = true) { dependencies ->
            var systemBack: (() -> Unit)? = null
            setContent {
                App(
                    dependencies,
                    systemBackHandler = { enabled, onBack -> if (enabled) systemBack = onBack },
                )
            }

            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("No exchange rates available. You can set them manually.")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Set rates").performClick()
            onNodeWithText("Refresh").assertExists()
            waitForIdle()

            systemBack shouldNotBe null
            systemBack!!.invoke()
            waitForIdle()

            // Rates were opened from Entry, so back returns there instead of
            // exiting the app or landing on Settings.
            onNodeWithText("Add").assertExists()
        }
    }

    "the back arrow from a sub-screen returns to the screen it was opened from" {
        withApp(fxRatesSource = FakeFxRatesSource { error("network") }, ratesSeen = true) { dependencies ->
            setContent { App(dependencies) }

            waitUntil(timeoutMillis = 5_000) {
                onAllNodesWithText("No exchange rates available. You can set them manually.")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Set rates").performClick()
            onNodeWithText("Refresh").assertExists()

            onNodeWithContentDescription("Back").performClick()

            onNodeWithText("Add").assertExists()
        }
    }

    "the active tab is marked selected in the bottom navigation" {
        withApp { dependencies ->
            setContent { App(dependencies) }

            onNodeWithText("Entry").assertIsSelected()
            onNodeWithText("Ledger").assertIsNotSelected()

            onNodeWithText("Ledger").performClick()
            onNodeWithText("Ledger").assertIsSelected()
            onNodeWithText("Entry").assertIsNotSelected()
        }
    }

    "tapping a non-adjacent tab lands on it without stopping on the middle screen" {
        withApp { dependencies ->
            setContent { App(dependencies) }

            onNodeWithText("Settings").performClick()
            waitForIdle()
            onNodeWithText("Import from Ivy").assertExists()

            onNodeWithText("Ledger").performClick()
            waitForIdle()
            onNodeWithText("No entries yet.").assertExists()
            onNode(hasText("Ledger") and isSelectable()).assertIsSelected()
        }
    }

    "switching to the entry screen reinstates capture" {
        withApp { dependencies ->
            var recoverCalls = 0
            setContent {
                App(
                    dependencies,
                    notificationAccessOverride = NotificationAccess(
                        supported = true,
                        granted = true,
                        openSettings = {},
                        recover = { recoverCalls++ },
                    ),
                )
            }
            waitForIdle()
            val initial = recoverCalls

            onNodeWithText("Ledger").performClick()
            waitForIdle()
            onNodeWithText("Entry").performClick()
            waitForIdle()

            recoverCalls shouldBeGreaterThan initial
        }
    }

    "swiping to the entry screen reinstates capture" {
        withApp { dependencies ->
            var recoverCalls = 0
            setContent {
                App(
                    dependencies,
                    notificationAccessOverride = NotificationAccess(
                        supported = true,
                        granted = true,
                        openSettings = {},
                        recover = { recoverCalls++ },
                    ),
                )
            }
            waitForIdle()
            val initial = recoverCalls

            // Entry -> Ledger
            swipeTopLevelPager(forward = false)
            waitForIdle()
            // Ledger -> Entry
            swipeTopLevelPager(forward = true)
            waitForIdle()

            recoverCalls shouldBeGreaterThan initial
        }
    }

    "recovers capture on the first entry composition" {
        withApp { dependencies ->
            var recoverCalls = 0
            setContent {
                App(
                    dependencies,
                    notificationAccessOverride = NotificationAccess(
                        supported = true,
                        granted = true,
                        openSettings = {},
                        recover = { recoverCalls++ },
                    ),
                )
            }
            waitForIdle()

            recoverCalls shouldBeGreaterThan 0
        }
    }

    "does not recover capture without notification access" {
        withApp { dependencies ->
            var recoverCalls = 0
            var resumeEpoch by mutableStateOf(0)
            setContent {
                App(
                    dependencies,
                    notificationAccessOverride = NotificationAccess(
                        supported = true,
                        granted = false,
                        openSettings = {},
                        recover = { recoverCalls++ },
                    ),
                    resumeEpochOverride = resumeEpoch,
                )
            }
            waitForIdle()
            onNodeWithText("Ledger").performClick()
            waitForIdle()
            onNodeWithText("Entry").performClick()
            waitForIdle()
            runOnIdle { resumeEpoch++ }
            waitForIdle()

            recoverCalls shouldBe 0
        }
    }

    "recovers capture again when resuming on entry" {
        withApp { dependencies ->
            var recoverCalls = 0
            var resumeEpoch by mutableStateOf(0)
            setContent {
                App(
                    dependencies,
                    notificationAccessOverride = NotificationAccess(
                        supported = true,
                        granted = true,
                        openSettings = {},
                        recover = { recoverCalls++ },
                    ),
                    resumeEpochOverride = resumeEpoch,
                )
            }
            waitForIdle()
            val initial = recoverCalls

            runOnIdle { resumeEpoch++ }
            waitForIdle()

            recoverCalls shouldBeGreaterThan initial
        }
    }

    "swiping moves between the top-level screens and follows the bottom bar" {
        withApp { dependencies ->
            setContent { App(dependencies) }

            // Entry → Settings.
            swipeTopLevelPager(forward = true)
            waitForIdle()
            onNodeWithText("Import from Ivy").assertExists()
            onNode(hasText("Settings") and isSelectable()).assertIsSelected()

            // Settings → Entry.
            swipeTopLevelPager(forward = false)
            waitForIdle()
            onNodeWithText("Add").assertExists()
            onNode(hasText("Entry") and isSelectable()).assertIsSelected()

            // Entry → Ledger.
            swipeTopLevelPager(forward = false)
            waitForIdle()
            onNodeWithText("No entries yet.").assertExists()
            onNode(hasText("Ledger") and isSelectable()).assertIsSelected()
        }
    }
})

/**
 * Swipes the top-level pager one page forward (toward Settings) or back,
 * near its top edge so the gesture starts clear of form text fields.
 */
@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.swipeTopLevelPager(forward: Boolean) {
    onNodeWithTag("topLevelPager").performTouchInput {
        val y = top + 40f
        val fromX = if (forward) right - 16f else left + 16f
        val toX = if (forward) left + 16f else right - 16f
        swipe(start = Offset(fromX, y), end = Offset(toX, y), durationMillis = 200)
    }
}
