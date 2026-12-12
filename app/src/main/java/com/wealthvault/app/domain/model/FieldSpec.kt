package com.wealthvault.app.domain.model

/**
 * Declarative description of one input on an editor screen.
 *
 * Every trackable instrument (EPF, NPS, ESOP, loan, policy, goal…) declares its parameters as a
 * list of [FieldSpec]s. The UI renders them generically, so adding a new parameter to an
 * instrument is a one-line change here — no new screen code.
 */
data class FieldSpec(
    val key: String,
    val label: String,
    val kind: FieldKind,
    val required: Boolean = false,
    val options: List<String> = emptyList(),
    val helper: String? = null,
    val default: String? = null,
    val section: String = "Details",
)

enum class FieldKind { TEXT, INTEGER, DECIMAL, MONEY, PERCENT, DATE, CHOICE }

/** Keys that map to first-class columns of an asset. Anything else is stored in `extras`. */
object K {
    const val NAME = "name"
    const val INSTITUTION = "institution"
    const val QTY = "quantity"
    const val AVG = "avgCost"
    const val PRICE = "currentPrice"
    const val INVESTED = "investedAmount"
    const val VALUE = "currentValue"
    const val CURRENCY = "currency"
    const val FX = "fxRate"
    const val RATE = "interestRate"
    const val START = "startDate"
    const val MATURITY = "maturityDate"
    const val NOTES = "notes"

    val CORE = setOf(NAME, INSTITUTION, QTY, AVG, PRICE, INVESTED, VALUE, CURRENCY, FX, RATE, START, MATURITY, NOTES)
}

/** Small DSL helpers to keep the spec tables readable. */
internal fun text(key: String, label: String, required: Boolean = false, helper: String? = null, section: String = "Details", default: String? = null) =
    FieldSpec(key, label, FieldKind.TEXT, required, helper = helper, section = section, default = default)

internal fun money(key: String, label: String, required: Boolean = false, helper: String? = null, section: String = "Value") =
    FieldSpec(key, label, FieldKind.MONEY, required, helper = helper, section = section)

internal fun decimal(key: String, label: String, required: Boolean = false, helper: String? = null, section: String = "Value", default: String? = null) =
    FieldSpec(key, label, FieldKind.DECIMAL, required, helper = helper, section = section, default = default)

internal fun integer(key: String, label: String, required: Boolean = false, helper: String? = null, section: String = "Details", default: String? = null) =
    FieldSpec(key, label, FieldKind.INTEGER, required, helper = helper, section = section, default = default)

internal fun percent(key: String, label: String, required: Boolean = false, helper: String? = null, section: String = "Value", default: String? = null) =
    FieldSpec(key, label, FieldKind.PERCENT, required, helper = helper, section = section, default = default)

internal fun date(key: String, label: String, required: Boolean = false, helper: String? = null, section: String = "Dates") =
    FieldSpec(key, label, FieldKind.DATE, required, helper = helper, section = section)

internal fun choice(key: String, label: String, options: List<String>, default: String? = options.firstOrNull(), required: Boolean = false, section: String = "Details", helper: String? = null) =
    FieldSpec(key, label, FieldKind.CHOICE, required, options, helper, default, section)

internal val notesField = FieldSpec(K.NOTES, "Notes", FieldKind.TEXT, section = "Notes")
