package com.example.fixstreet

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query

/**
 * MainActivity
 *
 * Responsibilities:
 * - Hosts a Google Map and centers camera on a default location.
 * - Displays a RecyclerView of recent reports backed by a Firestore snapshot listener.
 * - Greets the currently signed-in user using Firestore profile (username field).
 * - Provides two FABs: "New Report" and "My Reports".
 * - Handles runtime permission for accessing the user's location on the map.
 *
 * Notes:
 * - Map is provided via a dynamically injected SupportMapFragment.
 * - Firestore listener live-updates the list when documents change.
 * - Report click opens ReportDetailActivity; long-press shares a text link.
 */
class MainActivity : AppCompatActivity(), OnMapReadyCallback {

    // Google Map instance (initialized in onMapReady)
    private lateinit var googleMap: GoogleMap

    // RecyclerView + data for reports
    private lateinit var reportsRecycler: RecyclerView
    private val reports = mutableListOf<Report>()
    private lateinit var reportsAdapter: ReportsAdapter

    @SuppressLint("SetTextI18n") // We intentionally concatenate "Hello $username 👋"
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Settings icon → open SettingsActivity
        findViewById<ImageButton>(R.id.settingsIcon).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        // ----- Greeting header -----
        val greetingText = findViewById<TextView>(R.id.greetingText)
        val currentUser = FirebaseAuth.getInstance().currentUser
        val userId = currentUser?.uid
        if (userId != null) {
            // Fetch "username" from users/{uid}; fallback to "User" on missing doc/field
            val userRef = FirebaseFirestore.getInstance().collection("users").document(userId)
            userRef.get()
                .addOnSuccessListener { document ->
                    val username = document.getString("username") ?: "User"
                    greetingText.text = "Hello $username 👋"
                }
                .addOnFailureListener { greetingText.text = "Hello 👋" }
        }

        // ----- Map setup -----
        // Create a new SupportMapFragment instance and attach it to the container
        val mapFragment = SupportMapFragment.newInstance()
        supportFragmentManager.beginTransaction()
            .replace(R.id.mapContainer, mapFragment)
            .commit()
        // Async map initialization callback → onMapReady
        mapFragment.getMapAsync(this)

        // ----- RecyclerView setup -----
        reportsRecycler = findViewById(R.id.reportsRecycler)
        reportsRecycler.layoutManager = LinearLayoutManager(this)
        // Adapter with click handler → open details
        reportsAdapter = ReportsAdapter(reports) { report ->
            val intent = Intent(this, ReportDetailActivity::class.java)
            intent.putExtra("report", report) // Report is Serializable
            startActivity(intent)
        }
        reportsRecycler.adapter = reportsAdapter

        // ----- Firestore live updates -----
        // Listen to "reports" collection ordered by "timestamp" (descending).
        FirebaseFirestore.getInstance()
            .collection("reports")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Toast.makeText(this, "Σφάλμα φόρτωσης reports", Toast.LENGTH_SHORT).show()
                    return@addSnapshotListener
                }
                // Map Firestore documents → Report model (defensive parsing)
                val list = snap?.documents?.mapNotNull { d ->
                    try {
                        val address = d.getString("address") ?: ""
                        val description = d.getString("description") ?: ""
                        val imageUrl = d.getString("imageUrl") ?: ""
                        val problemType = d.getString("problemType") ?: ""
                        val lat = (d.get("latitude") as? Number)?.toDouble() ?: 0.0
                        val lng = (d.get("longitude") as? Number)?.toDouble() ?: 0.0
                        val tsAny = d.get("timestamp")
                        val tsMillis = when (tsAny) {
                            is com.google.firebase.Timestamp -> tsAny.toDate().time
                            is Number -> tsAny.toLong()
                            else -> 0L
                        }
                        Report(
                            description = description,
                            imageUrl = imageUrl,
                            latitude = lat,
                            longitude = lng,
                            problemType = problemType,
                            timestamp = tsMillis,
                            id = d.id,
                            address = address
                        )
                    } catch (_: Exception) {
                        // Skip malformed item without crashing the whole list
                        null
                    }
                } ?: emptyList()

                // Refresh adapter data
                reports.clear()
                reports.addAll(list)
                reportsAdapter.notifyDataSetChanged()
            }

        // ----- Floating Action Buttons -----
        val fabNewReport = findViewById<ExtendedFloatingActionButton>(R.id.fabNewReport)
        val fabMyReports = findViewById<ExtendedFloatingActionButton>(R.id.fabMyReports)

        // Shrink/extend FABs based on vertical scroll to improve content focus
        var fabsExtended = true
        reportsRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                when {
                    // Scrolling down → shrink (icon only)
                    dy > 10 && fabsExtended -> {
                        fabNewReport.shrink()
                        fabMyReports.shrink()
                        fabsExtended = false
                    }
                    // Scrolling up → extend (icon + text)
                    dy < -10 && !fabsExtended -> {
                        fabNewReport.extend()
                        fabMyReports.extend()
                        fabsExtended = true
                    }
                }
            }
        })

        // FAB actions
        fabNewReport.setOnClickListener {
            startActivity(Intent(this, SubmitActivity::class.java))
        }
        fabMyReports.setOnClickListener {
            startActivity(Intent(this, MyReportsActivity::class.java))
        }

        // Logo click (currently no-op; kept for potential future actions)
        val logoImage = findViewById<ImageView>(R.id.logoImage)
        logoImage.setOnClickListener { }
    }

    // Map is ready → set marker, move camera, and request location layer if permitted.
    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        val patra = LatLng(38.246639, 21.734573)
        googleMap.addMarker(MarkerOptions().position(patra).title("Είμαι εδώ"))
        googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(patra, 14f))
        enableMyLocation()
    }

    /**
     * Enables the blue "My Location" dot if ACCESS_FINE_LOCATION is granted.
     * Otherwise, requests the permission at runtime.
     */
    private fun enableMyLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED
        ) {
            googleMap.isMyLocationEnabled = true
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                1 // request code used in onRequestPermissionsResult
            )
        }
    }

    /**
     * Permission callback: if ACCESS_FINE_LOCATION granted, enable my-location on the map.
     */
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1 &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            enableMyLocation()
        }
    }

    /** -------- Helpers -------- */

    /**
     * Produces a shorter, friendlier address string from a raw geocoded address line.
     * Heuristics:
     * - Use first part as street, last as country.
     * - Pick a plausible city/municipality part if present (ignoring admin-level keywords).
     * Returns the joined "street, city, country" if available; otherwise returns raw input.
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

    /** -------- Model + Adapter -------- */

    /**
     * Serializable data model representing a user-submitted report.
     */
    data class Report(
        val description: String = "",
        val imageUrl: String = "",
        val latitude: Double = 0.0,
        val longitude: Double = 0.0,
        val problemType: String = "",
        val timestamp: Long = 0L,
        val id: String = "",
        val address: String = ""
    ) : java.io.Serializable

    /**
     * RecyclerView Adapter for rendering a list of reports.
     * - onClick callback for item taps.
     * - Long press shares a simple text summary with a Google Maps link.
     */
    private class ReportsAdapter(
        private val items: List<Report>,
        private val onClick: (Report) -> Unit
    ) : RecyclerView.Adapter<ReportsAdapter.VH>() {

        // Simple ViewHolder that exposes title/subtitle TextViews from item_report layout
        class VH(val view: android.view.View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(R.id.tvTitle)
            val subtitle: TextView = view.findViewById(R.id.tvSubtitle)
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH {
            val v = android.view.LayoutInflater.from(parent.context)
                .inflate(R.layout.item_report, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val r = items[position]
            val ctx = holder.view.context

            // If problemType is blank, use localized fallback string
            val problem = if (r.problemType.isBlank())
                ctx.getString(R.string.issue_fallback)
            else r.problemType

            // Title example: "Pothole • #ABC123"
            holder.title.text =
                ctx.getString(R.string.report_title, problem, r.id.take(6))

            // Prefer address; fallback to description; otherwise a localized "no description"
            holder.subtitle.text = when {
                r.address.isNotBlank() -> r.address
                r.description.isNotBlank() -> r.description
                else -> ctx.getString(R.string.no_description)
            }

            // Click → open details using adapter position safety check
            holder.view.setOnClickListener {
                val pos = holder.adapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    onClick(items[pos])
                }
            }

            // Long click → share summary text with Google Maps link to coordinates
            holder.view.setOnLongClickListener {
                val pos = holder.adapterPosition
                if (pos == RecyclerView.NO_POSITION) return@setOnLongClickListener true
                val rr = items[pos]
                val mapLink = "https://maps.google.com/?q=${rr.latitude},${rr.longitude}"
                val text = buildString {
                    append("${rr.problemType} • #${rr.id.take(6)}\n")
                    if (rr.address.isNotBlank()) append("${rr.address}\n")
                    append(mapLink)
                }
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                ctx.startActivity(Intent.createChooser(share, "Share report"))
                true
            }
        }

        override fun getItemCount(): Int = items.size
    }
}
