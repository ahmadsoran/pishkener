package com.pishkener.app.core.export

import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.pishkener.app.core.database.entity.TelemetryPointEntity
import com.pishkener.app.core.model.CarLogSummary
import com.pishkener.app.data.LogFullDetails
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Builds real (database-backed) PDF and CSV reports as byte arrays, ready to be written to a user-chosen file. */
object ReportBuilder {

    // ------------------------------------------------------------------------------------------
    // CSV
    // ------------------------------------------------------------------------------------------

    private fun csvCell(value: Any?): String {
        val text = value?.toString() ?: ""
        return if (text.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + text.replace("\"", "\"\"") + "\""
        } else text
    }

    private fun csvRow(vararg cells: Any?) = cells.joinToString(",") { csvCell(it) } + "\n"

    fun sessionTelemetryCsv(sessionId: Long, points: List<TelemetryPointEntity>): ByteArray {
        val sb = StringBuilder()
        sb.append(csvRow("SessionId", "TimestampMs", "SpeedKph", "EngineRpm", "CoolantTempC", "ThrottlePct", "EngineLoadPct", "MafGps", "MapKpa", "STFT_B1", "LTFT_B1", "O2FrontV", "BatteryV"))
        points.forEach { p ->
            sb.append(
                csvRow(
                    sessionId, p.timestampMs, p.speedKph, p.engineRpm, p.coolantTempC, p.throttlePositionPct,
                    p.calculatedLoadPct, p.mafAirflowGps, p.mapPressureKpa, p.stftB1, p.ltftB1, p.o2VoltageFront, p.batteryVoltage
                )
            )
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun historyCsv(logs: List<CarLogSummary>): ByteArray {
        val sb = StringBuilder()
        sb.append(csvRow("SessionId", "Date", "TestType", "Vehicle", "Protocol", "Adapter", "DTCs", "DriveTestScore", "Telemetry"))
        logs.forEach { l ->
            sb.append(
                csvRow(
                    l.sessionId, l.formattedDate, l.testTypeLabel, l.carDisplayTitle, l.protocolUsed, l.adapterName,
                    l.dtcCodes.joinToString("; "), l.driveTestScore, l.telemetrySummary
                )
            )
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    // ------------------------------------------------------------------------------------------
    // PDF
    // ------------------------------------------------------------------------------------------

    fun sessionPdf(details: LogFullDetails): ByteArray {
        val s = details.summary
        val pdf = PdfWriter()
        pdf.title("Pishkener Diagnostic Log #${details.session.id}")
        pdf.muted("${s.testTypeLabel}  |  ${s.formattedDate}  |  Generated ${stamp()}")

        pdf.heading("Vehicle & link")
        pdf.line(s.carDisplayTitle, bold = true)
        pdf.line("Protocol: ${s.protocolUsed}   Adapter: ${details.session.adapterName}")
        details.vehicle?.vin?.takeIf { it.isNotBlank() }?.let { pdf.line("VIN: $it") }
        pdf.line("Check-engine light (MIL): ${if (details.session.milActive) "ON" else "OFF"}")

        pdf.heading("Diagnostic trouble codes (${details.dtcs.size})")
        if (details.dtcs.isEmpty()) {
            pdf.line("No trouble codes were stored in this session.")
        } else {
            details.dtcs.forEach { d ->
                pdf.line("${d.dtcCode}  [${d.state.name} / ${d.severityLevel.name}]  ${d.standardTitle}", bold = true)
                if (d.technicalExplanation.isNotBlank()) pdf.paragraph(d.technicalExplanation, indent = 12f)
            }
        }

        details.freezeFrame?.let { ff ->
            pdf.heading("Freeze frame (${ff.triggeringDtc})")
            pdf.line(
                "RPM ${ff.engineRpm.toInt()}  |  Speed ${ff.vehicleSpeedKph.toInt()} km/h  |  ECT ${ff.coolantTempC.toInt()} C  |  " +
                    "Load ${"%.1f".format(Locale.US, ff.calculatedLoadPct)}%  |  STFT ${"%+.1f".format(Locale.US, ff.shortTermFuelTrimB1)}%  |  " +
                    "LTFT ${"%+.1f".format(Locale.US, ff.longTermFuelTrimB1)}%"
            )
        }

        details.driveTest?.let { dt ->
            pdf.heading("10-minute dynamic drive test")
            pdf.line("Score ${dt.overallScore}/100   Engine ${dt.engineHealthGrade}   Transmission ${dt.transmissionHealthGrade}   Emissions ${dt.emissionsReadinessGrade}", bold = true)
            details.driveSteps.forEach { st ->
                val status = when {
                    st.anomalyDetected -> "ANOMALY"
                    st.stepPassed -> "PASSED"
                    st.isAutoChecked -> "NOT VERIFIED"
                    else -> "SKIPPED"
                }
                pdf.line("Step ${st.stepIndex}: ${st.stepTitle} - $status (${st.actualElapsedSeconds}s of ${st.targetDurationSeconds}s)")
                st.anomalyNotes?.takeIf { it.isNotBlank() }?.let { pdf.paragraph(it, indent = 12f) }
            }
        }

        pdf.heading("Telemetry")
        pdf.paragraph(s.telemetrySummary)

        pdf.heading("Knowledge report")
        s.knowledgeReport.lines().forEach { pdf.paragraph(it) }
        return pdf.finish()
    }

    fun historyPdf(logs: List<CarLogSummary>): ByteArray {
        val pdf = PdfWriter()
        pdf.title("Pishkener Log History")
        pdf.muted("${logs.size} session(s)  |  Generated ${stamp()}")
        if (logs.isEmpty()) {
            pdf.line("No logs recorded yet.")
        }
        logs.forEach { l ->
            pdf.heading("#${l.sessionId}  ${l.testTypeLabel}")
            pdf.line("${l.formattedDate}  |  ${l.carDisplayTitle}")
            pdf.line("DTCs: ${if (l.dtcCodes.isEmpty()) "none" else l.dtcCodes.joinToString("; ")}")
            l.driveTestScore?.let { pdf.line("Drive test score: $it/100  ${l.driveTestGrades ?: ""}") }
            pdf.paragraph(l.telemetrySummary)
        }
        return pdf.finish()
    }

    private fun stamp() = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

    /** Minimal multi-page text PDF writer with wrapping. */
    private class PdfWriter {
        private val doc = PdfDocument()
        private val pageW = 595
        private val pageH = 842
        private val margin = 40f
        private var pageNumber = 0
        private var page: PdfDocument.Page? = null
        private var y = 0f

        private val body = Paint().apply { color = AndroidColor.BLACK; textSize = 10.5f; isAntiAlias = true }
        private val bold = Paint(body).apply { isFakeBoldText = true }
        private val muted = Paint(body).apply { color = AndroidColor.DKGRAY; textSize = 9f }
        private val heading = Paint(body).apply { color = AndroidColor.parseColor("#1D4ED8"); textSize = 13f; isFakeBoldText = true }
        private val title = Paint(body).apply { color = AndroidColor.parseColor("#1D4ED8"); textSize = 19f; isFakeBoldText = true }

        init { newPage() }

        private fun newPage() {
            page?.let { doc.finishPage(it) }
            pageNumber++
            page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNumber).create())
            y = margin + 10f
        }

        private fun ensure(height: Float) {
            if (y + height > pageH - margin) newPage()
        }

        private fun draw(text: String, paint: Paint, indent: Float = 0f) {
            val maxWidth = pageW - margin * 2 - indent
            var remaining = text.replace("\t", "    ")
            if (remaining.isEmpty()) {
                y += paint.textSize * 0.6f
                return
            }
            while (remaining.isNotEmpty()) {
                val count = paint.breakText(remaining, true, maxWidth, null).coerceAtLeast(1)
                var cut = count
                if (count < remaining.length) {
                    val space = remaining.lastIndexOf(' ', count)
                    if (space > 0) cut = space
                }
                val lineText = remaining.substring(0, cut).trimEnd()
                ensure(paint.textSize + 4f)
                y += paint.textSize
                page!!.canvas.drawText(lineText, margin + indent, y, paint)
                y += 4f
                remaining = remaining.substring(cut).trimStart()
            }
        }

        fun title(text: String) { draw(text, title); y += 4f }
        fun muted(text: String) { draw(text, muted); y += 6f }
        fun heading(text: String) { y += 8f; ensure(30f); draw(text, heading); y += 2f }
        fun line(text: String, bold: Boolean = false) = draw(text, if (bold) this.bold else body)
        fun paragraph(text: String, indent: Float = 0f) = draw(text, body, indent)

        fun finish(): ByteArray {
            page?.let { doc.finishPage(it) }
            val out = ByteArrayOutputStream()
            doc.writeTo(out)
            doc.close()
            return out.toByteArray()
        }
    }
}

