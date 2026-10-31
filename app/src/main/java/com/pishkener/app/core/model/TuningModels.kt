package com.pishkener.app.core.model

import com.pishkener.app.core.database.entity.EcuTuningProfileEntity
import kotlinx.serialization.Serializable

@Serializable
data class TuningCommandStep(
    val label: String,
    val commandHex: String,
    val delayMs: Long = 400
)

data class TuningSuitability(
    val recommended: Boolean,
    val score: Int,
    val summary: String,
    val reasons: List<String> = emptyList()
)

data class VehicleTuningSearchResult(
    val suitability: TuningSuitability,
    val profiles: List<EcuTuningProfileEntity>
)
