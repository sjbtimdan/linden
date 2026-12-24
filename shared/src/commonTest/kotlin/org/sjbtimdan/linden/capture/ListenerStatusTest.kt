package org.sjbtimdan.linden.capture

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

class ListenerStatusTest : StringSpec({

    "listenerListContainsPackage matches the package part of an enabled entry" {
        listenerListContainsPackage("com.example.bank/.Listener", "com.example.bank") shouldBe true
    }

    "listenerListContainsPackage matches an exact package without a component" {
        listenerListContainsPackage("com.example.bank", "com.example.bank") shouldBe true
    }

    "listenerListContainsPackage finds the package anywhere in the list" {
        listenerListContainsPackage(
            "com.other.app/.Listener:com.example.bank/.Listener:com.third.app",
            "com.example.bank",
        ) shouldBe true
    }

    "listenerListContainsPackage is case-insensitive" {
        listenerListContainsPackage("COM.EXAMPLE.BANK/.Listener", "com.example.bank") shouldBe true
    }

    "listenerListContainsPackage rejects a different or absent package" {
        listenerListContainsPackage("com.other.app/.Listener", "com.example.bank") shouldBe false
        listenerListContainsPackage(null, "com.example.bank") shouldBe false
        listenerListContainsPackage("", "com.example.bank") shouldBe false
    }

    "inactivityDescription reports no recorded connection at zero" {
        inactivityDescription(0L, 10_000_000L) shouldBe "no recorded connection"
    }

    "inactivityDescription reports whole minutes, truncating the remainder" {
        inactivityDescription(1_000_000L, 1_120_000L) shouldBe "inactive for ~2 minutes"
        inactivityDescription(1_000_000L, 1_090_000L) shouldBe "inactive for ~1 minutes"
        inactivityDescription(1_000_000L, 1_059_999L) shouldBe "inactive for ~0 minutes"
    }

    "inactivityDescription measures from the last connection timestamp" {
        inactivityDescription(1_000_000L, 1_180_000L) shouldBe "inactive for ~3 minutes"
    }
})
