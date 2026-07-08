import os
import time
import urllib.request
import zipfile

url = "https://dl.google.com/android/repository/sys-img/google_apis_playstore/x86_64-34_r14.zip"
zip_path = "D:\\Android_SDK\\sys_image.zip"
target_dir = "D:\\Android_SDK\\system-images\\android-34\\google_apis_playstore"

def download_with_retry(url, filepath):
    print(f"Starting download: {url}")
    print(f"Saving to: {filepath}")
    
    headers = {'User-Agent': 'Mozilla/5.0'}
    block_size = 1024 * 1024  # 1MB blocks
    
    # Try downloading with resume support
    for attempt in range(1, 11):
        try:
            downloaded = 0
            if os.path.exists(filepath):
                downloaded = os.path.getsize(filepath)
                
            req = urllib.request.Request(url, headers=headers)
            if downloaded > 0:
                print(f"Resuming download from byte {downloaded} (Attempt {attempt})...")
                req.add_header('Range', f'bytes={downloaded}-')
                mode = 'ab'
            else:
                print(f"Starting fresh download (Attempt {attempt})...")
                mode = 'wb'
                
            with urllib.request.urlopen(req, timeout=30) as response, open(filepath, mode) as f:
                content_length = response.getheader('Content-Length')
                total_size = downloaded + (int(content_length) if content_length else 0)
                
                print(f"Total expected size: {total_size / (1024*1024):.2f} MB")
                
                while True:
                    buffer = response.read(block_size) 
                    if not buffer:
                        break
                    f.write(buffer)
                    downloaded += len(buffer)
                    print(f"\rProgress: {downloaded / (1024*1024):.2f} MB / {total_size / (1024*1024):.2f} MB ({(downloaded/total_size)*100:.1f}%)", end="", flush=True)
            
            print("\n[Success] Download completed!")
            return True
        except Exception as e:
            print(f"\n[Warning] Connection interrupted: {e}")
            print("Retrying in 5 seconds...")
            time.sleep(5)
            
    print("\n[Error] Failed to download after 10 attempts.")
    return False

def extract_and_register():
    if not os.path.exists(zip_path):
        print("[Error] Zip file not found!")
        return
        
    print(f"\nExtracting system image to {target_dir}...")
    os.makedirs(target_dir, exist_ok=True)
    
    with zipfile.ZipFile(zip_path, 'r') as zip_ref:
        zip_ref.extractall(target_dir)
        
    print("[Success] Extraction completed.")
    
    # Create package.xml so Android Studio recognizes the image
    xml_content = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><ns3:repository xmlns:ns2="http://schemas.android.com/repository/android/common/02" xmlns:ns3="http://schemas.android.com/repository/android/sdk/sys-img/03" xmlns:ns4="http://schemas.android.com/repository/android/common/01" xmlns:ns5="http://schemas.android.com/repository/android/sdk/sys-img/01" xmlns:ns6="http://schemas.android.com/repository/android/sdk/sys-img/02"><localPackage path="system-images;android-34;google_apis_playstore;x86_64" obsolete="false"><typeDetails xsi:type="ns3:sysImgDetailsType" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"><apiLevel>34</apiLevel><tag><id>google_apis_playstore</id><display>Google Play</display></tag><abi>x86_64</abi></typeDetails><revision><major>14</major></revision><displayName>Google Play Intel x86 Atom_64 System Image</displayName></localPackage></ns3:repository>"""
    
    xml_path = os.path.join(target_dir, "x86_64", "package.xml")
    with open(xml_path, 'w', encoding='utf-8') as f:
        f.write(xml_content)
        
    print(f"[Success] package.xml generated at: {xml_path}")
    
    # Clean up zip file to save space
    try:
        os.remove(zip_path)
        print("Cleaned up temp zip file.")
    except:
        pass

if __name__ == "__main__":
    if download_with_retry(url, zip_path):
        extract_and_register()
        print("\n🎉 Done! You can now restart Android Studio and create the Pixel 7 emulator without downloading anything!")
