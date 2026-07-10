package dev.nikitaw.loop.sync

import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitType
import org.junit.Assert.assertEquals
import org.junit.Test

class ValueMapperTest {
    @Test
    fun `boolean values map to zero or one`() {
        assertEquals(1, ValueMapper.toHubValue(HabitType.YES_NO, Entry.YES_MANUAL))
        assertEquals(1, ValueMapper.toHubValue(HabitType.YES_NO, Entry.YES_AUTO))
        assertEquals(0, ValueMapper.toHubValue(HabitType.YES_NO, Entry.NO))
        assertEquals(0, ValueMapper.toHubValue(HabitType.YES_NO, Entry.UNKNOWN))
        assertEquals(0, ValueMapper.toHubValue(HabitType.YES_NO, Entry.SKIP))
        assertEquals(Entry.YES_MANUAL, ValueMapper.toLoopValue(HabitType.YES_NO, 1))
        assertEquals(Entry.NO, ValueMapper.toLoopValue(HabitType.YES_NO, 0))
    }

    @Test
    fun `numerical values map between thousandths and human units`() {
        assertEquals(20, ValueMapper.toHubValue(HabitType.NUMERICAL, 20_000))
        assertEquals(20, ValueMapper.toHubValue(HabitType.NUMERICAL, 20_999))
        assertEquals(-4, ValueMapper.toHubValue(HabitType.NUMERICAL, -4_000))
        assertEquals(20_000, ValueMapper.toLoopValue(HabitType.NUMERICAL, 20))
        assertEquals(-4_000, ValueMapper.toLoopValue(HabitType.NUMERICAL, -4))
    }

    @Test
    fun `numerical unknown and skip sentinels map to zero`() {
        assertEquals(0, ValueMapper.toHubValue(HabitType.NUMERICAL, Entry.UNKNOWN))
        assertEquals(0, ValueMapper.toHubValue(HabitType.NUMERICAL, Entry.SKIP))
    }
}
