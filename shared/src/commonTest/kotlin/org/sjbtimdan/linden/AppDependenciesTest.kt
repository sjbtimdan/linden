package org.sjbtimdan.linden

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import org.sjbtimdan.linden.data.AccountDao
import org.sjbtimdan.linden.data.SettingsDao
import org.sjbtimdan.linden.data.createLindenDatabase
import org.sjbtimdan.linden.data.createTestSqlDriver
import org.sjbtimdan.linden.model.Currency

class AppDependenciesTest : StringSpec({
    "createAppDependencies reports firstRun and defers seeding on a fresh database" {
        val dependencies = createAppDependencies(createTestSqlDriver())
        try {
            dependencies.firstRun shouldBe true
            AccountDao(dependencies.database.accountQueries).getAll().first() shouldBe emptyList()
        } finally {
            dependencies.close()
        }
    }

    "createAppDependencies reports not-first-run and does not seed once a currency is set" {
        val driver = createTestSqlDriver()
        val database = createLindenDatabase(driver)
        SettingsDao(database.settingsQueries).setDefaultCurrency(Currency.EUR)

        val dependencies = createAppDependencies(driver)
        try {
            dependencies.firstRun shouldBe false
            AccountDao(dependencies.database.accountQueries).getAll().first() shouldBe emptyList()
        } finally {
            dependencies.close()
        }
    }

    "screen ViewModels are created on first access" {
        val dependencies = createAppDependencies(createTestSqlDriver())
        try {
            dependencies.ledgerViewModelIfCreated() shouldBe null
            val ledger = dependencies.ledgerViewModel
            dependencies.ledgerViewModelIfCreated() shouldBe ledger
        } finally {
            dependencies.close()
        }
    }
})
