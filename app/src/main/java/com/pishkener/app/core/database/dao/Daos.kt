package com.pishkener.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.pishkener.app.core.database.entity.AIChatMessageEntity
import com.pishkener.app.core.database.entity.AIReportEntity
import com.pishkener.app.core.database.entity.DTCRecordEntity
import com.pishkener.app.core.database.entity.DriveTestProgressEntity
import com.pishkener.app.core.database.entity.DriveTestSessionEntity
import com.pishkener.app.core.database.entity.DriveTestStepEntity
import com.pishkener.app.core.database.entity.FreezeFrameEntity
import com.pishkener.app.core.database.entity.ScanSessionEntity
import com.pishkener.app.core.database.entity.TelemetryPointEntity
import com.pishkener.app.core.database.entity.EcuTuningProfileEntity
import com.pishkener.app.core.database.entity.VehicleEntity
import kotlinx.coroutines.flow.Flow

import com.pishkener.app.core.database.entity.CommandCategory
import com.pishkener.app.core.database.entity.VehicleCommandEntity

@Dao
interface VehicleDao {
    @Query("SELECT * FROM vehicles ORDER BY isDefault DESC, id ASC")
    fun getAllVehicles(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicles ORDER BY isDefault DESC, id ASC")
    suspend fun getAllVehiclesSync(): List<VehicleEntity>

    @Query("SELECT * FROM vehicles WHERE id = :id")
    suspend fun getVehicleById(id: Long): VehicleEntity?

    @Query("SELECT * FROM vehicles WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultVehicle(): VehicleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVehicle(vehicle: VehicleEntity): Long

    @Update
    suspend fun updateVehicle(vehicle: VehicleEntity)

    @Query("UPDATE vehicles SET isDefault = 0")
    suspend fun clearDefaultVehicle()

    @Query("UPDATE vehicles SET isDefault = 1 WHERE id = :id")
    suspend fun setDefaultVehicle(id: Long)

    @Query("DELETE FROM vehicles WHERE id = :id")
    suspend fun deleteVehicle(id: Long)
}

@Dao
interface VehicleCommandDao {
    @Query("SELECT * FROM vehicle_commands WHERE vehicleId = :vehicleId OR isGeneral = 1 ORDER BY category ASC, id ASC")
    fun getCommandsForVehicle(vehicleId: Long): Flow<List<VehicleCommandEntity>>

    @Query("SELECT * FROM vehicle_commands WHERE vehicleId = :vehicleId OR isGeneral = 1 ORDER BY category ASC, id ASC")
    suspend fun getCommandsForVehicleSync(vehicleId: Long): List<VehicleCommandEntity>

    @Query(
        """
        SELECT * FROM vehicle_commands
        WHERE vehicleId = :vehicleId
          AND isGeneral = 0
          AND isSupported = 1
          AND TRIM(commandHex) != ''
        ORDER BY category ASC, id ASC
        """
    )
    fun getExecutableOemCommandsForVehicle(vehicleId: Long): Flow<List<VehicleCommandEntity>>

    @Query(
        """
        SELECT * FROM vehicle_commands
        WHERE vehicleId = :vehicleId
          AND isGeneral = 0
          AND isSupported = 1
          AND TRIM(commandHex) != ''
        ORDER BY category ASC, id ASC
        """
    )
    suspend fun getExecutableOemCommandsForVehicleSync(vehicleId: Long): List<VehicleCommandEntity>

    @Query("SELECT * FROM vehicle_commands WHERE (vehicleId = :vehicleId OR isGeneral = 1) AND category = :category AND isSupported = 1 ORDER BY id ASC")
    fun getCommandsByCategory(vehicleId: Long, category: CommandCategory): Flow<List<VehicleCommandEntity>>

    @Query("SELECT * FROM vehicle_commands WHERE (vehicleId = :vehicleId OR isGeneral = 1) AND category = :category AND isSupported = 1 ORDER BY id ASC")
    suspend fun getCommandsByCategorySync(vehicleId: Long, category: CommandCategory): List<VehicleCommandEntity>

    @Query("SELECT * FROM vehicle_commands WHERE isGeneral = 1 ORDER BY id ASC")
    suspend fun getGeneralCommandsSync(): List<VehicleCommandEntity>

    @Query("SELECT COUNT(*) FROM vehicle_commands WHERE vehicleId = :vehicleId")
    suspend fun getCommandCountForVehicle(vehicleId: Long): Int

    @Query("SELECT COUNT(*) FROM vehicle_commands WHERE vehicleId = :vehicleId AND isGeneral = 0")
    suspend fun getSpecificCommandCountForVehicle(vehicleId: Long): Int

    @Query("SELECT COUNT(*) FROM vehicle_commands WHERE isGeneral = 1")
    suspend fun getGeneralCommandCount(): Int

    @Query("DELETE FROM vehicle_commands WHERE isGeneral = 1")
    suspend fun deleteGeneralCommands()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCommands(commands: List<VehicleCommandEntity>)

    @Query("DELETE FROM vehicle_commands WHERE vehicleId = :vehicleId")
    suspend fun deleteCommandsForVehicle(vehicleId: Long)
}

@Dao
interface ScanSessionDao {
    @Query("SELECT * FROM scan_sessions ORDER BY startTimeMs DESC")
    fun getAllSessions(): Flow<List<ScanSessionEntity>>

    @Query("SELECT * FROM scan_sessions ORDER BY startTimeMs DESC")
    suspend fun getAllSessionsSync(): List<ScanSessionEntity>

    @Query("SELECT * FROM scan_sessions WHERE id = :id")
    suspend fun getSessionById(id: Long): ScanSessionEntity?

    @Query("SELECT * FROM scan_sessions WHERE vehicleId = :vehicleId ORDER BY startTimeMs DESC")
    fun getSessionsForVehicle(vehicleId: Long): Flow<List<ScanSessionEntity>>

    @Query("SELECT * FROM scan_sessions WHERE vehicleId = :vehicleId ORDER BY startTimeMs DESC")
    suspend fun getSessionsForVehicleSync(vehicleId: Long): List<ScanSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: ScanSessionEntity): Long

    @Update
    suspend fun updateSession(session: ScanSessionEntity)

    @Query("UPDATE scan_sessions SET vehicleId = :newVehicleId WHERE vehicleId = :oldVehicleId")
    suspend fun reassignSessionsToVehicle(oldVehicleId: Long, newVehicleId: Long)

    @Query("DELETE FROM scan_sessions WHERE id = :id")
    suspend fun deleteSession(id: Long)
}

@Dao
interface DtcDao {
    @Query("SELECT * FROM dtc_records WHERE sessionId = :sessionId ORDER BY severityLevel DESC")
    fun getDtcsForSession(sessionId: Long): Flow<List<DTCRecordEntity>>

    @Query("SELECT * FROM dtc_records WHERE sessionId = :sessionId")
    suspend fun getDtcsForSessionSync(sessionId: Long): List<DTCRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDtcs(dtcs: List<DTCRecordEntity>)

    @Query("DELETE FROM dtc_records WHERE sessionId = :sessionId")
    suspend fun clearDtcsForSession(sessionId: Long)
}

@Dao
interface FreezeFrameDao {
    @Query("SELECT * FROM freeze_frames WHERE sessionId = :sessionId ORDER BY capturedEpochMs DESC")
    fun getFreezeFramesForSession(sessionId: Long): Flow<List<FreezeFrameEntity>>

    @Query("SELECT * FROM freeze_frames WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getPrimaryFreezeFrame(sessionId: Long): FreezeFrameEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFreezeFrame(freezeFrame: FreezeFrameEntity): Long
}

@Dao
interface DriveTestDao {
    @Query("SELECT * FROM drive_test_sessions WHERE sessionId = :sessionId LIMIT 1")
    fun getDriveTestSession(sessionId: Long): Flow<DriveTestSessionEntity?>

    @Query("SELECT * FROM drive_test_sessions WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getDriveTestSessionSync(sessionId: Long): DriveTestSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDriveTestSession(testSession: DriveTestSessionEntity): Long

    @Update
    suspend fun updateDriveTestSession(testSession: DriveTestSessionEntity)

    @Query("DELETE FROM drive_test_sessions WHERE sessionId = :sessionId")
    suspend fun deleteDriveTestForSession(sessionId: Long)

    @Query("UPDATE drive_test_sessions SET vehicleId = :newVehicleId WHERE vehicleId = :oldVehicleId")
    suspend fun reassignDriveTestsToVehicle(oldVehicleId: Long, newVehicleId: Long)

    @Query("SELECT * FROM drive_test_steps WHERE testSessionId = :testSessionId ORDER BY stepIndex ASC")
    fun getStepsForDriveTest(testSessionId: Long): Flow<List<DriveTestStepEntity>>

    @Query("SELECT * FROM drive_test_steps WHERE testSessionId = :testSessionId ORDER BY stepIndex ASC")
    suspend fun getStepsForDriveTestSync(testSessionId: Long): List<DriveTestStepEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSteps(steps: List<DriveTestStepEntity>)

    @Update
    suspend fun updateStep(step: DriveTestStepEntity)
}

@Dao
interface TelemetryDao {
    @Query("SELECT * FROM telemetry_points WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    fun getTelemetryStream(sessionId: Long): Flow<List<TelemetryPointEntity>>

    @Query("SELECT * FROM telemetry_points WHERE sessionId = :sessionId ORDER BY timestampMs DESC LIMIT :limit")
    suspend fun getRecentPoints(sessionId: Long, limit: Int): List<TelemetryPointEntity>

    @Query("SELECT * FROM telemetry_points WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getAllPointsSync(sessionId: Long): List<TelemetryPointEntity>

    @Query("SELECT COUNT(*) FROM telemetry_points WHERE sessionId = :sessionId")
    suspend fun getTelemetryCountForSession(sessionId: Long): Int

    @Query("SELECT * FROM telemetry_points WHERE sessionId = :sessionId AND timestampMs BETWEEN :startMs AND :endMs ORDER BY timestampMs ASC")
    suspend fun getPointsInRange(sessionId: Long, startMs: Long, endMs: Long): List<TelemetryPointEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTelemetryBatch(points: List<TelemetryPointEntity>)

    @Query("DELETE FROM telemetry_points WHERE sessionId = :sessionId")
    suspend fun clearTelemetryForSession(sessionId: Long)
}

@Dao
interface AiReportDao {
    @Query("SELECT * FROM ai_reports WHERE sessionId = :sessionId LIMIT 1")
    fun getReportForSession(sessionId: Long): Flow<AIReportEntity?>

    @Query("SELECT * FROM ai_reports WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getReportForSessionSync(sessionId: Long): AIReportEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReport(report: AIReportEntity): Long
}

@Dao
interface AiChatDao {
    @Query("SELECT * FROM ai_chat_messages WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    fun getMessagesForSession(sessionId: Long): Flow<List<AIChatMessageEntity>>

    @Query("SELECT * FROM ai_chat_messages WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun getMessagesForSessionSync(sessionId: Long): List<AIChatMessageEntity>

    @Query("SELECT * FROM ai_chat_messages WHERE conversationId = :conversationId ORDER BY timestampMs ASC")
    fun getMessagesForConversation(conversationId: String = "general"): Flow<List<AIChatMessageEntity>>

    @Query("SELECT * FROM ai_chat_messages WHERE conversationId = :conversationId ORDER BY timestampMs ASC")
    suspend fun getMessagesForConversationSync(conversationId: String = "general"): List<AIChatMessageEntity>

    @Query("SELECT * FROM ai_chat_messages ORDER BY timestampMs ASC")
    suspend fun getAllMessagesSync(): List<AIChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: AIChatMessageEntity): Long

    @Query("DELETE FROM ai_chat_messages WHERE conversationId = :conversationId")
    suspend fun clearConversation(conversationId: String = "general")

    @Query("DELETE FROM ai_chat_messages")
    suspend fun clearAllMessages()
}

@Dao
interface TuningProfileDao {
    @Query("SELECT * FROM ecu_tuning_profiles WHERE vehicleId = :vehicleId ORDER BY id ASC")
    fun getProfilesForVehicle(vehicleId: Long): Flow<List<EcuTuningProfileEntity>>

    @Query("SELECT * FROM ecu_tuning_profiles WHERE vehicleId = :vehicleId ORDER BY id ASC")
    suspend fun getProfilesForVehicleSync(vehicleId: Long): List<EcuTuningProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfiles(profiles: List<EcuTuningProfileEntity>)

    @Query("DELETE FROM ecu_tuning_profiles WHERE vehicleId = :vehicleId")
    suspend fun deleteProfilesForVehicle(vehicleId: Long)
}

@Dao
interface DriveTestProgressDao {
    @Query("SELECT * FROM drive_test_progress WHERE id = 1")
    suspend fun get(): DriveTestProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: DriveTestProgressEntity)

    @Query("DELETE FROM drive_test_progress")
    suspend fun clear()
}
