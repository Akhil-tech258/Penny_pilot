# Penny Planer (Privacy Expense Tracker)

Offline-first Android expense tracker built with Kotlin, Jetpack Compose, and SQLite.

## Features

- **Automatic Notification Detection**: Parses UPI and bank SMS notifications locally on-device from a user-configurable list of monitored apps.
- **Interactive 1-Tap Categorization**: Categorize transactions directly from the notification (`Top Category`, `Others (Type)` inline note, or `Not a payment` / `Duplicate`).
- **Transactions & Analytics**: Search, filter by type or month, view category-wise spending summaries, soft-delete with Undo, and restore from Recently Deleted.
- **Recurring Bills**: Track monthly bills and log a payment once per bill per month.
- **Backups (v3)**: Unencrypted `.ppbackup` export/import via Android Storage Access Framework, with pre-restore confirmation, safety snapshot, and Undo Last Restore.
- **CSV Export**: Share a properly quoted, formula-injection-neutralised `.csv` file via `FileProvider`.
- **App Lock**: Local profile password with cold-start lock and configurable >30s background resume lock.

## Permissions & Why

- `POST_NOTIFICATIONS`: Show interactive categorization and confirmation notifications on Android 13+.
- `BIND_NOTIFICATION_LISTENER_SERVICE` (on `TransactionNotificationListener`): Read incoming notifications from monitored UPI, SMS, and bank apps locally.
- **No `INTERNET` permission**: Penny Planer has zero network access; no telemetry, analytics, or cloud sync.

## Build & Test

Requires JDK 17+ and Android SDK (compileSdk 36, minSdk 26).

```bash
# Linux / macOS
./gradlew testDebugUnitTest assembleDebug

# Windows
gradlew.bat testDebugUnitTest assembleDebug
```

## Backup Format (v3)

Backups use a JSON envelope:

- `format`: `"pennypilot-backup"`
- `version`: `3`
- `payload`: the backup data as a JSON object

Legacy `version == 1` backups remain readable. Password-protected `version == 2` backups cannot be restored by the password-free import flow.

## Privacy Limits

- **Local SQLite database is unencrypted**: Data is stored in app-private SQLite (`privacy_expense_tracker.db`), and exported `.ppbackup` files are unencrypted. Store exported files somewhere private.
- **No cloud recovery**: Exported backup files are plain JSON and can be read by anyone who obtains the file.
