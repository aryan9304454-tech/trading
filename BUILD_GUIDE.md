# Lisa Trade AI — APK Build Guide

This repository contains the complete Android Studio project for **Lisa Trade AI** (`com.lisatradeai`, version `0.3.0`, versionCode `3`).

## Option 1: Build a real APK in the cloud (No Android Studio needed)
1. Push the repository to GitHub or open **Actions → Build Lisa Trade AI APK → Run workflow**.
2. Wait for the build to complete, then open its run and download the `Lisa_Trade_AI-debug-apk` artifact.
3. Transfer the `.apk` to your Android device (Android 8.0+) and install it (enable "Install unknown apps" when prompted).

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
- Use **Choose chart image** to analyze a screenshot without overlay permission.
- For live screen analysis, choose **Set up floating overlay** and enable **Display over other apps** in Android Settings yourself. Then tap **Start live analysis** and approve Android's separate screen-capture prompt.
- Android, device manufacturers, or administrators may restrict overlay permission. The app does not bypass those controls; selected-image analysis remains available.
- Enter the chart's visible top and bottom prices before relying on any displayed price levels. The app does not recognize ticker text or read price labels automatically.
- Stop live capture from inside the app or via the persistent notification.
- Reminder: pixel-based candle detection is an experimental offline heuristic, not verified OHLC data or a validated forecast. The app has no live market feed, external AI calls, or automatic trading.
