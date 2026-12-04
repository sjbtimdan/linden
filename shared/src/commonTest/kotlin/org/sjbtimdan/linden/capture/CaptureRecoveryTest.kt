package org.sjbtimdan.linden.capture

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import org.sjbtimdan.linden.time.FakeClock
import org.sjbtimdan.linden.time.TEST_NOW
import kotlin.time.Duration.Companion.seconds

class CaptureRecoveryTest : StringSpec({
    "re-scans the shade when the listener answers the probe" {
        val listener = FakeListener()
        var rebinds = 0
        var restarts = 0
        val recovery = CaptureRecovery(
            listener = { listener },
            requestRebind = { rebinds++ },
            restart = { restarts++ },
        )

        recovery.recover()

        listener.rescans shouldBe 1
        rebinds shouldBe 0
        restarts shouldBe 0
    }

    "never unbinds a listener that answers the probe" {
        val listener = FakeListener()
        var restarts = 0
        val recovery = CaptureRecovery(
            listener = { listener },
            requestRebind = {},
            restart = { restarts++ },
        )

        recovery.recover()

        restarts shouldBe 0
    }

    "re-enables the component when no listener is connected" {
        var rebinds = 0
        var restarts = 0
        val recovery = CaptureRecovery(
            listener = { null },
            requestRebind = { rebinds++ },
            restart = { restarts++ },
        )

        recovery.recover() shouldBe true

        rebinds shouldBe 1
        restarts shouldBe 0
    }

    "restarts a listener that fails the probe" {
        val listener = FakeListener(alive = false)
        var rebinds = 0
        var restarts = 0
        val recovery = CaptureRecovery(
            listener = { listener },
            requestRebind = { rebinds++ },
            restart = { restarts++ },
        )

        recovery.recover() shouldBe true

        restarts shouldBe 1
        rebinds shouldBe 0
    }

    "does not re-scan a listener it restarts" {
        val listener = FakeListener(alive = false)
        val recovery = CaptureRecovery(
            listener = { listener },
            requestRebind = {},
            restart = {},
        )

        recovery.recover()

        listener.rescans shouldBe 0
    }

    "keeps one restart within the cooldown" {
        val listener = FakeListener(alive = false)
        val clock = FakeClock()
        var restarts = 0
        val recovery = CaptureRecovery(
            listener = { listener },
            requestRebind = {},
            restart = { restarts++ },
            clock = clock,
        )

        recovery.recover()
        clock.now = TEST_NOW + 10.seconds
        recovery.recover()

        restarts shouldBe 1
    }

    "restarts again once the cooldown has passed" {
        val listener = FakeListener(alive = false)
        val clock = FakeClock()
        var restarts = 0
        val recovery = CaptureRecovery(
            listener = { listener },
            requestRebind = {},
            restart = { restarts++ },
            clock = clock,
        )

        recovery.recover()
        clock.now = TEST_NOW + 16.seconds
        recovery.recover()

        restarts shouldBe 2
    }

    "re-scans after the cooldown instead of restarting a recovered listener" {
        val listener = FakeListener(alive = false)
        val clock = FakeClock()
        var restarts = 0
        val recovery = CaptureRecovery(
            listener = { listener },
            requestRebind = {},
            restart = { restarts++ },
            clock = clock,
        )

        recovery.recover()
        listener.alive = true
        clock.now = TEST_NOW + 16.seconds
        recovery.recover()

        restarts shouldBe 1
        listener.rescans shouldBe 1
    }
})

private class FakeListener(var alive: Boolean = true) : CaptureRecoveryListener {
    var rescans = 0

    override fun probe(): Boolean = alive

    override fun recoverMissed() {
        rescans++
    }
}
