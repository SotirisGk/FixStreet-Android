package com.example.fixstreet

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity

/**
 * WelcomeActivity
 *
 * Simple entry screen with two primary actions:
 * - "Login" → navigates to LoginActivity.
 * - "Create Account" → navigates to RegisterActivity.
 *
 * Notes:
 * - Calls finish() after navigation so the user can't return to the welcome screen via back.
 * - The layout is expected to contain buttons: R.id.loginButton and R.id.createAccountButton.
 */
class WelcomeActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_welcome)

        // View references
        val loginButton = findViewById<Button>(R.id.loginButton)
        val createAccountButton = findViewById<Button>(R.id.createAccountButton)

        // Navigate to Login screen and finish this activity
        loginButton.setOnClickListener {
            val intent = Intent(this, LoginActivity::class.java)
            startActivity(intent)
            finish()
        }

        // Navigate to Register screen and finish this activity
        createAccountButton.setOnClickListener {
            val intent = Intent(this, RegisterActivity::class.java)
            startActivity(intent)
            finish()
        }
    }
}
