package org.sjbtimdan.linden.capture

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

class CaptureEventLogTest : StringSpec({
    "records events in order and drops the oldest once the ring is full" {
        val log = CaptureEventLog(maxSize = 3)

        repeat(5) { log.record(CaptureEvent(it.toLong(), "event-$it")) }

        log.snapshot().map { it.message } shouldBe listOf("event-2", "event-3", "event-4")
    }

    "keeps every event while under the cap" {
        val log = CaptureEventLog(maxSize = 3)
        log.record(CaptureEvent(1L, "one"))
        log.record(CaptureEvent(2L, "two"))

        log.snapshot().map { it.message } shouldBe listOf("one", "two")
    }

    "round-trips its contents through JSON" {
        val log = CaptureEventLog()
        log.record(CaptureEvent(1_700_000_000_000L, "listener connected"))
        log.record(CaptureEvent(1_700_000_000_001L, "probe failed"))

        CaptureEventLog.fromJson(log.toJson()).snapshot() shouldBe log.snapshot()
    }

    "reads a null or empty value as an empty log" {
        CaptureEventLog.fromJson(null).snapshot().shouldBeEmpty()
        CaptureEventLog.fromJson("").snapshot().shouldBeEmpty()
    }

    "reads a corrupt value as an empty log" {
        CaptureEventLog.fromJson("not json").snapshot().shouldBeEmpty()
    }
})
