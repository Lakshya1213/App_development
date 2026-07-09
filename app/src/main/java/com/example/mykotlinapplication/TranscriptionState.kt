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

    fun addTranscription(original: String, translated: String) {
        val cleanOrig = original.trim()
        val cleanTrans = translated.trim()
        if (cleanOrig.isEmpty()) return
        
        if (originalText.value.isEmpty()) {
            originalText.value = cleanOrig
        } else {
            originalText.value = originalText.value + "\n\n" + cleanOrig
        }
        
        if (cleanTrans.isNotEmpty()) {
            if (translatedText.value.isEmpty()) {
                translatedText.value = cleanTrans
            } else {
                translatedText.value = translatedText.value + "\n\n" + cleanTrans
            }
        }
    }
}
