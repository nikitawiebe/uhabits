package dev.nikitaw.loop.sync

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.isoron.platform.time.LocalDate
import org.isoron.uhabits.core.commands.CommandRunner
import org.isoron.uhabits.core.commands.CreateRepetitionCommand
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitList

class SyncManager(
    context: Context,
    private val habitList: HabitList,
    commandRunner: CommandRunner
) {
    private val appContext = context.applicationContext
    internal val queue = SyncQueueDatabase(appContext)
    internal val preferences = SyncPreferences(appContext)
    internal val hubClient = HubClient()
    internal val scheduler = SyncScheduler(appContext)
    private val remoteCommands = RemoteCommandTracker()
    private val pullMutex = Mutex()
    private val metadataMutex = Mutex()
    private val remoteExecutor = RemoteCommandExecutor(commandRunner, remoteCommands)
    private val commandListener = SyncCommandListener(
        commandRunner,
        queue,
        preferences,
        scheduler,
        remoteCommands
    )

    fun start() {
        SyncRuntime.install(this)
        remoteExecutor.startListening()
        commandListener.startListening()
        reschedule()
    }

    fun stop() {
        commandListener.stopListening()
        remoteExecutor.stopListening()
        queue.close()
    }

    var enabled: Boolean
        get() = preferences.enabled
        set(value) {
            preferences.enabled = value
            reschedule()
        }

    var hubUrl: String
        get() = preferences.hubUrl
        set(value) {
            preferences.hubUrl = value
            reschedule()
        }

    fun setToken(value: String) {
        preferences.token = value
        reschedule()
    }

    fun hasToken(): Boolean = preferences.token.isNotBlank()

    fun status(): SyncStatus = SyncStatus(
        lastSyncTimestamp = queue.lastSyncTimestamp,
        queueLength = queue.queueLength()
    )

    internal suspend fun applyRemote(pulled: PulledEvent): ApplyResult {
        val event = pulled.event
        if (queue.wasApplied(event.id)) return ApplyResult.ALREADY_APPLIED
        val previousTimestamp = queue.clockFor(event.habitKey, event.day)
        if (previousTimestamp != null && previousTimestamp > event.clientTimestamp) {
            queue.recordAppliedEvent(event, pulled.sequence)
            return ApplyResult.OLDER_THAN_LOCAL
        }
        val habit = habitList.getByUUID(event.habitKey) ?: return ApplyResult.UNKNOWN_HABIT
        val date = parseDay(event.day)
        val current = ValueMapper.toHubValue(habit.type, habit.originalEntries.get(date).value)
        val hubValue = when (event.op) {
            SyncEvent.Operation.SET -> event.value
            SyncEvent.Operation.ADD -> Math.addExact(current, event.value)
        }
        val command = CreateRepetitionCommand(
            habitList = habitList,
            habit = habit,
            date = date,
            value = ValueMapper.toLoopValue(habit.type, hubValue),
            notes = event.note ?: habit.originalEntries.get(date).notes
        )
        remoteExecutor.run(command)
        queue.recordAppliedEvent(event, pulled.sequence)
        return ApplyResult.APPLIED
    }

    internal suspend fun pullAllPages() = pullMutex.withLock {
        val hubUrl = preferences.hubUrl
        val token = preferences.token
        val deviceId = preferences.deviceId
        do {
            val page = withContext(Dispatchers.IO) {
                hubClient.pull(hubUrl, token, queue.cursor)
            }
            page.events
                .filter { it.event.device != deviceId }
                .forEach { applyRemote(it) }
            queue.cursor = page.nextCursor
        } while (page.events.size == HubClient.PULL_LIMIT)
        queue.lastSyncTimestamp = System.currentTimeMillis()
    }

    internal suspend fun registerHabitMetadataForKeys(habitKeys: Collection<String>) {
        metadataMutex.withLock {
            registerHabitMetadata(
                habitKeys.distinct().mapNotNull(habitList::getByUUID)
            )
        }
    }

    internal suspend fun registerActiveHabitMetadataOnceDaily() {
        metadataMutex.withLock {
            val today = java.time.LocalDate.now().toString()
            if (queue.lastHabitMetadataScanDay == today) return
            registerHabitMetadata(
                habitList.filter { habit ->
                    !habit.isArchived ||
                        habit.uuid?.let(queue::registeredHabitMetadataHash) != null
                }
            )
            queue.lastHabitMetadataScanDay = today
        }
    }

    private suspend fun registerHabitMetadata(habits: Iterable<Habit>) {
        val hubUrl = preferences.hubUrl
        val token = preferences.token
        habits.forEach { habit ->
            val metadata = HabitMetadataMapper.fromHabit(habit) ?: return@forEach
            val metadataHash = metadata.hash()
            if (queue.registeredHabitMetadataHash(metadata.key) == metadataHash) return@forEach
            withContext(Dispatchers.IO) {
                hubClient.pushHabit(hubUrl, token, metadata)
            }
            queue.recordRegisteredHabitMetadataHash(metadata.key, metadataHash)
        }
    }

    internal fun reschedule() {
        val configured = preferences.isConfigured()
        scheduler.configure(configured)
        if (configured && queue.queueLength() > 0) scheduler.enqueuePush()
    }

    private fun parseDay(value: String): LocalDate {
        val parsed = java.time.LocalDate.parse(value)
        return LocalDate(parsed.year, parsed.monthValue, parsed.dayOfMonth)
    }

    enum class ApplyResult {
        APPLIED,
        ALREADY_APPLIED,
        OLDER_THAN_LOCAL,
        UNKNOWN_HABIT
    }
}

data class SyncStatus(
    val lastSyncTimestamp: Long,
    val queueLength: Int
)

internal object SyncRuntime {
    @Volatile
    private var manager: SyncManager? = null

    fun install(value: SyncManager) {
        manager = value
    }

    fun managerOrNull(): SyncManager? = manager
}
