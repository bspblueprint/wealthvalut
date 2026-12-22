# WealthVault

**A private, offline-first net-worth and money tracker for India, for Android.**

WealthVault brings your whole financial picture into one app: bank balances, investments, retirement
accounts, gold, loans, insurance, bills and goals. Most of it fills itself in from your bank SMS. There is no
account and no server; everything stays on your phone, behind your fingerprint.

`Kotlin` · `Jetpack Compose (Material 3)` · `Hilt` · `Room` · `DataStore` · `WorkManager` · `AndroidX Biometric` · Android 8.0+ (API 26)

---

## Highlights

- **Net worth, always current:** assets minus loans, with a 30-day trend, asset allocation and financial-health checks.
- **Reads your bank SMS:** balances, spends, income, EMIs, bill payments, EPF and NPS updates. English and Tamil messages.
- **Every Indian instrument:** mutual funds, stocks, ETFs, SGBs, US stocks, ESOP/RSU, EPF, PPF, NPS, FD, RD, gold, property.
- **Loans done properly:** tranches, rate changes, part payments, and a part-payment simulator.
- **Bills that tick themselves off:** recurring bills are marked paid from SMS and leave the reminders and widgets.
- **Goals funded by real investments:** link SIPs, FDs, RDs or PPF to a goal and see if you're on track.
- **Live gold rates, Zerodha Kite sync, colour-coded home-screen widgets.**
- **Private by design:** fingerprint lock, no cloud, no analytics, encrypted backup files you control.

---

## The app at a glance

| Tab | What's there |
|---|---|
| **Home** | Net worth, *Needs attention*, live gold rate, asset allocation, this month's spending, upcoming payments, top holdings, loans, regular bills. Cards can be reordered, collapsed or hidden. |
| **Wealth** | All holdings by type, allocation against your target, investable vs locked money, financial health, foreign investments (LRS), Kite sync. |
| **Goals** | Each goal's inflation-adjusted target, projection, and what it takes to get there. |
| **Money** | Transactions, bills and insights: income and spending by category, monthly averages, biggest expenses, lifetime totals. |
| **More** | Insurance, foreign investments, and Settings (including Zerodha Kite sync). |

---

## Features

### Wealth
- **Market:** mutual funds (daily NAV from AMFI), Indian stocks and ETFs, SGBs, bonds, US stocks (value in USD or INR).
- **ESOP / RSU:** vesting schedule; only vested units count in net worth; perquisite tax estimate.
- **Retirement:** EPF (employee, employer, EPS, VPF), PPF maturity, NPS Tier I / II with corpus and pension estimate.
- **Deposits and cash:** bank accounts, FD and RD with accrued interest and maturity value.
- **Gold:** jewellery and coins by weight and purity, digital gold, gold ETFs and funds, SGBs.
- **Other:** property, vehicles (auto-depreciation), crypto, anything else.
- **Zerodha Kite:** sync holdings through the Kite Connect API (read-only, it never places orders), or import the
  holdings file from Kite Console (`.xlsx`) or Kite web (`.csv`) with no API key at all.

### Goals
- Target in today's money, grown by inflation to the goal date.
- **Link one or many investments** (SIPs, FDs, RDs, PPF, EPF, funds, gold), or part of one (say half an FD).
  Each is projected at its own rate: the deposit's interest rate for FDs, RDs and PPF, the goal's expected return for funds.
- **What it takes:** when short, the extra monthly SIP or one-time amount that closes the gap, and the date the current plan gets there.

### Money
- **Transactions** from SMS, bank and UPI app notifications (optional), statements and manual entry, each with a category.
  One category picker everywhere; rules remember a payee's category.
- **Categories** include EB bill, Broadband, Mobile recharge, Gas bill, Family support, Transfer to spouse, Car and Bike
  maintenance, Can water, and **Borrowed from / Repaid to friends** (interest-free loans that show up under Loans
  and disappear when repaid; neither counts as income or spending).
- **Insights:** totals and savings rate, comparison with the previous period, expenses and income by category, monthly
  averages, the five biggest expenses, trends by month, quarter and year, and lifetime totals.
- **Transaction details:** mode (UPI, IMPS, card, auto-debit…), reference number, account, balance after, time and source.
- **Bank statement import:** CSV or XLSX statements. Rows already in the app (from SMS or notifications) are matched by
  reference number or by amount and date and never added twice; they get the statement's details instead.

### Loans
- Home, car, personal, education, gold, two-wheeler, loans against securities, credit cards, BNPL, hand loans.
- **Accurate home loans:** multiple disbursements, pre-EMI, rate changes, part payments, interest on a daily or
  calendar-month basis, matched to your lender's statement.
- **Part-payment simulator:** raise the EMI or step it up every year, add part payments in any months (one-off or yearly),
  and choose *finish sooner* or *lower EMI* for each. Two part payments added for the same month are joined into one
  entry with the amounts added (one-off and yearly payments stay separate). Shows the new end date, EMI and interest saved, side by side with today's path.
  *How you'd pay* lists the remaining EMIs in groups (e.g. 2 × ₹35K, then ₹5.5L, then the last smaller EMI), and a
  *Month by month* table below Part payments works like a bank's amortisation table: for each month (number and date)
  it shows the EMI, part payment, principal, monthly interest and outstanding balance in full rupees. It scrolls
  sideways on a narrow screen, with a scroll bar under it that you can drag and shows the first 6 months, then *Show all*.
- **Where:** Home's Loans card or the liabilities figure on the net-worth card.
- **CSV import and download:** bring in a whole loan with its history from one file (see *File formats*).

### Bills and reminders
- Regular bills (rent, EB, mobile, broadband, DTH, insurance, EMIs, school fees…) with due dates.
- Paid automatically from SMS: bill-payment confirmations (NPCI / Bharat Connect), recharges (Airtel, Jio, Vi, BSNL),
  auto-debits. A paid bill leaves the reminders, Home and widgets.
- Payment reminders at 9 AM, a few days before and on the due date.
- **Family group:** your spouse (or parents, children) can send their upcoming bills to you by SMS; you review and add them.

### Widgets
- **Net worth rings**, **cash flow**, and **upcoming payments**.
- Upcoming payments are colour-coded: red for spending, green for investing, gold for gold SIPs, mint for money coming in,
  with 30-day totals by colour and a highlight for what's due today or tomorrow. Tap it to open Money › Bills.
  Widgets roll over to the new day at midnight.

### Markets and rates
- **Live gold rates:** 24K, 22K and 18K per gram, per pavan (8 g) and per 10 g, with or without 3% GST. From NSE's gold
  receipt (EGR 999) and the global spot price plus import duty, the same in every city. Refreshed every 5 minutes while
  the app is open. Optionally set your jeweller's difference to see their rate too.
- **NIFTY 50** on Home, **USD-INR** updated automatically, mutual fund NAVs from AMFI.

---

## Privacy and security

- **On your phone only.** All data lives in the app's private storage. No account, no cloud sync, no Google Drive,
  no analytics or third-party SDKs. Android auto-backup is turned off.
- **App lock:** fingerprint, face or phone PIN; locks again after 60 seconds in the background. Erasing data needs the biometric.
- **SMS:** messages are read on the phone and never stored. Only balances, amounts, dates and the **last 4 digits** of
  accounts are kept; names, PAN, Aadhaar and phone numbers are never saved.
- **Secrets** (Kite API key and token) are encrypted with a key held in the Android Keystore.
- **Screens** can't be captured (`FLAG_SECURE`), and *Hide amounts* masks every figure.
- **Encrypted backups (`.wvb`):** AES-256-GCM with a PBKDF2 key from your password. Save them anywhere you like;
  restore on a new phone from the first screen. **Export one regularly:** nothing is kept anywhere else.
- **Network use is limited to prices and your own accounts:** AMFI (NAVs), NSE (index and gold), xaus.com (gold spot),
  frankfurter.dev / open.er-api.com (USD-INR), Zerodha Kite (only if you connect it), TNEB (bill check, on request).

**Permissions:** SMS (read, to track balances and spends), notifications (reminders), biometrics, internet.
Reading bank app notifications is optional and off by default.

---

## Building

### From your phone, with GitHub Actions
1. Put the project in a GitHub repository with the workflow in `.github/workflows/`. This repository is **public**;
   a public repository also keeps build artifacts out of your Actions storage quota. Your signing key stays in the
   repository secrets and is never visible to others.
2. Add the repository secrets for your signing key, so every new build installs over the old one and keeps your data:
   - `KEYSTORE_BASE64`: your keystore file, base64-encoded
   - `KEYSTORE_PASSWORD`
   - `KEY_ALIAS` and `KEY_PASSWORD` (optional: the keystore's key and password are used when they're empty)
3. Push to `main` or run the workflow from the **Actions** tab, then download the APK from the run's **Artifacts**.

> Keep the same keystore forever. An APK signed with a different key can't install over the existing app.

### Updates from inside the app
Every build of `main` that is signed with the permanent key is published as a GitHub Release
(`v1.0.<build number>`, with the normal and the debug APK). Since the repository is public, these releases are
public too: anyone can see the code and download the APKs, while your data stays on your phone. In the app,
**Settings › App updates** reads the newest release with a fine-grained GitHub token you make yourself
(Resource owner `bspblueprint`, Only select repositories › `wealthvalut`, Permissions › Contents › Read-only)
and paste there. (The app still asks for this token, though a public repository's releases no longer need one.) The app downloads the APK,
checks it is signed with the same key, and opens Android's installer; you confirm every install, and your data
stays. The token is kept encrypted on the phone (Android Keystore) and sent only to api.github.com.
The version code is the GitHub build number, so each build counts as newer than the last.

### With Android Studio
Open the project in Android Studio (Ladybug 2024.2 or newer, JDK 17), let Gradle sync, and run **app**.

```bash
gradle testDebugUnitTest   # unit tests
gradle assembleDebug       # debug APK
gradle assembleRelease     # release APK (needs the signing variables above)
```

No API keys or Google Cloud setup are needed.

---

## File formats

### Loan history CSV (Loans › Import CSV, or a loan's page)
Settings as `key,value`, then events as `date,type,amount,option,note`. **Get sample** on the Loans page saves a filled-in example.

```csv
name,Home loan
type,HOME_LOAN
lender,Example Bank
sanctioned,2500000
tenure_months,240
start_rate,8.50
first_disbursement,2024-04-10
first_emi,2024-05-05
emi_day,5
interest_cycle,CALENDAR
date,type,amount,option,note
2024-04-10,DISBURSEMENT,1500000,KEEP_EMI,First tranche
2025-06-01,RATE,8.25,KEEP_EMI,Repo rate cut
2026-03-20,PART_PAYMENT,200000,KEEP_EMI,Bonus
```

Event types: `DISBURSEMENT`, `PART_PAYMENT`, `RATE`, `EMI`, `INTEREST_PAID`, `BALANCE`. Options: `RECALC_EMI` or `KEEP_EMI`.
Dates as `2026-01-31` or `31-JAN-2026`. *Download CSV* on a loan writes the same format, so a downloaded file recreates the loan.

### Zerodha holdings (Kite screen › Import holdings file)
- Kite Console › Portfolio › Holdings › Download (`.xlsx`): Equity and Mutual Funds sheets.
- Kite web › Holdings › Download (`.csv`): Instrument, Qty., Avg. cost, LTP.

### Bank statements (Settings › Accounts & cards › Import bank statement)
CSV or XLSX exports from net banking. Columns are detected by name (date, description, debit, credit, balance).

---

## Project structure

```
app/src/main/java/com/wealthvault/app/
├── domain/      Pure Kotlin, no Android, unit-tested
│   ├── model/   Assets (field specs per instrument), liabilities, insurance, goals, transactions, categories
│   ├── calc/    Finance maths, loan simulator, part-payment planner, goal funding, insights, upcoming payments
│   ├── sms/     SMS parsers (bank, UPI, card, EPF, NPS, recharges, bill payments) and the sync planner
│   ├── kite/    Kite holdings mapping and file import
│   └── market/  Gold prices, FX
├── data/        Room database, settings, repository, SMS sync, market data, Kite, reminders, family group
├── core/        Indian number formatting, backup encryption
├── widget/      Home-screen widgets
└── ui/          Compose screens: dashboard, portfolio, goals, money, liabilities, insurance, gold, kite, settings
```

Every instrument declares its fields as a list of `FieldSpec`s (`domain/model/AssetType.kt`), and one generic editor
renders all forms. Adding a field is one line.

## Tests

The domain layer (finance maths, SMS parsing, loan simulation, insights, file imports, backup crypto) is covered by
more than 240 JVM unit tests: `gradle testDebugUnitTest`. Test data is made up; no real account numbers, phone
numbers or amounts are used anywhere in the code.

## More detail

The finer points of every feature, and the history of changes, are in [docs/feature-notes.md](docs/feature-notes.md).

---

*Personal project. Figures are estimates for planning, not financial, tax or legal advice.*
