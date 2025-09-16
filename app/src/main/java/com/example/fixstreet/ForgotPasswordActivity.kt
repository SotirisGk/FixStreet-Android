package com.example.fixstreet

import android.os.Bundle
import android.util.Patterns
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth
import android.content.Intent

/**
 * ForgotPasswordActivity
 *
 * Screen that lets the user request a password reset email via Firebase Authentication.
 * Flow:
 * 1) User enters email.
 * 2) We validate it's non-empty and matches an email pattern.
 * 3) Call FirebaseAuth.sendPasswordResetEmail(email).
 * 4) On success, inform user and navigate back to LoginActivity.
 *
 * Notes:
 * - This activity assumes network connectivity and Firebase properly initialized.
 * - Toast messages are in Greek to match the app's current UX language.
 */
class ForgotPasswordActivity : AppCompatActivity() {

    // Firebase Authentication instance (late-init since it's provided at runtime)
    private lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Inflate layout for the forgot password screen
        setContentView(R.layout.activity_forgot_password)

        // Obtain FirebaseAuth singleton
        auth = FirebaseAuth.getInstance()

        // View references
        val emailEditText = findViewById<EditText>(R.id.emailEditText)
        val resetButton = findViewById<Button>(R.id.resetButton)

        // Handle "Reset password" click
        resetButton.setOnClickListener {
            // Read and trim email input
            val email = emailEditText.text.toString().trim()

            // Basic empty check
            if (email.isEmpty()) {
                Toast.makeText(this, "Συμπλήρωσε το email σου", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Simple email pattern validation
            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                Toast.makeText(this, "Το email δεν είναι έγκυρο", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Trigger Firebase to send a password reset email to the given address
            auth.sendPasswordResetEmail(email)
                .addOnSuccessListener {
                    // Inform the user and navigate back to the login screen
                    Toast.makeText(this, "Στάλθηκε email επαναφοράς!", Toast.LENGTH_LONG).show()
                    startActivity(Intent(this, LoginActivity::class.java))
                    finish() // Close this screen so back won't return here
                }
                .addOnFailureListener { e ->
                    // Show error returned by Firebase (e.g., invalid user, network error)
                    Toast.makeText(this, "Αποτυχία: ${e.message}", Toast.LENGTH_LONG).show()
                }
        }
    }
}
