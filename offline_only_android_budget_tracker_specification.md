# Offline-Only Android Budget Tracker — Technical Specification

## 1. Overview
A fast, local-first, **offline-only** personal finance and budget tracking app for Android.
- **No backend, no cloud sync, no network permissions required.**
- All data is stored locally on the device using **Room (SQLite)**.
- The app must support multiple accounts, income/expense tracking, inter-account transfers, monthly category budgets, analytics, and manual local JSON backups.

---

## 2. Tech Stack
- **Language & Async:** Kotlin, Coroutines, `Flow` / `StateFlow`
- **UI:** Jetpack Compose + Material 3
- **Database:** Room (SQLite) with **KSP** (strictly no KAPT)
- **Preferences:** Jetpack DataStore (Preferences) — for theme, default currency, and biometric lock flag (no `SharedPreferences`)
- **Dependency Injection:** Hilt
- **Navigation:** Navigation Compose with type-safe routes (`kotlinx.serialization`)
- **Charts:** Vico (native Compose charting library)
- **Minimum SDK:** `minSdk = 26` (Android 8.0+ for native `java.time` support)

---

## 3. Architecture
Use a clean, pragmatic **single-module** architecture following **Unidirectional Data Flow (UDF)**. Avoid unnecessary boilerplate (do not create empty pass-through UseCase classes).

- **`data`:** Room `@Entity`, `@Dao`, `AppDatabase`, `DataStore`, Repository implementations, and JSON Backup/Restore service (using Android SAF).
- **`domain`:** Pure Kotlin models and business logic services *only* where real rules exist (e.g., transaction validation, transfer handling, budget progress calculation). If no logic is needed, `ViewModel` may call the `Repository` directly.
- **`ui`:** Jetpack Compose screens + `ViewModel` exposing a single `StateFlow<UiState>`.
  - Reactive pipeline: `Room Flow` -> `Repository` -> `ViewModel` -> `Compose UI`.

---

## 4. Database Schema (Room / SQLite)

### 4.1. `accounts`
Stores user accounts (cards, cash, savings).
> **CRITICAL:** Do **NOT** store a mutable `current_balance` column. Balances must always be computed dynamically via SQL `SUM()` over `transactions`.

| Column | Kotlin / SQLite Type | Rules & Constraints |
| :--- | :--- | :--- |
| `id` | `Long` (PK, autoGenerate) | Unique account ID |
| `name` | `String` | Display name (e.g., "Main Card", "Cash") |
| `type` | `String` (Enum) | `CASH`, `CARD`, `SAVINGS` |
| `currency_code` | `String` | ISO 4217 code (e.g., `EUR`, `USD`, `RUB`) |
| `initial_balance_minor` | `Long` | Starting balance in minor units (cents). Can be negative. |
| `is_archived` | `Boolean` (`0`/`1`) | Soft-delete flag. Never hard-delete accounts with history. |
| `created_at_utc` | `Long` | Unix timestamp in milliseconds |

### 4.2. `categories`
Stores income and expense categories.

| Column | Kotlin / SQLite Type | Rules & Constraints |
| :--- | :--- | :--- |
| `id` | `Long` (PK, autoGenerate) | Unique category ID |
| `name` | `String` | Display name (e.g., "Groceries", "Salary") |
| `type` | `String` (Enum) | `INCOME` or `EXPENSE` |
| `icon_key` | `String` | String identifier (e.g., `"ic_food"`). **Never store `R.drawable.*` Int IDs.** |
| `color_hex` | `Long` | ARGB color value (e.g., `0xFF4CAF50`) |
| `is_archived` | `Boolean` | Soft-delete flag to preserve historical reports |

### 4.3. `transactions`
Unified ledger for all financial operations.

| Column | Kotlin / SQLite Type | Rules & Constraints |
| :--- | :--- | :--- |
| `id` | `Long` (PK, autoGenerate) | Unique transaction ID |
| `type` | `String` (Enum) | `INCOME`, `EXPENSE`, `TRANSFER` |
| `amount_minor` | `Long` | **Strictly `> 0`.** Sign is determined by `type`. |
| `account_id` | `Long` (FK → `accounts.id`) | Source account (or target for `INCOME`). `ON DELETE RESTRICT`. |
| `target_account_id` | `Long?` (FK → `accounts.id`) | Required for `TRANSFER` only; `NULL` otherwise. `ON DELETE RESTRICT`. |
| `target_amount_minor` | `Long?` | Credited amount for `TRANSFER` (supports multi-currency transfers; equals `amount_minor` or `NULL` if same currency). |
| `category_id` | `Long?` (FK → `categories.id`) | Required for `INCOME`/`EXPENSE`; strictly `NULL` for `TRANSFER`. `ON DELETE RESTRICT`. |
| `date_epoch_day` | `Long` | `LocalDate.toEpochDay()`. Accounting date independent of timezones. |
| `note` | `String?` | Optional user comment |
| `created_at_utc` | `Long` | UTC timestamp in ms for deterministic sorting within the same day |

### 4.4. `monthly_budgets`
Monthly spending limits per expense category.

| Column | Kotlin / SQLite Type | Rules & Constraints |
| :--- | :--- | :--- |
| `id` | `Long` (PK, autoGenerate) | Unique budget ID |
| `category_id` | `Long` (FK → `categories.id`) | Must reference an `EXPENSE` category. `ON DELETE CASCADE`. |
| `year_month` | `String` | Format `YYYY-MM` (e.g., `"2026-12"`) |
| `currency_code` | `String` | ISO 4217 currency code |
| `limit_minor` | `Long` | Monthly limit in minor units, strictly `> 0` |

- **Unique Index:** `(category_id, year_month, currency_code)`

### 4.5. Required Indexes (`@Entity(indices = [...])`)
- `transactions(date_epoch_day DESC, created_at_utc DESC)` — transaction feed & monthly filtering
- `transactions(account_id)` — balance calculation & FK lookups
- `transactions(target_account_id)` — incoming transfer lookups
- `transactions(category_id, date_epoch_day)` — category reports & budget progress

---

## 5. Reference SQL Queries (Room DAO)

### 5.1. Active Accounts with Live Calculated Balance (`Flow`)
```sql
SELECT
  a.id,
  a.name,
  a.type,
  a.currency_code,
  a.initial_balance_minor
    + COALESCE((
      SELECT SUM(
        CASE
          WHEN t.type = 'INCOME' THEN t.amount_minor
          WHEN t.type IN ('EXPENSE', 'TRANSFER') THEN -t.amount_minor
          ELSE 0
        END
      )
      FROM transactions t
      WHERE t.account_id = a.id
    ), 0)
    + COALESCE((
      SELECT SUM(COALESCE(t.target_amount_minor, t.amount_minor))
      FROM transactions t
      WHERE t.type = 'TRANSFER' AND t.target_account_id = a.id
    ), 0) AS current_balance_minor
FROM accounts a
WHERE a.is_archived = 0
ORDER BY a.created_at_utc ASC;
```

### 5.2. Monthly Expenses by Category (Excluding Transfers, Single Currency)
```sql
SELECT
  c.id AS category_id,
  c.name AS category_name,
  c.icon_key,
  c.color_hex,
  SUM(t.amount_minor) AS total_minor
FROM transactions t
INNER JOIN categories c ON c.id = t.category_id
INNER JOIN accounts a ON a.id = t.account_id
WHERE t.type = 'EXPENSE'
  AND a.currency_code = :currencyCode
  AND t.date_epoch_day BETWEEN :startEpochDay AND :endEpochDay
GROUP BY c.id
ORDER BY total_minor DESC;
```

---

## 6. Strict Rules & Invariants for Code Generation

1. **No `Float` or `Double` for Money:**
   - All monetary values in DB, Domain, and ViewModel must be `Long` (minor units, e.g., `$12.50` = `1250L`).
   - Parse user input strings using `BigDecimal` (strictly validating up to 2 decimal places) before converting to `Long`. Never use `toDouble() * 100`.
2. **Strict Transaction Validation (Repository Layer):**
   - `amount_minor` must be `> 0`.
   - For `INCOME` / `EXPENSE`: `category_id != null`, category's `type` must match transaction's `type`, and `target_account_id == null`.
   - For `TRANSFER`: `category_id == null`, `target_account_id != null`, and `target_account_id != account_id`.
3. **No Android Resource IDs in Database:**
   - Store icon keys as strings (`"ic_groceries"`, `"ic_salary"`) and map them to Compose `ImageVector` / `DrawableRes` in the UI layer.
4. **Safe Migrations & Build Tools:**
   - **Never** use `fallbackToDestructiveMigration()` in production builds.
   - Always set `exportSchema = true` in `@Database` and commit Room JSON schemas to Git.
   - Use **KSP** for Room and Hilt; do not use `kapt`.
5. **Timezone-Safe Accounting Dates:**
   - Store the accounting date as `LocalDate.toEpochDay()` (`Long`). Use `created_at_utc` only for ordering transactions within the same day.
6. **Local Backup & Restore:**
   - Implement manual Export/Import to a versioned JSON file (`schemaVersion: Int`) using Android's **Storage Access Framework (SAF)** (`ActivityResultContracts.CreateDocument` / `OpenDocument`). Do not naively copy raw `.db` files while WAL is active.
7. **Privacy:**
   - Do not add `SQLCipher` initially. Use Android's native `BiometricPrompt` for optional app lock.

---

## 7. Phased Implementation Plan
Build and verify compilation/tests after each phase. Do not generate the entire app in one shot.

- **Phase 1 — Project Setup:** Gradle config (Kotlin, Compose, Material 3, Room + KSP, Hilt, Navigation Compose, DataStore), basic theme, and an empty compiling app shell.
- **Phase 2 — Data Layer & Tests:** Room Entities, DAOs, `AppDatabase` with `exportSchema = true`, pre-populated default categories, Repository with validation, and unit/instrumented tests for balance calculation and transfers.
- **Phase 3 — Core UI (MVP):** Accounts screen, Add/Edit Transaction sheet (Income, Expense, Transfer), and Transaction Feed with reactive balances.
- **Phase 4 — Budgets, Charts & Backup:** Monthly budget limits with progress indicators, Vico spending charts, and JSON Export/Import via SAF.