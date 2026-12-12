# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Stack

Delegated: fixed by the technical specification
(`offline_only_android_budget_tracker_specification.md`): Kotlin, Coroutines
and Flow, Jetpack Compose with Material 3, Room with KSP, Hilt, Jetpack
DataStore, Navigation Compose with type-safe routes, Vico charts. Minimum
Android 8.0 (API 26).

## Users

Inferred from the specification: one person managing their own money on their
own phone, with several accounts (for example a main card, cash, savings) and
monthly spending limits. No sign-in, no shared households, no multiple users.

Open: the repository is named "TruckBudgetApp", but the specification's
examples are general personal finance (groceries, salary, main card, cash).
Nothing in the specification is specific to trucks or a business. Treat the
product as a general personal budget tracker until the owner says otherwise.

## Product Purpose

A fast, local-first budget tracker that works with no connection and keeps all
data on the device. It lets the user record income, expenses, and transfers
between accounts, set a monthly limit per expense category, see where money
went, and keep a manual backup they control. Success means entering a
transaction takes seconds, every account balance is always correct, and the
user never needs an account or a network to use the app.

## Positioning

No backend, no cloud sync, no network permission. The app cannot send data
anywhere, and backups are files the user creates and keeps.

## Operating Context

- Used in short sessions, often on the move, to record a transaction right
  after it happens.
- Reviewed at least monthly against per-category budgets and a spending
  chart.
- Multiple accounts may be in different currencies (the specification's
  examples are EUR, USD, RUB); transfers between accounts can convert amounts.
- Backups are manual exports to a JSON file, restored from that file.
- An optional app lock uses the device biometric prompt.

## Capabilities and Constraints

- Accounts of type cash, card, savings, each with a starting balance and a
  currency. Balances are always computed from the transaction history.
- Transactions of type income, expense, transfer, each with an accounting
  date and an optional note.
- Categories for income and expense, with default categories created on first
  launch. Categories and accounts can be archived but their history is kept.
- A monthly limit per expense category and currency.
- Spending analytics by category and month, excluding transfers.
- Manual export and import of all data as a versioned JSON file.
- Settings for theme, default currency, and the biometric lock.
- Monetary amounts are whole minor units (cents). The user may enter at most
  two decimal places.
- No database encryption in this version.

Open: the app's display name, the list of default categories, and the default
currency for a new installation are not fixed by the specification.

## Brand Commitments

None confirmed. "Budget Tracker" is a working name.

## Evidence on Hand

- `offline_only_android_budget_tracker_specification.md`: the complete
  technical specification, including the database schema and reference SQL.
- No screenshots, icons, logos, sample data, or user research exist. Do not
  invent any.

## Product Principles

1. The numbers are correct: balances and totals come from the stored
   transactions, never from a cached field.
2. Works alone: every feature is usable with no connection and no account.
3. Fast to record: adding a transaction is the main action and takes the
   fewest steps.
4. The user keeps control: data stays on the device, and backups are files
   the user chooses to create.
5. History is never lost: accounts and categories are archived, not deleted.
