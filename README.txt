DLMS MINI ANDROID CONTROL - SOURCE PROJECT
Package: id.dlmsmini.control
Min SDK: Android 8.0 (API 26)
Target/Compile SDK: 35
Language: Java (native Android Activity, no third-party runtime libraries)

FEATURES IN THIS FIRST BUILD:
- AUTO connection: try Wi-Fi API at http://192.168.4.1 first; if unavailable scan BLE.
- Manual Wi-Fi check and BLE scan.
- Input A/B gain, mute, invert.
- Routing A/B to each of four outputs.
- Output 1-4 gain, mute, invert, delay.
- EQ 10-band gain, frequency, Q controls for six channels.
- HPF/LPF crossover enable, frequency, slope and filter type.
- Gate and limiter threshold/range/ratio controls.
- Five presets: load, save/overwrite, delete.
- Dark neon-cyan interface.

IMPORTANT CONNECTION NOTES:
1. Wi-Fi: first connect the Android phone to the ESP32 AP named "MULTI AUDIO".
   Password is the same as configured in the firmware.
2. BLE: scan and connect to "DLMS MINI". BLE is the fallback when Wi-Fi is
   unavailable. Android may ask for Nearby Devices/Bluetooth permission.
3. Audio is never streamed over BLE; only control values are sent to ESP32.
4. Both links use the same ESP32 DSP state.

BUILD APK:
1. Install Android Studio and Android SDK Platform 35.
2. Open this folder as an existing Android Studio project.
3. Allow Gradle sync (Android Gradle Plugin 8.7.3).
4. Build > Build Bundle(s) / APK(s) > Build APK(s).
5. APK output: app/build/outputs/apk/debug/app-debug.apk

This environment does not contain Android SDK/Gradle, so an APK was NOT built
here. This ZIP is the Android Studio source project, not an installable APK.

FIRMWARE MATCH:
Use MULTI_AUDIO_DLMS_MINI_2_77_WIFI_BLE_CONTROL firmware from the paired ZIP.
Firmware must be compiled and tested on the ESP32-S3 before normal use.
