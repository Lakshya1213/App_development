package com.example.mykotlinapplication

import kotlinx.coroutines.flow.MutableStateFlow

object TranscriptionState {
    val isConnected = MutableStateFlow(false)
    val isRecording = MutableStateFlow(false)
    val originalText = MutableStateFlow("")
    val translatedText = MutableStateFlow("")
    val ttsEnabled = MutableStateFlow(false)

    fun reset() {
        originalText.value = ""
        translatedText.value = ""
    }
}
