package com.pishkener.app.domain.obd

enum class ObdProtocol(
    val code: String,
    val description: String,
    val defaultInitCommands: List<String> = emptyList()
) {
    AUTO("0", "Automatic Protocol Search", listOf("ATSP0")),
    SAE_J1850_PWM("1", "SAE J1850 PWM (41.6 kbaud)", listOf("ATSP1")),
    SAE_J1850_VPW("2", "SAE J1850 VPW (10.4 kbaud)", listOf("ATSP2")),
    ISO_9141_2("3", "ISO 9141-2 (5 baud init, 10.4 kbaud)", listOf("ATSP3", "ATIB10")),
    ISO_14230_4_KWP_5BAUD("4", "ISO 14230-4 KWP (5 baud init)", listOf("ATSP4")),
    ISO_14230_4_KWP_FAST("5", "ISO 14230-4 KWP (fast init)", listOf("ATSP5")),
    ISO_15765_4_CAN_11_500("6", "ISO 15765-4 CAN (11 bit ID, 500 kbaud)", listOf("ATSP6")),
    ISO_15765_4_CAN_29_500("7", "ISO 15765-4 CAN (29 bit ID, 500 kbaud)", listOf("ATSP7")),
    ISO_15765_4_CAN_11_250("8", "ISO 15765-4 CAN (11 bit ID, 250 kbaud)", listOf("ATSP8")),
    ISO_15765_4_CAN_29_250("9", "ISO 15765-4 CAN (29 bit ID, 250 kbaud)", listOf("ATSP9")),
    MITSUBISHI_MUT2("3", "Mitsubishi Galant MUT-II (ISO 9141-2 / 686AF1)", listOf(
        "ATSP3",
        "ATIB10",
        "ATSH 686AF1",
        "ATSI"
    ))
}
