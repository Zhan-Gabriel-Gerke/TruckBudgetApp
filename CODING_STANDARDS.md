# Coding Standards

This file is the standards source for code review. Every rule here is a hard
requirement unless it says "guideline". The specification is
`offline_only_android_budget_tracker_specification.md`.

## 1. Offline and privacy

- No backend, no cloud sync, no network code of any kind.
- `AndroidManifest.xml` must not declare `INTERNET` or any other network
  permission.
- No `SQLCipher`.
- The app's own manifest declares no permissions. The merged app contains
  exactly these three, all added by AndroidX libraries: `USE_BIOMETRIC`, for
  the optional app lock; `USE_FINGERPRINT`, which the Biometric library
  merges in and Android 8 and 9 need; and the app-defined
  `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, which AndroidX core merges in
  to protect the app's own broadcast receivers. No
  other permission may appear in the merged manifest.

## 2. Build and toolchain

- Kotlin only. KSP for Room and Hilt. `kapt` is forbidden, including
  `com.android.legacy-kapt`.
- All Gradle commands run through `./gradlew`. `gradlew` has LF line endings
  and executable permission.
- No Windows paths (`/mnt/c/...`, `C:\`) in any file. `local.properties` is
  git-ignored and contains only the native Linux `sdk.dir`.
- Every file uses LF line endings. The one exception is `gradlew.bat`, which
  keeps the CRLF endings Gradle generates, because `cmd.exe` needs them.
  `.gitattributes` enforces both.
- `minSdk` is 26. `java.time` is available; do not add date-time backports.

## 3. Architecture

- Single module, unidirectional data flow:
  `Room Flow -> Repository -> ViewModel -> Compose UI`.
- Packages: `data` (Room, DataStore, repositories, backup), `domain` (pure
  models and services that hold real rules), `ui` (screens and ViewModels),
  `di`.
- No empty pass-through UseCase classes. A `domain` service exists only when
  it carries real logic.
- Each screen has one ViewModel exposing a single `StateFlow<UiState>`.
- Users cannot enter money in a ViewModel or a screen; parsing happens in
  `domain`.

## 4. Money

- No `Float` or `Double` for monetary amounts in the database, repositories,
  domain, or ViewModels. Monetary values are `Long` minor units.
- User input is parsed with `BigDecimal`, with at most two decimal places, and
  then converted to `Long`. Never `toDouble() * 100`.
- Display formatting always starts from the `Long` value.
- Sole exception: chart entry values passed to the Vico drawing API may be
  converted from `Long` at the point where the chart entries are built. Chart
  labels are formatted from the `Long` values.

## 5. Database

- `accounts` has no mutable balance column. Balances are computed with SQL
  `SUM()` over `transactions`.
- `transactions.amount_minor` is strictly greater than 0; the sign comes from
  the transaction type.
- Foreign keys: `transactions.account_id`, `target_account_id` and
  `category_id` use `ON DELETE RESTRICT`; `monthly_budgets.category_id` uses
  `ON DELETE CASCADE`.
- Indexes on `transactions`:
  `(date_epoch_day DESC, created_at_utc DESC)`, `(account_id)`,
  `(target_account_id)`, `(category_id, date_epoch_day)`.
- Unique index on `monthly_budgets`:
  `(category_id, year_month, currency_code)`.
- Category icons are stored as the string `icon_key`. Never store
  `R.drawable.*` or any resource ID in the database.
- Accounts and categories are soft-deleted with `is_archived`. They are never
  hard-deleted once they have history.
- Accounting dates are stored as `LocalDate.toEpochDay()` (`Long`).
  `created_at_utc` is used only to order transactions within one day.
- `@Database` sets `exportSchema = true`, and the JSON schemas in
  `app/schemas/` are committed. `fallbackToDestructiveMigration()` is
  forbidden.

## 6. Repository validation

Every insert and update of a transaction passes through the repository
validation:

- `amount_minor > 0`.
- For `INCOME` and `EXPENSE`: `category_id` is not null, the category's type
  equals the transaction type, and `target_account_id` is null.
- For `TRANSFER`: `category_id` is null, `target_account_id` is not null, and
  `target_account_id != account_id`.
- A monthly budget belongs to an `EXPENSE` category and has `limit_minor > 0`.

## 7. Preferences and backup

- Preferences use Jetpack DataStore. `SharedPreferences` is forbidden.
- Backup and restore use versioned JSON (`schemaVersion: Int`) through the
  Storage Access Framework (`ActivityResultContracts.CreateDocument`,
  `OpenDocument`). Raw database files are never copied.

## 8. Tests

- All Room DAO, SQL, migration, and repository tests run on the JVM with
  Robolectric and an in-memory Room database, through
  `./gradlew testDebugUnitTest`. No test depends on an emulator or a device.
- Tests construct their subjects directly (in-memory database, temporary
  DataStore, fakes). Hilt is not started in unit tests.

## 9. Guidelines

- Follow the naming, structure, and style of the surrounding code.
- Strings shown to the user live in `strings.xml`.
- Money and category icon mapping helpers are reused, not duplicated.
