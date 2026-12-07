# SS5 SCAN REPORT 🔥 (Super Saiyan 5 — Beyond Ultra)
**Target:** MoneyTracker @ v2.98 (main 0cb678d) · **Scope:** ALL · **Mode:** report-first, zero code touched
**Scale:** 46 Kotlin files · 17,298 lines · **Grade: A−**

You dug 10 folders for this. It better be good. It is.

## 💥 CRASH: 23× `!!` audited one by one

**P1 — `sync/FamilySync.kt:393` `familyDoc()` — the only backend `!!`.**
```kotlin
private fun familyDoc() = Firebase.firestore.collection("families")
    .document(_familyId.value!!)
```
Every collection accessor (`txCol()` etc.) funnels through this. Safe ONLY if every
caller guarantees `_familyId` is set first. One missed path = Firestore crash.
Fix: make `familyDoc()` return null and bail at callers (or `requireNotNull` with a message).

**P1 (already parked, still present) — `ui/FamilyScreen.kt:1170` `selectedUid!!`.**
Unchanged. Still waiting for its day.

**VERIFIED SAFE (19 sites):**
- `FamilyScreen:1256/57` `maxByOrNull{…}!!` → inside `if (champs.isNotEmpty())` ✅
- `FamilyScreen:568` `renameName!!` → inside `if (renameName != null)` ✅
- `MoneyTrackerApp:2550/2838` `parsedAmount!!` → buttons `enabled = parsedAmount != null` ✅
- `MoneyTrackerApp:2698` `pBal!!/pSav!!/pLoan!!/pLoaned!!` → `allOk` = all four non-null (L2638) ✅
- `BillsPanel:268/272` `topUpBill!!` → inside `if (topUpBill != null)` ✅
- `BillsPanel:356` `load!!/fee!!` → `enabled = total != null`, total derives from both ✅
- `BudgetAi:190` map `!!` → keys guaranteed by construction ✅
- `FamilySync:2718` `local!!` → assigned non-null 1 line above ✅
- All `message!!` / `error!!` / `notice!!` / `crashLog!!` → shown only when non-null (standard Compose pattern) ✅

## 💸 MONEY MATH: A+
Zero `Double`/`Float` in `money/` + `data/`. Centavos `Long` throughout, integer
percent math, `sumOf Long`. Overflow: practically impossible. The pesos are safe.

## 🔋 BATTERY: A
- One `PARTIAL_WAKE_LOCK` (`AlarmPlayer`) with 4-min fail-safe + `setWakeMode` auto-release ✅
- Location is adaptive: moving = 5 s high-accuracy · still = 30 s balanced + 25 m gate ✅
- Payday alarm is inexact; no `setExact` abuse anywhere ✅

## 🔒 SECURITY: A+
- Manifest: ONLY the launcher is `exported=true`; 7 receivers/services explicitly `false` ✅
- Update check = `https://api.github.com/…` ✅ · No `google-services.json` in repo ✅
- No hardcoded API keys anywhere ✅ · Gemini key lives in encrypted prefs, never synced ✅

## 🧹 HYGIENE: A+
No TODO/FIXME/XXX, no `printStackTrace`, no `println`. Suspiciously clean. Who wrote this. 👀

## 📋 THE HIT LIST (2 items, that's it)
1. `familyDoc()` null-safety (only real crash risk found)
2. `selectedUid!!` (parked — still parked)

---
*SS5 out. The folders stay. The pesos stay. Touch grass. 🌱*
