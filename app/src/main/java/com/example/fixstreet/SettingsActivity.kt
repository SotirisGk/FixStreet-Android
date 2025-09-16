package com.example.fixstreet

import android.os.Bundle
import android.widget.Button
import android.widget.ImageButton
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.launch

/**
 * SettingsActivity
 *
 * Responsibilities:
 * - Theme selection (System / Light / Dark) using ThemeManager.
 * - (Optional) Default report severity selection (if the layout contains the RadioGroup).
 * - Basic account actions: change display name, change password, logout.
 *
 * Notes:
 * - Some controls (e.g., rgSeverity) may be absent depending on the active layout.
 * - Theme changes are applied immediately and persisted by ThemeManager.
 * - UserPrefs is used to persist user-level preferences (e.g., default severity, username).
 */
class SettingsActivity : AppCompatActivity() {

    // Theme selection radio group (required in layout)
    private lateinit var rgTheme: RadioGroup
    // Optional: may be missing from layout; guarded with null checks
    private var rgSeverity: RadioGroup? = null
    // Firebase Auth helper
    private val auth by lazy { FirebaseAuth.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        // Back button in header (if present)
        findViewById<ImageButton?>(R.id.backIcon)?.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        // --- Theme radios ---
        rgTheme = findViewById(R.id.rgTheme)

        val rbSys   = findViewById<RadioButton>(R.id.rbThemeSystem)
        val rbLight = findViewById<RadioButton>(R.id.rbThemeLight)
        val rbDark  = findViewById<RadioButton>(R.id.rbThemeDark)

        // Initialize selection based on saved preference
        when (ThemeManager.getSaved(this)) {
            "light" -> rbLight.isChecked = true
            "dark"  -> rbDark.isChecked = true
            else    -> rbSys.isChecked = true
        }

        // Apply and persist theme choice on change
        rgTheme.setOnCheckedChangeListener { _, checkedId ->
            val choice = when (checkedId) {
                R.id.rbThemeLight -> "light"
                R.id.rbThemeDark  -> "dark"
                else              -> "system"
            }
            ThemeManager.saveAndApply(this, choice)
        }

        // (Optional) prefill default severity from UserPrefs if the group exists in layout
        lifecycleScope.launch {
            try {
                rgSeverity?.let { g ->
                    when (UserPrefs.getDefaultSeverityOnce(this@SettingsActivity)) {
                        "medium" -> g.check(R.id.rbMedium)
                        "high"   -> g.check(R.id.rbHigh)
                        else     -> g.check(R.id.rbLow)
                    }
                }
            } catch (_: Exception) { /* ok if UserPrefs not available */ }
        }

        // Save button: currently persists only default severity (theme is already saved on change)
        findViewById<Button>(R.id.btnSave).setOnClickListener {
            lifecycleScope.launch {
                try {
                    rgSeverity?.let { g ->
                        val sev = when (g.checkedRadioButtonId) {
                            R.id.rbMedium -> "medium"
                            R.id.rbHigh   -> "high"
                            else          -> "low"
                        }
                        UserPrefs.setDefaultSeverity(this@SettingsActivity, sev)
                    }
                } catch (_: Exception) { /* ignore */ }

                Toast.makeText(this@SettingsActivity, "Αποθηκεύτηκαν οι ρυθμίσεις", Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        // -------- Account actions --------
        findViewById<Button>(R.id.btnChangeName).setOnClickListener { promptChangeName() }
        findViewById<Button>(R.id.btnChangePass).setOnClickListener { promptChangePassword() }
        findViewById<Button>(R.id.btnLogout).setOnClickListener {
            auth.signOut()
            // Navigate to Login and clear back stack
            startActivity(android.content.Intent(this, LoginActivity::class.java).apply {
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
            })
            finish()
        }
    }

    /**
     * Shows a simple dialog to update the Firebase user's display name.
     * Also persists the name in UserPrefs for local usage.
     */
    private fun promptChangeName() {
        val input = android.widget.EditText(this).apply { hint = "Νέο όνομα" }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Αλλαγή ονόματος")
            .setView(input)
            .setPositiveButton("OK") { d, _ ->
                val name = input.text.toString().trim()
                if (name.isBlank()) {
                    Toast.makeText(this, "Άκυρο όνομα", Toast.LENGTH_SHORT).show(); return@setPositiveButton
                }
                val user = auth.currentUser
                if (user == null) {
                    Toast.makeText(this, "Δεν υπάρχει χρήστης", Toast.LENGTH_SHORT).show(); return@setPositiveButton
                }
                val req = UserProfileChangeRequest.Builder().setDisplayName(name).build()
                user.updateProfile(req).addOnCompleteListener {
                    if (it.isSuccessful) {
                        // Persist in local prefs as well (optional)
                        lifecycleScope.launch { UserPrefs.setUsername(this@SettingsActivity, name) }
                        Toast.makeText(this, "Άλλαξε το όνομα", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Αποτυχία αλλαγής", Toast.LENGTH_SHORT).show()
                    }
                }
                d.dismiss()
            }
            .setNegativeButton("Άκυρο", null)
            .show()
    }

    /**
     * Prompts for current and new password, reauthenticates, and updates the password in Firebase.
     */
    private fun promptChangePassword() {
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(40, 20, 40, 0)
        }
        val etCurrent = android.widget.EditText(this).apply {
            hint = "Τρέχων κωδικός"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val etNew = android.widget.EditText(this).apply {
            hint = "Νέος κωδικός"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        container.addView(etCurrent); container.addView(etNew)

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Αλλαγή κωδικού")
            .setView(container)
            .setPositiveButton("Αλλαγή") { d, _ ->
                val user = auth.currentUser
                if (user?.email.isNullOrBlank()) {
                    Toast.makeText(this, "Δεν βρέθηκε email χρήστη", Toast.LENGTH_SHORT).show(); return@setPositiveButton
                }
                val email = user!!.email!!
                val cur = etCurrent.text.toString()
                val newp = etNew.text.toString()

                // Basic length check before reauth/update
                if (cur.length < 6 || newp.length < 6) {
                    Toast.makeText(this, "Κωδικός ≥ 6 χαρακτήρες", Toast.LENGTH_SHORT).show(); return@setPositiveButton
                }

                // Reauthenticate then update password
                val cred = EmailAuthProvider.getCredential(email, cur)
                user.reauthenticate(cred).addOnSuccessListener {
                    user.updatePassword(newp).addOnCompleteListener { t ->
                        if (t.isSuccessful) {
                            Toast.makeText(this, "Ο κωδικός ενημερώθηκε", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this, "Αποτυχία ενημέρωσης", Toast.LENGTH_SHORT).show()
                        }
                    }
                }.addOnFailureListener {
                    Toast.makeText(this, "Λάθος τρέχων κωδικός", Toast.LENGTH_SHORT).show()
                }
                d.dismiss()
            }
            .setNegativeButton("Άκυρο", null)
            .show()
    }
}
