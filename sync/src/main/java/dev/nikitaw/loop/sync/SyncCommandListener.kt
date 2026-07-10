package dev.nikitaw.loop.sync

import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

internal class SyncCommandListener(
    private val commandRunner: CommandRunner,
    private val queue: SyncQueueDatabase,
    private val preferences: SyncPreferences,
    private val scheduler: SyncScheduler,
    private val remoteCommands: RemoteCommandTracker
) : CommandRunner.Listener {
    private val latestTimestamp = AtomicLong(0)

    fun startListening() = commandRunner.addListener(this)

    fun stopListening() = commandRunner.removeListener(this)

    override fun onCommandFinished(command: Command) {
        if (command !is CreateRepetitionCommand) return
        if (remoteCommands.consume(command)) return
        val habitKey = command.habit.uuid ?: return
        val event = SyncEvent(
            id = UUID.randomUUID().toString(),
            habitKey = habitKey,
            day = command.date.toCSVString(),
            op = SyncEvent.Operation.SET,
            value = ValueMapper.toHubValue(command.habit.type, command.value),
            clientTimestamp = nextTimestamp(),
            source = SOURCE,
            device = preferences.deviceId,
            note = command.notes.ifBlank { null }?.take(MAX_NOTE_LENGTH)
        )
        queue.recordLocalEvent(event, enqueue = preferences.enabled)
        if (preferences.isConfigured()) scheduler.enqueuePush()
    }

    private fun nextTimestamp(): Long {
        while (true) {
            val previous = latestTimestamp.get()
            val next = maxOf(System.currentTimeMillis(), previous + 1)
            if (latestTimestamp.compareAndSet(previous, next)) return next
        }
    }

    companion object {
        const val SOURCE = "nikita-app"
        private const val MAX_NOTE_LENGTH = 4_000
    }
}
