# MoneyTracker

Family (package `com.example.moneytracker`) is an Android app for families:
shared money tracking in Philippine pesos plus live member location sharing.
Amounts are stored as centavos (`Long`) in a Room database (`money_tracker.db`)
so existing data from the uploaded `MoneyTracker-debug.apk` remains compatible.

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

To publish an update (fully automatic):

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts` and merge to `main`.
2. Tag it: `git tag v1.3 main && git push origin v1.3` (or just ask your agent to do it).
3. The **Release APK** workflow builds the signed release APK and attaches it to the GitHub Release.
4. Phones on older versions pop up **Update available** on next launch (or via the update button).

Android may ask the user to allow installs from this app the first time an update is installed.

## Build

### No Android Studio? Use GitHub Actions

This repo includes `.github/workflows/build-apk.yml`. After pushing this branch, open the repo on GitHub:

1. Go to **Actions** → **Build APK**.
2. Click **Run workflow** (or wait for the automatic run triggered by the push).
3. When it finishes, open the run and download the **MoneyTracker-debug-apk** artifact.
4. Install the APK on your phone.

GitHub Actions installs JDK 17, Android SDK 35, and Gradle 8.9 for you, so you do not need Android Studio just to get an APK.

### With Android Studio

Open this folder in Android Studio and run the `app` configuration. Android Studio will create the Gradle wrapper on first sync if needed. The generated debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Family sync (v1.2+)

v1.2 adds family mode: both phones sign in with Google, join one family code
(`XXXX-XXXX`), and share a single wallet with real-time sync. It works offline
too — changes sync when you're back online. Last-write-wins by timestamp.

Until Firebase is configured, the app runs in **offline mode** (everything
works, just no sync). To turn sync on:

### One-time Firebase setup (~5 minutes)

1. Open [console.firebase.google.com](https://console.firebase.google.com),
   click **Add project**, name it `MoneyTracker`, continue (Analytics off is
   fine), wait for it to finish.
2. In the Firebase console left menu: **Build → Authentication → Get started**,
   enable the **Google** provider, save. (Do this BEFORE downloading the
   config file, otherwise Google login won't be included.)
3. On the project home click the **Android icon** (Add an Android app):
   - Package name: `com.example.moneytracker`
   - Nickname: `MoneyTracker`
   - SHA-1: `18:35:E2:8C:9F:6A:14:4C:05:88:19:B7:B7:66:87:0C:7B:E0:34:E6`
   - Click **Register app**, then **Download google-services.json**.
   - If you already downloaded it before enabling Google, re-download it:
     project **Settings (gear) → Your apps → google-services.json**.
4. Replace `app/google-services.json` in this repo with the downloaded file,
   then rebuild (push, or run the **Build APK** workflow).
5. Left menu: **Build → Firestore Database → Create database** → pick the
   closest location (`asia-southeast1` for PH) → **Start in production mode**.
6. In Firestore, open the **Rules** tab, paste the contents of
   `firestore.rules` from this repo, click **Publish**.

Then install the rebuilt APK on both phones: sign in with Google, tap
**Create family** on one phone, and **Join family** with the code on the
other. The phone that creates the family uploads its current data as the
shared starting wallet.

### Signing key

All builds use the permanent family key in `app/moneytracker.p12`, so updates
always install over each other and Google Sign-In keeps working. Its SHA-1 is
listed above (also needed in step 2).

> One-time pain: v1.0/v1.1 were signed with throwaway debug keys, so v1.2
> needs a fresh install (uninstall old, install new). Export a backup first if
> needed — v1.2+ has Export/Import in the account dialog, and from now on the
> key never changes again.

Known MVP limits: edits/deletes of the *same* transaction on both phones
while *both* are offline resolve by last-write-wins; a delete made offline
may briefly reappear until you're back online — just delete again.

## Project layout

- `app/src/main/java/com/example/moneytracker/data` — Room entities, DAO, database, and repository
- `app/src/main/java/com/example/moneytracker/ui` — Compose UI, `MoneyViewModel`, auth/family screens
- `app/src/main/java/com/example/moneytracker/sync` — Firebase family sync engine
- `app/src/main/java/com/example/moneytracker/update` — GitHub release update checker/downloader
- `firestore.rules` — Firestore security rules to paste in the Firebase console
- `MoneyTracker-debug.apk` — original uploaded APK kept for reference and data-compatibility checks

## License

Copyright © 2026 gret521x-coder. All rights reserved.
Proprietary — see [LICENSE](LICENSE). Family use only unless permitted in writing.
