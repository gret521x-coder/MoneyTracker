# Pixel Office

A separate Android app prototype inside this repository. MoneyTracker's Gradle project and application ID are untouched.

## Current animation prototype

- Original, top-down pixel-art office scene drawn from blocky shapes.
- Two desk agents have a subtle work loop; Pip walks between the office and lounge with a two-step cycle.
- In-world speech bubbles rotate through a small scripted team conversation. **These are demo lines, not connected to a real AI model yet.**
- Tap **Talk** to advance the conversation.

## Build the debug APK

Open this `pixel-office/` directory in Android Studio and build the `app` configuration, or run from this directory on a machine with Gradle 8.9 and Android SDK 35 installed:

```sh
gradle assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

Package ID: `com.gret521x.pixeloffice`. Version: `0.1.0`.
