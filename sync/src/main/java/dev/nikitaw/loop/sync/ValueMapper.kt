package dev.nikitaw.loop.sync

import org.isoron.uhabits.core.models.Entry
import org.isoron.uhabits.core.models.HabitType

object ValueMapper {
    private const val NUMERICAL_SCALE = 1_000

    fun toHubValue(habitType: HabitType, loopValue: Int): Int =
        when (habitType) {
            HabitType.YES_NO -> when (loopValue) {
                Entry.YES_MANUAL, Entry.YES_AUTO -> 1
                else -> 0
            }
            HabitType.NUMERICAL -> when (loopValue) {
                Entry.UNKNOWN, Entry.SKIP -> 0
                else -> loopValue / NUMERICAL_SCALE
            }
        }

    fun toLoopValue(habitType: HabitType, hubValue: Int): Int =
        when (habitType) {
            HabitType.YES_NO -> if (hubValue > 0) Entry.YES_MANUAL else Entry.NO
            HabitType.NUMERICAL -> Math.multiplyExact(hubValue, NUMERICAL_SCALE)
        }
}
