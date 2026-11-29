package org.sjbtimdan.linden.ui.entry

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.Entry
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.model.FxRate
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.time.TEST_NOW
import org.sjbtimdan.linden.ui.onTestMain
import org.sjbtimdan.linden.ui.testFlowPolicy

class EntryTotalsTest : StringSpec({
    val zone = TimeZone.UTC
    val groceries = Category(1, "Groceries", CategoryType.Expense)
    val cash = Account(1, "Cash", Currency.CHF, initialBalance = 5_000)
    val bank = Account(2, "Bank", Currency.CHF, initialBalance = 2_500)
    val dollars = Account(3, "Dollars", Currency.USD, initialBalance = 1_000)

    fun totals(
        accounts: List<Account>,
        entries: List<Entry> = emptyList(),
        rates: List<FxRate> = emptyList(),
        ratesSeen: Boolean = false,
    ): EntryTotals = EntryTotals(
        allEntries = MutableStateFlow(entries),
        visibleAccounts = MutableStateFlow(accounts),
        draft = MutableStateFlow(null),
        defaultCurrency = MutableStateFlow(Currency.CHF),
        rates = MutableStateFlow(rates),
        ratesSeen = MutableStateFlow(ratesSeen),
        clock = FakeClock(),
        zone = zone,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        policy = testFlowPolicy(),
    )

    fun expense(id: Long, account: Account) = ExpenseEntry(
        id,
        groceries,
        "Coffee",
        account,
        450,
        createdAt = TEST_NOW,
        createdZone = zone,
    )

    "totalMinor sums the visible accounts' initial balances" {
        onTestMain {
            totals(listOf(cash, bank)).totalMinor.first() shouldBe 7_500
        }
    }

    "totalMinor is null when a foreign account has no rate" {
        onTestMain {
            totals(listOf(cash, dollars)).totalMinor.first() shouldBe null
        }
    }

    "hasEntries stays false until an entry exists" {
        onTestMain {
            totals(listOf(cash)).hasEntries.first() shouldBe false

            totals(listOf(cash), entries = listOf(expense(1, cash))).hasEntries.first() shouldBe true
        }
    }

    "showRatesWarning turns on once the rates screen was opened" {
        onTestMain {
            totals(listOf(cash), ratesSeen = true).showRatesWarning.first() shouldBe true
        }
    }

    "showRatesWarning turns on with entries in two currencies" {
        onTestMain {
            val entries = listOf(expense(1, cash), expense(2, dollars))

            totals(listOf(cash, dollars), entries = entries).showRatesWarning.first() shouldBe true
        }
    }
})
