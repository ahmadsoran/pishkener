package com.pishkener.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.pishkener.app.core.database.dao.AiChatDao
import com.pishkener.app.core.database.dao.AiReportDao
import com.pishkener.app.core.database.dao.DriveTestDao
import com.pishkener.app.core.database.dao.DtcDao
import com.pishkener.app.core.database.dao.FreezeFrameDao
import com.pishkener.app.core.database.dao.ScanSessionDao
import com.pishkener.app.core.database.dao.TelemetryDao
import com.pishkener.app.core.database.dao.VehicleCommandDao
import com.pishkener.app.core.database.dao.VehicleDao
import com.pishkener.app.core.database.entity.AIChatMessageEntity
import com.pishkener.app.core.database.entity.AIReportEntity
import com.pishkener.app.core.database.entity.DTCRecordEntity
import com.pishkener.app.core.database.entity.DriveTestSessionEntity
import com.pishkener.app.core.database.entity.DriveTestStepEntity
import com.pishkener.app.core.database.entity.FreezeFrameEntity
import com.pishkener.app.core.database.entity.ScanSessionEntity
import com.pishkener.app.core.database.entity.TelemetryPointEntity
import com.pishkener.app.core.database.entity.VehicleCommandEntity
import com.pishkener.app.core.database.entity.VehicleEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        VehicleEntity::class,
        VehicleCommandEntity::class,
        ScanSessionEntity::class,
        DTCRecordEntity::class,
        FreezeFrameEntity::class,
        DriveTestSessionEntity::class,
        DriveTestStepEntity::class,
        TelemetryPointEntity::class,
        AIReportEntity::class,
        AIChatMessageEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class PishkenerDatabase : RoomDatabase() {
    abstract fun vehicleDao(): VehicleDao
    abstract fun vehicleCommandDao(): VehicleCommandDao
    abstract fun scanSessionDao(): ScanSessionDao
    abstract fun dtcDao(): DtcDao
    abstract fun freezeFrameDao(): FreezeFrameDao
    abstract fun driveTestDao(): DriveTestDao
    abstract fun telemetryDao(): TelemetryDao
    abstract fun aiReportDao(): AiReportDao
    abstract fun aiChatDao(): AiChatDao

    companion object {
        @Volatile
        private var INSTANCE: PishkenerDatabase? = null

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
                }).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
