package org.sjbtimdan.linden.ui.entry

import androidx.compose.ui.test.ExperimentalTestApi
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.sjbtimdan.linden.data.AccountDao
import org.sjbtimdan.linden.data.CategoryDao
import org.sjbtimdan.linden.data.EntryDao
import org.sjbtimdan.linden.data.lindenDatabase
import org.sjbtimdan.linden.data.seed
import org.sjbtimdan.linden.model.Category
import org.sjbtimdan.linden.model.EntryType
import org.sjbtimdan.linden.model.ExpenseEntry
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.ui.onTestMain

@OptIn(ExperimentalTestApi::class)
class EntryTypeSwitcherTest : StringSpec({
    "selectType carries the shared fields over to the new type" {
        onTestMain {
            val database = lindenDatabase()
            val entryDao = EntryDao(database.entryQueries)
            val accountDao = AccountDao(database.accountQueries)
            val categoryDao = CategoryDao(database.categoryQueries)
            seed(accountDao, categoryDao)
            val draft = MutableStateFlow<EntryDraft?>(null)
            val categories = MutableStateFlow<List<Category>>(emptyList())
            val switcher = switcher(entryDao, draft, categories)

            switcher.seedDraft()
            draft.first { it != null }
            draft.value = draft.value!!.copy(description = "Coffee", amountText = "4.50")

            switcher.selectType(EntryType.Income)

            switcher.selectedType.value shouldBe EntryType.Income
            val after = draft.first { it?.type == EntryType.Income }!!
            after.description shouldBe "Coffee"
            after.amountText shouldBe "4.50"
        }
    }

    "selectType on an edited entry keeps the same row as the update target" {
        onTestMain {
            val database = lindenDatabase()
            val entryDao = EntryDao(database.entryQueries)
            val accountDao = AccountDao(database.accountQueries)
            val categoryDao = CategoryDao(database.categoryQueries)
            val (main, groceries) = seed(accountDao, categoryDao)
            val entry = ExpenseEntry(
                id = entryDao.create(ExpenseEntry(0, groceries, "Coffee", main, 450)),
                category = groceries,
                description = "Coffee",
                account = main,
                amount = 450,
            )
            val draft = MutableStateFlow<EntryDraft?>(EntryDraft.forEdit(entry))
            val switcher = switcher(entryDao, draft, MutableStateFlow(listOf(groceries)))

            switcher.selectType(EntryType.Income)

            val after = draft.first { it?.type == EntryType.Income }!!
            after.editing shouldBe entry
        }
    }

    "seedDraft does not replace a draft already in the form" {
        onTestMain {
            val database = lindenDatabase()
            val entryDao = EntryDao(database.entryQueries)
            val draft = MutableStateFlow<EntryDraft?>(null)
            val switcher = switcher(entryDao, draft, MutableStateFlow(emptyList()))
            val pending = EntryDraft.forNew(EntryType.Expense, clock = FakeClock())
                .copy(description = "From capture", sourceCaptureId = 7L)
            draft.value = pending

            switcher.seedDraft()

            draft.value shouldBe pending
        }
    }

    "loadDraft adopts the loaded type and clearDraft resets to that type" {
        onTestMain {
            val database = lindenDatabase()
            val entryDao = EntryDao(database.entryQueries)
            val draft = MutableStateFlow<EntryDraft?>(null)
            val switcher = switcher(entryDao, draft, MutableStateFlow(emptyList()))
            val income = EntryDraft.forNew(EntryType.Income, clock = FakeClock())
                .copy(description = "Salary", amountText = "2,000")

            switcher.loadDraft(income)

            switcher.selectedType.value shouldBe EntryType.Income
            draft.value shouldBe income

            switcher.clearDraft()

            draft.value!!.type shouldBe EntryType.Income
            draft.value!!.description shouldBe ""
        }
    }
})

private fun switcher(
    entryDao: EntryDao,
    draft: MutableStateFlow<EntryDraft?>,
    categories: MutableStateFlow<List<Category>>,
) = EntryTypeSwitcher(entryDao, draft, categories, FakeClock(), CoroutineScope(Dispatchers.Main))
