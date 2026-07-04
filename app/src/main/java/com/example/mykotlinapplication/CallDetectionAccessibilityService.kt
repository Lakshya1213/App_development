package com.example.mykotlinapplication

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat

class CallDetectionAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "CallDetectionService"
        var isCallActive = false
    }

    private lateinit var telephonyManager: TelephonyManager
    private lateinit var phoneStateListener: PhoneStateListener
    private var isListenerRegistered = false

    override fun onServiceConnected() {
        super.onServiceConnected()

        val info = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            notificationTimeout = 100
        }
        serviceInfo = info

        telephonyManager = getSystemService(TELEPHONY_SERVICE) as TelephonyManager

        phoneStateListener = object : PhoneStateListener() {
            @Deprecated("Deprecated in Java")
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                when (state) {
                    TelephonyManager.CALL_STATE_OFFHOOK -> {
                        // Call is active
                        if (!isCallActive) {
                            isCallActive = true
                            Log.d(TAG, "✅ Call started - starting stream")
                            startAudioStreaming()
                        }
                    }
                    TelephonyManager.CALL_STATE_IDLE -> {
                        // Call ended
                        if (isCallActive) {
                            isCallActive = false
                            Log.d(TAG, "🔴 Call ended - stopping stream")
                            stopAudioStreaming()
                        }
                    }
                    TelephonyManager.CALL_STATE_RINGING -> {
                        Log.d(TAG, "📞 Phone ringing")
                    }
                }
            }
        }

        registerPhoneStateListener()
        Log.d(TAG, "Accessibility Service Connected")
    }

    private fun registerPhoneStateListener() {
        if (isListenerRegistered) return
        val hasPermission = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.READ_PHONE_STATE
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            try {
                @Suppress("DEPRECATION")
                telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE)
                isListenerRegistered = true
                Log.d(TAG, "TelephonyListener registered successfully")
            } catch (e: SecurityException) {
                Log.e(TAG, "Failed to listen to call state due to security exception", e)
            }
        } else {
            Log.w(TAG, "READ_PHONE_STATE permission not granted yet. Listener will be registered when permission is granted.")
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Try to register the phone state listener if it hasn't been registered yet
        if (!isListenerRegistered) {
            registerPhoneStateListener()
        }
    }

    override fun onInterrupt() {
        Log.d(TAG, "Accessibility Service Interrupted")
        if (isCallActive) {
            isCallActive = false
            stopAudioStreaming()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isListenerRegistered) {
            @Suppress("DEPRECATION")
            telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE)
            isListenerRegistered = false
        }
        if (isCallActive) {
            isCallActive = false
            stopAudioStreaming()
        }
        Log.d(TAG, "Service destroyed")
    }

    private fun startAudioStreaming() {
        val intent = Intent(this, AudioStreamingService::class.java).apply {
            putExtra("source", "call")
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopAudioStreaming() {
        stopService(Intent(this, AudioStreamingService::class.java))
    }
}