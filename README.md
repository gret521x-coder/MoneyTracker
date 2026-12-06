<div align="center">

<img src="store-assets/icon-512.png" width="120" alt="Family icon" />

# Family

<sub>Created by Kevin D.L.</sub>

### Your family's map and money, simplified.

One private app for the whole household: a **shared peso wallet** 💰 and a
**live family map** 🗺️ — with traffic, trips, safety alerts, wake-up alarms,
and an AI budget buddy.

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![License](https://img.shields.io/badge/license-proprietary-blue)
![Offline first](https://img.shields.io/badge/offline-first-orange)
![No ads](https://img.shields.io/badge/ads-none-success)

</div>

---

## About

Family is a private family app: everyone signs in, joins one family code,
and shares a single wallet plus live location. It works fully offline and
syncs when you're back online. No ads, no trackers, no strangers — your
family's data is locked behind membership-enforced rules that only your
family can read.

![Family store graphic](store-assets/feature-1024x500.png)

## 💰 What you can do with money

- **Share one wallet** — log coffee on your phone, watch it appear on hers in seconds
- **Track income & expenses** in pesos, with categories, notes, and per-person tags
- **See where it goes** — donut breakdown, monthly dashboard, searchable history
- **Set budgets** — monthly limit plus per-category caps with over-budget warnings
- **Count down to payday** — cutoff-based pacing ("₱X/day max until payday")
- **Keep envelopes** — separate Savings pot and a revolving credit line (available vs borrowed)
- **Pay the bills** — incl. prepaid Kload top-ups with real GCash/Maya fee schedules
- **Automate the boring parts** — toggle Auto on a bill and it logs itself on the due day
- **Never lose anything** — undo deletes, JSON export/import backups, offline-first

## 🗺️ What you can do on the map

- **See everyone live** — pins with photo, activity emoji, and speed (🚗 42 km/h)
- **Know driving vs walking in seconds** — fast activity detection, 360-style
- **Replay the day** — automatic trip recording with routes, distance, and top speed
- **Get arrival alerts** — "Mama arrived at Home" / "Papa left Work", with Home & Work tags
- **Beat the traffic** — live TomTom route with jam colors + ETA to Home/Work or any tapped member
- **Stay safe** — overspeed pings, low-battery alerts, check-ins, and an 🆘 SOS button with live location
- **Crash guard** — heavy impacts start a 60-second countdown you can cancel; silence sends your family a crash SOS with the impact force
- **Battery saver** — 7 still minutes puts tracking to sleep (🌱 on your pin); motion wakes it in seconds, with a manual toggle on your card
- **Go off-grid** — free offline-capable maps, no Google account or key needed

## ⏰ Wake-ups & safety nets

- **Blast a wake-up alarm** to any member's phone — siren, beeps, or baby sounds, with a math challenge to dismiss
- **Force mode** for heavy sleepers, and a dedicated **Eater of Dreams** waker-tablet mode
- **Notification bell** 🔔 — one feed for drives, arrivals, SOS, check-ins, and app errors (money stays out of it)

## 🤖 AI Buddy

- **Chat about your real numbers** — balance, savings, credit, bills, recent transactions (your own free Gemini key, stored on-device only)
- **Offline smart insights** — budget burn-down, payday pacing, top categories, month-over-month movers, savings rate
- **Rescue plans** — over budget? Ask for a way back that fits your actual spending

## ✨ App perks

- **Self-updating** — new versions download and install from inside the app
- **6 themes × Light / Dark / AMOLED** — Plum, Ocean, Sunset, Forest, Rose, Gold
- **Animated launch** — springy emblem + *"Your family's map and money, simplified."*
- **Private by architecture** — membership-checked cloud rules, on-device API keys, zero ad SDKs

## Requirements

- Android 8.0 (Oreo) or newer
- Google sign-in + a family code for sync (or use it fully offline solo)
- Optional free keys for extras: Gemini (AI chat), TomTom (live traffic) — both paste into Account, both stay on your phone

## Privacy in one paragraph

Your locations, trips, and money sync through your own Firebase project under
rules that only accept your signed-in family members. API keys live in your
phone's private storage, never in the cloud. There are no ads, no analytics
SDKs, and no third party that can read your family. Full policy: [`docs/privacy.md`](docs/privacy.md).

<details>
<summary><b>For developers</b> (build, stack, setup)</summary>

<br />

- **Stack:** Kotlin, Jetpack Compose (Material 3), Room, Coroutines, Firebase Auth + Firestore, osmdroid maps, TomTom + Gemini REST APIs
- **Build without Android Studio:** push a branch → the **Build APK** workflow produces a signed APK artifact. Tagged `main` builds ship through the **Release APK** workflow to GitHub Releases, which the in-app updater reads.
- **First-time Firebase setup:** create a project, enable Google auth, register the app package, download `google-services.json` into `app/` (gitignored — CI injects it from secrets), create a Firestore database, and publish [`firestore.rules`](docs/firestore.rules).
- **Layout:** `app/src/main/java/com/example/moneytracker/` — `ui/` (Compose screens), `sync/` (family cloud engine), `tracking/` (location/activity/trips/alarms), `traffic/` (TomTom), `ai/` (Buddy + insights), `money/` (payday/recurring), `data/` (Room), `update/` (self-updater).

</details>

## License

Copyright © 2026 Kevin D.L. All rights reserved.
Proprietary — see [LICENSE](LICENSE). Family and known people use only unless permitted in writing.
