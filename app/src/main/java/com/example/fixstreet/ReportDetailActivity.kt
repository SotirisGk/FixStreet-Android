package com.example.fixstreet

import android.view.Menu
import android.view.MenuItem
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.google.android.material.appbar.MaterialToolbar
import com.google.firebase.firestore.FirebaseFirestore
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.content.res.ColorStateList
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import android.app.Dialog
import android.graphics.Color
import android.view.ViewGroup

/**
 * ReportDetailActivity
 *
 * Displays details for a single report:
 * - Binds data from a passed Serializable Report object (when available), or fetches by reportId.
 * - Shows photo (with fullscreen preview), title, description, address, timestamp.
 * - Shows severity/status chips (read from Firestore).
 * - Provides "Open in Maps" action.
 * - Provides Share action in the toolbar menu.
 *
 * Input:
 * - Can receive:
 *   * A full Report object via Intent extra "report" (Serializable).
 *   * A report id via any of these extras: EXTRA_REPORT_ID / "reportId" / "report_id" / "REPORT_ID".
 *
 * Notes:
 * - When a full Report is passed, we still optionally fetch severity/status to populate chips.
 * - Address can be derived from Firestore or reverse-geocoded with Nominatim as a fallback.
 */
class ReportDetailActivity : AppCompatActivity() {

    companion object {
        // Unified key for passing a report id via Intent extras
        const val EXTRA_REPORT_ID = "reportId"
    }

    // Keep the currently shown report object for share action
    private var reportObj: MainActivity.Report? = null

    /**
     * Shows the given image URL in a fullscreen dialog (tap to dismiss).
     */
    private fun showImageFullscreen(url: String) {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val iv = ImageView(this).apply {
            setBackgroundColor(Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
            setOnClickListener { dialog.dismiss() } // tap anywhere to close
        }
        dialog.setContentView(iv)
        Glide.with(this).load(url).into(iv)
        dialog.show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_report_detail)

        // ----- Toolbar setup -----
        val toolbar = findViewById<MaterialToolbar>(R.id.topAppBar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }

        // Try to get a full report object from intent (API 33 has typed variant)
        reportObj =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getSerializableExtra("report", MainActivity.Report::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getSerializableExtra("report") as? MainActivity.Report
            }

        // Extract reportId from any supported extra key, falling back to the Report object's id
        val reportIdFromExtras: String? =
            intent.getStringExtra(EXTRA_REPORT_ID)
                ?: intent.getStringExtra("reportId")
                ?: intent.getStringExtra("report_id")
                ?: intent.getStringExtra("REPORT_ID")
                ?: reportObj?.id

        // If we have no id at all, abort
        if (reportIdFromExtras == null) {
            Toast.makeText(this, "Δεν βρέθηκε reportId", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        // If a full object is passed, bind immediately for faster UI, then fetch chips
        val passedReport = reportObj
        if (passedReport != null) {
            bindReport(passedReport)
            fetchSeverityStatus(reportIdFromExtras) { sev, st ->
                applyChips(sev, st)
            }
        } else {
            // Only id was provided → load full document from Firestore and then bind
            loadReportById(reportIdFromExtras)
        }
    }

    /** Loads report fields from Firestore when only an id is available. */
    private fun loadReportById(reportId: String) {
        val db = FirebaseFirestore.getInstance()
        db.collection("reports").document(reportId).get()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) {
                    Toast.makeText(this, "Το report δεν βρέθηκε.", Toast.LENGTH_SHORT).show()
                    finish(); return@addOnSuccessListener
                }
                // Map Firestore fields to the existing data model
                val address = doc.getString("address") ?: ""
                val description = doc.getString("description") ?: ""
                val imageUrl = doc.getString("imageUrl") ?: ""
                val problemType = doc.getString("problemType") ?: ""
                val lat = (doc.get("latitude") as? Number)?.toDouble() ?: 0.0
                val lng = (doc.get("longitude") as? Number)?.toDouble() ?: 0.0
                val tsAny = doc.get("timestamp")
                val tsMillis = when (tsAny) {
                    is com.google.firebase.Timestamp -> tsAny.toDate().time
                    is Number -> tsAny.toLong()
                    else -> 0L
                }

                val r = MainActivity.Report(
                    description = description,
                    imageUrl = imageUrl,
                    latitude = lat,
                    longitude = lng,
                    problemType = problemType,
                    timestamp = tsMillis,
                    id = doc.id,
                    address = address
                )
                bindReport(r)

                // Extra fields for chips (severity/status)
                val sev = doc.getString("severity")
                val st = doc.getString("status")
                applyChips(sev, st)
            }
            .addOnFailureListener {
                Toast.makeText(this, "Σφάλμα φόρτωσης report.", Toast.LENGTH_SHORT).show()
                finish()
            }
    }

    /**
     * Fetch only the severity/status fields (when we already have the full report from a list).
     */
    private fun fetchSeverityStatus(reportId: String, onDone: (String?, String?) -> Unit) {
        FirebaseFirestore.getInstance().collection("reports").document(reportId).get()
            .addOnSuccessListener { d ->
                onDone(d.getString("severity"), d.getString("status"))
            }
            .addOnFailureListener { onDone(null, null) }
    }

    /**
     * Binds the core report fields to the UI.
     * - Sets toolbar title, title/subtitle texts, timestamp, photo, and address.
     * - Provides click to open photo fullscreen.
     * - Provides button to open coordinates in an external Maps app.
     */
    private fun bindReport(report: MainActivity.Report) {
        reportObj = report

        supportActionBar?.title = "${report.problemType} • #${report.id.take(6)}"

        val ivPhoto    = findViewById<ImageView>(R.id.ivPhoto)
        val tvTitle    = findViewById<TextView>(R.id.tvTitle)
        val tvDesc     = findViewById<TextView>(R.id.tvDesc)
        val tvAddress  = findViewById<TextView>(R.id.tvAddress)
        val tvTime     = findViewById<TextView>(R.id.tvTime)
        val btnOpenMap = findViewById<MaterialButton>(R.id.btnOpenMap)

        // Title / description (fallback to localized "issue_fallback" when missing type)
        tvTitle.text = getString(
            R.string.detail_title,
            report.problemType.ifBlank { getString(R.string.issue_fallback) },
            report.id.take(6)
        )
        tvDesc.text = if (report.description.isBlank())
            getString(R.string.detail_no_description) else report.description

        // Format date/time if available
        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        tvTime.text = if (report.timestamp > 0)
            getString(R.string.detail_time, fmt.format(Date(report.timestamp))) else "—"

        // Load photo with Glide; show placeholder when missing
        if (report.imageUrl.isNotBlank()) {
            Glide.with(this)
                .load(report.imageUrl)
                .placeholder(R.drawable.ic_photo_48)
                .error(R.drawable.ic_photo_48)
                .into(ivPhoto)
            ivPhoto.scaleType = ImageView.ScaleType.CENTER_CROP
        } else {
            ivPhoto.setImageResource(R.drawable.ic_photo_48)
            ivPhoto.scaleType = ImageView.ScaleType.CENTER
        }

        // Address: use stored one if present; else reverse-geocode via Nominatim
        if (report.address.isNotBlank()) {
            tvAddress.text = shortAddress(report.address)
        } else if (report.latitude != 0.0 || report.longitude != 0.0) {
            fetchAddress(report.latitude, report.longitude) { addr ->
                tvAddress.text = addr?.let { shortAddress(it) } ?: getString(R.string.address_not_available)
            }
        } else {
            tvAddress.text = getString(R.string.address_not_available)
        }

        // Fullscreen image on tap
        ivPhoto.setOnClickListener {
            val url = report.imageUrl
            if (url.isNotBlank()) showImageFullscreen(url)
            else Toast.makeText(this, "Δεν υπάρχει φωτογραφία", Toast.LENGTH_SHORT).show()
        }

        // Open coordinates in maps app
        btnOpenMap.setOnClickListener {
            val uri = Uri.parse("geo:${report.latitude},${report.longitude}?q=${report.latitude},${report.longitude}(${report.problemType})")
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        }
    }

    /** --- Chips helpers (severity/status) --- */
    private fun applyChips(severity: String?, status: String?) {
        val chipSeverity = findViewById<Chip>(R.id.chipSeverity)
        val chipStatus = findViewById<Chip>(R.id.chipStatus)

        // Severity → localized label and background color
        when ((severity ?: "").lowercase(Locale.getDefault())) {
            "high" -> chipSeverity.applyChip("Υψηλή", 0xFFFFCDD2.toInt())
            "medium" -> chipSeverity.applyChip("Μεσαία", 0xFFFFF9C4.toInt())
            "low", "" -> chipSeverity.applyChip("Χαμηλή", 0xFFC8E6C9.toInt())
            else -> chipSeverity.applyChip(severity ?: "—", 0xFFE0E0E0.toInt())
        }

        // Status → localized label and background color
        when ((status ?: "open").lowercase(Locale.getDefault())) {
            "fixed" -> chipStatus.applyChip("Fixed", 0xFFC8E6C9.toInt())
            "deleted" -> chipStatus.applyChip("Deleted", 0xFFFFCDD2.toInt())
            "open", "" -> chipStatus.applyChip("Open", 0xFFE3F2FD.toInt())
            else -> chipStatus.applyChip(status ?: "—", 0xFFE0E0E0.toInt())
        }
    }

    // Extension-like helper to set label + background color on a Chip
    private fun Chip.applyChip(label: String, color: Int) {
        text = label
        chipBackgroundColor = ColorStateList.valueOf(color)
        visibility = android.view.View.VISIBLE
    }

    /** --- Toolbar menu (Share) --- */
    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_report_detail, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_share -> {
                reportObj?.let { shareReport(it) }
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    /**
     * Builds and launches a share intent with a human-readable summary of the report,
     * including a Google Maps link to the coordinates and the photo URL if present.
     */
    private fun shareReport(r: MainActivity.Report) {
        val idShort = r.id.take(6)
        val title = if (r.problemType.isBlank()) getString(R.string.issue_fallback) else r.problemType

        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
        val whenText = if (r.timestamp > 0) fmt.format(Date(r.timestamp)) else "—"
        val address = if (r.address.isNotBlank()) shortAddress(r.address) else getString(R.string.address_not_available)
        val mapLink = "https://maps.google.com/?q=${r.latitude},${r.longitude}"

        val body = buildString {
            appendLine("FixStreet – Αναφορά #$idShort")
            appendLine("Τίτλος: $title")
            if (r.description.isNotBlank()) appendLine("Περιγραφή: ${r.description}")
            appendLine("Διεύθυνση: $address")
            appendLine("Ημερομηνία/Ώρα: $whenText")
            append("Χάρτης: $mapLink")
            if (r.imageUrl.isNotBlank()) append("\nΦωτογραφία: ${r.imageUrl}")
        }

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.share_subject, idShort))
            putExtra(Intent.EXTRA_TEXT, body)
        }
        startActivity(Intent.createChooser(shareIntent, getString(R.string.share_via)))
    }

    /** ---- Address helpers ---- */

    /**
     * Calls Nominatim reverse geocoding and returns a concise address string.
     * Network is done in a background thread, result delivered on UI thread.
     * Returns display_name as fallback when formatted parts are missing.
     */
    private fun fetchAddress(lat: Double, lng: Double, onResult: (String?) -> Unit) {
        Thread {
            var result: String? = null
            try {
                val url = URL("https://nominatim.openstreetmap.org/reverse?format=json&lat=$lat&lon=$lng&zoom=18&addressdetails=1")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "FixStreet/1.0 (contact: your-email@example.com)")
                }
                if (conn.responseCode == 200) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONTokener(text).nextValue() as org.json.JSONObject
                    result = formatAddress3(json) ?: json.optString("display_name").takeIf { it.isNotBlank() }
                }
                conn.disconnect()
            } catch (_: Exception) { /* ignore network/JSON errors */ }
            runOnUiThread { onResult(result) }
        }.start()
    }

    /**
     * Formats a Nominatim JSON -> "Street No, City/Municipality, Country" for newer data.
     * Picks best-effort fields from the "address" object.
     */
    private fun formatAddress3(root: org.json.JSONObject): String? {
        val a = root.optJSONObject("address") ?: return null

        fun pick(vararg keys: String): String? {
            for (k in keys) {
                val v = a.optString(k)
                if (!v.isNullOrBlank()) return v
            }
            return null
        }

        val road = pick("road", "pedestrian", "residential", "footway", "path")
        val house = pick("house_number")
        val street = buildString {
            if (!road.isNullOrBlank()) append(road)
            if (!house.isNullOrBlank()) {
                if (isNotEmpty()) append(" ")
                append(house)
            }
        }.ifBlank { null }

        val city = pick("municipality", "city", "town", "village", "city_district")
        val country = pick("country")

        val parts = listOfNotNull(street, city, country)
        return parts.joinToString(", ").ifEmpty { null }
    }

    /**
     * Trims a previously saved display_name into "Street, City/Municipality, Country".
     * Falls back to raw when parsing fails.
     */
    private fun shortAddress(raw: String): String {
        val parts = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return raw

        val street = parts.first()
        val country = parts.last()

        val exclude = listOf("Περιφερ", "Αποκεντρωμένη", "Ενότητα", "Τομέας")
        val city = parts.firstOrNull { p ->
            p.startsWith("Δήμος") || p.startsWith("Municipality") ||
                    p.startsWith("City") || p.startsWith("Town") || p.startsWith("Village") ||
                    (!p.any { it.isDigit() } && exclude.none { p.contains(it, ignoreCase = true) } &&
                            p != street && p != country)
        } ?: parts.getOrNull(2) ?: parts.getOrNull(1)

        return listOfNotNull(street, city, country).joinToString(", ")
    }
}
