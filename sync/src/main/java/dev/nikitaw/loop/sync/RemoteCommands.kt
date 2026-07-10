package dev.nikitaw.loop.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import org.isoron.uhabits.core.commands.Command
import org.isoron.uhabits.core.commands.CommandRunner
import java.util.Collections
import java.util.IdentityHashMap

internal class RemoteCommandTracker {
    private val commands = Collections.synchronizedMap(IdentityHashMap<Command, Boolean>())

    fun mark(command: Command) {
        commands[command] = true
    }

    fun consume(command: Command): Boolean = commands.remove(command) == true

    fun unmark(command: Command) {
        commands.remove(command)
    }
}

internal class RemoteCommandExecutor(
    private val commandRunner: CommandRunner,
    private val tracker: RemoteCommandTracker
) : CommandRunner.Listener {
    private val pending = Collections.synchronizedMap(
        IdentityHashMap<Command, CompletableDeferred<Unit>>()
    )

    fun startListening() = commandRunner.addListener(this)

    fun stopListening() = commandRunner.removeListener(this)

    suspend fun run(command: Command) {
        val completion = CompletableDeferred<Unit>()
        pending[command] = completion
        tracker.mark(command)
        commandRunner.run(command)
        var completed = false
        try {
            withTimeout(COMMAND_TIMEOUT_MILLIS) { completion.await() }
            completed = true
        } finally {
            pending.remove(command)
            if (!completed) tracker.unmark(command)
        }
    }

    override fun onCommandFinished(command: Command) {
        pending.remove(command)?.complete(Unit)
    }

    companion object {
        private const val COMMAND_TIMEOUT_MILLIS = 30_000L
    }
}
