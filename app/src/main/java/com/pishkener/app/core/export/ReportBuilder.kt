package com.pishkener.app.core.export

import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.pishkener.app.core.database.entity.TelemetryPointEntity
import com.pishkener.app.core.model.CarLogSummary
import com.pishkener.app.data.LogFullDetails
import com.pishkener.app.translation.TranslationManager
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
        sb.append(
            csvRow(
                TranslationManager.t("export.csv_header_session_id"),
                TranslationManager.t("export.csv_header_timestamp"),
                TranslationManager.t("export.csv_header_speed"),
                TranslationManager.t("export.csv_header_rpm"),
                TranslationManager.t("export.csv_header_coolant"),
                TranslationManager.t("export.csv_header_throttle"),
                TranslationManager.t("export.csv_header_load"),
                TranslationManager.t("export.csv_header_maf"),
                TranslationManager.t("export.csv_header_map"),
                TranslationManager.t("export.csv_header_stft"),
                TranslationManager.t("export.csv_header_ltft"),
                TranslationManager.t("export.csv_header_o2_front"),
                TranslationManager.t("export.csv_header_battery")
            )
        )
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
        sb.append(
            csvRow(
                TranslationManager.t("export.csv_header_session_id"),
                TranslationManager.t("export.csv_header_date"),
                TranslationManager.t("export.csv_header_test_type"),
                TranslationManager.t("export.csv_header_vehicle"),
                TranslationManager.t("export.csv_header_protocol"),
                TranslationManager.t("export.csv_header_adapter"),
                TranslationManager.t("export.csv_header_dtcs"),
                TranslationManager.t("export.csv_header_drive_score"),
                TranslationManager.t("export.csv_header_telemetry")
            )
        )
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
        val isRtl = TranslationManager.currentLanguage.isRtl
        val pdf = PdfWriter(isRtl)
        pdf.title(TranslationManager.t("export.pdf_session_title", "id" to details.session.id))
        pdf.muted(TranslationManager.t("export.pdf_session_meta", "type" to s.testTypeLabel, "date" to s.formattedDate, "stamp" to stamp()))

        pdf.heading(TranslationManager.t("export.pdf_vehicle_heading"))
        pdf.line(s.carDisplayTitle, bold = true)
        pdf.line(TranslationManager.t("export.pdf_protocol_adapter", "protocol" to s.protocolUsed, "adapter" to details.session.adapterName))
        details.vehicle?.vin?.takeIf { it.isNotBlank() }?.let { pdf.line(TranslationManager.t("export.pdf_vin", "vin" to it)) }
        pdf.line(
            TranslationManager.t(
                "export.pdf_mil",
                "state" to TranslationManager.t(if (details.session.milActive) "export.pdf_mil_on" else "export.pdf_mil_off")
            )
        )

        pdf.heading(TranslationManager.t("export.pdf_dtcs_heading", "count" to details.dtcs.size))
        if (details.dtcs.isEmpty()) {
            pdf.line(TranslationManager.t("export.pdf_no_dtcs"))
        } else {
            details.dtcs.forEach { d ->
                pdf.line("${d.dtcCode}  [${d.state.name} / ${d.severityLevel.name}]  ${d.standardTitle}", bold = true)
                if (d.technicalExplanation.isNotBlank()) pdf.paragraph(d.technicalExplanation, indent = 12f)
            }
        }

        details.freezeFrame?.let { ff ->
            pdf.heading(TranslationManager.t("export.pdf_freeze_heading", "dtc" to ff.triggeringDtc))
            pdf.line(
                "RPM ${ff.engineRpm.toInt()}  |  Speed ${ff.vehicleSpeedKph.toInt()} km/h  |  ECT ${ff.coolantTempC.toInt()} C  |  " +
                    "Load ${"%.1f".format(Locale.US, ff.calculatedLoadPct)}%  |  STFT ${"%+.1f".format(Locale.US, ff.shortTermFuelTrimB1)}%  |  " +
                    "LTFT ${"%+.1f".format(Locale.US, ff.longTermFuelTrimB1)}%"
            )
        }

        details.driveTest?.let { dt ->
            pdf.heading(TranslationManager.t("export.pdf_drive_heading"))
            pdf.line(
                TranslationManager.t(
                    "export.pdf_drive_grades",
                    "score" to dt.overallScore,
                    "engine" to dt.engineHealthGrade,
                    "trans" to dt.transmissionHealthGrade,
                    "emissions" to dt.emissionsReadinessGrade
                ),
                bold = true
            )
            details.driveSteps.forEach { st ->
                val status = when {
                    st.anomalyDetected -> TranslationManager.t("export.pdf_status_anomaly")
                    st.stepPassed -> TranslationManager.t("export.pdf_status_passed")
                    st.isAutoChecked -> TranslationManager.t("export.pdf_status_not_verified")
                    else -> TranslationManager.t("export.pdf_status_skipped")
                }
                pdf.line(
                    TranslationManager.t(
                        "export.pdf_step_line",
                        "index" to st.stepIndex,
                        "title" to st.stepTitle,
                        "status" to status,
                        "elapsed" to st.actualElapsedSeconds,
                        "target" to st.targetDurationSeconds
                    )
                )
                st.anomalyNotes?.takeIf { it.isNotBlank() }?.let { pdf.paragraph(it, indent = 12f) }
            }
        }

        pdf.heading(TranslationManager.t("export.pdf_telemetry_heading"))
        pdf.paragraph(s.telemetrySummary)

        pdf.heading(TranslationManager.t("export.pdf_knowledge_heading"))
        s.knowledgeReport.lines().forEach { pdf.paragraph(it) }
        return pdf.finish()
    }

    fun historyPdf(logs: List<CarLogSummary>): ByteArray {
        val isRtl = TranslationManager.currentLanguage.isRtl
        val pdf = PdfWriter(isRtl)
        pdf.title(TranslationManager.t("export.pdf_history_title"))
        pdf.muted(TranslationManager.t("export.pdf_history_meta", "count" to logs.size, "stamp" to stamp()))
        if (logs.isEmpty()) {
            pdf.line(TranslationManager.t("export.pdf_history_empty"))
        }
        logs.forEach { l ->
            pdf.heading("#${l.sessionId}  ${l.testTypeLabel}")
            pdf.line("${l.formattedDate}  |  ${l.carDisplayTitle}")
            pdf.line(
                TranslationManager.t(
                    "export.pdf_history_dtcs",
                    "dtcs" to if (l.dtcCodes.isEmpty()) TranslationManager.t("export.pdf_history_none") else l.dtcCodes.joinToString("; ")
                )
            )
            l.driveTestScore?.let {
                pdf.line(
                    TranslationManager.t(
                        "export.pdf_history_score",
                        "score" to it,
                        "grades" to (l.driveTestGrades ?: "")
                    )
                )
            }
            pdf.paragraph(l.telemetrySummary)
        }
        return pdf.finish()
    }

    private fun stamp() = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

    /** Minimal multi-page text PDF writer with wrapping and RTL alignment support. */
    private class PdfWriter(private val isRtl: Boolean = false) {
        private val doc = PdfDocument()
        private val pageW = 595
        private val pageH = 842
        private val margin = 40f
        private var pageNumber = 0
        private var page: PdfDocument.Page? = null
        private var y = 0f

        private val align = if (isRtl) Paint.Align.RIGHT else Paint.Align.LEFT
        private val body = Paint().apply { color = AndroidColor.BLACK; textSize = 10.5f; isAntiAlias = true; textAlign = align }
        private val bold = Paint(body).apply { isFakeBoldText = true; textAlign = align }
        private val muted = Paint(body).apply { color = AndroidColor.DKGRAY; textSize = 9f; textAlign = align }
        private val heading = Paint(body).apply { color = AndroidColor.parseColor("#1D4ED8"); textSize = 13f; isFakeBoldText = true; textAlign = align }
        private val title = Paint(body).apply { color = AndroidColor.parseColor("#1D4ED8"); textSize = 19f; isFakeBoldText = true; textAlign = align }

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
            val drawX = if (isRtl) pageW - margin - indent else margin + indent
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
                page!!.canvas.drawText(lineText, drawX, y, paint)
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

