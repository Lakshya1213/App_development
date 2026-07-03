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

        // ── Phone state listener — more reliable than accessibility events ──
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

        @Suppress("DEPRECATION")
        telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE)

        Log.d(TAG, "Accessibility Service Connected + PhoneStateListener registered")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // PhoneStateListener handles everything now
        // keeping this empty but required by the service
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
        @Suppress("DEPRECATION")
        telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE)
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