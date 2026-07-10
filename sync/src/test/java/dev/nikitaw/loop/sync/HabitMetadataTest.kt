package dev.nikitaw.loop.sync

import org.isoron.uhabits.core.models.HabitType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HabitMetadataTest {
    @Test
    fun `metadata hash is stable and changes with synced fields`() {
        val metadata = metadata()

        assertEquals(metadata.hash(), metadata.copy().hash())
        assertNotEquals(metadata.hash(), metadata.copy(name = "Renamed").hash())
        assertNotEquals(metadata.hash(), metadata.copy(type = "boolean").hash())
        assertNotEquals(metadata.hash(), metadata.copy(unit = null).hash())
        assertNotEquals(metadata.hash(), metadata.copy(targetDaily = 30.0).hash())
        assertNotEquals(metadata.hash(), metadata.copy(archived = true).hash())
    }

    @Test
    fun `numeric metadata uses human target units and optional unit`() {
        assertEquals("numeric", HabitMetadataMapper.wireType(HabitType.NUMERICAL))
        assertEquals(
            20.5,
            HabitMetadataMapper.targetDaily(HabitType.NUMERICAL, 20.5) ?: error("no target"),
            0.0
        )
        assertEquals("minutes", HabitMetadataMapper.unit(HabitType.NUMERICAL, "minutes"))
        assertNull(HabitMetadataMapper.unit(HabitType.NUMERICAL, ""))
    }

    @Test
    fun `boolean metadata omits numerical fields`() {
        assertEquals("boolean", HabitMetadataMapper.wireType(HabitType.YES_NO))
        assertNull(HabitMetadataMapper.targetDaily(HabitType.YES_NO, 20.0))
        assertNull(HabitMetadataMapper.unit(HabitType.YES_NO, "ignored"))
    }

    @Test
    fun `integer and decimal spelling produce the same hash`() {
        assertEquals(metadata(targetDaily = 20.0).hash(), metadata(targetDaily = 20.00).hash())
    }

    private fun metadata(targetDaily: Double = 20.0) = HabitMetadata(
        key = "habit-uuid",
        name = "Mission",
        type = "numeric",
        unit = "minutes",
        targetDaily = targetDaily,
        archived = false
    )
}
