import os
import wave
import speech_recognition as sr

def pcm_to_wav(pcm_path, wav_path, channels=1, bit_depth=16, sample_rate=16000):
    if not os.path.exists(pcm_path):
        print(f"[Error] {pcm_path} does not exist. Please stream some audio first!")
        return False
    
    print(f"[1/2] Converting {pcm_path} to standard WAV format ({wav_path})...")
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
    print(f"[2/2] Transcribing {wav_path} using Google Speech Recognition...")
    recognizer = sr.Recognizer()
    
    try:
        with sr.AudioFile(wav_path) as source:
            # Load the audio file
            audio_data = recognizer.record(source)
            
        # Recognize speech
        print("Sending audio to speech recognition engine...")
        text = recognizer.recognize_google(audio_data)
        
        # Save transcript to file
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
    pcm_file = "received_audio.pcm"
    wav_file = "received_audio.wav"
    transcript_file = "transcript.txt"
    
    if pcm_to_wav(pcm_file, wav_file):
        transcribe_wav(wav_file, transcript_file)
