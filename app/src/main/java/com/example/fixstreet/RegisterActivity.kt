package com.example.fixstreet

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

/**
 * RegisterActivity
 *
 * Handles user sign-up with Firebase Authentication and stores a basic user profile
 * in Firestore under "users/{uid}".
 *
 * Features:
 * - Live username validation with inline requirements.
 * - Live password validation with inline requirements.
 * - Password visibility toggle.
 * - Terms & conditions checkbox enforcement.
 *
 * Notes:
 * - Toast strings are in Greek to match the app's current language.
 * - This example stores only basic profile fields; extend as needed.
 */
class RegisterActivity : AppCompatActivity() {

    // Firebase APIs
    private lateinit var auth: FirebaseAuth
    private lateinit var firestore: FirebaseFirestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)

        // Initialize Firebase instances
        auth = FirebaseAuth.getInstance()
        firestore = FirebaseFirestore.getInstance()

        // ----- View references -----
        val fullNameEditText = findViewById<EditText>(R.id.fullNameEditText)
        val usernameEditText = findViewById<EditText>(R.id.usernameEditText)
        val emailEditText = findViewById<EditText>(R.id.emailEditText)
        val passwordEditText = findViewById<EditText>(R.id.passwordEditText)
        val togglePasswordVisibility = findViewById<ImageButton>(R.id.togglePasswordVisibility)
        val createAccountButton = findViewById<Button>(R.id.createAccountButton)
        val termsCheckbox = findViewById<CheckBox>(R.id.termsCheckBox)
        val loginRedirectTextView = findViewById<TextView>(R.id.loginRedirectTextView)

        // Password requirement section (shown/hidden based on focus)
        val passwordRequirementsLayout = findViewById<LinearLayout>(R.id.passwordRequirementsLayout)
        val lengthRequirementText = findViewById<TextView>(R.id.lengthRequirementText)
        val uppercaseRequirementText = findViewById<TextView>(R.id.uppercaseRequirementText)
        val numberRequirementText = findViewById<TextView>(R.id.numberRequirementText)
        val specialCharRequirementText = findViewById<TextView>(R.id.specialCharRequirementText)

        // Show/hide password requirement hints when password field gains/loses focus
        passwordEditText.setOnFocusChangeListener { _, hasFocus ->
            passwordRequirementsLayout.visibility = if (hasFocus) LinearLayout.VISIBLE else LinearLayout.GONE
        }

        // Username requirement section (shown/hidden based on focus)
        val usernameRequirementsLayout = findViewById<LinearLayout>(R.id.usernameRequirementsLayout)
        val usernameLengthRequirement = findViewById<TextView>(R.id.usernameLengthRequirement)
        val usernameValidCharsRequirement = findViewById<TextView>(R.id.usernameValidCharsRequirement)
        val usernameNoDoubleSpecialsRequirement = findViewById<TextView>(R.id.usernameNoDoubleSpecialsRequirement)

        // Show/hide username requirement hints when username field gains/loses focus
        usernameEditText.setOnFocusChangeListener { _, hasFocus ->
            usernameRequirementsLayout.visibility = if (hasFocus) LinearLayout.VISIBLE else LinearLayout.GONE
        }

        // ----- Password visibility toggle -----
        var isPasswordVisible = false
        togglePasswordVisibility.setOnClickListener {
            isPasswordVisible = !isPasswordVisible
            passwordEditText.inputType = if (isPasswordVisible)
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            else
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

            // Keep cursor at end after toggling input type
            passwordEditText.setSelection(passwordEditText.text.length)
        }

        // ----- Live validation: username -----
        usernameEditText.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val input = s.toString()

                // Basic username checks
                val isLengthValid = input.length in 4..20
                val isValidChars = input.matches(Regex("^[a-zA-Z0-9._-]*$"))
                val isNoDoubleSpecials = input.matches(
                    Regex("^(?!.*[._-]{2})[a-zA-Z0-9]+([._-]?[a-zA-Z0-9]+)*$")
                )

                // Update visible requirement hints
                updateRequirement(usernameLengthRequirement, isLengthValid, "4-20 χαρακτήρες")
                updateRequirement(usernameValidCharsRequirement, isValidChars, "Επιτρεπόμενοι χαρακτήρες: γράμματα, αριθμοί, τελεία, παύλα, _")
                updateRequirement(usernameNoDoubleSpecialsRequirement, isNoDoubleSpecials, "Όχι διπλοί ειδικοί χαρακτήρες ή στην αρχή/τέλος")
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) { /* no-op */ }
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { /* no-op */ }
        })

        // ----- Live validation: password -----
        passwordEditText.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val password = s.toString()
                // Update requirement hints as user types
                updateRequirement(lengthRequirementText, password.length >= 8, "Τουλάχιστον 8 χαρακτήρες")
                updateRequirement(uppercaseRequirementText, password.any { it.isUpperCase() }, "Ένα κεφαλαίο γράμμα")
                updateRequirement(numberRequirementText, password.any { it.isDigit() }, "Έναν αριθμό")
                updateRequirement(
                    specialCharRequirementText,
                    password.any { "!@#\$%^&*()_+[]{}:;,.<>?/\\|".contains(it) },
                    "Έναν ειδικό χαρακτήρα (π.χ. @, #, $, !)"
                )
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) { /* no-op */ }
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { /* no-op */ }
        })

        // ----- Sign up flow -----
        createAccountButton.setOnClickListener {
            val name = fullNameEditText.text.toString().trim()
            val email = emailEditText.text.toString().trim()
            val password = passwordEditText.text.toString().trim()
            val username = usernameEditText.text.toString().trim()

            // Required fields check
            if (name.isEmpty() || email.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Συμπλήρωσε όλα τα πεδία", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Terms acceptance check
            if (!termsCheckbox.isChecked) {
                Toast.makeText(this, "Πρέπει να αποδεχτείς τους όρους", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Full name validation (letters and space only; supports Unicode letters)
            if (!name.matches(Regex("^[\\p{L} ]+\$"))) {
                Toast.makeText(this, "Το όνομα πρέπει να περιέχει μόνο γράμματα", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Username validation (length, allowed chars, no leading/trailing/successive specials)
            if (!username.matches(Regex("^(?=.{4,20}$)(?!.*[._-]{2})[a-zA-Z0-9]+([._-]?[a-zA-Z0-9]+)*$"))) {
                Toast.makeText(
                    this,
                    "Το username πρέπει να:\n• έχει 4-20 χαρακτήρες\n• περιέχει μόνο γράμματα, αριθμούς, τελείες, παύλες ή κάτω παύλες\n• μην ξεκινά/τελειώνει με ειδικό χαρακτήρα\n• μην περιέχει δύο ειδικούς συνεχόμενα",
                    Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            // Email validation
            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                Toast.makeText(this, "Μη έγκυρη διεύθυνση email", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Password validation (min length, uppercase, digit, special character)
            if (!password.matches(Regex("^(?=.*[A-Z])(?=.*\\d)(?=.*[!@#\$%^&*()_+\\[\\]{}:;,.<>?/\\\\|]).{8,}\$"))) {
                Toast.makeText(
                    this,
                    "Ο κωδικός πρέπει να έχει:\n• τουλάχιστον 8 χαρακτήρες\n• ένα κεφαλαίο γράμμα\n• έναν αριθμό\n• έναν ειδικό χαρακτήρα",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }

            // --- Create user in Firebase Auth and store profile in Firestore ---
            auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener { result ->
                    val uid = result.user?.uid ?: return@addOnSuccessListener

                    // Build a simple user profile document
                    val user = hashMapOf(
                        "fullName" to name,
                        "username" to username,
                        "email" to email,
                        "timestamp" to System.currentTimeMillis()
                    )

                    // Save profile under users/{uid}
                    firestore.collection("users").document(uid).set(user)
                        .addOnSuccessListener {
                            Toast.makeText(this, "Επιτυχής εγγραφή!", Toast.LENGTH_SHORT).show()
                            startActivity(Intent(this, MainActivity::class.java))
                            finish() // Close register screen
                        }
                        .addOnFailureListener { e ->
                            Toast.makeText(this, "Σφάλμα αποθήκευσης: ${e.message}", Toast.LENGTH_LONG).show()
                        }

                }
                .addOnFailureListener { e ->
                    // Display any Firebase Auth error (e.g., email in use, weak password, etc.)
                    Toast.makeText(this, "Σφάλμα εγγραφής: ${e.message}", Toast.LENGTH_LONG).show()
                }
        }

        // Navigate to login screen
        loginRedirectTextView.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }

    /**
     * Visually updates a requirement line with a check or cross icon and a color.
     * @param textView The TextView representing the requirement line.
     * @param conditionMet Whether the requirement is currently satisfied.
     * @param baseText The base message to show after the icon.
     */
    @SuppressLint("SetTextI18n")
    private fun updateRequirement(textView: TextView, conditionMet: Boolean, baseText: String) {
        if (conditionMet) {
            textView.text = "✅ $baseText"
            textView.setTextColor(Color.parseColor("#4CAF50"))
        } else {
            textView.text = "❌ $baseText"
            textView.setTextColor(Color.parseColor("#666666"))
        }
    }
}
