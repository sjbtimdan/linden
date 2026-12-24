package org.sjbtimdan.linden.ui.ledger

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import org.sjbtimdan.linden.data.seed
import org.sjbtimdan.linden.model.CategorySplit
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.model.FxRate
import org.sjbtimdan.linden.model.IncomeEntry
import org.sjbtimdan.linden.model.TransferEntry
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.ui.withLedgerViewModel
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class LedgerScreenTest : StringSpec({
    "empty entries view offers adding the first entry" {
        withLedgerViewModel(clock = FakeClock()) { viewModel ->
            var navigatedToEntry = false
            setContent {
                LedgerScreen(
                    viewModel = viewModel,
                    onNavigateToEntry = { navigatedToEntry = true },
                )
            }

            onNodeWithText("No entries yet.").assertIsDisplayed()
            onNodeWithText("Add your first entry").assertIsDisplayed()

            onNodeWithText("Add your first entry").performClick()

            navigatedToEntry shouldBe true
        }
    }

    "accounts without entries still guide to the first entry" {
        withLedgerViewModel(clock = FakeClock()) { accountDao, categoryDao, viewModel ->
            seed(accountDao, categoryDao)
            setContent {
                LedgerScreen(
                    viewModel = viewModel,
                    onNavigateToEntry = { },
                )
            }

            onNodeWithText("No entries yet.").assertIsDisplayed()
            onNodeWithText("Add your first entry").assertIsDisplayed()
        }
    }

    "accounts view empty state offers creating an account" {
        withLedgerViewModel(clock = FakeClock()) { viewModel ->
            var navigatedToAccounts = false
            setContent {
                LedgerScreen(
                    viewModel = viewModel,
                    onNavigateToAccounts = { navigatedToAccounts = true },
                )
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithText("No accounts yet.").assertIsDisplayed()
            onNodeWithText("Create an account").assertIsDisplayed()

            onNodeWithText("Create an account").performClick()

            navigatedToAccounts shouldBe true
        }
    }

    "accounts view hides hidden accounts and explains when every account is hidden" {
        withLedgerViewModel(clock = FakeClock()) { accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF)
            accountDao.create("Old", Currency.CHF)
            accountDao.create("Also Old", Currency.CHF)
            val all = accountDao.getAll().first()
            val main = all.first { it.name == "Main" }
            val old = all.first { it.name == "Old" }
            val alsoOld = all.first { it.name == "Also Old" }
            accountDao.setHidden(old.id, true)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()
            onNodeWithText("Main").assertIsDisplayed()
            onNodeWithText("Also Old").assertIsDisplayed()
            onNodeWithText("Old").assertDoesNotExist()

            // Hiding the last visible account turns the empty state into an
            // explanation with a route back to the account manager.
            accountDao.setHidden(main.id, true)
            accountDao.setHidden(alsoOld.id, true)
            waitForIdle()

            onNodeWithText("All accounts are hidden.").assertIsDisplayed()
            onNodeWithText("Manage accounts").assertIsDisplayed()
            onNodeWithText("Main").assertDoesNotExist()
        }
    }

    "search suggestions offer only visible accounts" {
        withLedgerViewModel(clock = FakeClock()) { accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF)
            accountDao.create("Old", Currency.CHF)
            val old = accountDao.getAll().first().first { it.name == "Old" }
            accountDao.setHidden(old.id, true)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()
            onNodeWithTag("searchField").performTextInput("old")

            // Hidden accounts are never offered as filter suggestions.
            onNodeWithText("Old").assertDoesNotExist()
            onNodeWithTag("filterSuggestions").assertDoesNotExist()

            onNodeWithTag("searchField").performTextClearance()
            onNodeWithTag("searchField").performTextInput("main")

            onNodeWithTag("filterSuggestions").assertIsDisplayed()
            onNodeWithText("Main").assertIsDisplayed()
        }
    }

    "categories view empty state offers adding categories" {
        withLedgerViewModel(clock = FakeClock()) { viewModel ->
            var navigatedToCategories = false
            setContent {
                LedgerScreen(
                    viewModel = viewModel,
                    onNavigateToCategories = { navigatedToCategories = true },
                )
            }

            onNodeWithTag("viewModeTab-Categories").performClick()

            onNodeWithText("No categories yet.").assertIsDisplayed()
            onNodeWithText("Add categories").assertIsDisplayed()

            onNodeWithText("Add categories").performClick()

            navigatedToCategories shouldBe true
        }
    }

    "defined categories without spending show a plain message" {
        withLedgerViewModel(clock = FakeClock()) { accountDao, categoryDao, viewModel ->
            categoryDao.create("Groceries", CategoryType.Expense)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Categories").performClick()

            onNodeWithText("No spending yet.").assertIsDisplayed()
            onNodeWithText("Add categories").assertDoesNotExist()
        }
    }

    "search narrows the list" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(ExpenseEntry(0, groceries, "Lunch", main, 1_200))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()

            onNodeWithTag("searchField").performTextInput("lunch")

            onNodeWithText("Lunch").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()
        }
    }

    "show future toggle on the period navigator reveals future entries" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 8, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "Today", main, 100, createdAt = Instant.parse("2026-08-15T12:00:00Z")),
            )
            entryDao.create(
                ExpenseEntry(0, groceries, "Scheduled", main, 200, createdAt = Instant.parse("2026-08-16T12:00:00Z")),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("Today").assertIsDisplayed()
            onNodeWithText("Scheduled").assertDoesNotExist()

            onNodeWithTag("showFutureToggle").performClick()

            onNodeWithText("Scheduled").assertIsDisplayed()
            onNodeWithText("Today").assertIsDisplayed()
        }
    }

    "show-future notice explains what the toggle revealed and dismisses it" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 8, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "Today", main, 100, createdAt = Instant.parse("2026-08-15T12:00:00Z")),
            )
            entryDao.create(
                ExpenseEntry(0, groceries, "Scheduled", main, 200, createdAt = Instant.parse("2026-08-16T12:00:00Z")),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("showFutureToggle").performClick()

            onNodeWithText("Scheduled").assertIsDisplayed()
            onNodeWithText("Showing 1 entry after today").assertIsDisplayed()

            onNodeWithTag("showFutureNotice").performClick()

            onNodeWithText("Scheduled").assertDoesNotExist()
            onNodeWithText("Showing 1 entry after today").assertDoesNotExist()
        }
    }

    "empty entries list explains when only future entries are hidden" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 8, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "Scheduled", main, 200, createdAt = Instant.parse("2026-08-16T12:00:00Z")),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("Entries after today are hidden.").assertIsDisplayed()

            onNodeWithText("Show entries after today").performClick()

            onNodeWithText("Scheduled").assertIsDisplayed()
            onNodeWithText("Showing 1 entry after today").assertIsDisplayed()
        }
    }

    "categories view names hidden future spending and explains totals once shown" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 8, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "Scheduled", main, 200, createdAt = Instant.parse("2026-08-16T12:00:00Z")),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Categories").performClick()

            onNodeWithText("Spending after today is hidden.").assertIsDisplayed()

            onNodeWithTag("showFutureToggle").performClick()

            onNodeWithText("Totals include entries after today").assertIsDisplayed()
            onNodeWithText("Spending after today is hidden.").assertDoesNotExist()
        }
    }

    "accounts view notice says balances include entries after today" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 8, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "Scheduled", main, 200, createdAt = Instant.parse("2026-08-16T12:00:00Z")),
            )
            viewModel.setShowFuture(true)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithText("Balances include entries after today").assertIsDisplayed()
        }
    }

    "show-future toggle is hidden when the shown period does not include today" {
        withLedgerViewModel(clock = FakeClock(today = LocalDate(2026, 9, 15))) { accountDao, categoryDao, viewModel ->
            seed(accountDao, categoryDao)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            // The default All period and the current month both include today.
            onNodeWithTag("showFutureToggle").assertIsDisplayed()
            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Month").performClick()
            onNodeWithText("Sep 2026").assertIsDisplayed()
            onNodeWithTag("showFutureToggle").assertIsDisplayed()

            // A wholly past month has nothing dated after today to hide.
            onNodeWithContentDescription("Previous period").performClick()
            onNodeWithText("Aug 2026").assertIsDisplayed()
            onNodeWithTag("showFutureToggle").assertDoesNotExist()

            // A wholly future month shows its scheduled entries on their own.
            onNodeWithContentDescription("Next period").performClick()
            onNodeWithContentDescription("Next period").performClick()
            onNodeWithText("Oct 2026").assertIsDisplayed()
            onNodeWithTag("showFutureToggle").assertDoesNotExist()
        }
    }

    "scheduled entries in a wholly future month are shown without the toggle" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 9, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "Scheduled", main, 200, createdAt = Instant.parse("2026-10-05T12:00:00Z")),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            // All hides the entry until the toggle is on.
            onNodeWithText("Scheduled").assertDoesNotExist()

            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Month").performClick()
            onNodeWithContentDescription("Next period").performClick()

            // The wholly-future month shows its scheduled entry with no toggle needed.
            onNodeWithText("Oct 2026").assertIsDisplayed()
            onNodeWithText("Scheduled").assertIsDisplayed()
            onNodeWithTag("showFutureToggle").assertDoesNotExist()
        }
    }

    "show-future notice hides once the shown period no longer includes today" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 9, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "Scheduled", main, 200, createdAt = Instant.parse("2026-09-20T12:00:00Z")),
            )
            viewModel.setShowFuture(true)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("Scheduled").assertIsDisplayed()
            onNodeWithText("Showing 1 entry after today").assertIsDisplayed()

            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Month").performClick()
            onNodeWithContentDescription("Previous period").performClick()

            // August is wholly past: rows show as-is, and the future-entries toggle
            // with its notice is gone even though the setting is still on.
            onNodeWithText("Aug 2026").assertIsDisplayed()
            onNodeWithTag("showFutureToggle").assertDoesNotExist()
            onNodeWithTag("showFutureNotice").assertDoesNotExist()
        }
    }

    "show-future toggle is hidden for a week that closes today" {
        withLedgerViewModel(clock = FakeClock(today = LocalDate(2026, 9, 6))) { accountDao, categoryDao, viewModel ->
            seed(accountDao, categoryDao)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            // Sunday, Sep 6, 2026: this week (Aug 31 - Sep 6) ends today, so there
            // is no future slice inside the window for the toggle to reveal.
            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Week").performClick()

            onNodeWithText("Aug 31 – Sep 6, 2026").assertIsDisplayed()
            onNodeWithTag("showFutureToggle").assertDoesNotExist()
        }
    }

    "show-future toggle appears for a mid-week window that still has days ahead" {
        withLedgerViewModel(clock = FakeClock(today = LocalDate(2026, 9, 9))) { accountDao, categoryDao, viewModel ->
            seed(accountDao, categoryDao)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            // Wednesday, Sep 9: this week runs through Sunday, so future-dated
            // entries inside it can still be hidden and revealed.
            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Week").performClick()

            onNodeWithText("Sep 7–13, 2026").assertIsDisplayed()
            onNodeWithTag("showFutureToggle").assertIsDisplayed()
        }
    }

    "show-future toggle is hidden when today closes the shown month" {
        withLedgerViewModel(clock = FakeClock(today = LocalDate(2026, 8, 31))) { accountDao, categoryDao, viewModel ->
            seed(accountDao, categoryDao)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            // Aug 31 is the last day of August: the window ends today, so the
            // toggle has nothing left to reveal inside it.
            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Month").performClick()

            onNodeWithText("Aug 2026").assertIsDisplayed()
            onNodeWithTag("showFutureToggle").assertDoesNotExist()
        }
    }

    "type filter narrows the list" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(IncomeEntry(0, groceries, "Refund", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("Coffee").assertIsDisplayed()
            onNodeWithText("Refund").assertIsDisplayed()

            expandFilters()

            onNodeWithTag("typeFilter-Income").performClick()

            onNodeWithText("Refund").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()
        }
    }

    "no entries match message when nothing matches" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()

            onNodeWithTag("searchField").performTextInput("zzz")

            onNodeWithText("No entries match.").assertIsDisplayed()
            onNodeWithText("Add your first entry").assertDoesNotExist()
        }
    }

    "editing an entry shows current values and saves changes" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("Coffee").performClick()
            onNodeWithText("Edit Expense").assertIsDisplayed()

            onNodeWithText("Amount").performClick()
            waitForIdle()
            // Clear the prefilled current amount before typing the new one.
            onNodeWithText("C").performClick()
            onNodeWithText("5").performClick()
            onNodeWithText(".").performClick()
            onNodeWithText("0").performClick()
            onNodeWithText("0").performClick()
            onNodeWithText("Enter").performClick()
            waitForIdle()
            onNodeWithText("Save").performClick()

            // The edited row and the period total both show the new amount.
            onAllNodesWithText("− 5.00 CHF").assertCountEquals(2)
            onNodeWithText("− 4.50 CHF").assertDoesNotExist()
        }
    }

    "deleting an entry from the edit dialog removes it and offers undo" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("Coffee").performClick()
            onNodeWithText("Delete").performClick()

            onNodeWithText("No entries yet.").assertIsDisplayed()
            onNodeWithText("Entry deleted").assertIsDisplayed()
            onNodeWithText("Undo").assertIsDisplayed()
        }
    }

    "undoing a delete brings the entry back" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("Coffee").performClick()
            onNodeWithText("Delete").performClick()
            onNodeWithText("Undo").performClick()

            onNodeWithText("Coffee").assertIsDisplayed()
            onNodeWithText("Entry deleted").assertDoesNotExist()
        }
    }

    "day headers appear when entries span multiple days" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(
                    0,
                    groceries,
                    "Coffee",
                    main,
                    450,
                    createdAt = Instant.fromEpochMilliseconds(1_000_000_000_000),
                ),
            )
            entryDao.create(
                ExpenseEntry(
                    0,
                    groceries,
                    "Lunch",
                    main,
                    1_200,
                    createdAt = Instant.fromEpochMilliseconds(1_000_086_400_000),
                ),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("Sep 10, 2001").assertIsDisplayed()
            onNodeWithText("Sep 9, 2001").assertIsDisplayed()
        }
    }

    "day header sticks flush to the top of the list while scrolling" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            for (day in 8..12) {
                repeat(4) { hour ->
                    entryDao.create(
                        ExpenseEntry(
                            0,
                            groceries,
                            "E$day-$hour",
                            main,
                            100,
                            createdAt = Instant.parse("2001-09-${day.toString().padStart(2, '0')}T12:00:00Z"),
                        ),
                    )
                }
            }

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            repeat(3) { onNodeWithTag("entryList").performTouchInput { swipeUp() } }
            waitForIdle()

            val listTop = onNodeWithTag("entryList").getUnclippedBoundsInRoot().top
            var pinnedTop: Dp? = null
            onAllNodesWithTag("dayHeader").fetchSemanticsNodes().forEach { node ->
                val top = with(node.layoutInfo.density) { node.boundsInRoot.top.toDp() }
                if (pinnedTop == null || top < pinnedTop) pinnedTop = top
            }
            // The pinned day header must sit flush at the top of the list, not over the first entry.
            pinnedTop shouldBe listTop
        }
    }

    "selecting a period narrows the list" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 8, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "In Aug", main, 100, createdAt = Instant.parse("2026-08-10T12:00:00Z")),
            )
            entryDao.create(
                ExpenseEntry(0, groceries, "In Jul", main, 200, createdAt = Instant.parse("2026-07-01T12:00:00Z")),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("In Aug").assertIsDisplayed()
            onNodeWithText("In Jul").assertIsDisplayed()

            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Month").performClick()

            onNodeWithText("Aug 2026").assertIsDisplayed()
            onNodeWithText("In Aug").assertIsDisplayed()
            onNodeWithText("In Jul").assertDoesNotExist()
        }
    }

    "arrows move between periods" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 9, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "In Aug", main, 100, createdAt = Instant.parse("2026-08-10T12:00:00Z")),
            )
            entryDao.create(
                ExpenseEntry(0, groceries, "In Sep", main, 200, createdAt = Instant.parse("2026-09-10T12:00:00Z")),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Month").performClick()

            onNodeWithText("Sep 2026").assertIsDisplayed()
            onNodeWithText("In Sep").assertIsDisplayed()
            onNodeWithText("In Aug").assertDoesNotExist()

            onNodeWithContentDescription("Previous period").performClick()

            onNodeWithText("Aug 2026").assertIsDisplayed()
            onNodeWithText("In Aug").assertIsDisplayed()
            onNodeWithText("In Sep").assertDoesNotExist()

            onNodeWithContentDescription("Next period").performClick()

            onNodeWithText("Sep 2026").assertIsDisplayed()
            onNodeWithText("In Sep").assertIsDisplayed()
            onNodeWithText("In Aug").assertDoesNotExist()
        }
    }

    "period with no entries shows no entries match" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 8, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "In Aug", main, 100, createdAt = Instant.parse("2026-08-10T12:00:00Z")),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Year").performClick()
            onNodeWithContentDescription("Previous period").performClick()

            onNodeWithText("2025").assertIsDisplayed()
            onNodeWithText("No entries match.").assertIsDisplayed()
        }
    }

    "every period view shows only the time on its rows, the date stays in the day headers" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 8, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "Morning", main, 100, createdAt = Instant.parse("2026-08-15T08:00:00Z")),
            )
            entryDao.create(
                ExpenseEntry(0, groceries, "Lunch", main, 200, createdAt = Instant.parse("2026-08-15T12:30:00Z")),
            )
            entryDao.create(
                ExpenseEntry(0, groceries, "Dinner", main, 300, createdAt = Instant.parse("2026-08-15T19:00:00Z")),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            // Month: the day header carries the date, the rows only the time.
            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Month").performClick()

            onNodeWithText("Aug 15, 2026").assertIsDisplayed()
            onNodeWithText("Main · 08:00").assertIsDisplayed()
            onNodeWithText("Main · 12:30").assertIsDisplayed()
            onNodeWithText("Main · 19:00").assertIsDisplayed()
            onNodeWithText("Aug 15, 2026, 08:00").assertDoesNotExist()

            // Day: same split — header carries the date, rows only the time.
            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Day").performClick()

            onNodeWithText("Main · 08:00").assertIsDisplayed()
            onNodeWithText("Main · 12:30").assertIsDisplayed()
            onNodeWithText("Main · 19:00").assertIsDisplayed()
            onNodeWithText("Aug 15, 2026, 08:00").assertDoesNotExist()
        }
    }

    "shows the net total of the period next to the navigator" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(IncomeEntry(0, groceries, "Refund", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("+ 15.50 CHF").assertIsDisplayed()
        }
    }

    "shows the total converted to the default currency" {
        withLedgerViewModel(
            clock = FakeClock(),
            rates = listOf(FxRate(Currency.CHF, Currency.USD, 2.0, "2026-08-13")),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF)
            accountDao.create("USD", Currency.USD)
            categoryDao.create("Groceries", CategoryType.Expense)
            val main = accountDao.getAll().first().first { it.name == "Main" }
            val usd = accountDao.getAll().first().first { it.name == "USD" }
            val groceries = categoryDao.getAll().first().first()
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(ExpenseEntry(0, groceries, "Foreign", usd, 200))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            // 450 CHF + 200 USD / 2.0 = 550 CHF
            onNodeWithText("− 5.50 CHF").assertIsDisplayed()
        }
    }

    "shows a dash when the total cannot be computed" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            accountDao.create("USD", Currency.USD)
            categoryDao.create("Groceries", CategoryType.Expense)
            val usd = accountDao.getAll().first().first()
            val groceries = categoryDao.getAll().first().first()
            entryDao.create(ExpenseEntry(0, groceries, "Foreign", usd, 200))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("–").assertIsDisplayed()
        }
    }

    "hides the top total and row amounts when Hide Totals is enabled" {
        withLedgerViewModel(
            clock = FakeClock(),
            defaultCurrency = Currency.CHF,
            rates = emptyList(),
        ) { entryDao, accountDao, categoryDao, settingsDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            // Both the entry row and the top total show the amount.
            onAllNodesWithText("− 4.50 CHF").assertCountEquals(2)
            onAllNodesWithText("***").assertCountEquals(0)
            onAllNodesWithText("••••••").assertCountEquals(0)

            settingsDao.setHideEntryTotal(true)
            waitForIdle()

            // Hiding masks every amount: the top total with ***, the row with the
            // app-wide hidden-amount placeholder.
            onAllNodesWithText("− 4.50 CHF").assertCountEquals(0)
            onNodeWithText("***").assertIsDisplayed()
            onAllNodesWithText("••••••").assertCountEquals(1)
        }
    }

    "masks account balances when Hide Totals is enabled" {
        withLedgerViewModel(
            clock = FakeClock(),
            defaultCurrency = Currency.CHF,
            rates = emptyList(),
        ) { entryDao, accountDao, categoryDao, settingsDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(IncomeEntry(0, groceries, "Refund", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()
            onNodeWithText("20.00 CHF").assertIsDisplayed()

            settingsDao.setHideEntryTotal(true)
            waitForIdle()

            // The account stays identifiable; only its balance is masked.
            onNodeWithText("Main").assertIsDisplayed()
            onNodeWithText("20.00 CHF").assertDoesNotExist()
            onAllNodesWithText("••••••").assertCountEquals(1)
        }
    }

    "accounts view converts a foreign balance under the amount" {
        withLedgerViewModel(
            clock = FakeClock(),
            rates = listOf(FxRate(Currency.CHF, Currency.USD, 2.0, "2026-08-13")),
        ) { accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)
            accountDao.create("USD", Currency.USD, initialBalance = 10_000)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithText("100.00 $", useUnmergedTree = true).assertIsDisplayed()
            // 100.00 USD / 2.0 = 50.00 CHF; the default-currency row needs no line.
            onNodeWithText("≈ 50.00 CHF", useUnmergedTree = true).assertIsDisplayed()
            onAllNodesWithText("≈", substring = true, useUnmergedTree = true).assertCountEquals(1)
        }
    }

    "accounts view shows a dash when a foreign rate is missing" {
        withLedgerViewModel(clock = FakeClock()) { accountDao, categoryDao, viewModel ->
            accountDao.create("USD", Currency.USD, initialBalance = 10_000)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            // The header total and the account row both show a dash.
            onAllNodesWithText("–", useUnmergedTree = true).assertCountEquals(2)
        }
    }

    "masks account conversions when Hide Totals is enabled" {
        withLedgerViewModel(
            clock = FakeClock(),
            defaultCurrency = Currency.CHF,
            rates = listOf(FxRate(Currency.CHF, Currency.USD, 2.0, "2026-08-13")),
        ) { entryDao, accountDao, categoryDao, settingsDao, viewModel ->
            accountDao.create("USD", Currency.USD, initialBalance = 10_000)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()
            onNodeWithText("≈ 50.00 CHF").assertIsDisplayed()

            settingsDao.setHideEntryTotal(true)
            waitForIdle()

            // Both the balance and its conversion are masked.
            onNodeWithText("≈ 50.00 CHF", useUnmergedTree = true).assertDoesNotExist()
            onAllNodesWithText("••••••", useUnmergedTree = true).assertCountEquals(2)
        }
    }

    "masks category totals when Hide Totals is enabled" {
        withLedgerViewModel(
            clock = FakeClock(),
            defaultCurrency = Currency.CHF,
            rates = emptyList(),
        ) { entryDao, accountDao, categoryDao, settingsDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Categories").performClick()
            // The top total and the category row both show the amount.
            onAllNodesWithText("− 4.50 CHF").assertCountEquals(2)

            settingsDao.setHideEntryTotal(true)
            waitForIdle()

            onNodeWithText("Groceries").assertIsDisplayed()
            onAllNodesWithText("− 4.50 CHF").assertCountEquals(0)
            onAllNodesWithText("••••••").assertCountEquals(1)
        }
    }

    "mode tabs switch to the accounts view and back" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(IncomeEntry(0, groceries, "Refund", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("Refund").assertIsDisplayed()

            onNodeWithTag("viewModeTab-Accounts").performClick()

            // Accounts view: balance rows replace entries; tabs and period stay, filters hide.
            onNodeWithText("Main").assertIsDisplayed()
            onNodeWithText("20.00 CHF").assertIsDisplayed()
            onNodeWithText("+ 20.00 CHF").assertIsDisplayed()
            onNodeWithText("Refund").assertDoesNotExist()
            onNodeWithTag("viewModeTab-Entries").assertIsDisplayed()
            onNodeWithTag("periodLabel").assertIsDisplayed()
            onNodeWithTag("typeFilter-All").assertDoesNotExist()

            // Expanding the panel in the accounts view only reveals the search field.
            expandFilters()

            onNodeWithTag("searchField").assertIsDisplayed()
            onNodeWithTag("typeFilter-All").assertDoesNotExist()

            onNodeWithTag("viewModeTab-Entries").performClick()

            onNodeWithText("Refund").assertIsDisplayed()
            onNodeWithTag("typeFilter-All").assertIsDisplayed()
            onNodeWithText("20.00 CHF").assertDoesNotExist()
        }
    }

    "type filter is hidden in the accounts view and preserved across switches" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(IncomeEntry(0, groceries, "Refund", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()

            onNodeWithTag("typeFilter-Income").performClick()

            onNodeWithText("Refund").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()
            onNodeWithTag("activeTypeFilterChip").assertIsDisplayed()

            // The type filter does not apply to balances, so it is hidden in the accounts view.
            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithTag("typeFilter-All").assertDoesNotExist()
            onNodeWithTag("activeTypeFilterChip").assertDoesNotExist()

            onNodeWithTag("viewModeTab-Entries").performClick()

            onNodeWithText("Refund").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()
        }
    }

    "search filters accounts by name in the accounts view" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF)
            accountDao.create("USD", Currency.USD)
            categoryDao.create("Groceries", CategoryType.Expense)
            val main = accountDao.getAll().first().first { it.name == "Main" }
            val usd = accountDao.getAll().first().first { it.name == "USD" }
            val groceries = categoryDao.getAll().first().first()
            entryDao.create(IncomeEntry(0, groceries, "Pay", main, 2_000))
            entryDao.create(IncomeEntry(0, groceries, "Pay", usd, 200))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()
            expandFilters()

            onNodeWithTag("searchField").performTextInput("usd")

            onNodeWithText("2.00 $").assertIsDisplayed()
            onNodeWithText("20.00 CHF").assertDoesNotExist()
        }
    }

    "accounts view shows balances at the end of the selected period" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 9, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "Jul", main, 100, createdAt = Instant.parse("2026-07-31T12:00:00Z")),
            )
            entryDao.create(
                ExpenseEntry(0, groceries, "Aug", main, 200, createdAt = Instant.parse("2026-08-10T12:00:00Z")),
            )
            entryDao.create(
                ExpenseEntry(0, groceries, "Sep", main, 300, createdAt = Instant.parse("2026-09-01T12:00:00Z")),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()
            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Month").performClick()

            // Anchor is today (2026-09-15): September's window includes all three entries.
            onNodeWithText("-6.00 CHF").assertIsDisplayed()

            onNodeWithContentDescription("Previous period").performClick()

            // August's window stops at the end of the month: July and August only.
            onNodeWithText("-3.00 CHF").assertIsDisplayed()
            onNodeWithText("-6.00 CHF").assertDoesNotExist()
        }
    }

    "accounts view shows the empty state when there are no accounts" {
        withLedgerViewModel(clock = FakeClock()) { viewModel ->
            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithText("No accounts yet.").assertIsDisplayed()
        }
    }

    "mode tabs switch to the categories view and back" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithText("Coffee").assertIsDisplayed()

            onNodeWithTag("viewModeTab-Categories").performClick()

            onNodeWithText("Groceries").assertIsDisplayed()
            onAllNodesWithText("− 4.50 CHF").assertCountEquals(2)
            onNodeWithText("Coffee").assertDoesNotExist()

            // In the categories view the panel shows search and the type filter inline only.
            expandFilters()

            onNodeWithTag("searchField").assertIsDisplayed()
            onNodeWithTag("typeFilter-All").assertIsDisplayed()
            onNodeWithTag("amountFilterChip").assertDoesNotExist()

            onNodeWithTag("viewModeTab-Entries").performClick()

            onNodeWithText("Coffee").assertIsDisplayed()
            onNodeWithText("1 entry").assertDoesNotExist()
        }
    }

    "categories view shows the empty state when there are no entries" {
        withLedgerViewModel(clock = FakeClock()) { viewModel ->
            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Categories").performClick()

            onNodeWithText("No categories yet.").assertIsDisplayed()
        }
    }

    "search filters categories by name in the categories view" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            categoryDao.create("Salary", CategoryType.Income)
            val salary = categoryDao.getAll().first().first { it.name == "Salary" }
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(IncomeEntry(0, salary, "Pay", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Categories").performClick()
            expandFilters()

            onNodeWithTag("searchField").performTextInput("salary")

            onNodeWithText("Salary").assertIsDisplayed()
            onNodeWithText("Groceries").assertDoesNotExist()
        }
    }

    "categories view shows totals at the end of the selected period" {
        withLedgerViewModel(
            clock = FakeClock(today = LocalDate(2026, 9, 15)),
        ) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(
                ExpenseEntry(0, groceries, "Jul", main, 100, createdAt = Instant.parse("2026-07-31T12:00:00Z")),
            )
            entryDao.create(
                ExpenseEntry(0, groceries, "Aug", main, 200, createdAt = Instant.parse("2026-08-10T12:00:00Z")),
            )
            entryDao.create(
                ExpenseEntry(0, groceries, "Sep", main, 300, createdAt = Instant.parse("2026-09-01T12:00:00Z")),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Categories").performClick()
            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Month").performClick()

            // September window: only Sep entry
            onAllNodesWithText("− 3.00 CHF").assertCountEquals(2)

            onNodeWithContentDescription("Previous period").performClick()

            // August window: only Aug entry (Jul 31 is before Aug 1)
            onAllNodesWithText("− 2.00 CHF").assertCountEquals(2)
            onNodeWithText("− 3.00 CHF").assertDoesNotExist()
        }
    }

    "tapping a category drills into its entries with a filter chip" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            categoryDao.create("Salary", CategoryType.Income)
            val salary = categoryDao.getAll().first().first { it.name == "Salary" }
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(ExpenseEntry(0, groceries, "Lunch", main, 1_200))
            entryDao.create(IncomeEntry(0, salary, "Pay", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Categories").performClick()
            onNodeWithText("Groceries").performClick()

            onNodeWithText("Coffee").assertIsDisplayed()
            onNodeWithText("Lunch").assertIsDisplayed()
            onNodeWithText("Pay").assertDoesNotExist()
            onNodeWithTag("categoryFilterChip").assertIsDisplayed()
            onNodeWithText("− 16.50 CHF").assertIsDisplayed()
        }
    }

    "removing the category filter restores the full entries list" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            categoryDao.create("Salary", CategoryType.Income)
            val salary = categoryDao.getAll().first().first { it.name == "Salary" }
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(IncomeEntry(0, salary, "Pay", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Categories").performClick()
            onNodeWithText("Groceries").performClick()
            onNodeWithText("Pay").assertDoesNotExist()

            onNodeWithTag("categoryFilterChip").performClick()

            onNodeWithText("Pay").assertIsDisplayed()
            onNodeWithTag("categoryFilterChip").assertDoesNotExist()
        }
    }

    "category suggestion applies the filter and shows the chip" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            categoryDao.create("Salary", CategoryType.Income)
            val salary = categoryDao.getAll().first().first { it.name == "Salary" }
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(IncomeEntry(0, salary, "Pay", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()
            onNodeWithTag("searchField").performTextInput("salary")

            // The suggestion chip pins the category; the free text is cleared so
            // it cannot keep narrowing descriptions on top of the filter.
            onNodeWithText("Salary").performClick()

            onNodeWithText("Pay").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()
            onNodeWithTag("categoryFilterChip").assertIsDisplayed()
        }
    }

    "account suggestion applies the filter and shows the chip" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            accountDao.create("Savings", Currency.CHF)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()
            onNodeWithTag("searchField").performTextInput("savings")
            onNodeWithText("Savings").performClick()

            onNodeWithText("No entries match this filter.").assertIsDisplayed()
            onNodeWithTag("accountFilterChip").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()
        }
    }

    "tapping an account drills into its entries with a filter chip" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            accountDao.create("Savings", Currency.CHF)
            val savings = accountDao.getAll().first().first { it.name == "Savings" }
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(IncomeEntry(0, groceries, "Bonus", savings, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()
            onNodeWithText("Savings").performClick()

            onNodeWithText("Bonus").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()
            onNodeWithTag("accountFilterChip").assertIsDisplayed()
        }
    }

    "view entries in the overflow menu drills into the account" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            accountDao.create("Savings", Currency.CHF)
            val savings = accountDao.getAll().first().first { it.name == "Savings" }
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(IncomeEntry(0, groceries, "Bonus", savings, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()
            // Main is the first row; the overflow of the Savings row is the second.
            onAllNodesWithContentDescription("More options")[1].performClick()
            onNodeWithText("View entries").performClick()

            onNodeWithText("Bonus").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()
            onNodeWithTag("accountFilterChip").assertIsDisplayed()
        }
    }

    "accounts view hamburger menu opens the Adjust Balance dialog" {
        withLedgerViewModel(clock = FakeClock()) { accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithContentDescription("More options").performClick()
            onNodeWithText("Adjust Balance").performClick()

            onNodeWithText("Adjust Balance").assertIsDisplayed()
            onNodeWithText("Current balance: 100.00 CHF").assertIsDisplayed()
            // Until a target is typed, the explainer stays direction-neutral.
            onNodeWithText("An entry will be created under the chosen category.").assertIsDisplayed()
            onNodeWithText("An income entry will be created under the chosen category.").assertDoesNotExist()
            onNodeWithText("An expense entry will be created under the chosen category.").assertDoesNotExist()
        }
    }

    "adjusting to a higher balance in the accounts view creates an income entry" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)
            categoryDao.create("Groceries", CategoryType.Expense)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithContentDescription("More options").performClick()
            onNodeWithText("Adjust Balance").performClick()

            onAllNodes(hasSetTextAction())[0].performTextClearance()
            onAllNodes(hasSetTextAction())[0].performTextInput("125.00")
            onNodeWithText("An income entry will be created under the chosen category.").assertIsDisplayed()
            onNodeWithText("Groceries").performClick()
            onNodeWithText("Adjust").performClick()

            val entries = entryDao.getAll().first()
            entries.shouldHaveSize(1)
            entries.first().amount shouldBe 2_500
        }
    }

    "adjusting to a lower balance in the accounts view creates an expense entry" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)
            categoryDao.create("Groceries", CategoryType.Expense)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithContentDescription("More options").performClick()
            onNodeWithText("Adjust Balance").performClick()

            onAllNodes(hasSetTextAction())[0].performTextClearance()
            onAllNodes(hasSetTextAction())[0].performTextInput("90.00")
            onNodeWithText("An expense entry will be created under the chosen category.").assertIsDisplayed()
            onNodeWithText("Groceries").performClick()
            onNodeWithText("Adjust").performClick()

            val entries = entryDao.getAll().first()
            entries.shouldHaveSize(1)
            entries.first().amount shouldBe 1_000
        }
    }

    "letters cannot be typed into the adjust balance target" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)
            categoryDao.create("Groceries", CategoryType.Expense)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithContentDescription("More options").performClick()
            onNodeWithText("Adjust Balance").performClick()

            onAllNodes(hasSetTextAction())[0].performTextClearance()
            onAllNodes(hasSetTextAction())[0].performTextInput("1o2o5o")
            onNodeWithText("An income entry will be created under the chosen category.").assertIsDisplayed()
            onNodeWithText("Groceries").performClick()
            onNodeWithText("Adjust").performClick()

            val entries = entryDao.getAll().first()
            entries.shouldHaveSize(1)
            entries.first().amount shouldBe 2_500
        }
    }

    "adjusting to the same balance in the accounts view is disabled" {
        withLedgerViewModel(clock = FakeClock()) { accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithContentDescription("More options").performClick()
            onNodeWithText("Adjust Balance").performClick()

            onNodeWithText("Adjust").assertIsNotEnabled()
        }
    }

    "typing in the category field filters the category chips" {
        withLedgerViewModel(clock = FakeClock()) { accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)
            categoryDao.create("Groceries", CategoryType.Expense)
            categoryDao.create("Salary", CategoryType.Income)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithContentDescription("More options").performClick()
            onNodeWithText("Adjust Balance").performClick()

            onNodeWithText("Groceries").assertIsDisplayed()
            onNodeWithText("Salary").assertIsDisplayed()

            onAllNodes(hasSetTextAction())[1].performTextInput("sal")

            onNodeWithText("Salary").assertIsDisplayed()
            onNodeWithText("Groceries").assertDoesNotExist()
        }
    }

    "clicking a category chip shows the category in the text field" {
        withLedgerViewModel(clock = FakeClock()) { accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)
            categoryDao.create("Groceries", CategoryType.Expense)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithContentDescription("More options").performClick()
            onNodeWithText("Adjust Balance").performClick()

            onNodeWithText("Groceries").performClick()

            onAllNodes(hasSetTextAction())[1].assertTextContains("Groceries")
        }
    }

    "adjust balance shows an explanation when viewing a historical period" {
        withLedgerViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) { accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            // Navigate to the previous, historical month.
            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Month").performClick()
            onNodeWithContentDescription("Previous period").performClick()

            // The action stays visible but disabled, reason inline — no dead-end dialog.
            onNodeWithContentDescription("More options").performClick()
            onNodeWithText("Adjust Balance").assertIsNotEnabled()
            onNodeWithText("Only available when the latest period is shown.").assertIsDisplayed()
            onNodeWithText("Adjust Balance can only be done when the period is the latest.").assertDoesNotExist()
        }
    }

    "adjust balance is shown for the current period" {
        withLedgerViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) { accountDao, categoryDao, viewModel ->
            accountDao.create("Main", Currency.CHF, initialBalance = 10_000)

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Accounts").performClick()

            // The current month includes today, so Adjust Balance stays available.
            onNodeWithTag("periodLabel").performClick()
            onNodeWithText("Month").performClick()

            onNodeWithContentDescription("More options").performClick()
            onNodeWithText("Adjust Balance").assertIsDisplayed()
        }
    }

    "filters are collapsed by default, keeping the tabs, period and total visible" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("searchField").assertDoesNotExist()
            onNodeWithTag("typeFilter-All").assertDoesNotExist()
            onNodeWithTag("amountFilterChip").assertDoesNotExist()
            onNodeWithTag("viewModeTab-Entries").assertIsDisplayed()
            onNodeWithTag("viewModeTab-Accounts").assertIsDisplayed()
            onNodeWithTag("viewModeTab-Categories").assertIsDisplayed()
            onNodeWithTag("periodLabel").assertIsDisplayed()
            // The expense row and the period total both show the amount.
            onAllNodesWithText("− 4.50 CHF").assertCountEquals(2)
        }
    }

    "expanding the filters shows search and the inline filter chips" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()

            onNodeWithTag("searchField").assertIsDisplayed()
            onNodeWithTag("typeFilter-All").assertIsDisplayed()
            onNodeWithTag("amountFilterChip").assertIsDisplayed()
            onNodeWithTag("filterSuggestions").assertDoesNotExist()
            onNodeWithTag("periodLabel").assertIsDisplayed()
            onAllNodesWithText("− 4.50 CHF").assertCountEquals(2)
        }
    }

    "collapsing the filters hides search and chips but keeps the tabs, period and total" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()

            onNodeWithTag("searchField").assertIsDisplayed()

            onNodeWithTag("filterAction").performClick()
            waitForIdle()

            onNodeWithTag("searchField").assertDoesNotExist()
            onNodeWithTag("typeFilter-All").assertDoesNotExist()
            onNodeWithTag("amountFilterChip").assertDoesNotExist()
            onNodeWithTag("viewModeTab-Entries").assertIsDisplayed()
            onNodeWithTag("periodLabel").assertIsDisplayed()
            onNodeWithText("Coffee").assertIsDisplayed()
            onAllNodesWithText("− 4.50 CHF").assertCountEquals(2)
        }
    }

    "collapsing the filters reclaims vertical space for the list" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()

            val expandedTop = onNodeWithTag("entryList").getUnclippedBoundsInRoot().top

            onNodeWithTag("filterAction").performClick()
            waitForIdle()

            val collapsedTop = onNodeWithTag("entryList").getUnclippedBoundsInRoot().top
            collapsedTop shouldBeLessThan expandedTop
        }
    }

    "the filter button in the collapsed header opens the panel and focuses the search field" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("searchField").assertDoesNotExist()

            onNodeWithTag("filterAction").performClick()
            waitForIdle()

            onNodeWithTag("searchField").assertIsDisplayed()
            onNodeWithTag("searchField").assertIsFocused()
        }
    }

    "collapsed filters still summarize active filters with removable chips" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(IncomeEntry(0, groceries, "Refund", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()

            onNodeWithTag("typeFilter-Income").performClick()

            onNodeWithTag("filterAction").performClick()
            waitForIdle()

            onNodeWithTag("searchField").assertDoesNotExist()
            onNodeWithTag("activeTypeFilterChip").assertIsDisplayed()
            onNodeWithText("Refund").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()

            onNodeWithTag("activeTypeFilterChip").performClick()

            onNodeWithText("Coffee").assertIsDisplayed()
            onNodeWithTag("activeTypeFilterChip").assertDoesNotExist()
        }
    }

    "clear all removes every active filter from the summary row" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            categoryDao.create("Salary", CategoryType.Income)
            val salary = categoryDao.getAll().first().first { it.name == "Salary" }
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(IncomeEntry(0, salary, "Pay", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()

            onNodeWithTag("typeFilter-Income").performClick()

            onNodeWithTag("searchField").performTextInput("salary")
            onNodeWithText("Salary").performClick()

            // Both filters apply: only the income entry in Salary is left.
            onNodeWithText("Pay").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()
            onNodeWithTag("activeTypeFilterChip").assertIsDisplayed()
            onNodeWithTag("categoryFilterChip").assertIsDisplayed()

            onNodeWithTag("clearAllFilters").performClick()

            onNodeWithText("Pay").assertIsDisplayed()
            onNodeWithText("Coffee").assertIsDisplayed()
            onNodeWithTag("activeTypeFilterChip").assertDoesNotExist()
            onNodeWithTag("categoryFilterChip").assertDoesNotExist()
        }
    }

    "picking a different category suggestion replaces the applied filter" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            categoryDao.create("Salary", CategoryType.Income)
            val salary = categoryDao.getAll().first().first { it.name == "Salary" }
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(IncomeEntry(0, salary, "Pay", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()
            onNodeWithTag("searchField").performTextInput("salary")
            onNodeWithText("Salary").performClick()

            onNodeWithText("Pay").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()

            // A new suggestion swaps the category filter rather than stacking it.
            onNodeWithTag("searchField").performTextInput("groc")
            onNodeWithText("Groceries").performClick()

            onNodeWithText("Coffee").assertIsDisplayed()
            onNodeWithText("Pay").assertDoesNotExist()
            onNodeWithTag("categoryFilterChip").assertIsDisplayed()
        }
    }

    "search label describes what it filters in each view" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()

            onNodeWithText("Search entries").assertIsDisplayed()

            onNodeWithTag("viewModeTab-Accounts").performClick()

            onNodeWithText("Filter accounts").assertIsDisplayed()

            onNodeWithTag("viewModeTab-Categories").performClick()

            onNodeWithText("Filter categories").assertIsDisplayed()

            onNodeWithTag("viewModeTab-Entries").performClick()

            onNodeWithText("Search entries").assertIsDisplayed()
        }
    }

    "the applied type filter reads back on the chip row" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(IncomeEntry(0, groceries, "Refund", main, 2_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()

            onNodeWithTag("typeFilter-Income").performClick()

            // The chip label and the summary row both report the narrowing; the
            // chip row reads back Income as the selected option.
            onNodeWithTag("activeTypeFilterChip").assertIsDisplayed()
            onNodeWithTag("typeFilter-Income").assertIsSelected()
            onNodeWithTag("typeFilter-Expense").assertIsNotSelected()
            onNodeWithTag("typeFilter-All").assertIsNotSelected()
        }
    }

    "categories view shows only the type filter inline" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Categories").performClick()
            expandFilters()

            onNodeWithTag("typeFilter-All").assertIsDisplayed()
            onNodeWithTag("typeFilter-Expense").assertIsDisplayed()
            onNodeWithTag("typeFilter-Income").assertIsDisplayed()
            // Transfers never have a category, so the categories view offers no Transfer chip.
            onNodeWithTag("typeFilter-Transfer").assertDoesNotExist()
            onNodeWithTag("amountFilterChip").assertDoesNotExist()

            // Suggestions only narrow the entries view; the categories view
            // filters names with the plain text field.
            onNodeWithTag("searchField").performTextInput("gro")
            onNodeWithTag("filterSuggestions").assertDoesNotExist()
            onNodeWithText("Groceries").assertIsDisplayed()
        }
    }

    "a transfer type filter is ignored by the categories view and preserved for entries" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            accountDao.create("Savings", Currency.CHF)
            val savings = accountDao.getAll().first().first { it.name == "Savings" }
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(
                TransferEntry(0, null, "Move", main, 10_000, toAccount = savings, toAmount = null),
            )

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()
            onNodeWithTag("typeFilter-Transfer").performClick()

            // The entries view narrows to transfers only.
            onNodeWithText("Move").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()

            // The categories view never offers Transfer: the filter reads as All
            // and the category totals stay visible instead of emptying.
            onNodeWithTag("viewModeTab-Categories").performClick()

            onNodeWithText("Groceries").assertIsDisplayed()
            onNodeWithTag("typeFilter-All").assertIsSelected()
            onNodeWithTag("typeFilter-Transfer").assertDoesNotExist()

            // Switching back keeps the Transfer filter on the entries view.
            onNodeWithTag("viewModeTab-Entries").performClick()

            onNodeWithText("Move").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()
            onNodeWithTag("typeFilter-Transfer").assertIsSelected()
        }
    }

    "amount filter can be applied from the inline chip" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))
            entryDao.create(ExpenseEntry(0, groceries, "Lunch", main, 1_200))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()

            onNodeWithTag("amountFilterChip").performClick()
            onNodeWithTag("amountFilterValue").performTextInput("10.00")
            onNodeWithText("Apply").performClick()

            // Only the entry over 10.00 remains; the inline chip and the summary
            // chip below the period bar both show the filter.
            onNodeWithText("Lunch").assertIsDisplayed()
            onNodeWithText("Coffee").assertDoesNotExist()
            onAllNodesWithText("> 10").assertCountEquals(2)
            onNodeWithTag("activeAmountFilterChip").assertIsDisplayed()
        }
    }

    "an amount filter matching nothing reports a filter miss, not an empty ledger" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            expandFilters()
            onNodeWithTag("amountFilterChip").performClick()
            onNodeWithTag("amountFilterValue").performTextInput("10.00")
            onNodeWithText("Apply").performClick()

            onNodeWithText("No entries match this filter.").assertIsDisplayed()
            onNodeWithText("No entries yet.").assertDoesNotExist()
        }
    }

    "the signed header figure opens the essential/wants breakdown" {
        withLedgerViewModel(clock = FakeClock()) { entryDao, accountDao, categoryDao, viewModel ->
            val (main, groceries) = seed(accountDao, categoryDao)
            categoryDao.update(groceries.copy(split = CategorySplit.MostlyNeed))
            val salaryId = categoryDao.create("Salary", CategoryType.Income)
            val salary = categoryDao.getAll().first().first { it.id == salaryId }
            entryDao.create(ExpenseEntry(0, groceries, "Food", main, 1_000)) // 7.50 need, 2.50 want
            entryDao.create(IncomeEntry(0, salary, "Pay", main, 3_000))

            setContent {
                LedgerScreen(viewModel = viewModel)
            }

            onNodeWithTag("viewModeTab-Categories").performClick()

            // Net + 20.00, essentials 7.50, wants 2.50 → essentials-only surplus + 22.50.
            onNodeWithText("+ 22.50 CHF").assertIsDisplayed()
            onNodeWithTag("essentialBreakdownInfo").performClick()

            onNodeWithText("Essentials and Wants").assertIsDisplayed()
            onNodeWithText("− 7.50 CHF").assertIsDisplayed()
            onNodeWithText("− 2.50 CHF").assertIsDisplayed()
            onNodeWithText("Total Expenses").assertIsDisplayed()
            // Groceries' category total and the dialog's Total Expenses both show − 10.00.
            onAllNodesWithText("− 10.00 CHF").assertCountEquals(2)
            onNodeWithText("30.00 CHF").assertIsDisplayed()
            // The header net total and the dialog's Net row both show + 20.00.
            onAllNodesWithText("+ 20.00 CHF").assertCountEquals(2)
            onNodeWithText("If you only spent on essentials").assertIsDisplayed()

            onNodeWithText("OK").performClick()

            onNodeWithText("Essentials and Wants").assertDoesNotExist()
        }
    }
})

/** The search/filter panel starts collapsed; tests that use it open it first. */
@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.expandFilters() {
    onNodeWithTag("filterAction").performClick()
    waitForIdle()
}
