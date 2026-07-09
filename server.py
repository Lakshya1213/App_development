import asyncio
import os
import json
import sys
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime

import numpy as np
import websockets

from transcriber import transcribe_audio, translate_text

# Force UTF-8 console output on Windows to prevent crashes on non-ASCII characters
if sys.platform == 'win32':
    try:
        sys.stdout.reconfigure(encoding='utf-8')
        sys.stderr.reconfigure(encoding='utf-8')
    except Exception:
        pass

RECORDINGS_DIR = "recordings"
os.makedirs(RECORDINGS_DIR, exist_ok=True)

SAMPLE_RATE = 16000
BYTES_PER_SAMPLE = 2

# Run transcriptions one-at-a-time to avoid core contention
transcribe_executor = ThreadPoolExecutor(max_workers=1)

# Frame size for VAD analysis (30ms)
FRAME_MS = 30
FRAME_BYTES = int(SAMPLE_RATE * (FRAME_MS / 1000) * BYTES_PER_SAMPLE)  # 960 bytes

# VAD parameters
SILENCE_FRAMES_TO_END = int(350 / FRAME_MS)   # ~350ms of silence ends an utterance
MIN_SPEECH_FRAMES = int(250 / FRAME_MS)       # ignore utterances shorter than ~250ms
MAX_UTTERANCE_FRAMES = int(15000 / FRAME_MS)  # force a cut after ~15s of continuous speech
VAD_ENERGY_THRESHOLD = 0.01                   # RMS threshold for speech detection (balanced)

def is_speech_frame(frame: bytes) -> bool:
    samples = np.frombuffer(frame, dtype=np.int16).astype(np.float32) / 32768.0
    if len(samples) == 0:
        return False
    rms = np.sqrt(np.mean(samples ** 2))
    return rms > VAD_ENERGY_THRESHOLD

async def handler(websocket):
    print(f"\n[Server] Client connected from: {websocket.remote_address}")
    
    timestamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    pcm_path = os.path.join(RECORDINGS_DIR, f"recording_{timestamp}.pcm")

    loop = asyncio.get_running_loop()

    leftover = b""           # partial frame carried over between websocket messages
    utterance = bytearray()  # accumulated speech for the current utterance
    silence_run = 0          # consecutive silent frames seen since last speech
    speech_frames = 0        # total speech frames in current utterance

    async def flush_and_transcribe(audio: bytes):
        if not audio:
            return
        # Run transcription on background thread
        original_text = await loop.run_in_executor(transcribe_executor, transcribe_audio, audio)
        if original_text:
            # Translate the transcription text (default target: English 'en', but can translate to other langs)
            translated_text = translate_text(original_text, target_lang="en")
            print(f"\n[Speech Detected]")
            print(f" -> Original  : {original_text}")
            print(f" -> Translated: {translated_text}")
            
            # Send back structured JSON
            payload = json.dumps({
                "original": original_text,
                "translated": translated_text
            })
            try:
                await websocket.send(payload)
            except Exception as e:
                print(f"[Server] Failed to send payload: {e}")

    with open(pcm_path, "wb") as pcm_file:
        try:
            async for message in websocket:
                if not isinstance(message, bytes):
                    continue

                # Check for end of stream marker (2 empty bytes)
                if len(message) == 2 and message == b'\x00\x00':
                    print("\n[Server] Received end of stream marker")
                    continue

                pcm_file.write(message)

                data = leftover + message
                # split into clean VAD frames, keep any remainder for next message
                n_frames = len(data) // FRAME_BYTES
                usable = n_frames * FRAME_BYTES
                leftover = data[usable:]

                for i in range(n_frames):
                    frame = data[i * FRAME_BYTES:(i + 1) * FRAME_BYTES]
                    is_speech = is_speech_frame(frame)

                    if is_speech:
                        utterance.extend(frame)
                        speech_frames += 1
                        silence_run = 0
                    else:
                        if utterance:
                            utterance.extend(frame)  # keep a little trailing silence for natural cutoff
                            silence_run += 1

                    should_cut = (
                        utterance and silence_run >= SILENCE_FRAMES_TO_END
                    ) or (
                        len(utterance) // FRAME_BYTES >= MAX_UTTERANCE_FRAMES
                    )

                    if should_cut:
                        if speech_frames >= MIN_SPEECH_FRAMES:
                            await flush_and_transcribe(bytes(utterance))
                        utterance = bytearray()
                        speech_frames = 0
                        silence_run = 0

        except websockets.exceptions.ConnectionClosed:
            print("\n[Server] Client disconnected")
        except Exception as e:
            print(f"\n[Server] Error in handler: {e}")
            import traceback
            traceback.print_exc()
        finally:
            # transcribe whatever speech was left when the connection closed
            if speech_frames >= MIN_SPEECH_FRAMES:
                await flush_and_transcribe(bytes(utterance))

    print(f"\n[Server] Connection closed. Saved recording to {pcm_path}")

async def main():
    # Disable ping_interval to prevent keepalive timeouts during heavy CPU-bound transcription
    async with websockets.serve(handler, "0.0.0.0", 8765, ping_interval=None):
        print("WebSocket Audio Server started on ws://0.0.0.0:8765")
        print("Waiting for Android app connection...")
        await asyncio.Future()

if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        print("\n[Server] Stopping server.")
