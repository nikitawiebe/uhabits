package dev.nikitaw.loop.sync

import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.models.HabitType
import java.math.BigDecimal
import java.security.MessageDigest

data class HabitMetadata(
    val key: String,
    val name: String,
    val type: String,
    val unit: String?,
    val targetDaily: Double?,
    val archived: Boolean
) {
    fun hash(): String {
        val canonical = listOf(
            key,
            name,
            type,
            unit,
            targetDaily?.let { BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() },
            archived.toString()
        ).joinToString(separator = "") { value ->
            if (value == null) {
                "-1:"
            } else {
                val bytes = value.toByteArray(Charsets.UTF_8)
                "${bytes.size}:$value"
            }
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString(separator = "") { byte -> "%02x".format(byte) }
    }
}

object HabitMetadataMapper {
    fun fromHabit(habit: Habit): HabitMetadata? {
        val key = habit.uuid ?: return null
        return HabitMetadata(
            key = key,
            name = habit.name,
            type = wireType(habit.type),
            unit = unit(habit.type, habit.unit),
            targetDaily = targetDaily(habit.type, habit.targetValue),
            archived = habit.isArchived
        )
    }

    fun wireType(habitType: HabitType): String =
        when (habitType) {
            HabitType.YES_NO -> "boolean"
            HabitType.NUMERICAL -> "numeric"
        }

    fun unit(habitType: HabitType, loopUnit: String): String? =
        when (habitType) {
            HabitType.YES_NO -> null
            HabitType.NUMERICAL -> loopUnit.ifBlank { null }
        }

    fun targetDaily(habitType: HabitType, loopTargetValue: Double): Double? =
        when (habitType) {
            HabitType.YES_NO -> null
            // Unlike numerical Entry values, Habit.targetValue is already unscaled.
            HabitType.NUMERICAL -> loopTargetValue
        }
}
