package com.pishkener.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.pishkener.app.core.database.dao.AiChatDao
import com.pishkener.app.core.database.dao.AiReportDao
import com.pishkener.app.core.database.dao.DriveTestDao
import com.pishkener.app.core.database.dao.DriveTestProgressDao
import com.pishkener.app.core.database.dao.DtcDao
import com.pishkener.app.core.database.dao.FreezeFrameDao
import com.pishkener.app.core.database.dao.TuningProfileDao
import com.pishkener.app.core.database.dao.ScanSessionDao
import com.pishkener.app.core.database.dao.TelemetryDao
import com.pishkener.app.core.database.dao.VehicleCommandDao
import com.pishkener.app.core.database.dao.VehicleDao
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
import com.pishkener.app.core.database.entity.VehicleCommandEntity
import com.pishkener.app.core.database.entity.VehicleEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        VehicleEntity::class,
        VehicleCommandEntity::class,
        EcuTuningProfileEntity::class,
        ScanSessionEntity::class,
        DTCRecordEntity::class,
        FreezeFrameEntity::class,
        DriveTestSessionEntity::class,
        DriveTestStepEntity::class,
        TelemetryPointEntity::class,
        AIReportEntity::class,
        AIChatMessageEntity::class,
        DriveTestProgressEntity::class
    ],
    version = 7,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class PishkenerDatabase : RoomDatabase() {
    abstract fun vehicleDao(): VehicleDao
    abstract fun vehicleCommandDao(): VehicleCommandDao
    abstract fun tuningProfileDao(): TuningProfileDao
    abstract fun scanSessionDao(): ScanSessionDao
    abstract fun dtcDao(): DtcDao
    abstract fun freezeFrameDao(): FreezeFrameDao
    abstract fun driveTestDao(): DriveTestDao
    abstract fun driveTestProgressDao(): DriveTestProgressDao
    abstract fun telemetryDao(): TelemetryDao
    abstract fun aiReportDao(): AiReportDao
    abstract fun aiChatDao(): AiChatDao

    companion object {
        @Volatile
        private var INSTANCE: PishkenerDatabase? = null

        /** Adds the persisted drive-test progress table without touching existing user data. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `drive_test_progress` " +
                        "(`id` INTEGER NOT NULL, `snapshotJson` TEXT NOT NULL, `updatedMs` INTEGER NOT NULL, PRIMARY KEY(`id`))"
                )
            }
        }

        /** Upgrades ai_chat_messages to support decoupled conversations, nullable session IDs, and persistent multi-turn history. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `ai_chat_messages`")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `ai_chat_messages` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`conversationId` TEXT NOT NULL DEFAULT 'general', " +
                        "`sessionId` INTEGER, " +
                        "`timestampMs` INTEGER NOT NULL, " +
                        "`role` TEXT NOT NULL, " +
                        "`messageText` TEXT NOT NULL, " +
                        "`referencedPidsJson` TEXT)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_chat_messages_conversationId` ON `ai_chat_messages` (`conversationId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_chat_messages_sessionId` ON `ai_chat_messages` (`sessionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ai_chat_messages_timestampMs` ON `ai_chat_messages` (`timestampMs`)")
            }
        }

        /** Marks AI-imported OEM commands with source citation and unverified flag. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `vehicle_commands` ADD COLUMN `researchSource` TEXT")
                db.execSQL(
                    "ALTER TABLE `vehicle_commands` ADD COLUMN `isAiUnverified` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `ecu_tuning_profiles` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`vehicleId` INTEGER NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`profileType` TEXT NOT NULL, " +
                        "`description` TEXT NOT NULL, " +
                        "`commandStepsJson` TEXT NOT NULL, " +
                        "`researchSource` TEXT, " +
                        "`isAiUnverified` INTEGER NOT NULL, " +
                        "`safetyWarning` TEXT, " +
                        "`expectedEffect` TEXT, " +
                        "`createdEpochMs` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`vehicleId`) REFERENCES `vehicles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ecu_tuning_profiles_vehicleId` ON `ecu_tuning_profiles` (`vehicleId`)"
                )
            }
        }

        /** Drop legacy Galant/MUT-II OBD defaults — Torque uses ATSP0 auto search first. */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    UPDATE vehicles SET
                      preferredProtocol = 'Automatic OBD-II (ATSP0)',
                      targetHeader = 'AUTO',
                      customInitCommands = 'ATSP0'
                    WHERE preferredProtocol = 'ISO 9141-2'
                       OR targetHeader = '686AF1'
                       OR customInitCommands LIKE '%686AF1%'
                       OR customInitCommands LIKE '%ATSP3%'
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): PishkenerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PishkenerDatabase::class.java,
                    "pishkener_offline.db"
                ).addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(Dispatchers.IO).launch {
                            INSTANCE?.let { database ->
                                VehicleDatabaseSeeder.seedDefaults(database)
                            }
                        }
                    }
                }).addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
