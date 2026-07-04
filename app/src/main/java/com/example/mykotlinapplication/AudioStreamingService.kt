package com.example.mykotlinapplication

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import okhttp3.*
import okio.ByteString
import java.util.concurrent.atomic.AtomicBoolean

class AudioStreamingService : Service() {

    private lateinit var webSocket: WebSocket
    private val isWsConnected = AtomicBoolean(false)
    private val isRecording = AtomicBoolean(false)
    private var audioRecorder: AudioRecord? = null
    private var recordingThread: Thread? = null
    private lateinit var audioManager: AudioManager

    companion object {
        private const val TAG = "AudioStreamingService"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "audio_streaming_channel"
        private const val SAMPLE_RATE = 16000
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        createNotificationChannel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID, buildNotification(),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, buildNotification())
        }
        Log.d(TAG, "Service created and running as foreground")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!::webSocket.isInitialized) {
            initWebSocket()
        }
        if (!isRecording.get()) {
            startRecording()
        }
        return START_STICKY
    }

    private fun initWebSocket() {
        val client = OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()

        val request = Request.Builder()
            .url("wss://wet-steaks-hunt.loca.lt")
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                isWsConnected.set(true)
                Log.d(TAG, "✅ WebSocket connected")
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                Log.d(TAG, "Received text: $text")
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                Log.d(TAG, "Received binary: ${bytes.size} bytes")
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                isWsConnected.set(false)
                Log.d(TAG, "WebSocket closing: code=$code, reason=$reason")
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isWsConnected.set(false)
                Log.d(TAG, "WebSocket closed: code=$code, reason=$reason")
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isWsConnected.set(false)
                Log.e(TAG, "❌ WebSocket failure", t)
            }
        })
    }

    private fun startRecording() {
        if (ContextCompat.checkSelfPermission(
                this, Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.e(TAG, "RECORD_AUDIO permission not granted")
            stopSelf()
            return
        }

        // ── Force speakerphone so both sides leak into mic ──
        audioManager.mode = AudioManager.MODE_IN_CALL
        audioManager.isSpeakerphoneOn = true
        Log.d(TAG, "Speakerphone ON")

        val bufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        if (bufferSize == AudioRecord.ERROR_BAD_VALUE || bufferSize == AudioRecord.ERROR) {
            Log.e(TAG, "Invalid buffer size")
            return
        }

        audioRecorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,  // best for capturing both sides via speaker
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize * 2
        )

        if (audioRecorder?.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord failed to initialize")
            audioRecorder?.release()
            audioRecorder = null
            return
        }

        val buffer = ByteArray(bufferSize)
        audioRecorder?.startRecording()
        isRecording.set(true)

        Log.d(TAG, "Recording started - Buffer size: $bufferSize")

        recordingThread = Thread {
            while (isRecording.get()) {
                val read = audioRecorder?.read(buffer, 0, buffer.size) ?: -1
                when {
                    read > 0 -> {
                        if (isWsConnected.get()) {
                            val audioChunk = buffer.copyOf(read)
                            webSocket.send(ByteString.of(*audioChunk))
                            Log.d(TAG, "Sent audio chunk: $read bytes")
                        }
                    }
                    read == 0 -> {
                        if (isWsConnected.get()) {
                            webSocket.send(ByteString.of(0, 0))
                        }
                    }
                    read < 0 -> {
                        Log.e(TAG, "AudioRecord read error: $read")
                        isRecording.set(false)
                    }
                }
            }
            Log.d(TAG, "Recording thread exited")
        }.apply {
            name = "AudioRecorderThread"
            start()
        }
    }

    private fun stopRecording() {
        isRecording.set(false)

        recordingThread?.let {
            try {
                it.join(1000)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        recordingThread = null

        audioRecorder?.apply {
            if (state == AudioRecord.STATE_INITIALIZED) {
                stop()
            }
            release()
        }
        audioRecorder = null

        // ── Reset audio back to normal after call ──
        audioManager.isSpeakerphoneOn = false
        audioManager.mode = AudioManager.MODE_NORMAL
        Log.d(TAG, "Speakerphone OFF - audio reset to normal")

        Log.d(TAG, "Recording stopped and resources released")
    }

    override fun onDestroy() {
        stopRecording()
        if (::webSocket.isInitialized) {
            webSocket.close(1000, "Service stopped")
        }
        Log.d(TAG, "Service destroyed")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Audio Streaming Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Streaming microphone audio in background"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Live Audio Streaming")
            .setContentText("Streaming microphone to server...")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }
}