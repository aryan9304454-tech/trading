# Lisa Trade AI — APK Build Guide

This package contains the complete Android Studio project for **Lisa Trade AI** (`com.lisatradeai`, version `0.3.0`, versionCode `3`).

## Option 1: Build a real APK in the cloud (No Android Studio needed)
1. Create a new empty repository on GitHub.
2. Extract this ZIP and push all files (including the hidden `.github/` folder) to the `main` branch.
3. Open the **Actions** tab in your GitHub repository.
4. Click the **Build Lisa Trade AI APK** workflow run (it starts automatically on push).
5. When it finishes (~2 minutes), scroll to **Artifacts** and download the debug `.apk`.
6. Transfer the `.apk` to your Android device (Android 8.0+) and install it (enable "Install unknown apps" when prompted).

## Option 2: Build locally with Android Studio
1. Open this extracted folder in Android Studio (Ladybug or newer recommended).
2. Confirm JDK 17 is selected under **Settings → Build, Execution, Deployment → Build Tools → Gradle**.
3. Ensure Android SDK Platform **35** is installed in SDK Manager.
4. Allow Gradle sync to complete.
5. Select **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
6. Your APK will be created at `app/build/outputs/apk/debug/app-debug.apk`.

## Option 3: Build from command line (with JDK 17 + Android SDK 35)
```bash
gradle assembleDebug
```

## Runtime Checklist on Device
- Grant **Display over other apps** permission.
- Approve Android's **MediaProjection** screen-capture dialog.
- Switch to a chart app with clear green/red candles.
- Stop capture from inside the app or via the persistent notification.
- Reminder: screen-pixel candle detection is an experimental offline heuristic and does not produce verified OHLC prices or calibrated trading signals.
