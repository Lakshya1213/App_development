import asyncio
import websockets

async def receive_audio(websocket):
    print(f"\n[Server] Client connected from: {websocket.remote_address}")
    try:
        # Open a file to save the raw PCM audio stream
        filename = "received_audio.pcm"
        print(f"[Server] Writing audio stream to {filename}...")
        with open(filename, "wb") as f:
            chunk_count = 0
            while True:
                try:
                    message = await websocket.recv()
                    # Check for end of stream marker (2 empty bytes)
                    if len(message) == 2 and message == b'\x00\x00':
                        print("\n[Server] Received end of stream marker")
                        continue
                    f.write(message)
                    chunk_count += 1
                    print(f"\r[Server] Received chunk #{chunk_count}: {len(message)} bytes", end="", flush=True)
                except websockets.exceptions.ConnectionClosed:
                    break
        print(f"\n[Server] Connection closed. Saved stream to {filename}")
    except Exception as e:
        print(f"\n[Server] Error: {e}")

async def main():
    async with websockets.serve(receive_audio, "0.0.0.0", 8765):
        print("WebSocket Audio Server started on ws://0.0.0.0:8765")
        print("Waiting for Android app connection...")
        await asyncio.Future()  # run forever

if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        print("\n[Server] Stopping server.")
