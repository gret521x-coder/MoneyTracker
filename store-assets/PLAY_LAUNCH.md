# Google Play launch walkthrough (dizzy-proof edition)

Everything technical is done. What remains needs YOUR Google account and $25.

## Step 0 — Know the big rule ⚠️
New Play accounts must run a **14-day closed test with 20+ testers** before
going public. Start recruiting now: wife + family + friends with Gmail (20
total). They just install your test version and keep it 14 days.

## Step 1 — Developer account ($25 one-time)
1. Go to **play.google.com/console** → sign in with your Google account.
2. Pay $25, verify your identity (ID + a small test charge).
3. Wait for approval (usually hours to a couple days).

## Step 2 — Create the app
1. Play Console → **Create app**.
2. App name: `Money Tracker – Family Budget` · Language: English (US).
3. App or game: **App** · Free or paid: **Free**.
4. Declarations: no COVID/news, no government affiliation (all "No").
5. Create.

## Step 3 — Fill the dashboard checklist
Work top to bottom in **Dashboard → Set up your app**:

- **App access:** login required → provide a demo Google account
  (create a spare Gmail, sign it into a test family) + write:
  "Sign in with the provided Google account, then tap Create family."
- **Ads:** **No, my app does not contain ads**.
- **Content rating:** complete the questionnaire (Finance, no objectionable
  content) → expect **Everyone**.
- **Target audience:** 18+ (or 13+, your call), no children targeting.
- **News apps:** No. **COVID contact tracing:** No.
- **Data safety:** fill exactly per `DATA_SAFETY.md` in this folder.
- **Government apps:** No. **Financial features:** declare that users track
  their own budgets manually (no loans/crypto/banking services provided).
- **Health:** No health features.
- **Privacy policy:** paste `https://gret521x-coder.github.io/MoneyTracker/privacy.html`.

## Step 4 — Store listing
Grow → Store presence → Main store listing. Copy everything from
`LISTING.md`, upload `icon-512.png`, `feature-1024x500.png`, and 2–4 phone
screenshots you take yourself. Save.

## Step 5 — Upload the bundle (closed testing first!)
1. Release → Testing → **Closed testing** → Create new release.
2. Upload **`MoneyTracker-v1.4.aab`** (from this repo's main branch).
   - Play App Signing: accept the default (Google manages the final key).
   - Your existing sideloaded app uses our own key, so the Play version is
     a fresh install: **export a backup first** (account dialog → Export),
     install from Play, then Import it back.
3. Add your 20 testers (email list) → review → roll out to closed testing.
4. Wait 14 days with testers opted in.

## Step 6 — Production
After the closed test qualifies: Release → Production → Create release →
reuse the same AAB (or a newer one) → roll out. 🎉

## Later updates
Bump version → tag `v1.5` → GitHub Release auto-builds the sideload APK.
For Play, run the **Build Play AAB** workflow, download the new `.aab`,
upload it to Production. Same version number everywhere.
