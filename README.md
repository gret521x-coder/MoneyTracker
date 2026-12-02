# MoneyTracker

Money Tracker is an Android app for tracking income and expenses in Philippine pesos. Amounts are stored as centavos (`Long`) in a Room database (`money_tracker.db`) so existing data from the uploaded `MoneyTracker-debug.apk` remains compatible.

## What was recovered from the APK

The repository originally contained only the compiled `MoneyTracker-debug.apk`. The editable Android project in this branch was reconstructed from that APK while preserving:

- Application ID: `com.example.moneytracker`
- Launcher activity: `com.example.moneytracker.MainActivity`
- Database name: `money_tracker.db`
- Tables: `transactions` and `budgets`
- Categories: Food, Transport, Bills, Shopping, Salary, Other
- Transaction types: `INCOME` and `EXPENSE`
- Main screens: Overview dashboard, Transactions history, add/edit transaction dialog, and monthly budget dialog

## Self-update from GitHub Releases

The app now checks GitHub Releases for this repository on launch and from the update button in the top app bar:

1. It calls `https://api.github.com/repos/gret521x-coder/MoneyTracker/releases/latest`.
2. It compares the release tag (for example `v1.2`) with the installed `versionName`.
3. If a newer release exists and contains an `.apk` asset, the app shows an update dialog with the release notes.
4. Tapping **Download** saves the APK to the app cache, then **Install** opens Android's installer through `FileProvider`.

To publish an update:

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Build a release APK in Android Studio.
3. Create a GitHub Release with a tag such as `v1.2`.
4. Upload the APK as a release asset.

Android may ask the user to allow installs from this app the first time an update is installed.

## Build

Open this folder in Android Studio and run the `app` configuration. Android Studio will create the Gradle wrapper on first sync if needed. The generated debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Project layout

- `app/src/main/java/com/example/moneytracker/data` — Room entities, DAO, database, and repository
- `app/src/main/java/com/example/moneytracker/ui` — Compose UI and `MoneyViewModel`
- `app/src/main/java/com/example/moneytracker/update` — GitHub release update checker/downloader
- `MoneyTracker-debug.apk` — original uploaded APK kept for reference and data-compatibility checks
