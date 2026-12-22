package org.sjbtimdan.linden.ui.spendingtype

import androidx.compose.ui.test.ExperimentalTestApi
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import org.sjbtimdan.linden.model.Account
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.CategoryClassification
import org.sjbtimdan.linden.model.CategorySplit
import org.sjbtimdan.linden.model.CategoryType
import org.sjbtimdan.linden.model.Currency
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.model.IncomeEntry
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.ui.ledger.LedgerPeriod
import org.sjbtimdan.linden.ui.withSpendingTypeViewModel
import kotlin.time.Instant

private class Fixture(
    val accountDao: org.sjbtimdan.linden.data.AccountDao,
    val categoryDao: org.sjbtimdan.linden.data.CategoryDao,
    val entryDao: org.sjbtimdan.linden.data.EntryDao,
    val viewModel: SpendingTypeViewModel,
) {
    var main: Account? = null
    var need: Category? = null
    var want: Category? = null

    suspend fun seed() {
        accountDao.create("Main", Currency.CHF)
        main = accountDao.getAll().first().first()
        categoryDao.create("Rent", CategoryType.Expense, null, CategorySplit.AlwaysNeed)
        categoryDao.create("Fun", CategoryType.Expense, null, CategorySplit.AlwaysWant)
        need = categoryDao.getAll().first().first { it.name == "Rent" }
        want = categoryDao.getAll().first().first { it.name == "Fun" }
    }

    suspend fun expense(category: Category?, amount: Long, at: String, override: CategoryClassification? = null) {
        entryDao.create(
            ExpenseEntry(
                id = 0,
                category = category ?: error("seed first"),
                description = null,
                account = main ?: error("seed first"),
                amount = amount,
                createdAt = Instant.parse(at),
                classificationOverride = override,
            ),
        )
    }
}

@OptIn(ExperimentalTestApi::class)
class SpendingTypeViewModelTest : StringSpec({

    "starts on the month containing today" {
        withSpendingTypeViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) { _, _, _, viewModel ->
            val selection = viewModel.selection.value
            selection.period shouldBe LedgerPeriod.Month
            selection.anchor shouldBe LocalDate(2026, 8, 1)
            viewModel.data.value.split.needMinor shouldBe 0L
            viewModel.data.value.split.wantMinor shouldBe 0L
        }
    }

    "splits the selected month and lists category rows" {
        withSpendingTypeViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) {
                accountDao,
                categoryDao,
                entryDao,
                viewModel,
            ->
            val fixture = Fixture(accountDao, categoryDao, entryDao, viewModel)
            fixture.seed()
            fixture.expense(fixture.need, 1_200, "2026-08-03T12:00:00Z")
            fixture.expense(fixture.want, 450, "2026-08-10T12:00:00Z")
            fixture.expense(fixture.want, 300, "2026-08-11T12:00:00Z", CategoryClassification.Need)

            val data = viewModel.data.first { it.split.needMinor == 1_500L }
            data.split.needMinor shouldBe 1_500L
            data.split.wantMinor shouldBe 450L
            data.rows shouldHaveSize 2
            data.rows.first { it.category.name == "Fun" }.overrideCount shouldBe 1
        }
    }

    "entries outside the selected month do not count" {
        withSpendingTypeViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) {
                accountDao,
                categoryDao,
                entryDao,
                viewModel,
            ->
            val fixture = Fixture(accountDao, categoryDao, entryDao, viewModel)
            fixture.seed()
            fixture.expense(fixture.need, 1_200, "2026-08-03T12:00:00Z")
            fixture.expense(fixture.need, 900, "2026-07-03T12:00:00Z")

            viewModel.data.first { it.split.needMinor == 1_200L }.split.needMinor shouldBe 1_200L

            viewModel.goToPreviousPeriod()
            viewModel.data.first { it.split.needMinor == 900L }.split.needMinor shouldBe 900L
        }
    }

    "the All period spans everything up to today" {
        withSpendingTypeViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) {
                accountDao,
                categoryDao,
                entryDao,
                viewModel,
            ->
            val fixture = Fixture(accountDao, categoryDao, entryDao, viewModel)
            fixture.seed()
            fixture.expense(fixture.need, 1_200, "2026-08-03T12:00:00Z")
            fixture.expense(fixture.need, 900, "2026-07-03T12:00:00Z")
            fixture.expense(fixture.need, 700, "2026-08-20T12:00:00Z")

            viewModel.setPeriod(LedgerPeriod.All)

            viewModel.data.first { it.split.needMinor == 2_100L }.split.needMinor shouldBe 2_100L
        }
    }

    "income and transfers never contribute" {
        withSpendingTypeViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) {
                accountDao,
                categoryDao,
                entryDao,
                viewModel,
            ->
            val fixture = Fixture(accountDao, categoryDao, entryDao, viewModel)
            fixture.seed()
            fixture.expense(fixture.need, 1_200, "2026-08-03T12:00:00Z")
            entryDao.create(
                IncomeEntry(
                    id = 0,
                    category = fixture.want ?: error("seed first"),
                    description = null,
                    account = fixture.main ?: error("seed first"),
                    amount = 5_000,
                    createdAt = Instant.parse("2026-08-01T09:00:00Z"),
                ),
            )

            val data = viewModel.data.first { it.split.needMinor == 1_200L }
            data.split.wantMinor shouldBe 0L
        }
    }

    "goToToday re-anchors the period" {
        withSpendingTypeViewModel(clock = FakeClock(today = LocalDate(2026, 8, 15))) { _, _, _, viewModel ->
            viewModel.goToPreviousPeriod()
            viewModel.selection.value.anchor shouldBe LocalDate(2026, 7, 1)

            viewModel.goToToday()
            viewModel.selection.value.anchor shouldBe LocalDate(2026, 8, 15)
        }
    }
})
