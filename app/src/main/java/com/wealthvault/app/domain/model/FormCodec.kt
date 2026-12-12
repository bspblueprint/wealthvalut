package com.wealthvault.app.domain.model

import java.math.BigDecimal
import java.time.LocalDate

/**
 * Converts domain objects to/from the flat `Map<String, String>` that the generic editor edits.
 * Dates are ISO (yyyy-MM-dd); numbers are plain strings without grouping.
 */
object FormCodec {

    // ---------------------------------------------------------------- specs for non-asset entities

    fun liabilitySpecs(type: LiabilityType): List<FieldSpec> = buildList {
        add(text("name", "Label", required = true, default = type.label))
        add(text("lender", if (type == LiabilityType.CREDIT_CARD) "Card issuer" else "Lender"))
        if (type.isRevolving) {
            add(money("principal", "Outstanding amount", required = true))
            if (type == LiabilityType.CREDIT_CARD) add(money("creditLimit", "Credit limit"))
            add(percent("interestRate", "Interest rate (p.a.)", default = if (type == LiabilityType.CREDIT_CARD) "42" else "0"))
            add(integer("emiDay", "Payment due day", section = "Repayment"))
        } else {
            add(money("principal", "Sanctioned loan amount", required = true, section = "Loan",
                helper = "Add staged disbursements later on the loan page"))
            add(percent("interestRate", "Interest rate (p.a.)", required = true, section = "Loan",
                helper = "Rate at the start. Add later changes as “Rate change” on the loan page"))
            add(integer("tenureMonths", "Tenure (months)", required = true, section = "Loan"))
            add(date("startDate", "First disbursement date", required = true, section = "Loan"))
            add(date("emiStartDate", "First full EMI date", section = "Loan",
                helper = "Blank = one month after disbursement. Set it if you paid pre-EMI interest (under-construction home)"))
            add(money("emi", "EMI", helper = "First EMI. Blank = calculated. Add later changes as “EMI change” on the loan page", section = "Repayment"))
            add(integer("emiDay", "EMI debit day", section = "Repayment"))
            add(choice("interestCycle", "Interest cycle", listOf(CYCLE_CALENDAR, CYCLE_EMI_DATE), section = "Repayment",
                helper = "Most Indian banks (HDFC, SBI, ICICI, Axis) charge interest per calendar month and take pre-EMI for the first broken month"))
            add(money("outstandingOverride", "Outstanding per lender statement", helper = "Blank = calculated from schedule", section = "Repayment"))
        }
        add(notesField)
    }

    fun insuranceSpecs(type: InsuranceType): List<FieldSpec> = buildList {
        add(text("insurer", "Insurer", required = true))
        add(text("policyName", "Plan name"))
        add(money("sumAssured", if (type.isHealthCover) "Sum insured" else "Sum assured / cover", required = true, section = "Cover"))
        add(text("insured", "Person(s) covered", section = "Cover"))
        add(text("nominee", "Nominee", section = "Cover"))
        add(money("premium", "Premium (per instalment)", section = "Premium"))
        add(choice("frequency", "Premium frequency", PremiumFrequency.entries.map { it.label }, section = "Premium"))
        add(date("startDate", "Policy start date"))
        add(date("nextDueDate", "Next premium / renewal date", section = "Premium"))
        add(date("premiumEndDate", "Last premium on (premium term ends)", section = "Premium"))
        add(date("coverEndDate", "Policy / cover ends on"))
        if (type.hasCashValue) add(money("cashValue", "Current fund / surrender value", helper = "Counted in your net worth", section = "Value"))
        add(notesField)
    }

    val goalSpecs: List<FieldSpec> = listOf(
        text("name", "Goal", required = true),
        choice("category", "Category", GoalCategory.entries.map { it.label }),
        money("targetAmount", "Target amount (today's value)", required = true, section = "Target"),
        date("targetDate", "Target date", required = true, section = "Target"),
        money("currentSaved", "Other savings for this goal", section = "Progress", helper = "Not counting investments you link on the goal page (SIPs, FDs…)"),
        money("monthlyContribution", "Other monthly investment towards it", section = "Progress", helper = "Not counting linked SIPs / RDs"),
        percent("expectedReturn", "Expected return (p.a.)", default = "12", section = "Assumptions"),
        percent("inflation", "Inflation (p.a.)", default = "6", section = "Assumptions"),
        notesField,
    )

    // ---------------------------------------------------------------- helpers

    fun defaults(specs: List<FieldSpec>): Map<String, String> =
        specs.mapNotNull { s -> s.default?.let { s.key to it } }.toMap()

    /** Returns field-key → error message. Empty map means valid. */
    fun validate(specs: List<FieldSpec>, form: Map<String, String>): Map<String, String> {
        val errors = mutableMapOf<String, String>()
        for (s in specs) {
            val v = form[s.key]?.trim().orEmpty()
            if (s.required && v.isEmpty()) { errors[s.key] = "Required"; continue }
            if (v.isEmpty()) continue
            when (s.kind) {
                FieldKind.INTEGER, FieldKind.DECIMAL, FieldKind.MONEY, FieldKind.PERCENT ->
                    if (num(v) == null) errors[s.key] = "Enter a valid number"
                    else if (num(v)!! < 0) errors[s.key] = "Cannot be negative"
                FieldKind.DATE -> if (runCatching { LocalDate.parse(v) }.isFailure) errors[s.key] = "Invalid date"
                else -> Unit
            }
        }
        return errors
    }

    fun num(s: String?): Double? = s?.replace(",", "")?.replace("₹", "")?.replace("$", "")?.trim()
        ?.takeIf { it.isNotEmpty() }?.toDoubleOrNull()

    fun plain(d: Double?): String = when {
        d == null -> ""
        d.isNaN() || d.isInfinite() -> ""
        else -> BigDecimal.valueOf(d).stripTrailingZeros().toPlainString()
    }

    private fun day(s: String?): LocalDate? = s?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    private fun iso(d: LocalDate?): String = d?.toString().orEmpty()
    private fun MutableMap<String, String>.putIf(k: String, v: String) { if (v.isNotEmpty()) put(k, v) }

    // ---------------------------------------------------------------- Asset

    fun assetToForm(a: Asset): Map<String, String> = buildMap<String, String> {
        putAll(a.extras)
        putIf(K.NAME, a.name)
        putIf(K.INSTITUTION, a.institution)
        putIf(K.QTY, plain(a.quantity))
        putIf(K.AVG, plain(a.avgCost))
        putIf(K.PRICE, plain(a.currentPrice))
        putIf(K.INVESTED, plain(a.investedAmount))
        putIf(K.VALUE, plain(a.currentValue))
        putIf(K.CURRENCY, a.currency)
        putIf(K.FX, plain(a.fxRate))
        putIf(K.RATE, plain(a.interestRate))
        putIf(K.START, iso(a.startDate))
        putIf(K.MATURITY, iso(a.maturityDate))
        putIf(K.NOTES, a.notes)
    }

    fun formToAsset(type: AssetType, id: Long, form: Map<String, String>, now: Long = System.currentTimeMillis()): Asset {
        val f = form.mapValues { it.value.trim() }
        val allowed = type.fields.map { it.key }.toSet()
        // keep extras that are part of the spec plus machine-maintained ones (e.g. navDate)
        val extras = f.filterKeys { it !in K.CORE && (it in allowed || it in X.MACHINE) }.filterValues { it.isNotEmpty() }
        return Asset(
            id = id,
            type = type,
            name = f[K.NAME].orEmpty(),
            institution = f[K.INSTITUTION].orEmpty(),
            quantity = num(f[K.QTY]),
            avgCost = num(f[K.AVG]),
            currentPrice = num(f[K.PRICE]),
            investedAmount = num(f[K.INVESTED]),
            currentValue = num(f[K.VALUE]),
            currency = f[K.CURRENCY]?.takeIf { it.isNotEmpty() } ?: type.defaultCurrency,
            fxRate = num(f[K.FX]),
            interestRate = num(f[K.RATE]),
            startDate = day(f[K.START]),
            maturityDate = day(f[K.MATURITY]),
            notes = f[K.NOTES].orEmpty(),
            extras = extras,
            updatedAt = now,
        )
    }

    // ---------------------------------------------------------------- Liability

    fun liabilityToForm(l: Liability): Map<String, String> = buildMap<String, String> {
        putIf("name", l.name); putIf("lender", l.lender)
        putIf("principal", plain(l.principal)); putIf("interestRate", plain(l.interestRate))
        if (l.tenureMonths > 0) put("tenureMonths", l.tenureMonths.toString())
        putIf("startDate", iso(l.startDate)); putIf("emi", plain(l.emi)); putIf("emiStartDate", iso(l.emiStartDate))
        putIf("outstandingOverride", plain(l.outstandingOverride))
        l.emiDay?.let { put("emiDay", it.toString()) }
        if (!l.type.isRevolving) put("interestCycle", if (l.calendarInterest) CYCLE_CALENDAR else CYCLE_EMI_DATE)
        putIf("creditLimit", plain(l.creditLimit)); putIf("notes", l.notes)
    }

    fun formToLiability(type: LiabilityType, id: Long, f: Map<String, String>, now: Long = System.currentTimeMillis()) = Liability(
        id = id, type = type,
        name = f["name"].orEmpty().trim(), lender = f["lender"].orEmpty().trim(),
        principal = num(f["principal"]) ?: 0.0,
        interestRate = num(f["interestRate"]) ?: 0.0,
        tenureMonths = num(f["tenureMonths"])?.toInt() ?: 0,
        startDate = day(f["startDate"]),
        emi = num(f["emi"]),
        outstandingOverride = num(f["outstandingOverride"]),
        emiDay = num(f["emiDay"])?.toInt()?.coerceIn(1, 31),
        creditLimit = num(f["creditLimit"]),
        notes = f["notes"].orEmpty().trim(),
        updatedAt = now,
        emiStartDate = day(f["emiStartDate"]),
        calendarInterest = !type.isRevolving && f["interestCycle"] == CYCLE_CALENDAR,
    )

    const val CYCLE_CALENDAR = "Calendar month (bank style)"
    const val CYCLE_EMI_DATE = "EMI date to EMI date"

    // ---------------------------------------------------------------- Insurance

    fun insuranceToForm(p: InsurancePolicy): Map<String, String> = buildMap<String, String> {
        putIf("insurer", p.insurer); putIf("policyName", p.policyName)
        putIf("sumAssured", plain(p.sumAssured)); putIf("premium", plain(p.premium))
        put("frequency", p.frequency.label)
        putIf("startDate", iso(p.startDate)); putIf("nextDueDate", iso(p.nextDueDate)); putIf("coverEndDate", iso(p.coverEndDate)); putIf("premiumEndDate", iso(p.premiumEndDate))
        putIf("insured", p.insured); putIf("nominee", p.nominee)
        putIf("cashValue", plain(p.cashValue)); putIf("notes", p.notes)
    }

    fun formToInsurance(type: InsuranceType, id: Long, f: Map<String, String>, now: Long = System.currentTimeMillis()) = InsurancePolicy(
        id = id, type = type,
        insurer = f["insurer"].orEmpty().trim(), policyName = f["policyName"].orEmpty().trim(),
        sumAssured = num(f["sumAssured"]) ?: 0.0, premium = num(f["premium"]) ?: 0.0,
        frequency = PremiumFrequency.entries.firstOrNull { it.label == f["frequency"] } ?: PremiumFrequency.YEARLY,
        startDate = day(f["startDate"]), nextDueDate = day(f["nextDueDate"]), coverEndDate = day(f["coverEndDate"]), premiumEndDate = day(f["premiumEndDate"]),
        insured = f["insured"].orEmpty().trim(), nominee = f["nominee"].orEmpty().trim(),
        cashValue = num(f["cashValue"]), notes = f["notes"].orEmpty().trim(), updatedAt = now,
    )

    // ---------------------------------------------------------------- Recurring expense

    fun expenseSpecs(): List<FieldSpec> = listOf(
        text("name", "Name", required = true),
        choice("category", "Category", ExpenseCategory.entries.map { it.label }),
        choice("person", "For", EXPENSE_PEOPLE),
        money("amount", "Amount", required = true, section = "Payment"),
        choice("frequency", "Repeats", ExpenseFrequency.entries.map { it.label }, section = "Payment"),
        text("cycle", "Custom length", section = "Payment", helper = "Only for \"Custom length\": e.g. 30 days, 7 months"),
        date("anchorDate", "Next due date", required = true, section = "Payment", helper = "Prepaid / DTH: the day the current plan or balance runs out"),
        choice("active", "Status", listOf("Active", "Paused"), section = "Payment"),
        text("keywords", "Words in the bank SMS", section = "Auto-detect from bank SMS",
            helper = "Comma separated, e.g. MYGATE, AAVIN, NACH. Leave blank to match by amount and date"),
        text("reference", "Mobile no. / customer ID", section = "Auto-detect from bank SMS",
            helper = "Optional. If its last 4 digits appear in the payment SMS, it's matched to this bill for sure"),
        text("accountLast4", "Paid from account (last 4 digits)", section = "Auto-detect from bank SMS", helper = "Optional"),
        notesField,
    )

    fun expenseDefaults(category: ExpenseCategory): Map<String, String> = buildMap<String, String> {
        if (category != ExpenseCategory.OTHER) put("name", category.label)
        put("category", category.label)
        put("frequency", category.defaultFrequency.label)
        put("active", "Active")
        put("person", "Self")
        if (category.keywords.isNotBlank()) put("keywords", category.keywords)
    }

    fun expenseToForm(e: RecurringExpense): Map<String, String> = buildMap<String, String> {
        putIf("name", e.name); put("category", e.category.label); putIf("amount", plain(e.amount))
        put("frequency", e.frequency.label); put("anchorDate", iso(e.anchorDate))
        if (e.frequency == ExpenseFrequency.CUSTOM) {
            e.stepDays?.let { put("cycle", "$it days") } ?: put("cycle", "${e.stepMonths} months")
        }
        put("active", if (e.active) "Active" else "Paused")
        putIf("keywords", e.keywords.joinToString(", ")); putIf("accountLast4", e.accountLast4.orEmpty()); putIf("notes", e.notes)
        put("person", e.person); putIf("reference", e.reference.orEmpty())
    }

    /** "30 days" → (30, null); "7 months" / "7m" → (null, 7); a bare number means days. */
    fun parseCycle(s: String?): Pair<Int?, Int?> {
        val m = Regex("""(\d{1,3})\s*([a-zA-Z]*)""").find(s.orEmpty().trim()) ?: return null to null
        val n = m.groupValues[1].toInt().takeIf { it > 0 } ?: return null to null
        return if (m.groupValues[2].lowercase().startsWith("m")) null to n else n to null
    }

    fun formToExpense(id: Long, f: Map<String, String>, createdOn: LocalDate, now: Long = System.currentTimeMillis()): RecurringExpense {
      val category = ExpenseCategory.entries.firstOrNull { it.label == f["category"] } ?: ExpenseCategory.OTHER
      return RecurringExpense(
        id = id,
        name = f["name"].orEmpty().trim().ifEmpty { category.label },
        category = category,
        amount = num(f["amount"]) ?: 0.0,
        frequency = ExpenseFrequency.entries.firstOrNull { it.label == f["frequency"] } ?: ExpenseFrequency.MONTHLY,
        anchorDate = day(f["anchorDate"]) ?: LocalDate.now(),
        cycleDays = parseCycle(f["cycle"]).first,
        cycleMonths = parseCycle(f["cycle"]).second,
        keywords = parseKeywords(f["keywords"]),
        accountLast4 = f["accountLast4"]?.filter(Char::isDigit)?.takeLast(4)?.takeIf { it.isNotEmpty() },
        person = f["person"]?.takeIf { it.isNotBlank() } ?: "Self",
        reference = f["reference"]?.trim()?.takeIf { it.isNotEmpty() },
        active = f["active"] != "Paused",
        createdOn = createdOn,
        notes = f["notes"].orEmpty().trim(),
        updatedAt = now,
      )
    }

    // ---------------------------------------------------------------- Goal

    fun goalToForm(g: Goal): Map<String, String> = buildMap<String, String> {
        putIf("name", g.name); put("category", g.category.label)
        putIf("targetAmount", plain(g.targetAmount)); put("targetDate", iso(g.targetDate))
        putIf("currentSaved", plain(g.currentSaved)); putIf("monthlyContribution", plain(g.monthlyContribution))
        putIf("expectedReturn", plain(g.expectedReturn)); putIf("inflation", plain(g.inflation)); putIf("notes", g.notes)
    }

    fun formToGoal(id: Long, f: Map<String, String>, now: Long = System.currentTimeMillis()) = Goal(
        id = id, name = f["name"].orEmpty().trim(),
        category = GoalCategory.entries.firstOrNull { it.label == f["category"] } ?: GoalCategory.OTHER,
        targetAmount = num(f["targetAmount"]) ?: 0.0,
        targetDate = day(f["targetDate"]) ?: LocalDate.now().plusYears(5),
        currentSaved = num(f["currentSaved"]) ?: 0.0,
        monthlyContribution = num(f["monthlyContribution"]) ?: 0.0,
        expectedReturn = num(f["expectedReturn"]) ?: 12.0,
        inflation = num(f["inflation"]) ?: 6.0,
        notes = f["notes"].orEmpty().trim(), updatedAt = now,
    )
}
