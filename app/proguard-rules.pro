# MoneyTracker release keeps (minify is ON — see build.gradle.kts).
# Firebase / Room / Compose ship their own consumer rules; these cover ours.

# osmdroid: no consumer rules shipped — keep the map stack whole.
-keep class org.osmdroid.** { *; }

# Our Firestore/Room models are mapped manually (no reflection), but keep the
# data + sync model names stable for crash-log readability.
-keep class com.example.moneytracker.data.** { *; }
-keep class com.example.moneytracker.sync.Bill { *; }
-keep class com.example.moneytracker.sync.Place { *; }
-keep class com.example.moneytracker.sync.Trip { *; }
-keep class com.example.moneytracker.sync.TripPoint { *; }

# Enums restored by name from prefs (ThemeMode / AppTheme).
-keep enum com.example.moneytracker.ui.theme.** { *; }
