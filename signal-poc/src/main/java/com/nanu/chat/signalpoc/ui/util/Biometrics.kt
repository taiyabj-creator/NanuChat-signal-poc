package com.nanu.chat.signalpoc.ui.util

import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Thin wrapper around [BiometricPrompt] and the system keyguard for WhatsApp's
 * "Lock chat" gate.
 *
 * Enrolled biometrics use [BiometricPrompt]. When no biometric is enrolled (or
 * the user chooses the password option), callers launch the device-credential
 * intent from [deviceCredentialIntent] themselves and handle its activity
 * result. Calling KeyguardManager directly avoids BiometricPrompt's
 * device-credential fallback, whose callback can report ERROR_USER_CANCELED
 * before the PIN screen has even been submitted on Android 10.
 */
object BiometricAuth {

    /** True when fingerprint or face authentication is enrolled. */
    fun hasBiometric(context: Context): Boolean =
        BiometricManager.from(context)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS

    /** True when the device has a PIN, pattern, or password configured. */
    fun isDeviceSecure(context: Context): Boolean {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return keyguard?.isDeviceSecure == true
    }

    /** Intent that shows the system PIN/pattern/password screen, if available. */
    fun deviceCredentialIntent(
        context: Context,
        title: String,
        subtitle: String
    ): Intent? {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            ?: return null
        return keyguard.createConfirmDeviceCredentialIntent(title, subtitle)
    }

    /**
     * Shows the biometric prompt. [onSuccess] runs on the main thread only after
     * a successful authentication, [onNegative] when the user asks to use the
     * device credential instead, and [onCancel] for every other dismissal
     * (back press, lockout, terminal error).
     */
    fun authenticateBiometric(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeText: String,
        onSuccess: () -> Unit,
        onNegative: () -> Unit,
        onCancel: () -> Unit
    ) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult
                ) {
                    Log.d("NanuLock", "auth succeeded")
                    onSuccess()
                }

                override fun onAuthenticationFailed() {
                    Log.d("NanuLock", "auth failed (retryable)")
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    Log.d("NanuLock", "auth error code=$errorCode msg=$errString")
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                        onNegative()
                    } else {
                        onCancel()
                    }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .setNegativeButtonText(negativeText)
            .setConfirmationRequired(false)
            .build()
        prompt.authenticate(info)
    }

    /** Walks the context wrapper chain to the hosting activity, if any. */
    fun activityOf(context: Context): FragmentActivity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is FragmentActivity) return current
            current = current.baseContext
        }
        return current as? FragmentActivity
    }
}
