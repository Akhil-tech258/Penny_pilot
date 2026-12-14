# Penny Pilot (Privacy Expense Tracker)

Offline-first Android expense tracker built with Kotlin, Jetpack Compose, and SQLite.

## Features

- **Automatic Notification Detection**: Parses UPI and bank SMS notifications locally on-device from a user-configurable list of monitored apps.
- **Interactive 1-Tap Categorization**: Categorize transactions directly from the notification (`Top Category`, `Others (Type)` inline note, or `Not a payment` / `Duplicate`).
- **Transactions & Analytics**: Search, filter by type or month, view category-wise spending summaries, soft-delete with Undo, and restore from Recently Deleted.
- **Recurring Bills**: Track monthly bills and log a payment once per bill per month.
- **Encrypted Backups (v2)**: Password-protected AES-256-GCM `.ppbackup` export/import via Android Storage Access Framework, with pre-restore confirmation, safety snapshot, and Undo Last Restore.
- **CSV Export**: Share a properly quoted, formula-injection-neutralised `.csv` file via `FileProvider`.
- **App Lock**: Local profile password with cold-start lock and configurable >30s background resume lock.

## Permissions & Why

- `POST_NOTIFICATIONS`: Show interactive categorization and confirmation notifications on Android 13+.
- `BIND_NOTIFICATION_LISTENER_SERVICE` (on `TransactionNotificationListener`): Read incoming notifications from monitored UPI, SMS, and bank apps locally.
- **No `INTERNET` permission**: Penny Pilot has zero network access; no telemetry, analytics, or cloud sync.

## Build & Test

Requires JDK 17+ and Android SDK (compileSdk 36, minSdk 26).

```bash
# Linux / macOS
./gradlew testDebugUnitTest assembleDebug

# Windows
gradlew.bat testDebugUnitTest assembleDebug
```

## Backup Format (v2)

Encrypted backups use a JSON envelope:

- `format`: `"pennypilot-backup"`
- `version`: `2`
- `kdf`: `"PBKDF2WithHmacSHA256"`
- `iterations`: `600000` (restore accepts `100000..2000000`)
- `salt`: Base64-encoded 16-byte random salt
- `iv`: Base64-encoded 12-byte random IV
- `payload`: Base64-encoded AES-256-GCM ciphertext with header fields bound as AAD

Legacy `version == 1` backups remain readable for backward compatibility.

## Privacy Limits

- **Local SQLite database is unencrypted**: Data is stored in app-private SQLite (`privacy_expense_tracker.db`). Only exported `.ppbackup` files and password hashes (PBKDF2) are cryptographically protected.
- **No cloud recovery**: If you forget your backup password, the `.ppbackup` file cannot be decrypted.
