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

        if (catalogStale || GENERAL_COMMAND_CATALOG_VERSION > 1) {
            commandDao.deleteGeneralCommands()
            commandDao.insertCommands(expectedGeneral)
        }

        val allVehicles = vehicleDao.getAllVehiclesSync()
        val fakeGenericVehicles = allVehicles.filter {
            it.make.equals("Generic", ignoreCase = true) ||
                it.model.contains("Universal OBD", ignoreCase = true) ||
                it.engineCode.equals("SAE J1979", ignoreCase = true)
        }
        val galantOrMutVehicles = allVehicles.filter {
            it.model.contains("Galant", ignoreCase = true) ||
                it.targetHeader.equals("686AF1", ignoreCase = true) ||
                it.customInitCommands?.contains("686AF1", ignoreCase = true) == true ||
                it.preferredProtocol?.contains("MUT", ignoreCase = true) == true
        }
        val vehiclesToRemove = (fakeGenericVehicles + galantOrMutVehicles).distinctBy { it.id }
        val realVehicles = allVehicles.filterNot { v -> vehiclesToRemove.any { it.id == v.id } }

        for (vehicle in realVehicles) {
            if (hasLegacyMutObdDefaults(vehicle)) {
                vehicleDao.updateVehicle(
                    vehicle.copy(
                        preferredProtocol = "Automatic OBD-II (ATSP0)",
                        targetHeader = "AUTO",
                        customInitCommands = "ATSP0"
                    )
                )
            }
        }

        if (vehiclesToRemove.isNotEmpty()) {
            val fallbackRealVehicleId = realVehicles.firstOrNull { it.isDefault }?.id
                ?: realVehicles.firstOrNull()?.id

            for (removed in vehiclesToRemove) {
                if (fallbackRealVehicleId != null) {
                    scanSessionDao.reassignSessionsToVehicle(removed.id, fallbackRealVehicleId)
                    driveTestDao.reassignDriveTestsToVehicle(removed.id, fallbackRealVehicleId)
                }
                commandDao.deleteCommandsForVehicle(removed.id)
                vehicleDao.deleteVehicle(removed.id)
            }

            if (fallbackRealVehicleId != null && realVehicles.none { it.isDefault }) {
                vehicleDao.setDefaultVehicle(fallbackRealVehicleId)
            }
        }
    }

    private fun hasLegacyMutObdDefaults(vehicle: com.pishkener.app.core.database.entity.VehicleEntity): Boolean {
        return vehicle.preferredProtocol.equals("ISO 9141-2", ignoreCase = true) ||
            vehicle.targetHeader.equals("686AF1", ignoreCase = true) ||
            vehicle.customInitCommands?.contains("686AF1", ignoreCase = true) == true ||
            (vehicle.customInitCommands?.contains("ATSP3", ignoreCase = true) == true &&
                vehicle.customInitCommands.contains("ATIB10", ignoreCase = true))
    }
}
