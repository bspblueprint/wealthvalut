package com.wealthvault.app.domain.model

/** Top-level buckets used for allocation charts and filters. */
enum class AssetClass(val label: String) {
    EQUITY("Indian Equity"),
    INTL_EQUITY("International Equity"),
    RETIREMENT("Retirement (EPF · PPF · NPS)"),
    DEBT("Debt & Deposits"),
    GOLD("Gold"),
    ESOP("ESOP / RSU"),
    REAL_ESTATE("Real Estate"),
    CASH("Cash & Bank"),
    INSURANCE("Insurance cash value"),
    ALTERNATIVE("Crypto & Others"),
}

/** How the current value of an instrument is derived. */
enum class ValuationMethod {
    /** quantity × current price × FX (× purity for gold). */
    MARKET,
    /** user-entered balance / market value. */
    BALANCE,
    /** principal compounding from start to today (capped at maturity). */
    FIXED_DEPOSIT,
    /** monthly instalments compounding quarterly. */
    RECURRING_DEPOSIT,
    /** vested units × (FMV − strike) × FX. */
    ESOP,
    /** units × NAV when both are present, otherwise the entered balance. */
    UNITS_OR_BALANCE,
}

/** Keys stored in `extras` (type-specific parameters). */
object X {
    const val ACCOUNT_TYPE = "accountType"
    const val ACCOUNT_LAST4 = "accountLast4"
    /** "1" = money you can't freely spend or withdraw (meal card, metro card): kept out of the emergency fund. */
    const val RESTRICTED = "restricted"
    /** "1" = this balance was worked out from transactions after the last balance SMS (an estimate until the next one). */
    const val BALANCE_EST = "balanceEst"
    const val COMPOUNDING = "compounding"
    const val PAYOUT = "payout"
    const val FD_KIND = "fdKind"
    const val INSTALLMENT = "installment"
    const val UAN = "uan"
    const val EMPLOYEE_SHARE = "employeeShare"
    const val EMPLOYER_SHARE = "employerShare"
    const val EPS_BALANCE = "epsBalance"
    const val MONTHLY_BASIC = "monthlyBasic"
    const val EMPLOYEE_PCT = "employeePct"
    const val VPF_PCT = "vpfPct"
    const val CURRENT_AGE = "currentAge"
    const val RETIREMENT_AGE = "retirementAge"
    const val SALARY_GROWTH = "salaryGrowth"
    const val YEARLY_CONTRIBUTION = "yearlyContribution"
    const val PRAN = "pran"
    const val TIER = "tier"
    const val NPS_CHOICE = "npsChoice"
    const val EQUITY_PCT = "equityPct"
    const val CORP_BOND_PCT = "corpBondPct"
    const val GSEC_PCT = "gsecPct"
    const val ALT_PCT = "altPct"
    const val EMPLOYER_CONTRIBUTION = "employerContribution"
    const val MONTHLY_CONTRIBUTION = "monthlyContribution"
    const val EXPECTED_RETURN = "expectedReturn"
    const val ANNUITY_PCT = "annuityPct"
    const val SCHEME_CODE = "schemeCode"
    const val FOLIO = "folio"
    const val MF_CATEGORY = "category"
    const val PLAN = "plan"
    const val MF_OPTION = "option"
    const val SIP_AMOUNT = "sipAmount"
    const val SIP_DAY = "sipDay"
    /** Digital gold SIP: add grams from this date (blank = from the next SIP date). */
    const val SIP_FROM = "sipFrom"
    /** Last SIP date whose grams were added (set by the app). */
    const val SIP_LAST = "sipLast"
    /** Recent SIP buys "date=grams@rate;…" (set by the app). */
    const val SIP_LOG = "sipLog"
    const val NAV_DATE = "navDate"
    const val SYMBOL = "symbol"
    const val EXCHANGE = "exchange"
    const val ISIN = "isin"
    const val SECTOR = "sector"
    const val BUY_FX = "buyFxRate"
    const val GRANT_TYPE = "grantType"
    const val GRANT_ID = "grantId"
    const val CLIFF_MONTHS = "cliffMonths"
    const val VESTING_MONTHS = "vestingMonths"
    const val VEST_FREQUENCY = "vestFrequency"
    const val EXERCISED_UNITS = "exercisedUnits"
    const val LISTED = "listed"
    const val TAX_SLAB = "taxSlab"
    const val GOLD_FORM = "goldForm"
    const val PURITY = "purity"
    const val GOLD_KIND = "goldKind"
    const val PROPERTY_TYPE = "propertyType"
    const val LOCATION = "location"
    const val OWNERSHIP_PCT = "ownershipPct"
    const val RENTAL_INCOME = "rentalIncome"
    const val DEPRECIATION = "depreciation"
    const val OTHER_CLASS = "otherClass"
    /** "kite" when the holding is managed by Zerodha Kite sync. */
    const val SOURCE = "source"

    /** Extras maintained by the app itself; kept even though they aren't editor fields. */
    /** When the price last came from NSE (free text from NSE, e.g. "03-Dec-2026 10:41"). */
    const val PRICE_AT = "priceAt"
    /** Previous close / previous NAV, for the day's change. */
    const val PREV_CLOSE = "prevClose"
    val MACHINE = setOf(NAV_DATE, SOURCE, ISIN, FOLIO, PRICE_AT, PREV_CLOSE, SIP_LAST, SIP_LOG)
}

private val SECTORS = listOf(
    "Banking & Finance", "IT", "Pharma & Healthcare", "FMCG", "Auto", "Energy & Power", "Metals & Mining",
    "Infra & Capital Goods", "Telecom", "Consumer", "Chemicals", "Real Estate", "ETF", "Other",
)

enum class AssetType(
    val label: String,
    val shortLabel: String,
    private val defaultClass: AssetClass,
    val method: ValuationMethod,
    val defaultCurrency: String = "INR",
    val fields: List<FieldSpec>,
) {
    BANK_ACCOUNT(
        "Bank account", "Bank", AssetClass.CASH, ValuationMethod.BALANCE,
        fields = listOf(
            text(K.NAME, "Account nickname", required = true),
            text(K.INSTITUTION, "Bank", required = true),
            choice(X.ACCOUNT_TYPE, "Account type", listOf("Savings", "Salary", "Current", "Sweep-in", "NRE / NRO")),
            text(X.ACCOUNT_LAST4, "Account no. (last 4 digits)", helper = "Lets the app match balance SMS to this account"),
            money(K.VALUE, "Current balance", required = true),
            percent(K.RATE, "Interest rate (p.a.)", default = "3"),
            notesField,
        ),
    ),
    CASH(
        "Cash in hand", "Cash", AssetClass.CASH, ValuationMethod.BALANCE,
        fields = listOf(text(K.NAME, "Label", required = true, default = "Cash"), money(K.VALUE, "Amount", required = true), notesField),
    ),
    FIXED_DEPOSIT(
        "Fixed deposit", "FD", AssetClass.DEBT, ValuationMethod.FIXED_DEPOSIT,
        fields = listOf(
            text(K.NAME, "Label", required = true),
            text(K.INSTITUTION, "Bank / NBFC", required = true),
            choice(X.FD_KIND, "FD type", listOf("Regular", "Tax saver (5Y, 80C)", "Senior citizen", "Corporate FD")),
            money(K.INVESTED, "Principal", required = true),
            percent(K.RATE, "Interest rate (p.a.)", required = true),
            choice(X.COMPOUNDING, "Compounding", listOf("Quarterly", "Monthly", "Half-yearly", "Yearly", "Simple"), section = "Value"),
            choice(X.PAYOUT, "Payout", listOf("Cumulative", "Interest payout"), section = "Value"),
            date(K.START, "Start date", required = true),
            date(K.MATURITY, "Maturity date", required = true),
            notesField,
        ),
    ),
    RECURRING_DEPOSIT(
        "Recurring deposit", "RD", AssetClass.DEBT, ValuationMethod.RECURRING_DEPOSIT,
        fields = listOf(
            text(K.NAME, "Label", required = true),
            text(K.INSTITUTION, "Bank / Post office", required = true),
            money(X.INSTALLMENT, "Monthly instalment", required = true),
            percent(K.RATE, "Interest rate (p.a.)", required = true),
            money(K.VALUE, "Current balance (optional override)"),
            date(K.START, "Start date", required = true),
            date(K.MATURITY, "Maturity date", required = true),
            notesField,
        ),
    ),
    EPF(
        "EPF (EPFO)", "EPF", AssetClass.RETIREMENT, ValuationMethod.BALANCE,
        fields = listOf(
            text(K.NAME, "Label", required = true, default = "EPF"),
            text(K.INSTITUTION, "Current employer / establishment"),
            text(X.UAN, "UAN", helper = "12-digit Universal Account Number"),
            money(K.VALUE, "Total EPF balance", required = true, helper = "Employee + employer share from EPFO passbook"),
            money(X.EMPLOYEE_SHARE, "Employee share"),
            money(X.EMPLOYER_SHARE, "Employer share"),
            money(X.EPS_BALANCE, "Pension (EPS) balance", helper = "Not withdrawable as lump sum — tracked separately"),
            money(K.INVESTED, "Total contributions to date (optional)"),
            percent(K.RATE, "EPF interest rate", default = "8.25", helper = "Rate declared by EPFO for the year"),
            money(X.MONTHLY_BASIC, "Monthly Basic + DA", section = "Contributions & projection"),
            percent(X.EMPLOYEE_PCT, "Employee contribution", default = "12", section = "Contributions & projection"),
            percent(X.VPF_PCT, "VPF (voluntary)", default = "0", section = "Contributions & projection"),
            percent(X.SALARY_GROWTH, "Expected yearly hike", default = "8", section = "Contributions & projection"),
            integer(X.CURRENT_AGE, "Your age", section = "Contributions & projection"),
            integer(X.RETIREMENT_AGE, "Retirement age", default = "58", section = "Contributions & projection"),
            notesField,
        ),
    ),
    PPF(
        "PPF", "PPF", AssetClass.RETIREMENT, ValuationMethod.BALANCE,
        fields = listOf(
            text(K.NAME, "Label", required = true, default = "PPF"),
            text(K.INSTITUTION, "Bank / Post office"),
            money(K.VALUE, "Current balance", required = true),
            money(K.INVESTED, "Total deposited"),
            money(X.YEARLY_CONTRIBUTION, "Planned yearly deposit", helper = "Max ₹1.5 lakh per FY"),
            percent(K.RATE, "Interest rate", default = "7.1"),
            date(K.START, "Account opening date"),
            date(K.MATURITY, "Maturity date", helper = "Leave blank for opening date + 15 years"),
            notesField,
        ),
    ),
    NPS(
        "NPS", "NPS", AssetClass.RETIREMENT, ValuationMethod.UNITS_OR_BALANCE,
        fields = listOf(
            text(K.NAME, "Label", required = true, default = "NPS Tier I"),
            text(X.PRAN, "PRAN"),
            choice(X.TIER, "Tier", listOf("Tier I", "Tier II")),
            text(K.INSTITUTION, "Pension fund manager"),
            choice(X.NPS_CHOICE, "Investment choice", listOf("Active choice", "Auto – Aggressive (LC75)", "Auto – Moderate (LC50)", "Auto – Conservative (LC25)")),
            decimal(K.QTY, "Total units"),
            decimal(K.PRICE, "Blended NAV"),
            money(K.VALUE, "Current value", helper = "Used when units / NAV are blank"),
            money(K.INVESTED, "Your total contribution"),
            money(X.EMPLOYER_CONTRIBUTION, "Employer contribution (80CCD(2))"),
            percent(X.EQUITY_PCT, "Equity (E)", default = "75", section = "Allocation"),
            percent(X.CORP_BOND_PCT, "Corporate bonds (C)", default = "10", section = "Allocation"),
            percent(X.GSEC_PCT, "Govt. securities (G)", default = "15", section = "Allocation"),
            percent(X.ALT_PCT, "Alternative (A)", default = "0", section = "Allocation"),
            money(X.MONTHLY_CONTRIBUTION, "Monthly contribution", section = "Projection"),
            integer(X.CURRENT_AGE, "Your age", section = "Projection"),
            percent(X.EXPECTED_RETURN, "Expected return", default = "10", section = "Projection"),
            percent(X.ANNUITY_PCT, "Annuity share at 60", default = "40", section = "Projection", helper = "Minimum 40% must buy an annuity"),
            notesField,
        ),
    ),
    MUTUAL_FUND(
        "Mutual fund", "MF", AssetClass.EQUITY, ValuationMethod.MARKET,
        fields = listOf(
            text(K.NAME, "Scheme name", required = true),
            text(X.SCHEME_CODE, "AMFI scheme code", helper = "Tap search to auto-fill and enable NAV refresh"),
            text(K.INSTITUTION, "AMC"),
            text(X.FOLIO, "Folio number"),
            choice(X.MF_CATEGORY, "Category", listOf("Equity", "ELSS", "Index", "Hybrid", "Debt", "Liquid", "International", "Gold", "Other")),
            choice(X.PLAN, "Plan", listOf("Direct", "Regular")),
            choice(X.MF_OPTION, "Option", listOf("Growth", "IDCW")),
            decimal(K.QTY, "Units", required = true),
            decimal(K.AVG, "Average purchase NAV", required = true),
            decimal(K.PRICE, "Current NAV"),
            money(X.SIP_AMOUNT, "SIP amount", section = "SIP"),
            integer(X.SIP_DAY, "SIP date (day of month)", section = "SIP"),
            date(K.START, "First investment date"),
            notesField,
        ),
    ),
    INDIAN_STOCK(
        "Indian stock / ETF", "Stock", AssetClass.EQUITY, ValuationMethod.MARKET,
        fields = listOf(
            text(K.NAME, "Company", required = true),
            text(X.SYMBOL, "Symbol", required = true),
            choice(X.EXCHANGE, "Exchange", listOf("NSE", "BSE")),
            text(X.ISIN, "ISIN"),
            choice(X.SECTOR, "Sector", SECTORS),
            text(K.INSTITUTION, "Broker / DP", default = "Zerodha"),
            decimal(K.QTY, "Quantity", required = true),
            decimal(K.AVG, "Average buy price", required = true),
            decimal(K.PRICE, "Last traded price"),
            date(K.START, "First buy date"),
            notesField,
        ),
    ),
    US_STOCK(
        "US stock / ETF", "US", AssetClass.INTL_EQUITY, ValuationMethod.MARKET, defaultCurrency = "USD",
        fields = listOf(
            text(K.NAME, "Company", required = true),
            text(X.SYMBOL, "Ticker", required = true),
            choice(X.EXCHANGE, "Exchange", listOf("NASDAQ", "NYSE", "NYSE Arca", "Other")),
            text(K.INSTITUTION, "Broker", helper = "e.g. Vested, INDmoney, IBKR"),
            decimal(K.QTY, "Shares", required = true),
            decimal(K.AVG, "Average cost (USD)", required = true),
            decimal(K.PRICE, "Current price (USD)"),
            decimal(K.FX, "USD-INR now", helper = "Blank = rate from Settings"),
            decimal(X.BUY_FX, "USD-INR at purchase", helper = "For INR cost & currency gain"),
            date(K.START, "First buy date"),
            notesField,
        ),
    ),
    ESOP_RSU(
        "ESOP / RSU", "ESOP", AssetClass.ESOP, ValuationMethod.ESOP,
        fields = listOf(
            text(K.NAME, "Company", required = true),
            choice(X.GRANT_TYPE, "Grant type", listOf("ESOP", "RSU")),
            text(X.GRANT_ID, "Grant ID"),
            choice(X.LISTED, "Company status", listOf("Listed", "Unlisted")),
            decimal(K.QTY, "Total units granted", required = true, section = "Grant"),
            decimal(K.AVG, "Strike / exercise price", helper = "0 for RSUs", section = "Grant", default = "0"),
            decimal(K.PRICE, "Current FMV per share", required = true, section = "Grant"),
            choice(K.CURRENCY, "Share currency", listOf("INR", "USD"), section = "Grant"),
            decimal(K.FX, "USD-INR", helper = "Only for USD grants; blank = Settings rate", section = "Grant"),
            date(K.START, "Grant date", required = true, section = "Vesting"),
            integer(X.CLIFF_MONTHS, "Cliff (months)", default = "12", section = "Vesting"),
            integer(X.VESTING_MONTHS, "Total vesting period (months)", default = "48", section = "Vesting"),
            integer(X.VEST_FREQUENCY, "Vest every (months)", default = "3", section = "Vesting"),
            decimal(X.EXERCISED_UNITS, "Units already exercised / sold", default = "0", section = "Vesting"),
            percent(X.TAX_SLAB, "Your income-tax slab", default = "30", section = "Tax"),
            notesField,
        ),
    ),
    GOLD_PHYSICAL(
        "Physical gold", "Gold", AssetClass.GOLD, ValuationMethod.MARKET,
        fields = listOf(
            text(K.NAME, "Label", required = true, helper = "e.g. Jewellery, coins"),
            choice(X.GOLD_FORM, "Form", listOf("Jewellery", "Coin", "Bar")),
            choice(X.PURITY, "Purity", listOf("22K", "24K", "18K")),
            decimal(K.QTY, "Weight (grams)", required = true),
            money(K.INVESTED, "Purchase cost"),
            decimal(K.PRICE, "24K price per gram", helper = "Blank = rate from Settings"),
            date(K.START, "Purchase date"),
            notesField,
        ),
    ),
    SGB(
        "Sovereign Gold Bond", "SGB", AssetClass.GOLD, ValuationMethod.MARKET,
        fields = listOf(
            text(K.NAME, "Series", required = true, helper = "e.g. SGB 2020-21 Series VI"),
            decimal(K.QTY, "Units (grams)", required = true),
            decimal(K.AVG, "Issue price per gram", required = true),
            decimal(K.PRICE, "Current price per gram", helper = "Blank = 24K rate from Settings"),
            percent(K.RATE, "Coupon", default = "2.5"),
            date(K.START, "Issue date"),
            date(K.MATURITY, "Maturity date", helper = "8 years from issue"),
            notesField,
        ),
    ),
    GOLD_ETF(
        "Gold ETF / Digital gold", "Gold ETF", AssetClass.GOLD, ValuationMethod.MARKET,
        fields = listOf(
            text(K.NAME, "Name", required = true),
            choice(X.GOLD_KIND, "Type", listOf("Gold ETF", "Gold mutual fund", "Digital gold")),
            text(K.INSTITUTION, "Platform", helper = "e.g. SafeGold via PhonePe, MMTC-PAMP via Paytm, Jar"),
            decimal(K.QTY, "Units / grams", required = true),
            decimal(K.AVG, "Average cost", required = true, helper = "Per unit / gram, including GST for digital gold"),
            decimal(K.PRICE, "Current price", helper = "Digital gold: blank = live 24K rate"),
            date(K.START, "First buy date"),
            money(X.SIP_AMOUNT, "SIP amount", section = "SIP", helper = "Digital gold: grams are added on each SIP date"),
            integer(X.SIP_DAY, "SIP date (day of month)", section = "SIP", default = "1"),
            date(X.SIP_FROM, "Add SIP grams from", helper = "Blank = from the next SIP date (your grams above already include past SIPs)"),
            notesField,
        ),
    ),
    BOND(
        "Bonds / NCD / G-Sec", "Bond", AssetClass.DEBT, ValuationMethod.MARKET,
        fields = listOf(
            text(K.NAME, "Bond", required = true),
            text(K.INSTITUTION, "Issuer"),
            text(X.ISIN, "ISIN"),
            decimal(K.QTY, "Units", required = true),
            decimal(K.AVG, "Purchase price", required = true),
            decimal(K.PRICE, "Current price"),
            percent(K.RATE, "Coupon (p.a.)"),
            date(K.START, "Purchase date"),
            date(K.MATURITY, "Maturity date"),
            notesField,
        ),
    ),
    REAL_ESTATE(
        "Real estate", "Property", AssetClass.REAL_ESTATE, ValuationMethod.BALANCE,
        fields = listOf(
            text(K.NAME, "Property", required = true),
            choice(X.PROPERTY_TYPE, "Type", listOf("Apartment", "Independent house", "Plot / Land", "Commercial", "Agricultural land")),
            text(X.LOCATION, "Location"),
            money(K.INVESTED, "Purchase cost (incl. registration)", required = true),
            money(K.VALUE, "Current market value", required = true),
            percent(X.OWNERSHIP_PCT, "Your ownership share", default = "100"),
            money(X.RENTAL_INCOME, "Monthly rent received"),
            date(K.START, "Purchase date"),
            notesField,
        ),
    ),
    VEHICLE(
        "Vehicle", "Vehicle", AssetClass.ALTERNATIVE, ValuationMethod.BALANCE,
        fields = listOf(
            text(K.NAME, "Vehicle", required = true),
            money(K.INVESTED, "Purchase price", required = true),
            money(K.VALUE, "Current value", helper = "Blank = auto depreciation"),
            percent(X.DEPRECIATION, "Depreciation per year", default = "15"),
            date(K.START, "Purchase date"),
            notesField,
        ),
    ),
    CRYPTO(
        "Crypto", "Crypto", AssetClass.ALTERNATIVE, ValuationMethod.MARKET,
        fields = listOf(
            text(K.NAME, "Coin", required = true),
            text(X.SYMBOL, "Symbol"),
            text(K.INSTITUTION, "Exchange / wallet"),
            decimal(K.QTY, "Quantity", required = true),
            decimal(K.AVG, "Average cost (₹)", required = true),
            decimal(K.PRICE, "Current price (₹)"),
            date(K.START, "First buy date"),
            notesField,
        ),
    ),
    OTHER(
        "Other asset", "Other", AssetClass.ALTERNATIVE, ValuationMethod.BALANCE,
        fields = listOf(
            text(K.NAME, "Name", required = true),
            choice(X.OTHER_CLASS, "Treat as", AssetClass.entries.map { it.label }, default = AssetClass.ALTERNATIVE.label),
            money(K.INVESTED, "Invested"),
            money(K.VALUE, "Current value", required = true),
            date(K.START, "Start date"),
            notesField,
        ),
    );

    /** Allocation bucket; mutual funds and "other" assets depend on their own parameters. */
    fun assetClassFor(extras: Map<String, String>): AssetClass = when (this) {
        MUTUAL_FUND -> when (extras[X.MF_CATEGORY]) {
            "Debt", "Liquid" -> AssetClass.DEBT
            "International" -> AssetClass.INTL_EQUITY
            "Gold" -> AssetClass.GOLD
            else -> AssetClass.EQUITY
        }
        OTHER -> AssetClass.entries.firstOrNull { it.label == extras[X.OTHER_CLASS] } ?: AssetClass.ALTERNATIVE
        else -> defaultClass
    }

    /** Groups shown in the "Add asset" picker. */
    companion object {
        val pickerGroups: List<Pair<String, List<AssetType>>> = listOf(
            "Market" to listOf(MUTUAL_FUND, INDIAN_STOCK, US_STOCK, ESOP_RSU, BOND),
            "Retirement" to listOf(EPF, PPF, NPS),
            "Deposits & cash" to listOf(BANK_ACCOUNT, FIXED_DEPOSIT, RECURRING_DEPOSIT, CASH),
            "Gold" to listOf(GOLD_PHYSICAL, SGB, GOLD_ETF),
            "Physical & others" to listOf(REAL_ESTATE, VEHICLE, CRYPTO, OTHER),
        )
    }
}
