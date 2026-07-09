import os
import io
import wave
import numpy as np
import requests

SARVAM_API_KEY = os.environ.get("SARVAM_API_KEY", "")

print("[Transcriber] Initializing Sarvam AI STT API backend...")

# Persistent connection pool session for HTTP Keep-Alive (removes 400ms TLS/SSL handshake lag)
session = requests.Session()

def pcm_to_wav_bytes(pcm_bytes: bytes, sample_rate: int = 16000, channels: int = 1, sample_width: int = 2) -> bytes:
    wav_io = io.BytesIO()
    with wave.open(wav_io, 'wb') as wav_file:
        wav_file.setnchannels(channels)
        wav_file.setsampwidth(sample_width)
        wav_file.setframerate(sample_rate)
        wav_file.writeframes(pcm_bytes)
    return wav_io.getvalue()

def is_silent(audio_bytes: bytes, threshold: float = 0.001) -> bool:
    """Quick energy check so we don't waste a transcribe call (and risk
    hallucinated output like 'Thank you.') on near-silent audio."""
    audio = np.frombuffer(audio_bytes, dtype=np.int16).astype(np.float32) / 32768.0
    if len(audio) == 0:
        return True
    rms = np.sqrt(np.mean(audio ** 2))
    return rms < threshold

def transcribe_audio(audio_bytes: bytes) -> str:
    """Transcribes raw PCM audio bytes to text using Sarvam AI STT API."""
    if is_silent(audio_bytes):
        return ""

    try:
        wav_bytes = pcm_to_wav_bytes(audio_bytes)
        headers = {
            "api-subscription-key": SARVAM_API_KEY
        }
        data = {
            "model": "saaras:v3",
            "mode": "transcribe"
        }
        files = {
            "file": ("audio.wav", wav_bytes, "audio/wav")
        }
        
        response = session.post(
            "https://api.sarvam.ai/speech-to-text",
            headers=headers,
            data=data,
            files=files,
            timeout=10
        )
        if response.status_code == 200:
            res_data = response.json()
            return res_data.get("transcript", "").strip()
        else:
            print(f"[Transcriber Error] Sarvam API returned status {response.status_code}: {response.text}")
            return ""
    except Exception as e:
        print(f"[Transcriber Error] Sarvam API call failed: {e}")
        return ""

def translate_text(text: str, target_lang: str = "en", source_lang: str = "auto") -> str:
    """Translates text to target language using Google's translate endpoint."""
    if not text.strip():
        return ""
    try:
        url = "https://translate.googleapis.com/translate_a/single"
        params = {
            "client": "gtx",
            "sl": source_lang,
            "tl": target_lang,
            "dt": "t",
            "q": text
        }
        headers = {
            "User-Agent": "Mozilla/5.0"
        }
        response = session.get(url, params=params, headers=headers, timeout=5)
        if response.status_code == 200:
            data = response.json()
            translated = "".join([sentence[0] for sentence in data[0] if sentence[0]])
            return translated.strip()
        return text
    except Exception as e:
        print(f"[Translator Error] Failed to translate: {e}")
        return text
