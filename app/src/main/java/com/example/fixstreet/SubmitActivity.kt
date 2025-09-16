package com.example.fixstreet

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.*
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth            // <-- NEW
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import com.google.firebase.storage.ktx.storage
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/**
 * SubmitActivity
 *
 * Lets the user create a new report with:
 * - Description, problem type (with "Other" option), severity (radio group).
 * - Current location (lat/lng) and reverse-geocoded address (Nominatim).
 * - Optional image from Camera or Gallery (Android Photo Picker).
 *
 * Flow:
 * 1) User selects/gets current location (asks for ACCESS_FINE_LOCATION at runtime).
 * 2) Optionally attaches a photo (camera or gallery).
 * 3) Submits → uploads image to Firebase Storage (if present), then writes a doc in Firestore.
 * 4) On success, posts a local notification (Android 13+ runtime permission handled).
 */
class SubmitActivity : AppCompatActivity() {

    // UI: image preview and camera overlay icon
    private lateinit var uploadImageView: ImageView
    private lateinit var cameraIcon: ImageView

    // Location services
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var currentLatitude: Double? = null
    private var currentLongitude: Double? = null
    private var currentAddress: String? = null   // NEW: store reverse-geocoded address

    // Image state
    private var selectedImageUri: Uri? = null
    private var photoUri: Uri? = null
    private lateinit var cameraImageFile: File

    // Request codes
    private val requestLocationPermission = 1001

    // Firebase
    private val firestore = Firebase.firestore
    private val storage = Firebase.storage

    // ---------- Notification permission (Android 13+) ----------
    // Temporarily store the reportId while asking for POST_NOTIFICATIONS permission
    private var pendingReportId: String? = null

    // Result launcher for notifications runtime permission (Tiramisu+)
    private val requestNotificationsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val id = pendingReportId
            pendingReportId = null
            if (granted && id != null) {
                Notifications.notifyReportCreated(this, id)
            }
            Toast.makeText(this, "Η αναφορά υποβλήθηκε!", Toast.LENGTH_SHORT).show()
            finish()
        }
    // -----------------------------------------------------------

    // Result launcher for taking a photo into the provided Uri
    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        if (success) {
            selectedImageUri = photoUri
            val inputStream = contentResolver.openInputStream(photoUri!!)
            val bitmap = BitmapFactory.decodeStream(inputStream)
            uploadImageView.setImageBitmap(bitmap)
            cameraIcon.visibility = ImageView.GONE
        } else {
            Toast.makeText(this, "Η φωτογράφιση ακυρώθηκε", Toast.LENGTH_SHORT).show()
        }
    }

    // Android Photo Picker (images only)
    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedImageUri = uri
            uploadImageView.setImageURI(uri)
            cameraIcon.visibility = ImageView.GONE
        } else {
            Toast.makeText(this, "Δεν επιλέχθηκε εικόνα", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_submit)

        // ----- View + services bindings -----
        uploadImageView = findViewById(R.id.uploadImageView)
        cameraIcon = findViewById(R.id.cameraIcon)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        val locationButton = findViewById<Button>(R.id.useLocationButton)
        val submitButton = findViewById<Button>(R.id.submitReportButton)
        val descriptionEditText = findViewById<EditText>(R.id.descriptionEditText)
        val problemTypeText = findViewById<AutoCompleteTextView>(R.id.problemTypeAutoComplete)
        val otherTypeEditText = findViewById<EditText>(R.id.otherTypeEditText)

        val problemTypes = resources.getStringArray(R.array.problem_types)
        val rgSeverity = findViewById<RadioGroup>(R.id.rgSeverity)

        // Dropdown adapter for problem types
        val adapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, problemTypes)
        problemTypeText.setAdapter(adapter)

        // Show dropdown on click and toggle "Other" custom input visibility
        problemTypeText.setOnClickListener { problemTypeText.showDropDown() }
        problemTypeText.setOnItemClickListener { _, _, position, _ ->
            val selectedItem = problemTypes[position]
            otherTypeEditText.visibility =
                if (selectedItem == "Άλλο") EditText.VISIBLE else EditText.GONE
        }

        // Back arrow
        val back = findViewById<ImageButton>(R.id.backIcon)
        back.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        // Choose image → camera or gallery
        uploadImageView.setOnClickListener {
            val options = arrayOf("Φωτογράφιση", "Επιλογή από Συλλογή")
            AlertDialog.Builder(this)
                .setTitle("Επιλογή εικόνας")
                .setItems(options) { _, which ->
                    when (which) {
                        0 -> openCamera()
                        1 -> openGallery()
                    }
                }
                .show()
        }

        // Get location (requests runtime permission if needed)
        locationButton.setOnClickListener { getCurrentLocation() }

        // Submit new report
        submitButton.setOnClickListener {
            val description = descriptionEditText.text.toString()
            val problemTypeRaw = problemTypeText.text.toString()
            val problemType =
                if (problemTypeRaw == "Άλλο" && otherTypeEditText.text.isNotBlank())
                    otherTypeEditText.text.toString()
                else
                    problemTypeRaw

            val severity = when (rgSeverity.checkedRadioButtonId) {
                R.id.rbLow -> "low"
                R.id.rbMedium -> "medium"
                R.id.rbHigh -> "high"
                else -> "low"
            }

            // Basic validations: description/problem type + location presence
            if (description.isBlank() || problemType.isBlank()) {
                Toast.makeText(this, "Συμπλήρωσε όλα τα πεδία", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (currentLatitude == null || currentLongitude == null) {
                Toast.makeText(this, "Πρώτα πάρε τοποθεσία", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Callback after image upload (or directly if no image)
            val afterImage: (String?) -> Unit = { imageUrl ->
                uploadReportToFirestore(description, problemType, imageUrl, severity)
            }

            // Upload image if selected; otherwise continue without image
            if (selectedImageUri != null) {
                uploadImageToFirebase(selectedImageUri!!, afterImage)
            } else {
                afterImage(null)
            }
        }

        // Quick nav back to Main via logo/title
        val logoImage = findViewById<ImageView>(R.id.logoImage)
        val appTitle = findViewById<TextView>(R.id.appTitle)
        val goToMainIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        logoImage.setOnClickListener { startActivity(goToMainIntent) }
        appTitle.setOnClickListener { startActivity(goToMainIntent) }
    }

    /**
     * Launches the camera to capture a photo into a FileProvider Uri, requesting CAMERA permission if necessary.
     */
    private fun openCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 1002)
            return
        }
        cameraImageFile = createImageFile()
        photoUri = FileProvider.getUriForFile(
            this,
            "com.example.fixstreet.fileprovider",
            cameraImageFile
        )
        cameraLauncher.launch(photoUri!!)
    }

    /**
     * Opens the Android Photo Picker (images only).
     */
    private fun openGallery() {
        galleryLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    /**
     * Creates a temporary image file in the app's cache directory.
     */
    private fun createImageFile(): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val imageFileName = "JPEG_${timeStamp}_"
        val storageDir = cacheDir
        return File.createTempFile(imageFileName, ".jpg", storageDir)
    }

    /**
     * Step 1: Get last known location and trigger reverse geocoding to display a readable address.
     * Requests ACCESS_FINE_LOCATION permission if not granted yet.
     */
    private fun getCurrentLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION),
                requestLocationPermission
            )
        } else {
            fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
                if (location != null) {
                    currentLatitude = location.latitude
                    currentLongitude = location.longitude

                    // Reverse geocode to human-friendly address (Nominatim)
                    fetchAddress(location.latitude, location.longitude) { addr ->
                        currentAddress = addr
                        if (addr != null) {
                            Toast.makeText(this, "Τοποθεσία ορίστηκε: $addr", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(this, "Τοποθεσία ορίστηκε (διεύθυνση μη διαθέσιμη)", Toast.LENGTH_LONG).show()
                        }
                    }
                } else {
                    Toast.makeText(this, "Δεν βρέθηκε τοποθεσία", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /**
     * Reverse geocoding via Nominatim (OpenStreetMap).
     * Performs network call on a background thread and posts result back on UI thread.
     */
    private fun fetchAddress(lat: Double, lng: Double, onResult: (String?) -> Unit) {
        Thread {
            var result: String? = null
            try {
                val url = java.net.URL(
                    "https://nominatim.openstreetmap.org/reverse?format=json&lat=$lat&lon=$lng&zoom=18&addressdetails=1"
                )
                val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "FixStreet/1.0 (contact: your-email@example.com)")
                }
                if (conn.responseCode == 200) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = org.json.JSONTokener(text).nextValue() as org.json.JSONObject
                    result = formatAddress3(json) ?: json.optString("display_name").takeIf { it.isNotBlank() }
                }
                conn.disconnect()
            } catch (_: Exception) { /* ignore network/JSON errors */ }
            runOnUiThread { onResult(result) }
        }.start()
    }

    /**
     * Formats a Nominatim response into: "Street No, City/Municipality, Country".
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
     * Uploads the selected image to Firebase Storage and returns its download URL.
     */
    private fun uploadImageToFirebase(uri: Uri, onSuccess: (String?) -> Unit) {
        val imageRef = storage.reference.child("reports/${UUID.randomUUID()}.jpg")
        val uploadTask = imageRef.putFile(uri)
        uploadTask.continueWithTask { task ->
            if (!task.isSuccessful) throw task.exception!!
            imageRef.downloadUrl
        }.addOnCompleteListener { task ->
            if (task.isSuccessful) onSuccess(task.result.toString())
            else Toast.makeText(this, "Αποτυχία ανέβασματος εικόνας", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Step 2: Create the Firestore document including lat/lng and address,
     * notify user, and attach the current userId to the report.
     */
    private fun uploadReportToFirestore(
        description: String,
        problemType: String,
        imageUrl: String?,
        severity: String
    ) {
        // Ensure the user is authenticated before submitting
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            Toast.makeText(this, "Πρέπει να είσαι συνδεδεμένος", Toast.LENGTH_SHORT).show()
            return
        }

        // Build report payload
        val report = hashMapOf(
            "description" to description,
            "problemType" to problemType,
            "latitude" to (currentLatitude ?: 0.0),
            "longitude" to (currentLongitude ?: 0.0),
            "address" to (currentAddress ?: ""),
            "imageUrl" to (imageUrl ?: ""),
            "timestamp" to System.currentTimeMillis(),
            "severity" to severity,
            "userId" to uid                                  // <-- NEW: owner id
        )

        // Write to Firestore
        firestore.collection("reports")
            .add(report)
            .addOnSuccessListener { doc ->
                onReportSavedSuccessfully(doc.id)
            }
            .addOnFailureListener {
                Toast.makeText(this, "Αποτυχία αποθήκευσης", Toast.LENGTH_SHORT).show()
            }
    }

    /**
     * Posts a local notification for the created report.
     * On Android 13+, requests POST_NOTIFICATIONS first if not yet granted.
     * Finishes the screen afterward.
     */
    private fun onReportSavedSuccessfully(reportId: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pendingReportId = reportId
            requestNotificationsPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            Notifications.notifyReportCreated(this, reportId)
            Toast.makeText(this, "Η αναφορά υποβλήθηκε!", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    /**
     * Runtime permission callback for location (and camera).
     * If granted, resumes the original action (getCurrentLocation or openCamera).
     */
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestLocationPermission &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            getCurrentLocation()
        } else if (requestCode == 1002) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                openCamera()
            } else {
                Toast.makeText(this, "Δεν δόθηκε άδεια κάμερας", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
