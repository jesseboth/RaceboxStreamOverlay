# Building the Racebox Parser App

This document provides step-by-step instructions for building and running the Racebox Parser Android app.

## Prerequisites

- [Android Studio](https://developer.android.com/studio) (latest version recommended)
- JDK 11 or newer
- An Android device with:
  - Android 7.0 (API level 24) or higher
  - Bluetooth support
  - Developer options and USB debugging enabled

## Building with Android Studio

### 1. Import the Project

1. Open Android Studio
2. Select "Open an Existing Project"
3. Navigate to the RaceboxParser directory and click "Open"
4. Wait for Gradle sync to complete (this may take a few minutes on first import)

### 2. Connect Your Android Device

1. Connect your Android device to your computer via USB
2. Ensure USB debugging is enabled on your device:
   - Go to Settings > About phone
   - Tap "Build number" 7 times to enable developer options
   - Go back to Settings > System > Developer options
   - Enable "USB debugging"
3. Allow USB debugging on your device when prompted

### 3. Build and Run

1. In Android Studio, select your device from the dropdown menu in the toolbar
2. Click the green "Run" button (or press Shift+F10)
3. The app will be built and installed on your device
4. Android Studio will launch the app automatically

## Building from Command Line

If you prefer to build from the command line, you can use Gradle directly:

### 1. Build Debug APK

```bash
# Navigate to the project directory
cd /path/to/RaceboxParser

# Build debug APK
./gradlew assembleDebug
```

The debug APK will be located at: `app/build/outputs/apk/debug/app-debug.apk`

### 2. Build Release APK

```bash
# Build release APK
./gradlew assembleRelease
```

The release APK will be located at: `app/build/outputs/apk/release/app-release-unsigned.apk`

Note: The release APK will need to be signed before it can be installed on a device.

## Installing the APK Directly

If you've built the APK and want to install it directly:

1. Enable "Install from unknown sources" in your device settings
2. Transfer the APK to your device (via USB, email, cloud storage, etc.)
3. On your device, navigate to the APK file and tap it to install

## Troubleshooting

### Gradle Sync Issues

If you encounter Gradle sync issues:

1. In Android Studio, go to File > Settings > Build, Execution, Deployment > Gradle
2. Make sure "Gradle JDK" is set to a compatible JDK version (11 or newer)
3. Try "File > Invalidate Caches / Restart"

### Build Errors

If you encounter build errors:

1. Check that all dependencies are available
2. Make sure your Android SDK has the required components installed
3. Update Android Studio and the Android Gradle Plugin if needed

### Device Connection Issues

If your device is not recognized:

1. Make sure USB debugging is enabled
2. Try a different USB cable or port
3. Install the appropriate USB drivers for your device
4. Restart both your computer and Android device

## Next Steps After Building

Once you've successfully built and installed the app:

1. Pair your Racebox Mini with your Android device in the Bluetooth settings
2. Open the app and tap "Scan for Devices"
3. Select your Racebox Mini from the list
4. Tap "Start Service" to begin parsing data
5. Note the server URL displayed (e.g., http://localhost:8080)
6. In your IRL Pro streaming app, add a browser source with this URL
