# Continue the Penny Pilot work

The repository is ALREADY cloned and open in this workspace, and a previous AI agent may have changed some files. That agent got disconnected and you have none of its context.

## Do this first
- Do NOT clone the repo again or create a new copy.
- Do NOT run git reset, git checkout/restore, git clean, git stash or git pull. Uncommitted changes are real work and must be kept.
- Confirm you are in the Penny_pilot root folder. If you are not, stop and ask me.
- Run git status, git log and git diff, and check untracked files.
- Compare those changes with the task below. Some may be half-finished or broken, even if committed.
- Build and run the tests to see the current state.
- Give me a short list (done, partly done, not started), then continue from where it stopped without waiting. Don't redo work that is already correct.

The full task follows. Everything you need is here; you don't need any other task file.

---


You are working in the repository `Akhil-tech258/Penny_pilot` (Kotlin, Jetpack Compose, raw SQLite, package `com.privacyexpense.tracker`, reviewed at commit `d7f4c3e`). Complete every phase below in one run.

## Rules

- Read every file you change before editing it. If the code differs from this brief, trust the code and report the difference.
- Keep the package name, visual design, Telugu branding and offline-only behaviour. Do NOT add the INTERNET permission.
- No new libraries, except a test-only `org.json:json` dependency if unit tests need it.
- Existing users' data must survive the update. Existing v1 backup files must still restore.
- Build and test after each phase: `./gradlew testDebugUnitTest assembleDebug` (Windows: `gradlew.bat`). Fix failures before continuing. Never delete or weaken a test to make it pass.
- Commit after each phase. Do not push.
- If you cannot build (missing JDK 17+ or Android SDK), say so clearly. Do not claim anything was verified.

## Phase 1: Backup and restore (highest priority)

Files: `MainActivity.kt`, `data/security/CryptoManager.kt`, `data/db/AppDatabaseHelper.kt`, `ui/screens/BackupSettingsScreens.kt`, `ui/screens/WelcomeAuthScreens.kt`.

1. Remove the hardcoded `"local_backup_key"` from export. Export asks for a backup password (minimum 8 characters, typed twice) and warns that a forgotten password cannot be recovered. Keep this password only in memory (a ViewModel). Never save or log it.
2. New format v2: JSON with `format="pennypilot-backup"`, `version=2`, `kdf="PBKDF2WithHmacSHA256"`, `iterations=600000`, `salt`, `iv`, `payload` (Base64). Use AES-256-GCM and pass the header fields as AAD. On restore, reject iteration counts outside 100,000 to 2,000,000.
3. Legacy: only when the wrapper has `version == 1` with `salt` and `payload`, decrypt with `"local_backup_key"` and the old parameters. Keep that constant private and named as legacy read-only.
4. Delete the fallback that imports the raw file as plain JSON.
5. Payload v2 includes: displayName, categories, transactions (all statuses), recurring bills, blocked patterns, app settings. Do not include the password hash or salt.
6. Validate the whole payload before touching the database: required arrays present, required fields and types correct, amounts finite and not negative, enum values known. `{}` or `{"payload":"x"}` must fail.
7. Before replacing data, show a confirmation with the backup date and record counts, compared with current counts.
8. Before replacing data, write a safety snapshot to app-private storage (`filesDir`) and offer "Undo last restore".
9. Replace all tables inside one SQLite transaction. Any failed insert (`insert` returns -1) rolls everything back.
10. Profile: never overwrite an existing device profile. For a v1 file on a fresh install, restore its profile. For v2 on a fresh install, restore the data, then open Create Profile with the name prefilled. Saving a profile must not clear the restored data.
11. Return a typed result: Success(counts), WrongPasswordOrDamaged, NotABackup, UnsupportedVersion, TooLarge (over 20 MB), IoError. Show a clear message for each, on both the Backup screen and the Welcome screen. Errors use error styling, not the green box.
12. Run key derivation, file IO and database work on `Dispatchers.IO` with a progress indicator. Block double taps.
13. A null output stream is an error, not success. Open with mode `"wt"`.
14. Default filename `pennypilot-yyyy-MM-dd.ppbackup`, using `CreateDocument("application/octet-stream")`.
15. Show "Last backup: <date>" on the Backup screen. "Clear All Transactions" offers a backup first.

Tests: v2 round trip; wrong password; tampered header and payload; v1 fixture restores; plain JSON rejected; `{}` rejected; a failed import leaves old data unchanged. Keep the validation and parsing logic in pure Kotlin so it can be unit tested.

## Phase 2: Lock and data safety

1. "Reset Profile" currently deletes only the profile row, so a new profile sees all old data. Make it wipe all tables, preferences and the safety snapshot, after the user types `DELETE`.
2. Restore from the Welcome screen must not let anyone replace the data of an existing profile without that profile's password.
3. "App Lock on Resume": persist the setting and, when on, require the password after the app has been in the background for more than 30 seconds, and on cold start.
4. Persist "Transaction Detection" and "Vibration" and make them work. The listener returns early when detection is off. Vibration uses separate notification channels.
5. Change the text "Added to local encrypted database" to "Saved on this device". The database is not encrypted.

## Phase 3: Detection accuracy

Files: `service/TransactionDetectionEngine.kt`, `service/TransactionNotificationListener.kt`, `AppDatabaseHelper.kt`.

1. Bug: ignore keyword `"refer"` matches "reference", so messages with "UPI Reference No" are dropped. Match whole words or phrases with word boundaries for all ignore keywords, keeping "refer"/"referral" blocked.
2. Ignore messages that are not completed transactions: failed, declined, unsuccessful, "will be debited", autopay mandate notices, "has requested", "requesting". A completed refund or reversal credit must still be detected.
3. "unpaid" and "prepaid" must not count as "paid".
4. Add word boundaries to `Rs`/`INR` in the amount pattern, and do not pick an "Avl Bal" figure as the amount.
5. Read notifications only from a monitored-apps list. Defaults: Google Pay (`com.google.android.apps.nbu.paisa.user`), PhonePe (`com.phonepe.app`), Paytm (`net.one97.paytm`), CRED (`com.dreamplug.androidapp`), BHIM (`in.org.npci.upiapp`), Google Messages (`com.google.android.apps.messaging`), Samsung Messages (`com.samsung.android.messaging`), AOSP Messages (`com.android.mms`). Add a Settings screen to add or remove apps, including bank apps.
6. Read `EXTRA_BIG_TEXT` before `EXTRA_TEXT`, read the title as CharSequence, and skip group summaries and ongoing notifications.
7. Deduplication: if both messages have reference numbers and they differ, they are NOT duplicates. Remove the "same source app means duplicate" rule; treat it as a duplicate only when the normalised text is identical. Cross-channel (UPI app and bank SMS) matching stays.
8. A reply note must not overwrite the `Ref:` number in `description`; keep both.

Tests: add one for each case above, including two different ₹20 payments within 3 minutes.

## Phase 4: Notification, delete and share behaviour

1. Android shows at most 3 notification actions, so the 4th ("Already Done?") is hidden. Show: top category, "Others (Type)", "Not a payment". For possible duplicates: "Duplicate", "Others (Type)", "Not a payment".
2. Delete, Duplicate and Not a payment become soft delete using `TransactionStatus.DELETED`. Add Undo and a "Recently deleted" list.
3. "Not a payment" must not permanently block a merchant name by substring. Block the normalised message template (amounts and digits removed), and add a Settings screen to view and remove blocks. Never block "Sender" or "Unknown Merchant". Keep the old table readable and let users remove old entries.
4. Notification taps must open the Transactions screen (handle `EXTRA_NAVIGATE_TO`) after unlock.
5. Sharing an image currently says "Receipt captured" but saves nothing. Open the Add Transaction dialog instead, or remove the image filter. Remove the `*/*` share filter. Unparsed shared text opens the Add dialog. Do not process the same share again on rotation.

## Phase 5: Cleanup and features

1. CSV export: share a real `.csv` file through `FileProvider`, quote every field, and neutralise cells starting with `= + - @`.
2. "Mark Paid" can be logged only once per bill per month.
3. Add a month filter and a category-wise spending summary.
4. Add `README.md`: features, permissions and why, build steps, backup format, privacy limits.
5. Remove the unused `RECEIVE_BOOT_COMPLETED` permission and the unused intent filter action on the receiver if nothing needs them.

Leave for later (list in your report, do not do now): storing money as paise instead of Double, database encryption, budgets, bill reminders, release minification.

## Final report

For each numbered item: done, partly done, or skipped, with the reason. Include the test and build output summary, and a manual test checklist for a real phone (export, uninstall, reinstall, restore; restore an old v1 file; real UPI and SMS notifications).
