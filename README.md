# Budget App

A simple, private, **offline** budget planner for salaried people (Android). All data stays on the phone, with no account and no internet needed. 10 languages, and any currency (the sign only, no conversion).

App design by **Muhammad Shakeel** · WhatsApp 03184097608

## Features
- **Home dashboard**: remaining money this month, income / spent / saved, safe-to-spend per day until payday, plus a month switcher. Cards with nothing in them stay hidden
- **Short forms**: only the needed fields, the rest folded under "More" (`Form.more`), and tap-to-pick icons (`Form.icon`)
- **Monthly salary** counted automatically, plus extra income (bonus, freelance, etc.)
- **Expenses** by category, paid with cash, bank, JazzCash/Easypaisa or a credit card
- **Category budgets** with warnings at 80% and when you go over
- **Recurring bills** (rent, utilities, internet, fees). Each has a due day and month (December's bill can be due in January). One tap on "Mark paid" (Home or the bills list) adds the expense, with Undo; hold it for a different amount
- **Credit cards**: outstanding balance, limit used, due date, minimum due and payments
- **Loans, per person**: money you borrowed (total owed, repayments, next payment date) and money others borrowed from you (total to receive, money received)
- **To-do list** for the month, with unfinished items carried over
- **Next month expense plan**: planned items per category, income vs plan, plan vs actual, quick fill from bills / last plan / last month's spending, and turn a plan into budgets
- **Savings** tab: monthly target, goals with progress and a monthly plan (months left), add / withdraw, and a monthly chart
- **Reports**: category donut, change vs last month, and a 6-month income / spent / saved trend
- **Daily reminders** (9 AM) for bills, card payments, loan repayments and to-dos
- **Backup & restore** (JSON file, can be saved to Google Drive) and **CSV export** for Excel
- **App lock** with a PIN
- **10 languages** (More → Language), right-to-left in Urdu and Arabic. New texts: write them in English, add the Urdu line to `Urdu.kt` and a line `English<TAB>translation` to every file in `app/src/main/assets/lang/`. Plurals are written `one||many`; keep `{0}` and `Rs` as they are
- **Currency** (More → Currency): `Cur.kt`. Amounts are never converted
- **Company work**: companies you build websites for, projects under each with an amount and a status (Not Paid / Paid), totals at the end of every list; Paid projects count as income
- **PDF reports**: pick from–to dates and one company or all, with status and totals, then send on WhatsApp in one tap
- **In-app updates** from https://budget.learnfastacademy.site/ (see *Releasing an update*)

## Releasing an update
1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Build a signed APK with the **same signing key** as before (`tools/offline-build/build_apk.sh` with `KEYSTORE=...`). Android refuses updates signed with a different key.
3. Upload it to the site's `public_html/budget/` as `BudgetApp.apk`.
4. Update `version.json` in the same folder:
   ```json
   {"versionCode": 2, "versionName": "1.1", "apk": "BudgetApp.apk", "sha256": "<sha256 of the APK>", "notes": "What's new"}
   ```
   The app checks this file once a day and from *More → Check for updates*. It only installs an APK whose SHA-256 matches.

## Build
Android Studio: open the project and run `app`. From the command line: `./gradlew assembleDebug`.

GitHub Actions builds a debug APK on every push (see the *Actions* tab → *BudgetApp-debug* artifact).

`tools/offline-build/build_apk.sh` builds a signed APK without the Android Gradle Plugin (it uses Ubuntu's `aapt`, `dalvik-exchange`, `zipalign` and `apksigner`). It's for machines that can't reach Google's SDK servers.

## Tech
Kotlin, Android framework views (no external libraries), SQLite. minSdk 26 (Android 8.0), targetSdk 34.
