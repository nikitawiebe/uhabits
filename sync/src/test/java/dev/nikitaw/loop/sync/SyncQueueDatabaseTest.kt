package dev.nikitaw.loop.sync

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SyncQueueDatabaseTest {
    private lateinit var context: Context
    private lateinit var database: SyncQueueDatabase
    private lateinit var databaseName: String

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        databaseName = "sync-test-${UUID.randomUUID()}.db"
        database = SyncQueueDatabase(context, databaseName)
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun `queued events survive database reopen and can be acknowledged`() {
        val first = event("a", timestamp = 100)
        val second = event("b", timestamp = 200)
        database.recordLocalEvent(first, enqueue = true)
        database.recordLocalEvent(second, enqueue = true)
        database.cursor = 17
        database.close()

        database = SyncQueueDatabase(context, databaseName)

        assertEquals(listOf(first, second), database.batch())
        assertEquals(2, database.queueLength())
        assertEquals(17L, database.cursor)
        assertEquals(200L, database.clockFor("habit", "2026-07-10"))
        database.acknowledge(listOf(first.id))
        assertEquals(listOf(second), database.batch())
    }

    @Test
    fun `disabled sync records conflict clock without queueing`() {
        database.recordLocalEvent(event("local", timestamp = 300), enqueue = false)

        assertEquals(0, database.queueLength())
        assertEquals(300L, database.clockFor("habit", "2026-07-10"))
    }

    @Test
    fun `applied event ids make pull retries idempotent`() {
        val event = event("remote", timestamp = 400)
        assertFalse(database.wasApplied(event.id))

        database.recordAppliedEvent(event, sequence = 9)

        assertTrue(database.wasApplied(event.id))
        assertEquals(400L, database.clockFor("habit", "2026-07-10"))
    }

    @Test
    fun `habit metadata hashes and daily scan survive database reopen`() {
        database.recordRegisteredHabitMetadataHash("habit", "first-hash")
        database.recordRegisteredHabitMetadataHash("habit", "updated-hash")
        database.lastHabitMetadataScanDay = "2026-07-10"
        database.close()

        database = SyncQueueDatabase(context, databaseName)

        assertEquals("updated-hash", database.registeredHabitMetadataHash("habit"))
        assertEquals("2026-07-10", database.lastHabitMetadataScanDay)
    }

    @Test
    fun `queued habit keys are unique and sorted`() {
        database.recordLocalEvent(event("b", timestamp = 200), enqueue = true)
        database.recordLocalEvent(event("a", timestamp = 100), enqueue = true)
        database.recordLocalEvent(
            event("c", timestamp = 300).copy(habitKey = "another"),
            enqueue = true
        )

        assertEquals(listOf("another", "habit"), database.queuedHabitKeys())
    }

    private fun event(id: String, timestamp: Long) = SyncEvent(
        id = id,
        habitKey = "habit",
        day = "2026-07-10",
        op = SyncEvent.Operation.SET,
        value = timestamp.toInt(),
        clientTimestamp = timestamp,
        source = "nikita-app",
        device = "phone"
    )
}
