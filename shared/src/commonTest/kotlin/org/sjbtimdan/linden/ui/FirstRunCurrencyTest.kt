package org.sjbtimdan.linden.ui

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.sjbtimdan.linden.model.Currency

class FirstRunCurrencyTest : StringSpec({

    "maps the device region to a supported currency" {
        suggestedCurrency("en-US") shouldBe Currency.USD
        suggestedCurrency("en-GB") shouldBe Currency.GBP
        suggestedCurrency("de-CH") shouldBe Currency.CHF
        suggestedCurrency("zh-Hans-CN") shouldBe Currency.CNY
        suggestedCurrency("zh-Hant-HK") shouldBe Currency.HKD
        suggestedCurrency("en-SG") shouldBe Currency.SGD
        suggestedCurrency("ja-JP") shouldBe Currency.JPY
        suggestedCurrency("en-IN") shouldBe Currency.INR
        suggestedCurrency("in-ID") shouldBe Currency.IDR
    }

    "maps eurozone regions to EUR" {
        listOf("it-IT", "fr-FR", "de-DE", "es-ES", "en-IE", "fi-FI", "hr-HR")
            .forEach { suggestedCurrency(it) shouldBe Currency.EUR }
    }

    "the region wins over the language" {
        suggestedCurrency("ja-CH") shouldBe Currency.CHF
        suggestedCurrency("en-CH") shouldBe Currency.CHF
    }

    "falls back to a language hint when there is no usable region" {
        suggestedCurrency("ja") shouldBe Currency.JPY
        suggestedCurrency("zh-Hant") shouldBe Currency.CNY
        suggestedCurrency("id") shouldBe Currency.IDR
        suggestedCurrency("in") shouldBe Currency.IDR
        suggestedCurrency("hi") shouldBe Currency.INR
    }

    "keeps CHF for unknown and unsupported regions" {
        suggestedCurrency("en-CA") shouldBe Currency.CHF
        suggestedCurrency("es-419") shouldBe Currency.CHF
        suggestedCurrency("und") shouldBe Currency.CHF
        suggestedCurrency("") shouldBe Currency.CHF
    }
})
