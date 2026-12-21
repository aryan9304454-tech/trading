# Lisa Trade AI — APK Build Guide

This repository contains the complete Android Studio project for **Lisa Trade AI** (`com.lisatradeai`, version `0.4.1`, versionCode `5`).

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
- Choose **Yahoo Finance** for public 5-minute candles on supported stocks, ETFs and indices (examples: `AAPL`, `RELIANCE.NS`, `^NSEI`), or **Binance** for public 1-minute crypto spot candles (examples: `BTCUSDT`, `ETHUSDT`). Tap **Fetch candles & analyze** to request data.
- The entered ticker is sent to the selected provider. These public endpoints are unofficial/unauthenticated and may be delayed, rate-limited, changed or unavailable; they are not guaranteed real-time or licensed exchange feeds. Data timestamp and provider are shown with the analysis.
- The app does not connect to Google Search/Gemini or ChatGPT. Those require a separately hosted backend and provider credentials; never embed secret API keys in the APK.
- Use **Choose chart image** to analyze a screenshot without overlay permission.
- For live screen analysis, tap **Start screen analysis** and approve Android's separate screen-capture prompt. Overlay permission is optional; when blocked, capture continues and the latest results appear in the app when you return to it.
- If you still want a floating overlay, use its optional Settings shortcut. Android or device administrators may restrict this permission; the app does not bypass those controls.
- Enter the chart's visible top and bottom prices before relying on any displayed price levels. The app does not recognize ticker text or read price labels automatically.
- Stop live capture from inside the app or via the persistent notification.
- Reminder: image/screen pixel detection is experimental and not verified OHLC data. Online provider candles are public-feed data, which may be delayed or incomplete; all technical levels are rule-based scenarios, not validated forecasts. Google/Gemini and ChatGPT are not connected, and no trades are placed.
