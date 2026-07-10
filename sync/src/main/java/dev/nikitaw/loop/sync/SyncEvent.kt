package dev.nikitaw.loop.sync

data class SyncEvent(
    val id: String,
    val habitKey: String,
    val day: String,
    val op: Operation,
    val value: Int,
    val clientTimestamp: Long,
    val source: String,
    val device: String,
    val note: String? = null
) {
    enum class Operation(val wireName: String) {
        SET("set"),
        ADD("add");

        companion object {
            fun fromWireName(value: String): Operation =
                entries.firstOrNull { it.wireName == value }
                    ?: throw IllegalArgumentException("Unknown sync operation: $value")
        }
    }
}

data class PulledEvent(
    val event: SyncEvent,
    val sequence: Long
)

data class PullPage(
    val events: List<PulledEvent>,
    val nextCursor: Long
)
