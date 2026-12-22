package com.nanu.chat.signalpoc.ui

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.nanu.chat.signalpoc.BuildConfig
import com.nanu.chat.signalpoc.NanuChatApp
import java.util.concurrent.Executors

/**
 * Sign-in screen. The server URL is editable so the same APK can point at the
 * local test server or the Oracle deployment.
 */
class LoginActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()

    private lateinit var serverField: EditText
    private lateinit var usernameField: EditText
    private lateinit var passwordField: EditText
    private lateinit var signInButton: Button
    private lateinit var statusView: TextView

    private val container by lazy { (application as NanuChatApp).container }

    // Production ships with a fixed server; never render the backend address.
    private val isProdFlavor = BuildConfig.FLAVOR == "prod"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Returning users go straight to the conversation; the session and
        // Signal keys are already persisted.
        if (container.userId() != 0L) {
            startActivity(Intent(this, ChatActivity::class.java))
            finish()
            return
        }

        setContentView(buildLayout())

        serverField.setText(container.api.baseUrl)
        signInButton.setOnClickListener { signIn() }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun signIn() {
        val server = serverField.text.toString().trim()
        val username = usernameField.text.toString().trim()
        val password = passwordField.text.toString()

        if (server.isEmpty() || username.isEmpty() || password.isEmpty()) {
            statusView.text = if (isProdFlavor) {
                "Enter username and password."
            } else {
                "Enter server, username and password."
            }
            return
        }

        signInButton.isEnabled = false
        statusView.text = "Signing in…"

        executor.execute {
            try {
                container.api.baseUrl = server
                statusView.post { statusView.text = "Signing in…" }

                val me = container.api.login(username, password, deviceId())
                container.saveSession(me.id, me.username)
                if (container.api.consumeSignalDeviceIdChange()) {
                    container.signal.resetAllSessions()
                }

                statusView.post { statusView.text = "Preparing end-to-end encryption…" }
                container.signal.ensureRegistered(container.api)

                runOnUiThread {
                    startActivity(Intent(this, ChatActivity::class.java))
                    finish()
                }
            } catch (e: Exception) {
                val message = e.message ?: e.javaClass.simpleName
                runOnUiThread {
                    statusView.text = "Sign-in failed: $message"
                    signInButton.isEnabled = true
                }
            }
        }
    }

    private fun deviceId(): String =
        Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown-device"

    private fun buildLayout(): View {
        val density = resources.displayMetrics.density

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(48), dp(24), dp(24))
        }

        val title = TextView(this).apply {
            text = "NanuChat"
            textSize = 28f
            gravity = Gravity.CENTER
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "End-to-end encrypted 1:1 messaging"
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(24))
        }
        root.addView(subtitle)

        serverField = EditText(this).apply {
            hint = "Server URL"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
        }
        if (!isProdFlavor) root.addView(serverField, fieldParams())

        usernameField = EditText(this).apply {
            hint = "Username"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        root.addView(usernameField, fieldParams())

        passwordField = EditText(this).apply {
            hint = "Password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        root.addView(passwordField, fieldParams())

        signInButton = Button(this).apply {
            text = "Sign in"
        }
        root.addView(signInButton, fieldParams())

        statusView = TextView(this).apply {
            text = if (isProdFlavor) {
                "Sign in to continue."
            } else {
                "Server defaults to the local test instance."
            }
            textSize = 13f
            setPadding(0, dp(16), 0, 0)
        }
        root.addView(statusView)

        val scroll = ScrollView(this)
        scroll.addView(root)
        return scroll
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun fieldParams() =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }
}
