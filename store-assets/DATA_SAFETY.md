# Data safety form — exact answers for Play Console

Open: Play Console → your app → Policy → App content → Data safety → Start.

## Overview answers
- Does your app collect or share any user data? → **Yes**
- Is all data collected encrypted in transit? → **Yes** (HTTPS/TLS to Firebase)
- Do you provide a way for users to request data deletion? → **Yes**
  (in-app delete + leave family, plus email gret521x@gmail.com)

## Data types to declare (all: Collected ✓, Shared ✓*, Required, Purpose: App functionality)

*Shared = with Google Firebase as our hosting provider (service provider),
not sold to anyone.

1. **Personal info → Name**
   Collected: Yes · Shared: Yes · Required (can't opt out) · Purpose: App functionality
2. **Personal info → Email address**
   Collected: Yes · Shared: Yes · Required · Purpose: App functionality
3. **Financial info → Other financial info** (transactions, budgets)
   Collected: Yes · Shared: Yes · Required · Purpose: App functionality
4. **App activity → App interactions** (using the tracker)
   Collected: Yes · Shared: Yes · Required · Purpose: App functionality
5. **Location → Precise location** (only while family sharing is ON)
   Collected: Yes · Shared: Yes · Optional (toggle in Family tab) · Purpose: App functionality

Everything else (contacts, photos, health, etc.): **not collected**.

## Notes for review (if asked)
- No advertising SDKs, no analytics SDKs, no third-party logins besides Google.
- Sign-in is required because the wallet syncs between family devices.
