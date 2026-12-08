# Pixel Office

A separate Android app prototype inside this repository. MoneyTracker's Gradle project and application ID are untouched.

## Current animation prototype

- Original, top-down pixel-art office scene drawn from blocky shapes.
- Two desk agents have alternating typing/idle motion; Pip walks a continuous route between rooms with a two-step stride.
- Added an online roster, activity labels, in-world speech bubbles, and a compact team-chat panel.
- Conversation lines are still scripted demo text. **No AI API or key is included or connected yet.**
- Tap **Next** to advance the demo conversation; the chat area is the UI to connect to your AI service later.

## Build the debug APK

Open this `pixel-office/` directory in Android Studio and build the `app` configuration, or run from this directory on a machine with Gradle 8.9 and Android SDK 35 installed:

```sh
gradle assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

Package ID: `com.gret521x.pixeloffice`. Version: `0.1.0`.
