package com.pishkener.app.core.database

import com.pishkener.app.domain.obd.TorqueStandardObdCatalog

object VehicleDatabaseSeeder {

    /** Bump when general OBD command catalog changes so SQLite re-seeds. */
    private const val GENERAL_COMMAND_CATALOG_VERSION = 2

    suspend fun seedDefaults(database: PishkenerDatabase) {
        val vehicleDao = database.vehicleDao()
        val commandDao = database.vehicleCommandDao()
        val scanSessionDao = database.scanSessionDao()
        val driveTestDao = database.driveTestDao()

        val expectedGeneral = TorqueStandardObdCatalog.buildDefaultLibraryCommandsForVehicle(null).map {
            it.copy(vehicleId = null, isGeneral = true)
        }
        val existingGeneral = commandDao.getGeneralCommandsSync()
        val catalogStale = existingGeneral.size != expectedGeneral.size ||
            existingGeneral.any { it.commandHex.isBlank() || it.vehicleId != null } ||
            existingGeneral.any { it.commandKey.startsWith("k03rat_") }

        if (catalogStale) {
            commandDao.deleteGeneralCommands()
            commandDao.insertCommands(expectedGeneral)
        }

        val allVehicles = vehicleDao.getAllVehiclesSync()
        // Only remove old synthetic "Generic / Universal OBD" placeholder rows if real vehicles exist.
        val fakeGenericVehicles = allVehicles.filter {
            it.make.equals("Generic", ignoreCase = true) ||
                it.model.contains("Universal OBD", ignoreCase = true) ||
                it.engineCode.equals("SAE J1979", ignoreCase = true)
        }
        val realVehicles = allVehicles.filterNot { v -> fakeGenericVehicles.any { it.id == v.id } }

        if (fakeGenericVehicles.isNotEmpty() && realVehicles.isNotEmpty()) {
            val fallbackRealVehicleId = realVehicles.firstOrNull { it.isDefault }?.id
                ?: realVehicles.first().id

            for (removed in fakeGenericVehicles) {
                scanSessionDao.reassignSessionsToVehicle(removed.id, fallbackRealVehicleId)
                driveTestDao.reassignDriveTestsToVehicle(removed.id, fallbackRealVehicleId)
                commandDao.deleteCommandsForVehicle(removed.id)
                vehicleDao.deleteVehicle(removed.id)
            }

            if (realVehicles.none { it.isDefault }) {
                vehicleDao.setDefaultVehicle(fallbackRealVehicleId)
            }
        } else if (realVehicles.isNotEmpty() && realVehicles.none { it.isDefault }) {
            // Guarantee one active default vehicle whenever cars exist in SQLite.
            vehicleDao.setDefaultVehicle(realVehicles.first().id)
        }
    }
}
