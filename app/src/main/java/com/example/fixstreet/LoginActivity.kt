package com.example.fixstreet

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth

/**
 * LoginActivity
 *
 * Handles email/password sign-in using Firebase Authentication.
 * Features:
 * - "Remember me" using SharedPreferences (stores email/password if enabled).
 * - Toggle password visibility with an eye icon.
 * - Links to ForgotPasswordActivity and RegisterActivity.
 *
 * Security note:
 * - Storing plain-text passwords in SharedPreferences is not secure.
 *   Consider storing only a token or using encrypted storage in production.
 */
class LoginActivity : AppCompatActivity() {

    // Firebase Authentication entry point
    private lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Inflate the login screen layout
        setContentView(R.layout.activity_login)

        // Firebase instance
        auth = FirebaseAuth.getInstance()

        // View references
        val emailEditText = findViewById<EditText>(R.id.emailEditText)
        val passwordEditText = findViewById<EditText>(R.id.passwordEditText)
        val loginButton = findViewById<Button>(R.id.loginSubmitButton)
        val signUpTextView = findViewById<TextView>(R.id.signUpTextView)
        val forgotPasswordText = findViewById<TextView>(R.id.forgotPasswordText)
        val rememberCheckBox = findViewById<CheckBox>(R.id.rememberCheckBox)
        val togglePasswordVisibility = findViewById<ImageButton>(R.id.togglePasswordVisibility)

        // Load saved credentials/preferences (if user previously chose "Remember me")
        val prefs = getSharedPreferences("FixStreetPrefs", MODE_PRIVATE)
        val savedEmail = prefs.getString("email", "")
        val savedPassword = prefs.getString("password", "")
        val rememberMeChecked = prefs.getBoolean("rememberMe", false)

        // Pre-fill UI with saved values
        emailEditText.setText(savedEmail)
        passwordEditText.setText(savedPassword)
        rememberCheckBox.isChecked = rememberMeChecked

        // Password visibility toggle (eye icon)
        var isPasswordVisible = false
        togglePasswordVisibility.setOnClickListener {
            isPasswordVisible = !isPasswordVisible
            // Switch input type between visible and password dots
            passwordEditText.inputType = if (isPasswordVisible)
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            else
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

            // Keep cursor at the end after changing input type
            passwordEditText.setSelection(passwordEditText.text.length)
        }

        // Handle "Login" button click
        loginButton.setOnClickListener {
            val email = emailEditText.text.toString().trim()
            val password = passwordEditText.text.toString().trim()

            // Basic input validation
            if (email.isEmpty() || password.isEmpty()) {
                Toast.makeText(this, "Συμπλήρωσε email και κωδικό", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Firebase sign-in with email/password
            auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener {
                    // Save or clear credentials based on "Remember me" checkbox
                    val prefs = getSharedPreferences("FixStreetPrefs", MODE_PRIVATE)
                    val editor = prefs.edit()
                    if (rememberCheckBox.isChecked) {
                        editor.putString("email", email)
                        editor.putString("password", password) // Plain-text; see security note above
                        editor.putBoolean("rememberMe", true)
                    } else {
                        editor.clear()
                    }
                    editor.apply()

                    // Navigate to the main screen after successful login
                    Toast.makeText(this, "Σύνδεση επιτυχής!", Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this, MainActivity::class.java))
                    finish() // Close LoginActivity to prevent returning on back press
                }
                .addOnFailureListener { e ->
                    // Show error (e.g., wrong credentials, network issues, disabled user, etc.)
                    Toast.makeText(this, "Σφάλμα σύνδεσης: ${e.message}", Toast.LENGTH_LONG).show()
                }
        }

        // Navigate to "Forgot Password" screen
        forgotPasswordText.setOnClickListener {
            startActivity(Intent(this, ForgotPasswordActivity::class.java))
        }

        // Navigate to "Register" screen (and close Login so back won't return here)
        signUpTextView.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
            finish()
        }
    }
}
