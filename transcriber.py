import os
import json
import urllib.request
import urllib.parse
import numpy as np
from faster_whisper import WhisperModel

# Limit to 4 threads to prevent CPU starvation of the emulator/system
cpu_threads = 4

print(f"[Transcriber] Initializing Whisper model 'base' with {cpu_threads} CPU threads...")
model = WhisperModel(
    "base",         
    device="cpu",
    compute_type="int8",
    cpu_threads=cpu_threads,  
)
print("[Transcriber] Whisper model loaded successfully.")

def is_silent(audio_bytes: bytes, threshold: float = 0.001) -> bool:
    """Quick energy check so we don't waste a transcribe call (and risk
    hallucinated output like 'Thank you.') on near-silent audio."""
    audio = np.frombuffer(audio_bytes, dtype=np.int16).astype(np.float32) / 32768.0
    if len(audio) == 0:
        return True
    rms = np.sqrt(np.mean(audio ** 2))
    return rms < threshold

def transcribe_audio(audio_bytes: bytes) -> str:
    """Transcribes raw PCM audio bytes to text."""
    if is_silent(audio_bytes):
        return ""

    audio = np.frombuffer(audio_bytes, dtype=np.int16).astype(np.float32) / 32768.0

    segments, _ = model.transcribe(
        audio,
        beam_size=5,
        best_of=5,
        condition_on_previous_text=False,
        vad_filter=True,
        vad_parameters=dict(min_silence_duration_ms=300),
    )

    return "".join(segment.text for segment in segments).strip()

def translate_text(text: str, target_lang: str = "en", source_lang: str = "auto") -> str:
    """Translates text to target language using Google's translate endpoint (zero dependencies)."""
    if not text.strip():
        return ""
    try:
        url = (
            "https://translate.googleapis.com/translate_a/single"
            f"?client=gtx&sl={source_lang}&tl={target_lang}&dt=t&q="
            f"{urllib.parse.quote(text)}"
        )
        req = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0'})
        with urllib.request.urlopen(req, timeout=5) as response:
            data = json.loads(response.read().decode('utf-8'))
            translated = "".join([sentence[0] for sentence in data[0] if sentence[0]])
            return translated.strip()
    except Exception as e:
        print(f"[Translator Error] Failed to translate: {e}")
        return text
