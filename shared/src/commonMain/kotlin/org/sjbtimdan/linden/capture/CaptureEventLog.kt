package org.sjbtimdan.linden.capture

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** One timestamped diagnostic event from the notification listener. */
@Serializable
data class CaptureEvent(
    val atMillis: Long,
    val message: String,
)

/** How many recent capture events are kept; the oldest falls off the tail. */
const val MAX_CAPTURE_EVENTS = 200

/**
 * A bounded ring of diagnostic events from the notification listener, persisted
 * as JSON so the history survives a process death. The oldest event falls off
 * once the ring is full, so the stored value never grows past [maxSize].
 */
class CaptureEventLog(private val maxSize: Int = MAX_CAPTURE_EVENTS) {
    private val events = ArrayDeque<CaptureEvent>()

    fun record(event: CaptureEvent) {
        events.addLast(event)
        while (events.size > maxSize) events.removeFirst()
    }

    fun snapshot(): List<CaptureEvent> = events.toList()

    fun toJson(): String = json.encodeToString(serializer, snapshot())

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val serializer: KSerializer<List<CaptureEvent>> = ListSerializer(CaptureEvent.serializer())

        /** Decodes a stored value; a null, empty or corrupt value reads as an empty log. */
        fun fromJson(raw: String?): CaptureEventLog {
            val log = CaptureEventLog()
            if (raw.isNullOrEmpty()) return log
            val decoded = try {
                json.decodeFromString(serializer, raw)
            } catch (_: SerializationException) {
                emptyList()
            } catch (_: IllegalArgumentException) {
                emptyList()
            }
            decoded.forEach(log::record)
            return log
        }
    }
}
