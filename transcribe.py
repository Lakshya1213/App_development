import os
import glob
import wave
import speech_recognition as sr

def get_latest_pcm(recordings_dir="recordings"):
    if not os.path.exists(recordings_dir):
        print(f"[Error] '{recordings_dir}' directory not found. Please run the server and record some audio first!")
        return None
        
    pcm_files = glob.glob(os.path.join(recordings_dir, "recording_*.pcm"))
    if not pcm_files:
        print(f"[Error] No recording files found in '{recordings_dir}' folder.")
        return None
        
    # Get the latest modified file
    latest_file = max(pcm_files, key=os.path.getmtime)
    print(f"[Found] Latest recording: {latest_file}")
    return latest_file

def pcm_to_wav(pcm_path, wav_path, channels=1, bit_depth=16, sample_rate=16000):
    print(f"[1/2] Converting raw audio to WAV format ({wav_path})...")
    try:
        with open(pcm_path, 'rb') as pcm_file:
            pcm_data = pcm_file.read()
            
        with wave.open(wav_path, 'wb') as wav_file:
            wav_file.setnchannels(channels)
            wav_file.setsampwidth(bit_depth // 8)
            wav_file.setframerate(sample_rate)
            wav_file.writeframes(pcm_data)
        print("[Success] Audio converted successfully.")
        return True
    except Exception as e:
        print(f"[Error] Failed to convert PCM to WAV: {e}")
        return False

def transcribe_wav(wav_path, transcript_path):
    print(f"[2/2] Transcribing using Google Speech Recognition...")
    recognizer = sr.Recognizer()
    
    try:
        with sr.AudioFile(wav_path) as source:
            audio_data = recognizer.record(source)
            
        print("Sending audio to speech recognition engine...")
        text = recognizer.recognize_google(audio_data)
        
        # Save transcript
        with open(transcript_path, 'w', encoding='utf-8') as f:
            f.write(text)
            
        print("\n=== TRANSCRIPT ===")
        print(text)
        print("==================\n")
        print(f"[Success] Transcript saved to: {transcript_path}")
        
    except sr.UnknownValueError:
        print("[Error] Speech Recognition could not understand the audio. Make sure you spoke clearly!")
    except sr.RequestError as e:
        print(f"[Error] Could not request results from Google Speech Recognition service; {e}")
    except Exception as e:
        print(f"[Error] An unexpected error occurred: {e}")

if __name__ == "__main__":
    recordings_dir = "recordings"
    latest_pcm = get_latest_pcm(recordings_dir)
    
    if latest_pcm:
        # Generate output paths with matching names
        base_name = os.path.splitext(latest_pcm)[0]
        wav_file = base_name + ".wav"
        transcript_file = base_name + "_transcript.txt"
        
        if pcm_to_wav(latest_pcm, wav_file):
            transcribe_wav(wav_file, transcript_file)
