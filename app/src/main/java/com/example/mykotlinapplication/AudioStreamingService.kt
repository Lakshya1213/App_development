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
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import okhttp3.*
import okio.ByteString
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class AudioStreamingService : Service(), TextToSpeech.OnInitListener {

    private lateinit var webSocket: WebSocket
    private val isWsConnected = AtomicBoolean(false)
    private val isRecording = AtomicBoolean(false)
    private var audioRecorder: AudioRecord? = null
    private var recordingThread: Thread? = null
    private lateinit var audioManager: AudioManager
    private var tts: TextToSpeech? = null
    private var isCallMode = false
    private lateinit var okHttpClient: OkHttpClient

    companion object {
        private const val TAG = "AudioStreamingService"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "audio_streaming_channel"
        private const val SAMPLE_RATE = 16000
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        
        // Share OkHttpClient connection pool to avoid garbage collection and instantiation overhead
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
            .build()
        
        // Initialize Text-to-Speech
        tts = TextToSpeech(this, this)
        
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
        isCallMode = intent?.getStringExtra("source") == "call"
        val serverUrl = intent?.getStringExtra("serverUrl") ?: "ws://10.0.2.2:8765"
        Log.d(TAG, "onStartCommand - isCallMode: $isCallMode, serverUrl: $serverUrl")
        if (!::webSocket.isInitialized || !isWsConnected.get()) {
            initWebSocket(serverUrl)
        }
        if (!isRecording.get()) {
            startRecording()
        }
        return START_STICKY
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale.US)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.e(TAG, "TTS Language is not supported on this device")
            } else {
                Log.d(TAG, "TTS engine initialized successfully")
            }
        } else {
            Log.e(TAG, "Failed to initialize TTS engine")
        }
    }

    private fun speakText(text: String) {
        if (TranscriptionState.ttsEnabled.value) {
            Log.d(TAG, "Speaking translation: $text")
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "TranslationTTS")
        }
    }

    private fun initWebSocket(serverUrl: String) {
        val request = Request.Builder()
            .url(serverUrl)
            .build()

        webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                isWsConnected.set(true)
                TranscriptionState.isConnected.value = true
                Log.d(TAG, "✅ WebSocket connected")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                Log.d(TAG, "Received text: $text")
                try {
                    // Expecting JSON: {"original": "...", "translated": "..."}
                    val json = JSONObject(text)
                    val original = json.optString("original", "")
                    val translated = json.optString("translated", "")
                    
                    TranscriptionState.addTranscription(original, translated)
                    
                    // Speak the translated text if TTS toggle is checked
                    if (translated.isNotEmpty()) {
                        speakText(translated)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Received non-JSON message, fallback to plain text: $text")
                    TranscriptionState.addTranscription(text, text)
                    speakText(text)
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                Log.d(TAG, "Received binary: ${bytes.size} bytes")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                isWsConnected.set(false)
                TranscriptionState.isConnected.value = false
                Log.d(TAG, "WebSocket closing: code=$code, reason=$reason")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isWsConnected.set(false)
                TranscriptionState.isConnected.value = false
                Log.d(TAG, "WebSocket closed: code=$code, reason=$reason")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isWsConnected.set(false)
                TranscriptionState.isConnected.value = false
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

        if (isCallMode) {
            // Force speakerphone so both sides leak into mic during calls
            audioManager.mode = AudioManager.MODE_IN_CALL
            audioManager.isSpeakerphoneOn = true
            Log.d(TAG, "Speakerphone ON (Call Mode)")
        } else {
            audioManager.mode = AudioManager.MODE_NORMAL
            Log.d(TAG, "Normal audio mode (Mic Mode)")
        }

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
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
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

        TranscriptionState.reset()
        audioRecorder?.startRecording()
        isRecording.set(true)
        TranscriptionState.isRecording.value = true

        Log.d(TAG, "Recording started - Buffer size: $bufferSize")

        val buffer = ByteArray(bufferSize)
        val chunkDurationMs = ((bufferSize.toDouble() / (2.0 * SAMPLE_RATE)) * 1000).toLong()

        recordingThread = Thread {
            while (isRecording.get()) {
                val startTime = System.currentTimeMillis()
                val read = audioRecorder?.read(buffer, 0, buffer.size) ?: -1
                when {
                    read > 0 -> {
                        if (isWsConnected.get()) {
                            val audioChunk = buffer.copyOf(read)
                            webSocket.send(ByteString.of(*audioChunk))
                        }
                    }
                    read == 0 -> {
                        try {
                            Thread.sleep(10)
                        } catch (e: InterruptedException) {
                            Thread.currentThread().interrupt()
                        }
                    }
                    read < 0 -> {
                        Log.e(TAG, "AudioRecord read error: $read")
                        isRecording.set(false)
                    }
                }
                
                // Enforce real-time pacing
                val elapsed = System.currentTimeMillis() - startTime
                if (elapsed < chunkDurationMs) {
                    try {
                        Thread.sleep(chunkDurationMs - elapsed)
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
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
        TranscriptionState.isRecording.value = false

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

        if (isCallMode) {
            // Reset audio back to normal after call
            audioManager.isSpeakerphoneOn = false
            audioManager.mode = AudioManager.MODE_NORMAL
            Log.d(TAG, "Speakerphone OFF - audio reset to normal")
        }

        Log.d(TAG, "Recording stopped and resources released")
    }

    override fun onDestroy() {
        stopRecording()
        
        // Stop and release TTS resources
        tts?.stop()
        tts?.shutdown()
        tts = null
        
        if (::webSocket.isInitialized) {
            // Signal EOF to server and close connection
            try {
                webSocket.send(ByteString.of(0, 0))
            } catch (e: Exception) {
                // Ignore
            }
            webSocket.close(1000, "Service stopped")
        }
        TranscriptionState.isConnected.value = false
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
                description = "Streaming microphone audio to server in real-time"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Live Translation Streaming")
            .setContentText("Translating speech in real-time...")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }
}