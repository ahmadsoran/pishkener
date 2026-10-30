package com.pishkener.app.core.database

import androidx.room.TypeConverter
import com.pishkener.app.core.model.DtcCategory
import com.pishkener.app.core.model.DtcState
import com.pishkener.app.core.model.MessageRole
import com.pishkener.app.core.model.SessionType
import com.pishkener.app.core.model.Severity

class Converters {
    @TypeConverter
    fun fromSessionType(value: SessionType): String = value.name

    @TypeConverter
    fun toSessionType(value: String): SessionType = try {
        SessionType.valueOf(value)
    } catch (_: Exception) {
        SessionType.LIVE_MONITOR
    }

    @TypeConverter
    fun fromDtcCategory(value: DtcCategory): String = value.name

    @TypeConverter
    fun toDtcCategory(value: String): DtcCategory = try {
        DtcCategory.valueOf(value)
    } catch (_: Exception) {
        DtcCategory.POWERTRAIN
    }

    @TypeConverter
    fun fromDtcState(value: DtcState): String = value.name

    @TypeConverter
    fun toDtcState(value: String): DtcState = try {
        DtcState.valueOf(value)
    } catch (_: Exception) {
        DtcState.CONFIRMED
    }

    @TypeConverter
    fun fromSeverity(value: Severity): String = value.name

    @TypeConverter
    fun toSeverity(value: String): Severity = try {
        Severity.valueOf(value)
    } catch (_: Exception) {
        Severity.MEDIUM
    }

    @TypeConverter
    fun fromMessageRole(value: MessageRole): String = value.name

    @TypeConverter
    fun toMessageRole(value: String): MessageRole = try {
        MessageRole.valueOf(value)
    } catch (_: Exception) {
        MessageRole.USER
    }
}
