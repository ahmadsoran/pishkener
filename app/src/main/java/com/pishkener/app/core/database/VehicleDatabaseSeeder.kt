package com.pishkener.app.core.database

import com.pishkener.app.core.database.entity.CommandCategory
import com.pishkener.app.core.database.entity.VehicleCommandEntity
import com.pishkener.app.core.database.entity.VehicleEntity
import com.pishkener.app.domain.mitsubishi.MitsubishiGalantEngine
import com.pishkener.app.domain.obd.K03RatObdLibraryEngine

object VehicleDatabaseSeeder {

    suspend fun seedDefaults(database: PishkenerDatabase) {
        val vehicleDao = database.vehicleDao()
        val commandDao = database.vehicleCommandDao()
        val scanSessionDao = database.scanSessionDao()
        val driveTestDao = database.driveTestDao()

        // 1. Cleanly seed universal K03Rat/OBD-2-Kotlin-Library commands into vehicle_commands ONLY (never as a vehicle profile!)
        val existingGeneral = commandDao.getGeneralCommandsSync()
        val expectedGeneral = K03RatObdLibraryEngine.buildDefaultLibraryCommandsForVehicle(null).map {
            it.copy(vehicleId = null, isGeneral = true)
        }
        val hasInvalidPlaceholders = existingGeneral.any { it.commandHex.isBlank() || it.vehicleId != null }
        if (existingGeneral.size != expectedGeneral.size || hasInvalidPlaceholders) {
            commandDao.deleteGeneralCommands()
            commandDao.insertCommands(expectedGeneral)
        }

        // 2. Remove any legacy fake "Generic / Universal OBD-II" row from vehicles table
        val allVehicles = vehicleDao.getAllVehiclesSync()
        val fakeGenericVehicles = allVehicles.filter {
            it.make.equals("Generic", ignoreCase = true) ||
                it.model.contains("Universal OBD", ignoreCase = true) ||
                it.engineCode.equals("SAE J1979", ignoreCase = true)
        }
        val realVehicles = allVehicles.filterNot { fake -> fakeGenericVehicles.any { it.id == fake.id } }

        if (fakeGenericVehicles.isNotEmpty()) {
            val fallbackRealVehicleId = realVehicles.firstOrNull { it.isDefault }?.id
                ?: realVehicles.firstOrNull()?.id

            for (fake in fakeGenericVehicles) {
                if (fallbackRealVehicleId != null) {
                    scanSessionDao.reassignSessionsToVehicle(fake.id, fallbackRealVehicleId)
                    driveTestDao.reassignDriveTestsToVehicle(fake.id, fallbackRealVehicleId)
                }
                commandDao.deleteCommandsForVehicle(fake.id)
                vehicleDao.deleteVehicle(fake.id)
            }

            if (fallbackRealVehicleId != null && realVehicles.none { it.isDefault }) {
                vehicleDao.setDefaultVehicle(fallbackRealVehicleId)
            }
        }

        // 3. Check if real vehicles already exist
        val remainingVehicles = vehicleDao.getAllVehiclesSync()
        if (remainingVehicles.isNotEmpty()) return

        // 4. Seed 2000 Mitsubishi Galant ES real vehicle profile + OEM MUT-II commands
        val galant = VehicleEntity(
            make = "Mitsubishi",
            model = "Galant",
            year = 2000,
            trim = "ES",
            engineDisplacementLiters = 2.4,
            engineCode = "4G64 SOHC 16V",
            vin = "4A3AA46G*YE******",
            preferredProtocol = "ISO 9141-2",
            targetHeader = "686AF1",
            customInitCommands = "ATSP3\nATIB10\nATSH 686AF1",
            curbWeightKg = 1420.0,
            frontalAreaSqMeters = 2.18,
            dragCoefficient = 0.31,
            volumetricEfficiencyPct = 82.0,
            fuelType = "GASOLINE",
            fuelTankCapacityLiters = 64.0,
            boostAdjustmentPsi = 14.7,
            isDefault = true,
            notes = "Melco ECU with proprietary MUT-II over ISO 9141-2 K-line (Pin 7). 25 enhanced live registers and actuator routines."
        )
        val galantId = vehicleDao.insertVehicle(galant)

        // Seed Galant OEM Commands (vehicleId = galantId, isGeneral = false)
        val galantCommands = mutableListOf<VehicleCommandEntity>()

        // Live MUT-II PIDs
        MitsubishiGalantEngine.ALL_MUT_PIDS.forEach { pidDef ->
            galantCommands.add(
                VehicleCommandEntity(
                    vehicleId = galantId,
                    isGeneral = false,
                    category = CommandCategory.LIVE_PID,
                    commandKey = pidDef.pid,
                    name = pidDef.shortLabel,
                    description = pidDef.description,
                    commandHex = "${pidDef.mode}${pidDef.pid}",
                    mode = pidDef.mode,
                    pid = pidDef.pid,
                    equation = pidDef.equation,
                    unit = pidDef.unit,
                    minValue = pidDef.min,
                    maxValue = pidDef.max,
                    isSupported = true
                )
            )
        }

        // DTC & Clearing
        galantCommands.add(
            VehicleCommandEntity(
                vehicleId = galantId,
                isGeneral = false,
                category = CommandCategory.DTC_CLEAR,
                commandKey = "CLEAR_DTC_MODE_04",
                name = "Standard SAE Mode 04 Clear",
                description = "Erases emission-related trouble codes and resets Check Engine Light.",
                commandHex = MitsubishiGalantEngine.Commands.CLEAR_DTC_GENERIC_MODE_04,
                safetyWarning = "Engine must be OFF with ignition key in ON/RUN position.",
                isSupported = true
            )
        )
        galantCommands.add(
            VehicleCommandEntity(
                vehicleId = galantId,
                isGeneral = false,
                category = CommandCategory.DTC_CLEAR,
                commandKey = "CLEAR_MUT2_ALL",
                name = "Wipe All MUT-II Stored & Active Memory",
                description = "Sends proprietary Mode 14 FF 00 & FA to clear all manufacturer trouble codes.",
                commandHex = MitsubishiGalantEngine.Commands.CLEAR_DTC_MUT2_ALL,
                safetyWarning = "Engine must be OFF with ignition key in ON/RUN position.",
                isSupported = true
            )
        )

        // ECU Resets
        galantCommands.add(
            VehicleCommandEntity(
                vehicleId = galantId,
                isGeneral = false,
                category = CommandCategory.ECU_RESET,
                commandKey = "RESET_FUEL_TRIMS",
                name = "Reset Learned Fuel Trims & Octane",
                description = "Clears adaptive STFT/LTFT cells and restores factory octane baseline tables.",
                commandHex = MitsubishiGalantEngine.Commands.RESET_LEARNED_FUEL_TRIMS,
                safetyWarning = "Perform idle relearn procedure after reset.",
                isSupported = true
            )
        )
        galantCommands.add(
            VehicleCommandEntity(
                vehicleId = galantId,
                isGeneral = false,
                category = CommandCategory.ECU_RESET,
                commandKey = "RESET_IAC_STEPPER",
                name = "Calibrate IAC Stepper Motor",
                description = "Homes MD628166 idle stepper motor to baseline 20-30 step position.",
                commandHex = MitsubishiGalantEngine.Commands.RESET_IAC_STEPPER_CALIBRATION,
                safetyWarning = "Engine must be OFF with ignition key in ON/RUN position.",
                isSupported = true
            )
        )

        // Actuator Tests
        MitsubishiGalantEngine.GALANT_ACTUATOR_TESTS.forEach { act ->
            galantCommands.add(
                VehicleCommandEntity(
                    vehicleId = galantId,
                    isGeneral = false,
                    category = CommandCategory.ACTUATOR_TEST,
                    commandKey = act.id,
                    name = act.title,
                    description = act.description,
                    commandHex = act.hexCommand,
                    safetyWarning = act.safetyWarning,
                    isSupported = true
                )
            )
        }

        // Cylinder Cut Tests
        MitsubishiGalantEngine.GALANT_CYLINDER_CUT_TESTS.forEach { cut ->
            galantCommands.add(
                VehicleCommandEntity(
                    vehicleId = galantId,
                    isGeneral = false,
                    category = CommandCategory.CYLINDER_CUT,
                    commandKey = cut.id,
                    name = cut.title,
                    description = cut.description,
                    commandHex = cut.hexCommand,
                    isSupported = true
                )
            )
        }

        commandDao.insertCommands(galantCommands)
    }
}

