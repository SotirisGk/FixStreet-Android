package com.example.fixstreet

import android.content.Intent
import android.os.Bundle
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.core.content.ContextCompat

/**
 * MyReportsActivity
 *
 * Shows only the reports relevant to the current user (when documents contain "userId").
 * Features:
 * - Live updates via Firestore snapshot listener.
 * - Empty state view when no data.
 * - Swipe actions on list items:
 *      RIGHT  → mark report status as "fixed"
 *      LEFT   → delete report
 * - Tapping an item opens ReportDetailActivity.
 *
 * Notes:
 * - Uses MainActivity.Report as the data model (Serializable).
 * - Long-press sharing is implemented inside the ViewHolder binding (same as MainActivity).
 */
class MyReportsActivity : AppCompatActivity() {

    // List UI
    private lateinit var recycler: RecyclerView
    private lateinit var emptyView: TextView

    // Backing data for the adapter
    private val reports = mutableListOf<MainActivity.Report>()
    private lateinit var adapter: ReportsAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_my_reports)

        // Back button → navigate up
        findViewById<ImageButton>(R.id.backIcon).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        // Recycler + empty state
        recycler = findViewById(R.id.myReportsRecycler)
        emptyView = findViewById(R.id.emptyView)

        recycler.layoutManager = LinearLayoutManager(this)
        adapter = ReportsAdapter(reports) { r ->
            // Open details (pass both the Serializable model and id as fallback)
            val i = Intent(this, ReportDetailActivity::class.java).apply {
                putExtra("report", r)      // same type as used in MainActivity
                putExtra("reportId", r.id) // fallback if needed by the detail screen
            }
            startActivity(i)
        }
        recycler.adapter = adapter

        // --- Swipe actions: RIGHT = Mark as Fixed, LEFT = Delete ---
        val swipe = object : ItemTouchHelper.SimpleCallback(
            0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            override fun onMove(
                rv: RecyclerView, vh: RecyclerView.ViewHolder, tgt: RecyclerView.ViewHolder
            ) = false // We don't support drag & drop reordering

            // Background + icons for swipe visuals
            val bg = ColorDrawable()
            val green = Color.parseColor("#43A047")  // fixed background color
            val red   = Color.parseColor("#E53935")  // delete background color
            val icCheck by lazy { ContextCompat.getDrawable(this@MyReportsActivity, R.drawable.ic_check_24)!! }
            val icDelete by lazy { ContextCompat.getDrawable(this@MyReportsActivity, R.drawable.ic_delete_24)!! }

            // Draw colored background and icon during swipe gesture
            override fun onChildDraw(
                c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder,
                dX: Float, dY: Float, actionState: Int, isCurrentlyActive: Boolean
            ) {
                val item = vh.itemView
                val iconMargin = (item.height - icDelete.intrinsicHeight) / 2

                if (dX > 0) {
                    // Swipe right → mark as fixed (green + check icon)
                    bg.color = green
                    bg.setBounds(item.left, item.top, item.left + dX.toInt(), item.bottom)
                    bg.draw(c)

                    val icon = icCheck
                    val top = item.top + iconMargin
                    val left = item.left + iconMargin
                    icon.setBounds(left, top, left + icon.intrinsicWidth, top + icon.intrinsicHeight)
                    icon.draw(c)
                } else if (dX < 0) {
                    // Swipe left → delete (red + trash icon)
                    bg.color = red
                    bg.setBounds(item.right + dX.toInt(), item.top, item.right, item.bottom)
                    bg.draw(c)

                    val icon = icDelete
                    val top = item.top + iconMargin
                    val right = item.right - iconMargin
                    icon.setBounds(right - icon.intrinsicWidth, top, right, top + icon.intrinsicHeight)
                    icon.draw(c)
                } else {
                    // No swipe → clear background
                    bg.setBounds(0, 0, 0, 0)
                    bg.draw(c)
                }

                super.onChildDraw(c, rv, vh, dX, dY, actionState, isCurrentlyActive)
            }

            // Handle final swipe action (commit changes)
            override fun onSwiped(vh: RecyclerView.ViewHolder, dir: Int) {
                val pos = vh.adapterPosition
                if (pos == RecyclerView.NO_POSITION) return

                val r = reports[pos]
                val db = FirebaseFirestore.getInstance()

                when (dir) {
                    ItemTouchHelper.RIGHT -> {
                        // Mark as Fixed (status field updated to "fixed")
                        db.collection("reports").document(r.id)
                            .update(mapOf("status" to "fixed"))
                            .addOnSuccessListener {
                                // Optional: send a local notification to inform user
                                Notifications.notifyReportUpdated(this@MyReportsActivity, r.id, "fixed")
                                Toast.makeText(this@MyReportsActivity, "Marked as Fixed", Toast.LENGTH_SHORT).show()
                            }
                            .addOnFailureListener {
                                Toast.makeText(this@MyReportsActivity, "Update failed", Toast.LENGTH_SHORT).show()
                            }
                        // Reset swipe visual state; the snapshot listener will refresh the data
                        adapter.notifyItemChanged(pos)
                    }

                    ItemTouchHelper.LEFT -> {
                        // Delete document from Firestore
                        db.collection("reports").document(r.id).delete()
                            .addOnSuccessListener {
                                Toast.makeText(this@MyReportsActivity, "Deleted", Toast.LENGTH_SHORT).show()
                            }
                            .addOnFailureListener {
                                Toast.makeText(this@MyReportsActivity, "Delete failed", Toast.LENGTH_SHORT).show()
                                adapter.notifyItemChanged(pos) // revert swipe UI on failure
                            }
                    }
                }
            }
        }
        ItemTouchHelper(swipe).attachToRecyclerView(recycler)

        // Start observing Firestore for current user's reports
        observeMyReports()
    }

    /**
     * Observes the "reports" collection and filters to the current user if documents contain "userId".
     * If "userId" is absent on documents, shows all (backward compatibility).
     * Updates UI and empty state accordingly.
     */
    private fun observeMyReports() {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val db = FirebaseFirestore.getInstance()

        db.collection("reports")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    showEmpty(true)
                    return@addSnapshotListener
                }

                val docs = snap?.documents.orEmpty()
                val hasUserId = docs.any { it.contains("userId") } // detect schema

                // Map Firestore docs to Report model and filter by owner when applicable
                val mapped = docs.mapNotNull { d ->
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
                        val ownerId = d.getString("userId")

                        // When schema has userId, keep only current user's reports
                        if (hasUserId && uid != null && ownerId != uid) return@mapNotNull null

                        MainActivity.Report(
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
                        // Skip malformed document silently
                        null
                    }
                }.sortedByDescending { it.timestamp }

                // Update adapter data + empty state
                reports.clear()
                reports.addAll(mapped)
                adapter.notifyDataSetChanged()
                showEmpty(reports.isEmpty())
            }
    }

    /**
     * Toggles visibility between the empty state text and the RecyclerView.
     */
    private fun showEmpty(isEmpty: Boolean) {
        emptyView.visibility = if (isEmpty) android.view.View.VISIBLE else android.view.View.GONE
        recycler.visibility = if (isEmpty) android.view.View.GONE else android.view.View.VISIBLE
    }

    /**
     * Simple adapter that reuses the item_report layout.
     * - onClick opens details.
     * - onLongClick shares a text summary (same share payload as in MainActivity).
     */
    private class ReportsAdapter(
        private val items: List<MainActivity.Report>,
        private val onClick: (MainActivity.Report) -> Unit
    ) : RecyclerView.Adapter<ReportsAdapter.VH>() {

        // Expose title/subtitle text views to bind data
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

            // Fallbacks for empty fields
            val problem = if (r.problemType.isBlank())
                ctx.getString(R.string.issue_fallback)
            else r.problemType

            holder.title.text = ctx.getString(R.string.report_title, problem, r.id.take(6))
            holder.subtitle.text = when {
                r.address.isNotBlank() -> r.address
                r.description.isNotBlank() -> r.description
                else -> ctx.getString(R.string.no_description)
            }

            // Tap → open details
            holder.view.setOnClickListener { onClick(r) }

            // Long press → share summary with Google Maps link
            holder.view.setOnLongClickListener {
                val mapLink = "https://maps.google.com/?q=${r.latitude},${r.longitude}"
                val text = buildString {
                    append("${r.problemType} • #${r.id.take(6)}\n")
                    if (r.address.isNotBlank()) append("${r.address}\n")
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
