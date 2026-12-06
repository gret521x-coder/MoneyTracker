# NEXT UP — user's plan (remind them every session!)

FIELD TESTS (phones/driving): **1 → 9 → 5 → 6 + 7**.
AT LUNCH/HOME (console + clicks): **2, 3, 4**.

1. Publish Firestore rules (Firebase console → Firestore → Rules → paste
   `docs/firestore.rules` → Publish). User does this — wait for their "published".
   No app changes needed for it; works with old + new app versions.
2. `com.example` rename — needs user in Firebase Console first (new Android
   app + google-services.json + OAuth client), then code flip + ship.
3. Flip repo to private — SANDBOX TOKEN LACKS PERMISSION (403), user must
   click it: repo page → Settings → Danger Zone → Change visibility → private.
4. Real name for the © line (placeholder `gret521x-coder` in LICENSE +
   all headers + in-app footer) — one commit when the name arrives.
5. Alarm forensics (PARKED): 3 v2.62 experiments — 🔔 audible? `Out:` value?
   siren with Eater OFF? + vibrate check.
6. v2.63 detection field test (drive + walk, 🚗/🚶 flip speed).
7. TomTom drive test (Home/Work tags set, then real drive).
8. Xiaomi setup (battery unrestricted + lock in recents, moving phones).
9. v2.64/v2.70 eyeball checks (donut fit, dark-mode green, splash ring).

---
## 🍱 LUNCH NOTES — Dec 6 (v2.95 ultra battery, build 47613674845 GREEN)

**Your report:** idle phone, data on, 87% → 61%. Verdict: stuck trip —
drive → basement/garage/dead-zone GPS → trip never ended → GPS HIGH +
50Hz crash sensor + no saver, for hours. (Same hole exists on v2.94.)

**Fixed on branch (unmerged, install from Actions artifacts):**
1. Trip ends on blind GPS (garage/tunnel = stopped), wall-clock stop
   timer (frozen GPS time can't stick it), 12h absolute cap.
2. Still-freeze: standstill publishes at most every 5 min (was 30s).
3. Wake blips re-sleep in 2 min (was 7); real motion restores 7 min.
4. Crash sensor prefs: per-sample reads → in-memory gates.
5. NEW proof row in Account settings: "Tracker today · LIVE x · ECO x ·
   SLEEP x" — check after lunch. Healthy idle day = mostly SLEEP.

**After lunch:** install build 47613674845, leave phone 30+ min idle,
then read the ledger row. If LIVE is huge while you sat still, report it.
