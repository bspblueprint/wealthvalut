# WealthVault: detailed feature notes

The history of changes and the finer points of each feature. For the overview, see the [README](../README.md).


A private, fully offline Android app that tracks your complete financial picture: assets, liabilities,
retirement accounts, equity compensation, insurance and goals. There is no account and no server. The app
opens with your fingerprint, face or phone PIN, and you keep an encrypted backup file wherever you like.

Kotlin · Jetpack Compose (Material 3) · Hilt · Room · DataStore · AndroidX Biometric · AES-256-GCM backups

---

## What it tracks

| Area | Instruments | Parameters & insights |
|---|---|---|
| **Market** | Mutual funds, Indian stocks/ETFs, US stocks, bonds/NCD/G-Sec | Units, avg cost, LTP/NAV, folio, AMFI code, SIP amount/day, sector, ISIN · NAV refresh from AMFI · CAGR · LT/ST holding period · ELSS lock-in · USD-INR split between stock gain and rupee gain |
| **ESOP / RSU** | Listed & unlisted grants, INR or USD | Grant date, cliff, vesting period/frequency, strike, FMV, exercised units · full vesting schedule · vested vs unvested value (only vested counts in net worth) · perquisite tax estimate |
| **Retirement** | EPF (EPFO), PPF, NPS | UAN, employee/employer share, EPS balance, Basic+DA, VPF, statutory EPS split (8.33% capped at ₹15,000 wage) · corpus at retirement · PPF maturity projection · NPS E/C/G/A allocation, PRAN, 80CCD(2), corpus at 60, lump-sum vs annuity, estimated pension |
| **Deposits & cash** | Bank accounts, FD, RD, cash | FD compounding (monthly/quarterly/half-yearly/yearly/simple), payout type, accrued interest, maturity value & countdown |
| **Gold** | Physical (22K/24K/18K), Sovereign Gold Bonds, Gold ETF/digital gold | Weight × purity × 24K rate · SGB coupon income · one place to update the gold rate |
| **Physical** | Real estate, vehicles, crypto, other | Ownership %, rental yield, auto-depreciation |
| **Liabilities** | Home, car, personal, education, gold, LAS, two-wheeler loans, credit cards, BNPL, family loans | EMI (calculated or actual), outstanding from amortisation or lender statement, months paid/left, payoff date, interest remaining, yearly schedule, **part-prepayment simulator**, card utilisation, Sec 24(b)/80E notes |
| **Insurance** | Term, health, super top-up, CI, PA, endowment, ULIP, motor, home | Cover, premium & frequency, renewal date · life/health cover totals · cash value of ULIP/endowment counted in net worth |
| **Goals** | Retirement, home, education, marriage, emergency… | Inflation-adjusted target, projected value, required monthly SIP, on-track status |

**Dashboard:** net worth with 30-day change and trend chart · asset allocation donut · invested vs returns ·
retirement corpus · emergency-fund months · debt-to-asset ratio · total EMIs & SIPs · life/health cover ·
goals on track · upcoming FD maturities, ESOP vests, premiums and EMIs (next 45 days) · top holdings.

Numbers are shown in the Indian system (₹12,34,567 · ₹1.23 Cr · ₹45.6 L).

## Market tiles on Home (NIFTY 50 · Gold)

- **NIFTY 50:** NSE's official MCP server (`cm_get_live_market_data`). The app reads that tool's input schema from
  NSE and passes the index exactly as NSE lists it (argument name and spelling, e.g. `NIFTY 50` / `NIFTY50` / `NIFTY`);
  if the schema lists no values, it tries those spellings in turn and remembers the one that works. A value is only
  accepted if it looks like an index level, so a constituent stock's price can't show instead. If NSE is briefly
  unreachable, the last good value stays. *Settings → Market data → Test connection* shows the tool's arguments, what
  was sent and what NSE said, with a **Copy** button.
- **Gold 24K (₹/g, India, excl. GST):** NSE's *Electronic Gold Receipt* for 1 g of 999 gold (`GOLD1G99`) when NSE returns it.
  Otherwise the live international spot price in INR (xaus.com, free, no key) **plus India's import duty**, which is the
  Indian 24K rate before 3% GST. Duty is 15% since 13 May 2026 (10% basic + 5% AIDC) and can be changed in
  *Settings → Market data* if it changes again. The tile also keeps the 24K rate used to value physical gold up to date.
- The two tiles sit side by side under the net-worth card, and refresh every 30 s in market hours while Home is open (every 5 minutes otherwise).

## Settings

*More → Settings* is a grouped list. Each row shows its current state (app lock, theme, last SMS check, Kite key masked,
last backup) and opens its own page: **Security & privacy**, **Appearance**, **SMS auto-tracking**, **Market data**
(NSE test, gold import duty, BSE source), **Rates & budget**, **Zerodha Kite**,
**Backup & restore** and **About**. *Hide amounts* can be flipped straight from the list. A banner appears until
you export your first backup. *Erase all data* sits in a separate Danger zone and asks for your fingerprint.

## Money: income & spending (Money tab)

Each time you open (or return to) the app, WealthVault reads **only the SMS that arrived since the last check**
and, in one pass:
- updates **bank balances** (matched by the account's last 4 digits; new accounts are added, and accounts you delete stay deleted),
- updates **EPF** from the EPFO balance SMS and **NPS Tier I / Tier II** from the NPS SMS (only when the SMS is newer than your last edit),
- logs every **spend and income** (UPI, card, NEFT/IMPS, NACH, ATM) with a category,
- ticks off matching **regular bills**.

The first run looks back 90 days. The switch and a **Check SMS now** button are in *More → Settings → SMS auto-tracking*.

The **Money** tab shows the month's **Income, Spent, Saved and savings rate**, a 6-month income-vs-spend chart, where the money went
by category, and the transactions by day.
- Tap a transaction to change its category. Tick *Always use this for <payee>* and future SMS from that payee land there too.
- Add cash spends or other income with **+**.
- **Credit-card bill payments and transfers between your own accounts are not counted as spending**, because the card
  spends themselves are already counted. Investments (Zerodha, SIPs, NPS) are shown separately as *Invested*. Refunds reduce spending.
- If you leave *Monthly household expenses* blank in Settings, the emergency-fund metric uses your average monthly spend from SMS.

Only the amount, date, a short payee name and the account's last 4 digits are stored. Message text is never saved.
Alerts without an account or card number (offers, OTPs, "will be debited" reminders) are ignored.

## Regular bills (Money → Bills, or the card on Home)

Track fixed outgoings such as home loan EMI, home maintenance, milk card, car cleaning, electricity,
internet, school fees and yearly insurance premiums.
- **Add:** choose a template (it pre-fills the frequency and SMS keywords), enter the amount and the next due
  date. *Import EMIs from my loans* creates them from your Loans tab.
- **Auto-tracking:** opening the screen scans your bank SMS (UPI, NACH/ECS auto-debit, card, net-banking) and
  ticks off each due date it finds a payment for.
  - **Keyword match:** words such as `MYGATE`, `AAVIN`, `NACH`, `TATA AIA` appear in the SMS, and the amount is
    between half and double the usual amount.
  - **Amount match:** the same amount (±1%) paid within 7 days of the due date. Useful for UPI payments to a
    person, such as the milkman or car cleaner.
- **Status per expense:** Overdue, Due today, Due soon (within 7 days), Upcoming, or Paid. *Mark as paid*
  records cash payments; *Undo* removes a wrong match.
- **Frequencies:** monthly, every 2 months (for example TN electricity), quarterly, half-yearly and yearly.
- **Family bills:** each bill has a **For** field (Self, Wife, Husband, Son, Daughter, Mother, Father…) and filter chips. Templates include
  Mobile bill, Internet/broadband, DTH and AI subscriptions (Claude, ChatGPT, Gemini…). Bills from the same
  operator are told apart in three ways:
  1. **Reference:** add the mobile number or customer ID; if its last 4 digits appear in the SMS, it's a certain match.
  2. **Closest amount:** otherwise the bill with the closest amount gets the payment.
  3. **Next candidate:** if that bill's cycle is already paid, the next one gets it.
- The Home screen shows *₹x paid of ₹y this month* and flags anything overdue.

## Zerodha Kite (More → Zerodha Kite sync, or **Kite** on the Portfolio tab)

The API key and secret are entered in **More → Settings → Zerodha Kite**. The key is shown masked and the secret is never displayed.

This imports your Zerodha holdings: stocks, ETFs, Sovereign Gold Bonds and Coin mutual funds, with quantity,
average price and latest price. Coin funds are linked to AMFI scheme codes by ISIN, so NAV refresh keeps working.

One-time setup (free Kite Connect *Personal* plan):
1. Go to developers.kite.trade, sign up, choose **Personal (free)** and tap **Create new app**.
2. Set **Redirect URL** to `https://127.0.0.1/wealthvault`, copy the **API key** and **API secret**, and save
   them in **More → Settings → Zerodha Kite**. They're stored encrypted with the Android Keystore.
3. Open **More → Zerodha Kite sync** and tap **Log in & sync holdings**. Zerodha's own login page opens, where you enter your password and TOTP.

Notes:
- Zerodha ends sessions at 6 AM, so you log in again once a day.
- On sync, matching entries are updated (your names and notes are kept), new ones are added, and Kite-imported
  holdings you've sold are removed. Manually added entries are never changed.
- Access is read-only: the app never places orders.
- If the free plan doesn't return a latest price, the previous close (or your last price) is used.

### Import a holdings file instead (no API key or login)
On the Kite screen, **Import holdings file → Import holdings (.xlsx / .csv)** reads:
- **Kite Console › Portfolio › Holdings › Download** (.xlsx with Equity, Mutual Funds and Combined sheets, or the CSV).
  Equity and Mutual Funds sheets are used (Combined only if they're missing, so nothing is counted twice).
  Quantity = available + discrepant + pledged; average price and previous close are taken from the file.
- **Kite web › Holdings › Download** CSV (Instrument, Qty., Avg. cost, LTP).

Shares, ETFs and SGBs get their usual types; mutual funds are linked to AMFI for daily NAV. It uses the same matching as the API
sync, and removes sold holdings only for the kind the file covers (a shares-only CSV never touches your funds).
The file is read once and isn't stored; only symbol, ISIN, quantity and prices are kept.

## Home loan accuracy (Loans → your loan)

The loan engine simulates the loan **month by month**, the way Indian banks do:
- **Interest cycle** (Edit → Repayment): choose *Calendar month (bank style)* for HDFC, SBI, ICICI or Axis. Each EMI covers
  its calendar month (monthly rest). Days before the first full month are broken-period / pre-EMI interest.
  *EMI date to EMI date* is also available.
- **Loan timeline:** add dated events:
  - **Disbursement:** every tranche, including the first. With *Recalculate EMI over the full tenure* (EMI on disbursed amount),
    the new EMI is computed on the whole outstanding from the month after the tranche. This matches HDFC exactly
    (₹7,715 → ₹15,401 → ₹18,219 style jumps).
  - **Pre-EMI / interest paid separately:** the *PRE EMI* lines and *simple interest on prepayment* from the statement.
  - **Part payment:** choose *keep EMI, reduce tenure* or *reduce EMI, keep tenure*.
  - **Rate change:** floating-rate resets. The bank keeps the EMI (tenure changes) or changes the EMI.
  - **EMI change:** when the EMI amount changed, either recalculated by the bank or raised by you.
  - **Bank balance:** principal outstanding from the bank app or interest certificate. The schedule continues from it,
    so a missing or estimated rate-change date can't push the numbers off.
- **Loan history file:** *Import CSV* on the loan page loads years of statements in one go, and *Download CSV* saves the timeline as a file (you pick the folder, e.g. Downloads).
  Format: settings lines `key,value` (sanctioned, tenure_months, start_rate, first_disbursement, first_emi, emi_day,
  start_emi, interest_cycle), then events `date,type,amount,option,note`. Types are DISBURSEMENT, PART_PAYMENT, RATE, EMI,
  INTEREST_PAID and BALANCE. Options are RECALC_EMI and KEEP_EMI. Dates can be `2025-02-13` or `13-FEB-2025`.
- **Loan page:** shows sanctioned vs disbursed, outstanding, **next EMI and its date**, current rate, EMIs paid/left,
  loan-free date, interest left, total interest, and interest + months saved by part payments.
- **Month-wise EMI schedule:** every instalment with interest, principal, interest paid separately, part payments,
  disbursements, rate and balance. A **Financial year** view totals interest (Sec 24(b)) and principal (Sec 80C).

## Home-screen widgets

To add one, long-press the home screen, tap **Widgets**, then **WealthVault**.
- **Net worth rings (4×2):** Apple Watch–style rings with net worth, assets and liabilities.
- **Net worth rings (small, 2×2):** the rings with net worth in the centre.

| Ring | Meaning |
|---|---|
| Outer, green | **Owned**: net worth ÷ total assets |
| Middle, red | **Owed**: liabilities ÷ total assets |
| Inner, cyan | **Loans repaid**: principal repaid on EMI loans. With no EMI loans it shows **Emergency fund** progress towards 6 months of expenses |

Widgets refresh as soon as you change anything in the app, and hourly otherwise. Tapping one opens the app,
behind the app lock. Widgets can be seen without unlocking, so amounts are **off by default**
(*More → Settings → Security → Amounts on home-screen widget* turns them on); without them only rings, bars and percentages show.

## Balances from SMS

**EPF:** the EPF page has a *Refresh from EPFO* card, with the same actions under *Add asset → Quick add from SMS*.
1. **Request by SMS:** opens Messages with `EPFOHO UAN ENG` addressed to **7738299899**; you tap Send.
   **Missed call** opens the dialer with **9966044425**. Use your UAN-registered mobile for both.
2. When EPFO replies (`… TOTAL BALANCE:xxxxx. Team EPFO`), tap **Update balance from EPFO SMS**.
   Or, in the Messages app, long-press the reply, tap **Share** and choose **WealthVault**.

**NPS:** the NPS page has a *Refresh from NPS* card (also under *Add asset → Quick add from SMS*).
1. **Missed call 9212993399** from your NPS-registered mobile (works for Protean, KFintech and CAMS CRAs).
2. When the reply arrives (`PRAN XXXXXXXX1234 … has a value of Rs x in Tier I and Rs y in Tier II - KFNCRA`),
   tap **Update from NPS SMS**, or Share the message to WealthVault.
   Tier I updates the entry you pick (matched by PRAN). Tier II updates your *Tier II* entry, or creates one if
   the value is above zero. If an entry tracks units, units are kept and the NAV is recalculated.
   The mobile number in the SMS is ignored. The "NPSBAL" SMS keyword is not used, because it does not work for all CRAs.
3. The **contribution credit** SMS is read too, even though it has no PRAN
   (`Your contribution of Rs.x has been credited to your NPS Tier-I a/c … valuation of your Tier-I a/c is Rs.y - KFNCRA`):
   the valuation becomes the Tier's value, and the contribution is added to *Invested* if you track it. The contribution
   is never taken as the value and never logged as income.

**Bank accounts:** *Update bank balances from SMS* reads your bank alerts from the last 6 months and takes
the latest "Avl Bal" for each account. Recognised senders include HDFC, SBI, ICICI, Axis, Kotak, IOB, Indian
Bank, KVB, CUB, TMB and about 30 more. An alert updates the matching account (by its last 4 digits, then by
bank name), or adds the account if it's new. Credit-card limits, loan/EMI and OTP messages are ignored.

SMS are read only when you tap a button. Only balances and the last 4 digits of account, UAN and PRAN numbers are kept.
No other message text is stored.

## Security & privacy

- **No account, no cloud:** all data stays in the app's private storage on the phone. The only network call is
  the optional mutual-fund NAV download from AMFI.
- **App lock:** fingerprint, face or phone PIN/pattern through AndroidX Biometric, set up on first launch.
  The app re-locks after 60 s in the background. Turning the lock off, or erasing data, needs the biometric too.
- **Encrypted backup files (`.wvb`):** use *More → Settings → Backup → Export*, choose any location with the system file
  picker, and set a password. The format is `WVB1 | salt | IV | AES-256-GCM(gzip(JSON))`, with the key derived
  by PBKDF2-HMAC-SHA256 (120,000 iterations). A wrong password or a tampered file is detected. To restore, use
  *Import*, or *Restore from a backup file* on the first-run screen of a new phone.
- **Other protections:** a **hide amounts** mode, `FLAG_SECURE` (no screenshots or recent-apps preview), Android
  auto-backup disabled, and no analytics or third-party SDKs.

> Because nothing is stored in the cloud, **export a backup regularly** and keep a copy off the phone.

## Project structure

```
app/src/main/java/com/wealthvault/app/
├── domain/            Pure Kotlin — no Android deps, unit-tested
│   ├── model/         AssetType (19 types × field specs), Liability/Insurance/Goal, FormCodec
│   └── calc/          FinanceMath (EMI, amortisation, FD/RD, SIP, EPF, PPF), Valuator (incl. ESOP vesting), PortfolioSummary
├── data/              Room DB · DataStore settings · AMFI NAV service · FinanceRepository · SummaryProvider
├── core/              Indian number formatting · BackupCrypto (AES-GCM + PBKDF2, unit-tested)
├── auth/              BiometricGate (fingerprint / face / device PIN)
├── backup/            LocalBackupManager (encrypted export/import via the system file picker)
├── di/                Hilt modules
└── ui/                Compose screens: auth, dashboard, portfolio, liabilities, goals, insurance, editor, settings
```

**Design note:** every instrument declares its parameters as a list of `FieldSpec`s
(`domain/model/AssetType.kt`). One generic editor renders the form for all instruments, loans,
policies and goals. To add a parameter, add one line there. No new screen code is needed.

---

## Build

### Option A: GitHub Actions (no local install, works from a phone)
1. Push this project, or upload the zip plus a workflow, to a GitHub repo. `.github/workflows/android.yml` builds it.
2. Optional, but recommended so updates install over the old app: add the repo secrets `KEYSTORE_BASE64`,
   `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` for your signing key.
3. Go to **Actions → Run workflow**, then download the APKs from the run's *Artifacts*.

### Option B: Android Studio
Open the folder in Android Studio Ladybug (2024.2) or newer with JDK 17, let Gradle sync, and run **app**.

```bash
gradle testDebugUnitTest      # domain + crypto unit tests
gradle assembleDebug
```

No API keys or Google Cloud setup are needed.

---

## Prices & rates
- **Mutual fund NAVs** come from AMFI's official daily file (no API key). Use *Search fund on AMFI* when adding a fund. Then tap ↻ on Home (all funds) or on the fund's page.
- **Stocks, US stocks, crypto, ESOP FMV:** update them with *Update price* on each holding. There is no free official real-time API.
- **USD-INR and the 24K gold rate** are set once in **More → Settings → Rates & budget** (the 24K rate also updates itself from the live Indian rate), and every USD and gold holding is revalued.

## Roadmap ideas
- Zerodha Kite Connect import of holdings and live LTP
- CAMS/KFintech CAS PDF import for all mutual funds
- EPFO passbook PDF parsing
- Renewal/maturity notifications and a home-screen net-worth widget
- SQLCipher encryption at rest and an XIRR engine with a transaction ledger

> WealthVault is a tracking tool. It does not give investment, tax or legal advice. Default rates
> (EPF 8.25%, PPF 7.1%, SGB 2.5%) and tax notes reflect rules at the time of writing and can be edited per holding.

### Wallet top-ups (BHIM / UPI Lite, Paytm, Amazon Pay …)
Money you load into a wallet is a spend category of its own, **Wallet top-up**. From bank SMS the app recognises loads
such as "Rs 2000 added to UPI Lite from A/c XX1234" or a debit to a wallet, and files them as money out. Payments made
*from* the wallet ("paid from UPI Lite") are skipped, since the money was already counted when you loaded it; money
moved back from the wallet to your bank counts as a refund and offsets the spend. You can also pick *Wallet top-up* by
hand, or tap a transaction and set it as the rule for that payee.

## Home
Net worth (with its 30-day change) comes first, then **Needs attention**, then the other cards in your order
(see "Home: needs attention, setup and your layout" below). **Upcoming payments · next 45 days**: regular bills (DTH, internet, mobile, insurance, maintenance …)
not yet paid for that cycle, insurance premiums (marked "Last premium" when it's the final one), policy cover end
dates, loan EMIs, FD/RD/bond maturities and ESOP vesting, soonest first, with "in N days". A bill that repeats a premium
or EMI already listed is shown once. Below it, a **Loans** card shows each loan's outstanding, % repaid, EMI, rate,
time left, next EMI and end month. The NIFTY / gold tiles are gone; the refresh button still updates the 24K gold rate.

## Insurance premiums as bills
Every policy with a premium gets its own regular bill (category Insurance, named "<policy> premium") at the policy's
next due date and frequency, so it appears in **Bills**, in Home → **Upcoming payments** on that date, and is ticked off
from the bank SMS like any bill (insurer name is used as the SMS keyword). An insurance bill you'd already added with the
same premium is linked instead of duplicated. Change the premium, frequency or due date in **Insurance**; the bill
follows (your SMS words, account and notes on the bill are kept). When the premium-paying term ends the bill stops;
deleting the policy removes its bill.

## Insurance dates
Each policy keeps premium, frequency, **next premium** (rolled forward automatically once a due date passes),
**last premium** (end of the premium-paying term) and **cover end** date. The list shows all of them, with
"N premiums to go" and warnings when the next premium or the cover end is within 45 days.

## Categories
Spend: Housing & Rent, Food & Dining, Groceries, Transport, Healthcare, Education, Insurance, EMI & Loans, Loan
Interest, Entertainment, Utilities, Shopping, Investment, Travel & Vacations, Subscriptions, Personal Care, Credit Card
Payment, Taxes, Car Cleaning, Milk Card, Petrol, Home Maintenance, DIGI Gold, Transfer to spouse, Family support, E-commerce,
EB bill, Broadband, Mobile recharge, Gas bill, Transfer to UPI Lite / Wallet, Cash Withdrawal (+ Other spend).
Income: Salary, Freelance, Rental Income, Dividend, Interest, Business, Bonus, Investment Proceeds, Tax Refund, Self
Transfer, Other Income. Refunds / cashback are still detected automatically and reduce spending.

How they count: Investment, DIGI Gold and Investment Proceeds go to "invested" (proceeds net against buys), Credit Card
Payment and Self Transfer are left out of income and spending (no double counting), everything else counts as spend
or income.

**Your own categories**: tap "New spend/income category" at the bottom of any category list, or Settings → Categories.
They're saved on the phone, appear after the built-ins, get their own line in "Where it went", and work with "Always use
this for this payee". Removing one keeps the name on transactions already in it.

## Wealth tab (was Portfolio)
- **Assets**: invested, current value and P&L; filter chips by Equity / Retirement (EPF · PPF · NPS) / Debt / Real Estate /
  Commodities / Cash; sort
  by value, gain %, gain ₹ or name; search. Holdings are grouped in collapsible cards showing count, value and gain %.
- **Liabilities**: total outstanding and monthly EMIs; each loan with outstanding and % repaid; sort by outstanding.
- **Insights**: current value, invested, overall gain; monthly investments for 12 months (tap a bar); best & worst
  performers; biggest holdings. *Snapshots*: net-worth trend and month-end table.
- **Allocation**: target allocation (default Equity 55, Retirement 10, Debt 10, Real Estate 10, Commodities 10, Cash 5, Edit to change, must total 100%), current donut,
  "Needs rebalancing" when a bucket is more than 5 points off, and target vs actual with how much to add or reduce.
  *Geography* (India vs international) and *SIP* (monthly SIP total and per fund).

## Financial health (Wealth → Insights)
Emergency fund (months of expenses), life cover (× yearly income), health cover, monthly EMI (% of income), retirement
corpus, monthly SIP, goals on track and returns. Flagged when: emergency fund under 6 months; no life cover or under 10×
yearly income; no health cover or under ₹5 lakh; EMIs over 40% of average monthly income (or loans over 40% of assets
when there's no income data); any goal behind. Income is the average of the last 3 complete months from SMS.

## Digital gold SIP
Add (or edit) your digital gold under *Gold ETF / Digital gold* with Type = **Digital gold**, then fill the **SIP**
section: amount and day of month (default 1st). On each SIP date, the next time you open the app it adds
`amount ÷ (live 24K rate × 1.03)` grams (3% GST is charged on digital gold buys), updates the average cost, and shows a
message such as "Gold SIP: +0.0776 g added (1 Jan)". Missed months are caught up using that day's rate. The grams you
enter are taken as already including past SIPs, so counting starts from the next SIP date; set *Add SIP grams from* to
start earlier. Digital gold without a price entered is valued at the live 24K rate. SIPs (mutual funds and gold) also
appear in Home → Upcoming payments. Platforms' own prices include a small spread, so compare with your app now and then
and correct the grams if needed.

## Foreign investments & remittances (LRS)

More → **Foreign investments & LRS** (also linked from Wealth → Allocation → Geography).

- **Foreign holdings:** US stocks/ETFs, international funds and anything held in another currency, in ₹ and $. Shows gain on cost and gain on the money actually sent abroad, which includes currency moves and fees.
- **Remittance log:** date, ₹ sent, amount received and currency (the app works out the rate you got), purpose, bank or platform, TCS, fees and notes. Stored only on the phone (Room v11) and included in local backups (backup schema 6).
- **LRS for the financial year (April–March):** USD sent vs the $250,000 limit.
- **TCS (rules from 1 April 2026):**
  - nil up to ₹10 lakh a year;
  - above that, 20% for investments, gifts and travel, 2% for self-funded education or medical, nil for loan-funded education;
  - tour packages: 2% from the first rupee.
  - The add dialog shows the expected TCS. TCS paid is listed as claimable in the ITR (Form 26AS / AIS).

## Bill payment SMS (NPCI / Bharat Connect) and TNPDCL bill check

- **"… bill of INR X paid for Consumer Number- … from your <bank> account (XXnnnn) using BHIM. – NPCI"** is read during SMS sync:
  - The app matches it to the bank's own debit SMS for the same payment (same amount and account, within a day), so the payment is counted once and named after the biller (e.g. TNPDCL).
  - The matching regular bill is marked paid. For electricity, gas and mobile bills, its amount is updated to the last payment, used as an estimate for the next bill.
  - If a known bill's dates were off, its cycle is moved to the payment date.
  - If there is no such bill yet, one is created, e.g. "Electricity · TNPDCL", every 2 months, so Upcoming shows the next bill.
  - Only the last 4 digits of the consumer number are stored.
- **Bills → "Check amount & due date on TNPDCL":** opens TNPDCL's official bill status page inside the app. You enter your service number, mobile number and the captcha there. The app then reads the amount and due date shown on the page, and you confirm them to update the bill. Nothing else from the page is kept.

## Prepaid, DTH and broadband for the whole family

- **New bill type "Mobile prepaid recharge":** defaults to every 28 days.
- **New repeat options:**
  - Every 28 / 56 / 84 / 365 days, for prepaid packs.
  - **Custom length**, e.g. "30 days" or "7 months" for ACT's 6M+1M plan. Room v12 adds `cycleDays` / `cycleMonths` to bills.
- **Family members:** set **For** (Self, Wife, Son, Mother…) and put the mobile number or customer ID in **Mobile no. / customer ID**. Only its last 4 digits are used, to tell the bills apart in SMS. When there's no number in the SMS, the same plan amount for two people goes to the bill whose due date is closest.
- **Advance payments:** paying 2–12× the bill amount (e.g. ₹3,536.46 = 3 × ₹1,178.82 for JioFiber) marks that many cycles as paid.
- **"Plan expires on …" SMS** from Jio, Airtel, Vi, BSNL, Tata Play, Sun Direct and Dish TV:
  - These move the matching bill's next due date to the real expiry date.
  - The match is by the number's last 4 digits; with no number in the SMS, your own (Self) bill is used.
  - DTH SMS go to DTH bills only.
  - Promotional "offer valid till" messages are ignored.

## Your own accounts and metro card

Settings → **Accounts & cards**: tick "My own account" / "Metro / transit card" on each tracked account, or list the last 4 digits of your accounts and of any metro / transit prepaid card.

- **Transfers:** money moved between your own accounts is **Self Transfer**, neither income nor spending. This applies:
  - when the SMS names another of your accounts (e.g. "IMPS to A/C XX…"), even if the other bank sends no SMS;
  - when a debit on one account and a same-amount credit on another arrive within 2 days.
  Bank accounts the app already tracks count automatically.
- **Metro card:**
  - "Debited from offline wallet of Prepaid card ending …" is Transport (merchant "Metro card").
  - Money loaded onto the card is a transfer.
  - The card's balance is tracked as "SBI prepaid card ••nnnn" under Cash & Bank.
- **Past entries:** saving recategorises the last ~13 months. Categories you changed yourself are kept.
- **Salary** credits stay income.

## SBI balance enquiry reply

The reply to "BAL" sent to 9223766666 ("Avail Bal in A/c xxx123: Rs. 12345.67 CR -SBI") updates that SBI account's balance. A "DR" balance is shown as negative.

SBI shows only the last 3 digits, so the app matches them against the last 4 digits you saved. If the account has no number saved, the app uses your SBI account. If there's no SBI account at all, it adds one.

## A friend paying back their share

When money you receive is a friend's share of something you paid for, tap it on the Money screen and pick what it was for under **"Paid back by a friend"** (e.g. Food & Dining). Example: you pay ₹1,000 for dinner and a friend repays ₹400.
- Food & Dining shows ₹600 for the month.
- The ₹400 isn't counted as income.
- The entry shows as "Food & Dining · paid back".

"Always use this for <name>" is switched off for these by default, because the same friend may pay you back for something else next time. "Refund / cashback" is now also offered for money received.

## Money: Transactions and Insights

**Transactions tab**
- **Type:** Expense / Income / Transfer / All.
- **Filters:** accounts (multi-select) and time period: this month, last month, last 3/6/12 months, this/last year, this/last FY.
- **Totals:** TOTAL and MONTHLY AVG for the period.
- **Top categories:** shown as chips; tap one to filter.
- **Months:** open or close each month; each shows its total. A warning appears when there have been no entries of that type for over 30 days.

**Insights tab** (the order on screen follows this list)
- **Filters:** period (now including **All time**), accounts, and categories (searchable).
- **Totals:** Total Income, Total Expenses and Total Invested, each per month, with % of income. Also saved amount, savings rate, and the amount moved between your own accounts (never counted as income or spending).
- **Expenses by category:** % of expenses and amount, with "Show N more". Tap a category to open its transactions.
- **Income by category:** salary, dividends, interest and so on, as % of income. Tap to open those entries.
- **Monthly averages by category:** each spending category's average per month over the period, next to its total.
- **Month by month:** income and spending bars.
- **Quarter by quarter:** step through years with ◀ ▶; tap a quarter to analyse it.
- **Year by year:** switch between Jan–Dec and FY Apr–Mar; tap a year to analyse it.
- **Biggest single expenses:** the 5 largest spends of the period, numbered, with date and category (own-account transfers,
  card bill payments and investments aren't spends, so they don't appear). Tap one to see or recategorise it.
- **Lifetime totals** (the last card, closed until you tap it): everything since your first transaction: income, expenses, invested (% of income),
  saved (income − expenses) with savings rate, months covered, and expenses by category for all time. Tap a category to see
  all its entries. Account/category filters apply (shown as "filters on").

**Marking a transaction**
- Tap any entry. **Salary** and **Own account transfer** are one tap away.
- Own account transfer is also offered for money going out.
- Marking an own transfer also marks the matching entry on your other account (opposite direction, same amount, within 3 days), and adds both accounts to "Your own accounts" so future SMS are caught automatically.

## One category picker everywhere

The same grouped picker is used whether you edit a bank-SMS entry or add one yourself.
- **Money out:** Spending · Investing · Moved, not spent (own account transfer, card bill).
- **Money in:** Income · Paid back by a friend · Refund / cashback · Investing · Moved, not income.
- **Quick picks on top:** Salary, Own account transfer, and Paid back by a friend (opens that group).

Every list shows amounts the same way:
- spending: red −₹;
- income, paybacks and refunds: green +₹;
- transfers: ⇄₹;
- investments: →₹.

Paybacks and refunds also appear on the Income tab, marked "lowers <category>", but aren't added to income.

## Home-screen widgets and Home chart

Long-press your home screen → Widgets → WealthVault:
- **Upcoming payments (4×2):** the next 4 payments with "Tomorrow" or a date (highlighted when due within 2 days), plus the 30-day total.
- **Income vs expenses (4×2):** 6-month bars and this month's income and spending.

Amounts follow Settings → Security → "Amounts on home-screen widget". The bars always show.

Home → "This month's spending" now also has a 6-month income vs expenses chart.

## Payment reminders

- Notifications go out around 9 am, **2 days and 1 day before** each bill, EMI, recharge, premium or SIP. "On the due day" is optional.
- Change them in Settings → Payment reminders. That page also has "Check now" and "Allow notifications".
- Each reminder goes out once. On the lock screen, names and amounts are hidden.
- A paid bill drops out.
- Android 13+ asks once for notification permission.
- WorkManager runs the daily check and keeps it after a restart.

## Meal cards (Pluxee / Sodexo, Zaggle, Edenred)

"Rs. 90.00 spent from Pluxee Meal Card wallet, card no.xx1234 … at <outlet>. Avl bal Rs.4321.50" is read as:
- a **Food & Dining** spend at that outlet (not a wallet transfer; a rule you set for the outlet still wins);
- money credited or loaded onto the card as **income** ("Pluxee meal card", change it to Salary if you prefer);
- the balance kept up to date as "Pluxee Meal Card ••1234" under Cash & Bank (no interest).

## Reading older SMS

The first sync reads the last 90 days; after that only new messages are read. Settings → SMS → **Read older SMS…** reads the last 6, 12 or 24 months again:
- entries already saved, and ones you deleted, are skipped (deleted bank-SMS entries are remembered by their fingerprint, not their text);
- balances only move forward (an old balance never replaces a newer one);
- payments older than 60 days don't add or move bills.

## Removed

The watchlist (with Kite buy/sell baskets) and the Tickertape connection have been removed. The watchlist table is dropped on upgrade (database v13); older backups still restore, and their watchlist part is skipped.

## Review changes (expert review)

### Money that isn't really spendable
- **Meal and metro cards** ("… Meal Card", prepaid / metro cards) are marked *not for emergencies*. They still count in net worth,
  but not in the emergency fund (Financial health) or investable assets. Tick or untick it per account in Settings → Accounts & cards.
- **Digital gold** without a price you entered is valued at what selling would fetch: today's 24K rate less ~3% (the platform's
  buy-sell spread). GST paid on buying isn't refunded.

### What changed after each SMS sync, with Undo
- Home → Needs attention shows "Last SMS sync: N changes". Tap it for the list: balances, new transactions, bills paid / added /
  moved, and earlier entries given a category.
- **Undo sync** puts it all back: removes the new transactions and bill payments, restores balances and bills, and remembers those
  SMS so they aren't added again. The list is kept until the next sync or until the app is closed.
- Entries the SMS reader left as "Other spend" / "Other Income" in the last 90 days show as **"N to categorise"** in Money
  (and on Home). Tap **Review** to list just those.

### Investable assets and your target allocation
- Wealth → Allocation now works on **investable assets** only: your home, vehicles, EPF / PPF / NPS and meal / metro cards are part
  of net worth but can't be rebalanced, so they're left out (the card shows how much isn't counted).
- Target buckets: Equity, Debt, Gold, Cash, Other. An older saved target that had Real Estate / Retirement is rescaled to 100%.
- **Age-based starting target:** add your year of birth in Settings → profile (pencil). Equity ≈ 100 − age, rounded down to 5,
  kept between 40% and 75%; 10% gold; 5% cash; the rest debt. Without a birth year: 60 / 25 / 10 / 5. Edit it to suit you.

### Home: needs attention, setup and your layout
- **Needs attention** (most urgent first): overdue bills, payments due in the next 7 days, transactions to categorise,
  balance-check gaps over ₹500, holdings with an old price (tap to refresh), the first Financial-health alert, and the last sync's changes.
  When there's nothing: "Nothing needs your attention".
- **Finish setting up** (until done or hidden): allow SMS, mark your own accounts, turn on reminders, app lock, first backup.
- **Customise Home** (top-bar slider icon, or the button at the bottom): show / hide, collapse and reorder the cards. A collapsed
  card is one line with its key figure; tap it to expand.

### Bills moved into Money
- The bottom bar is now Home · Wealth · Money · More. **Money** has three tabs: Transactions · Bills · Insights.
- Anything that used to open the Bills tab (Home cards, Needs attention, More → Regular bills) opens Money → Bills.

### Settings → Accounts & cards
- One card per tracked bank account / card: balance, "My own account", "Metro / transit card", "Meal or metro card balance".
- **Balance check:** compares two balance SMS about 30 days apart with the transactions recorded in between. A gap usually means
  payments without an SMS (banks may skip SMS for UPI payments of ₹500 or less), cash deposits, interest or charges.
  "Add it as one entry" records the gap as a "Balance adjustment" for you to categorise. Balances seen in SMS are kept for
  ~13 months (last 4 digits, time and amount only; database v14). It's an estimate, not a bank statement.
- "Other accounts of yours": last-4 digits of accounts the app doesn't track.

### Colours and charts
- Ordinary spending is a neutral slate colour, not red. Red is kept for overdue bills and spending above income.
- Income vs spending charts: income bars are solid green, spending bars are **outlined**, so they differ by shape as well as colour.
  Tap a month to see its amounts; the chart is also described for screen readers. Bars in "Quarter / Year by year" carry their values.

### Insights: compared with before
- Money → Insights → **Compared with before**: income, spent and invested against the previous period and against the same dates
  last year (▲ / ▼ %), plus the categories that changed most. A period still running is compared like for like
  (1–5 Dec vs 1–5 Nov). 12-month periods compare with the year before only.

### Tax planner (More → Tax planner, or Wealth → Insights)
FY 2026-27 under the **Income-tax Act, 2025** (in force from 1 April 2026). Section numbers changed; the limits didn't.
- **Equity capital gains (unrealised):** long-term (held over 12 months) taxed at 12.5% above ₹1.25 lakh a year; short-term 20%.
  Shows the long-term gain you could book tax-free this year and the tax if you sold everything today. Uses each holding's
  purchase date; gains already booked this year aren't tracked.
- **Old-regime deductions:** Sec 123 (was 80C, ₹1.5 lakh) from life premiums, PPF yearly deposit, ELSS SIPs, EPF + VPF and home-loan
  principal; Sec 126 (was 80D) from health premiums you pay (employer cover excluded); home-loan interest on a self-occupied
  home up to ₹2 lakh. Pick New / Old regime at the top; under the new regime these are shown for comparison only.
- **Prepay home loan or invest?** For a lump sum and an expected return: prepaying (then investing the EMIs you no longer pay)
  vs investing the lump sum, both at the loan's original end date, after 12.5% tax on gains. In the old regime the deductible
  part of the extra interest is credited to investing. Shows the loan's rate after tax benefit and the break-even return.
- Estimates to plan with, not a tax computation.

### "As of" on holdings
Each holding shows how fresh its value is: "price as of 4 Dec", "updated 2 Dec", "≈ at cost — no price yet", "≈ estimate".
Market prices older than 4 days, bank balances older than 45 days and other balances older than 120 days are marked **old** (amber).

## Recharge confirmations (English and Tamil)

Airtel and Jio "recharge successful / plan activated" SMS, including the Tamil ones, are read for:
- **valid until:** "22-01-2027 வரை செல்லுபடியாகும்", "வேலிடிட்டி : 17-Dec-26", "valid till …" → the bill's next due date;
- **price:** "ரூ1099", "Rs200_…" → the bill's amount;
- **plan length:** "Validity - 28 Days", "_28D", or from the start date ("31-10-2026 லிருந்து தொடங்கும்") to the end → 28 / 56 / 84 / 365 days or a custom cycle;
- **number:** only its last 4 digits, to pick the right family member's bill. A bill without a number learns it from the first SMS.

A recharge for a number you don't track yet adds a bill ("Jio prepaid ••1234"); open it in Money › Bills to set whose number it is.
A Jio SMS for one number never moves the bill of another Jio number. Offers mentioning "win", "cashback" etc. are still ignored,
but a confirmed recharge that lists OTT apps (e.g. "ETV Win") is read.

## Transfers without a balance in the SMS
Some banks' transfer SMS carry no balance, e.g. IDFC FIRST: "a/c ending XXXXXXXX345 is debited by Rs. 2540.00 … and a/c ending
XXXXXXXX789 credited". Now:
- 3-digit masks ("…345") match your accounts ("2345"), so the transfer is a **Self transfer**, not spending;
- the sending account's balance goes down and the receiving own account's goes up by the amount (unless the receiving bank's own
  SMS for the same money is there too, then that one counts). Balances worked out this way show "worked out from transactions"
  until the next balance SMS (or statement) replaces them.

## Bank statement import (Settings › Accounts & cards › Import bank statement)
- Files: CSV / text (comma, tab, semicolon or |), the ".xls" files banks send that are really text or an HTML table, and Excel .xlsx.
  Old binary .xls and PDF can't be read on the phone: save as CSV, or download CSV / "Delimited" from net banking.
- Finds the header (Date, Narration/Description, Withdrawal/Debit + Deposit/Credit, or Amount + Dr/Cr, Balance) and the account number
  (last 4 digits) by itself; newest-first files are handled.
- Rows already added from SMS (same account, direction and amount within 2 days) are skipped; the rest are added ("Statement" in Money);
  NEFT/IMPS to your own accounts become Self transfer. The closing balance is set when the statement is newer than the app's balance.
- Shown in "What changed" on Home with Undo. Re-importing the same file adds nothing twice. The file is read on the phone and not kept.

## Bank & UPI app notifications (Settings › SMS, off by default)
- Reads payments from Google Pay, PhonePe, Paytm, BHIM, CRED, MobiKwik and apps with a bank's name (YONO SBI, IDFC FIRST Bank, HDFC…):
  "Paid ₹250 to …", "Received ₹500 from …", "… sent you ₹500", and bank-app notifications worded like their SMS (which can also update the balance).
- Ignored: requests, failed/pending payments, offers, cashback, due reminders, mandates; SMS apps, chats and Truecaller are never read.
- Needs Android's notification access (the switch opens that screen). Only amount, direction, payee and the account's last digits are kept.
- The same payment seen as both a notification and a bank SMS is one entry: the SMS replaces the notification entry (keeping its category).

## Upcoming payments widget
A scrolling list of the next **10** payments (bills, recharges, premiums, EMIs…). Each row: when, name, **type** (Mobile, Internet, DTH,
Insurance, Electricity, Loan EMI…, plus whose bill if not yours) and **last paid** (amount and date, from SMS, statement or by hand), and the amount.
Amounts follow the widget's "show amounts" setting. Remove and re-add the widget once if it still shows the old 4-row layout.

## Recharge SMS: which bill is updated
A mobile recharge only updates a **mobile** bill (prepaid / postpaid) of that operator, never the broadband (Airtel Xstream, JioFiber)
or DTH bill; broadband and DTH messages update only those. Among bills of that operator: the one with the number's last 4 digits; else
the only one without a number; else the one at the recharge price; else the one due when the new pack starts (a queued pack starts when
the current plan ends); else your own. If none fits, a new bill is added. **Settings › SMS › Check an SMS…** shows, for a pasted message,
what the app reads and which bill or account it would change (nothing is saved).

Settings no longer has a "Market data" page; the gold import duty moved to **Rates & budget**.

## December changes
- **Goals tab** in the centre of the bottom bar: Home · Wealth · **Goals** · Money · More (Goals left the More menu).
- **Home order** (default): net worth, Needs attention, then Asset allocation, This month's spending, Upcoming payments, Top holdings,
  Loans, Regular expenses. Change it in Customise Home (this new default applies once, even if you'd saved an order before).
- **New spending categories:** Car Maintenance, Bike Maintenance, Can Water (also a regular-bill type), recognised from SMS
  (GoMechanic, tyres, wheel alignment, car service…; bike service, Royal Enfield, TVS, Bajaj, Hero…; water can, Bisleri, Aquafina…).
- **Tax planner** removed from More (still reachable from Wealth › Insights).
- **Rates update automatically:** USD → INR (ECB reference rate via Frankfurter; ExchangeRate-API as fallback) and the 24K gold rate
  (NSE EGR 999, or spot + import duty) are fetched when the app opens if older than 6 hours, and on Home's refresh.
  Settings › Rates & budget: "Update automatically" switch, "Update now", and the source of the current rates. Entering your own
  rates turns automatic updates off.
- **US investments** are their own group in Wealth (US stocks / ETFs and other USD holdings), with a **₹ INR / $ USD** switch for the
  group and each holding (a holding's own USD-INR rate is used if it has one, else today's). In the target allocation they still count as Equity.

## Family group: share upcoming bills with your wife (Settings › Family group)
- **Set up once on both phones:** the same **group code** (create it on one phone, type it on the other) and each other as a
  **member** (label Wife, Husband, Son, Daughter, Mother or Father, or your own, and the mobile number).
- **Send:** Members › *Send my bills* → tick bills → your SMS app opens with the message ready; you tap send (the app never sends SMS
  by itself and needs no SMS-sending permission). Up to 15 bills per message, each with name, type, amount, cycle and next due date.
- **Receive:** during the SMS sync the app reads a shared message **only** if it comes from a member's number **and** carries your group's
  check (made from the group code; an edited or foreign message fails it). It then waits under *Needs attention* on Home
  ("Wife shared bills with you") and in Settings › Family group › Received; nothing is added until you review and tick the bills.
- **Her bills in your app** are labelled with her name (her "Self" bills become "Wife"), appear in Upcoming payments and the widget,
  but are never matched to your bank SMS, never shown as overdue, and aren't counted in your monthly bill totals. Sharing again updates them.
- **Other apps:** *Paste a shared message* accepts the same text sent via WhatsApp etc. (still checked with the group code).
- **Privacy:** her number is kept as a one-way hash (to recognise her messages) and, encrypted with the phone's keystore, for sending.
  The shared message has no account numbers. Database v15 (bills remember who shared them).

## December 10 changes

### Loan history: download
*Download CSV* on the loan page opens Android's save screen (Downloads, Drive or any folder) and writes the timeline there,
instead of sharing it as text. Import works with the same file.

### Goals funded by your real investments (Goals › tap a goal)
- **Link** one SIP, several SIPs, FDs, RDs, PPF, EPF, funds, shares, gold or a bank balance, or part of one (25/50/75/100%,
  say half an FD). It warns when an investment is given more than 100% across goals.
- Each is projected to the goal date at its own rate: the deposit's interest rate for FDs, RDs, PPF and EPF (RD instalments
  stop at maturity; an FD maturing earlier is assumed renewed), the goal's expected return for funds and shares. SIP amounts,
  RD instalments, PPF yearly deposits ÷ 12 and EPF contributions count as monthly money going in.
- **What it takes:** when short, the extra monthly SIP, or one-time amount today, that closes the gap, and the date the current
  plan would get there. When ahead, how much to spare and how early.
- The goal's own "Other savings" / "Other monthly investment" still work for money you don't track as an investment.
  Database v16 (goals remember their links).

### New categories
- **Family support**: money to parents or relatives that isn't a loan and won't come back (counts as spending).
- **Transfer to spouse** (was "Transfer to Wife"; earlier entries keep it).
- **EB bill, Broadband, Mobile recharge, Gas bill**: picked automatically from the payee (TNPDCL/TANGEDCO/BESCOM…,
  ACT/Airtel Xstream/JioFiber…, Airtel/Jio/Vi/BSNL recharges, Indane/Bharat Gas/HP Gas…) and from matched regular bills.
  FASTag recharges stay Transport, Airtel DTH stays Subscriptions, JioMart stays Groceries.
- **Borrowed from friends** (money in) and **Repaid to friends** (money out): interest-free loans. Neither is income or
  spending. Marking a credit *Borrowed from friends* adds a **"Loan from <name>"** liability (0% interest); repayments lower it
  (matched to the friend by name, else the only or oldest open loan), and it's removed once fully repaid. The balance is always
  worked out from the transactions, so recategorising or deleting one keeps it right.

### Part-payment simulator (Loans › your loan › Part-payment simulator)
- **Pay a higher EMI:** +5/10/20% or any amount, from any month, plus an optional yearly step-up (5–10%).
- **Part payments:** as many as you like, in different months, each one-off or every year, each either *same EMI, finish
  sooner* or *same end date, lower EMI*.
- **Results** against today's path: loan-free date, EMIs left, interest still to pay, EMI before → after, interest saved,
  and interest saved per ₹1 prepaid. With several payments, what each saves on its own.
- **Finish sooner or pay less each month?** the same plan both ways, side by side.
- **Ideas, each on its own:** +5%, +10%, +20% EMI, one extra EMI a year, EMI up 5% every year, with months and interest saved.
- Works on top of your real loan timeline (tranches, rate changes, earlier part payments). Nothing is saved to the loan.

### Live gold rates (Home card, or More › Gold rates)
- 24K, 22K and 18K per gram, per pavan (8 g) and per 10 g, with or without 3% GST, and today's change.
- From two national sources, the same in any city: **NSE EGR 999** (Indian exchange price, market hours) and **global spot +
  import duty** (round the clock on weekdays). Both are shown; NSE's is used when available.
- Refreshed every **5 minutes while the app is open** (and the refresh button), never in the background. Each refresh also
  updates the gold rate used to value your jewellery and coins, if automatic rates are on (the USD rate keeps its own schedule).
- The Home card is first by default; move or hide it in Customise Home.

### Widgets move to the new day at midnight
Widgets redraw on every change while the app is running, on Android's hourly widget update (which Android may delay while
the phone is idle), and at the 9 AM reminder check. Now they also redraw just after midnight (one alarm a day; Android may
hold it a few minutes while the phone sleeps) and when the clock or time zone changes, so "Tomorrow" turns into "Today" on time.

### Upcoming payments in colour (widget and Home)
- Each payment is coloured by what the money does: **red** spending (bills, loan EMIs, premiums), **green** investing
  (SIPs, deposits), **gold** gold SIPs (digital gold, gold funds), **mint "+"** money coming in (an FD maturing, shares vesting),
  grey for dates to note (cover ends).
- Widget: a coloured bar on each row, the type in its colour, the amount in its colour, weekday or "in N days" under the date,
  and a soft highlight on what's due today or tomorrow. The header shows the next 30 days split by colour:
  ● Spend · ● Invest · ● Gold · ● In. Hidden amounts stay hidden.
- Home's Upcoming card uses the same colours for amounts.

### Paid bills leave the widget straight away
- A loan EMI or premium that's also a regular bill used to appear on the upcoming list from the loan/policy, which didn't know the
  bill had been paid. Now the bill decides: once it's paid (SMS, statement or by hand) it drops off the widget, Home and reminders.
- A loan EMI or premium without a bill drops off once a debit of the same amount shows up in the 5 days before its date.
- The widgets redraw as soon as an SMS sync (or *Read older SMS*) changes something, even if the app closes right after.

### Import a new loan from CSV (Loans › Import CSV)
- No need to add a dummy loan first: **Loans & liabilities** has an *Import a loan from CSV* card (also the upload icon at the
  top and the first option under *Add*).
- Pick a file and confirm the name, type and lender; you'll see the amount, rate, tenure, start, EMI and how many timeline
  entries it has before the loan is created, then it opens.
- The file can now carry `name`, `type` (HOME_LOAN, CAR_LOAN, PERSONAL_LOAN… or words like "Housing", "Vehicle") and `lender`.
  *Download CSV* on a loan writes them too, so a downloaded file recreates the whole loan.
- **Get sample** saves a filled-in example (made-up numbers) to edit.
- Still needed in the file: the amount (sanctioned or a DISBURSEMENT), rate, tenure and start date; the dialog says what's missing.


### Signing secrets
Only `KEYSTORE_BASE64` and `KEYSTORE_PASSWORD` are required. If `KEY_ALIAS` is empty the build uses the keystore's key
(the log shows *Signing with key alias '…'*); if `KEY_PASSWORD` is empty it uses the keystore password.

## December 11 changes
- **Loans:** the "Quick check: one part payment" card is gone; the full *Part-payment simulator* stays on each loan.
- **Gold:** the rate is the market rate (NSE EGR 999, or global spot + import duty), the same in every city. On a day gold
  falls it can sit well below yesterday's or a jeweller's board rate. *Gold rates › Your jeweller's rate* lets you set
  your shop's difference (as %, or type their 24K ₹/g and the app works it out) to see their rate; your gold is still
  valued at the market rate.
- **Meal / metro cards:** unticking *Meal or metro card balance* now sticks, even for cards named "… prepaid card".
- **More tab:** just Insurance, Foreign investments and Settings. Zerodha Kite sync moved to *Settings › Connections*;
  Loans are on Home (Loans card, or the liabilities figure); Bills are in *Money › Bills*; Gold rates on Home.
- **Widgets:** tapping a payment (or anywhere on the upcoming-payments widget) opens *Money › Bills*.
- **Transaction details:** tap a transaction to see its mode (UPI, IMPS, NEFT, card, auto-debit…), reference number,
  account, balance after, time and where it came from (SMS sender, bank statement, app notification). Only these
  facts are kept: never the message, never phone numbers, only the account's last 4 digits. Database v17.
- **Bank statements, smarter:** a row is matched to what's already in the app by the same reference number (up to a
  week apart), or by amount and date (2 days; 1 day for entries whose account wasn't known, like UPI app
  notifications). The nearest match wins; two different references are never matched. Matched entries aren't added
  again: they get the statement's reference, mode, balance, payee and account instead. Importing the same file twice
  adds nothing. The preview lists the rows: *New* and *Already here* (with the entry each one matched).

