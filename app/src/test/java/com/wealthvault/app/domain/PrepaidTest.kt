package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.ExpenseSchedule
import com.wealthvault.app.domain.calc.Upcoming
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.model.FormCodec
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.model.parseKeywords
import com.wealthvault.app.domain.sms.DebitSms
import com.wealthvault.app.domain.sms.PlanExpirySmsParser
import com.wealthvault.app.domain.sms.SmsMessage
import com.wealthvault.app.domain.sms.SmsSyncPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** Made-up numbers and amounts. */
class PrepaidTest {
    private val today = LocalDate.of(2026, 12, 5)
    private fun bill(
        id: Long, name: String, cat: ExpenseCategory, amount: Double, freq: ExpenseFrequency, anchor: LocalDate,
        person: String = "Self", ref: String? = null, days: Int? = null, months: Int? = null,
    ) = RecurringExpense(
        id = id, name = name, category = cat, amount = amount, frequency = freq, anchorDate = anchor,
        keywords = parseKeywords(cat.keywords), person = person, reference = ref, createdOn = LocalDate.of(2026, 1, 1),
        cycleDays = days, cycleMonths = months,
    )

    private val jioSelf = bill(1, "Jio prepaid", ExpenseCategory.MOBILE_PREPAID, 349.0, ExpenseFrequency.DAYS_28, LocalDate.of(2026, 12, 10), ref = "1111")
    private val jioWife = bill(2, "Jio prepaid", ExpenseCategory.MOBILE_PREPAID, 349.0, ExpenseFrequency.DAYS_28, LocalDate.of(2026, 12, 22), person = "Wife", ref = "2222")
    private val airtelMom = bill(3, "Airtel prepaid", ExpenseCategory.MOBILE_PREPAID, 1849.0, ExpenseFrequency.DAYS_365, LocalDate.of(2027, 3, 1), person = "Mother", ref = "3333")
    private val dth = bill(4, "Airtel DTH", ExpenseCategory.DTH, 309.0, ExpenseFrequency.MONTHLY, LocalDate.of(2027, 1, 15))
    private val fiber = bill(5, "JioFiber", ExpenseCategory.INTERNET_MOBILE, 1178.82, ExpenseFrequency.MONTHLY, LocalDate.of(2026, 11, 30))
    private val act = bill(6, "ACT Fibernet", ExpenseCategory.INTERNET_MOBILE, 5569.60, ExpenseFrequency.CUSTOM, LocalDate.of(2026, 9, 15), months = 7)

    @Test fun day_and_custom_cycles() {
        assertEquals(LocalDate.of(2027, 1, 7), ExpenseSchedule.nextDue(jioSelf, LocalDate.of(2026, 12, 10)))
        assertEquals(LocalDate.of(2026, 12, 10), ExpenseSchedule.nextDue(jioSelf, today))
        assertEquals(LocalDate.of(2027, 4, 15), ExpenseSchedule.nextDue(act, today))
        assertEquals("Every 7 months", act.cycleLabel)
        assertEquals(349.0 / (28 / 30.4375), jioSelf.monthlyEquivalent, 1e-6)
        assertEquals(30 to null, FormCodec.parseCycle("30 days"))
        assertEquals(null to 7, FormCodec.parseCycle("7 months"))
        assertEquals(null to null, FormCodec.parseCycle(""))
        // Upcoming steps by 28 days
        val up = Upcoming.build(emptyList(), listOf(jioSelf), emptyList(), today, 45)
        assertEquals(listOf(LocalDate.of(2026, 12, 10), LocalDate.of(2027, 1, 7)), up.map { it.date })
    }

    @Test fun advance_payment_covers_several_cycles() {
        val m = ExpenseSchedule.matches(DebitSms(3536.46, "JIO", null, null, LocalDate.of(2026, 11, 22), "Paid Rs 3536.46 to JIOFIBER"), listOf(fiber)).single()
        assertEquals(3, m.cycles)
        assertEquals(
            listOf(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 30)),
            ExpenseSchedule.dueDates(fiber, m.dueDate, m.cycles),
        )
    }

    @Test fun same_plan_for_two_people_goes_to_the_closer_due_date() {
        val m = ExpenseSchedule.matches(DebitSms(349.0, "Reliance Jio", null, null, LocalDate.of(2026, 12, 20), "Paid Rs 349 to Reliance JIO"), listOf(jioSelf, jioWife))
        assertEquals(2L, m.first().expense.id)
        val byRef = ExpenseSchedule.matches(DebitSms(349.0, null, null, null, LocalDate.of(2026, 12, 20), "Recharge of 349 for 98XXXX1111 Jio"), listOf(jioSelf, jioWife))
        assertEquals(1L, byRef.first().expense.id)
    }

    @Test fun reads_plan_expiry_sms() {
        val a = PlanExpirySmsParser.parse("Your Jio plan for number 98XXXXX111 1 will expire on 12-Dec-26. Recharge now.", "JM-JIOINF", today)
        // spaced digits aren't a number; the date still parses
        assertEquals(LocalDate.of(2026, 12, 12), a!!.date)
        val b = PlanExpirySmsParser.parse("Dear Customer, your pack validity on mobile no. 98XXXX3333 ends on 01/03/2027. Airtel", "AX-AIRTEL", today)!!
        assertEquals("AIRTEL", b.operator)
        assertEquals("3333", b.numberLast4)
        assertEquals(LocalDate.of(2027, 3, 1), b.date)
        val c = PlanExpirySmsParser.parse("Your Airtel Digital TV balance will run out on 15th Jan 2027. Customer ID 30XXXX4444. Recharge now", "AD-AIRDTH", today)!!
        assertTrue(c.dth)
        assertEquals(LocalDate.of(2027, 1, 15), c.date)
        assertNull(PlanExpirySmsParser.parse("Airtel offer valid till 31-Dec-26: get 2GB extra on recharge!", "AX-AIRTEL", today))
        assertNull(PlanExpirySmsParser.parse("Your OTP is 1234", "AX-AIRTEL", today))
    }

    @Test fun expiry_moves_the_right_family_bill() {
        val zone = ZoneOffset.UTC
        val now = today.atTime(12, 0).toInstant(zone).toEpochMilli()
        val inbox = listOf(
            SmsMessage("AX-AIRTEL", "Your pack validity for mobile no. 98XXXX3333 ends on 10/03/2027. Airtel", now - 3_600_000),
            SmsMessage("JM-JIOINF", "Your current Jio plan will expire on 14-Dec-2026. Recharge to continue services.", now - 7_200_000),
        )
        val plan = SmsSyncPlanner.plan(inbox, emptyList(), listOf(jioSelf, jioWife, airtelMom, dth), emptyMap(), emptySet(), zone, now)
        val byId = plan.billUpdates.associateBy { it.id }
        assertEquals(LocalDate.of(2027, 3, 10), byId[3L]!!.anchorDate) // mother's Airtel, by number
        assertEquals(LocalDate.of(2026, 12, 14), byId[1L]!!.anchorDate) // no number: your own Jio
        assertEquals(2, plan.billUpdates.size)
    }

    // ---- recharge confirmations (Tamil), made-up numbers
    private val airtelTa = "வணக்கம், உங்கள் ஏர்டெல் எண் 9000000123 இல் ரூ1099 ரீசார்ஜ் வெற்றிகரமாக கிரெடிட் செய்யப்பட்டுள்ளது, " +
        "உங்கள் பேக் 31-10-2026 லிருந்து தொடங்கும் மற்றும் 22-01-2027 வரை செல்லுபடியாகும். " +
        "உங்கள் தற்போதைய ப்ளான் முடிந்தபிறகு உங்கள் ரீசார்ஜ் செய்யப்பட்ட ப்ளான் தானாகவே ஆக்டிவேட் செய்யப்படும்."
    private val jioTa = "உங்கள் கோரிக்கையின் படி 19-Nov-26 20:11 Hrs இல், Jio எண் 9000000456 க்கு Rs200_30GB_OTT_28D பிளான் ஆக்டிவேட் செய்யப்பட்டுள்ளது.\n" +
        "பலன்கள் : \nBenefits:\n1. Unlimited 5G data with active base plan validity,\n2. 30GB  4G/5G data thereafter unlimited at 64Kbps.\n" +
        "3. Subscription to 15 Premium OTTs and Jio apps:\nB) Access SonyLIV, Zee5 (sports excluded), SunNXT, ETV Win, Chaupal via JioTV app.\n" +
        "4. Validity - 28 Days\nவேலிடிட்டி : 17-Dec-26 20:11 Hrs\nஆக்டிவ் பிளான்களின் விவரங்களை அறிய, MyJio ஆப்-ல் \"My Plans\" பகுதிக்கு செல்லவும்."

    @Test fun reads_tamil_recharge_confirmations() {
        val a = PlanExpirySmsParser.parse(airtelTa, "AX-AIRTEL", today)!!
        assertEquals("AIRTEL", a.operator)
        assertEquals(LocalDate.of(2027, 1, 22), a.date)
        assertEquals("0123", a.numberLast4)
        assertEquals(1099.0, a.amount!!, 0.0)
        assertEquals(84, a.validityDays) // 31 Oct → 22 Jan, both days counted
        assertTrue(a.recharge)

        val j = PlanExpirySmsParser.parse(jioTa, "JK-JIOPAY", today)!!
        assertEquals("JIO", j.operator)
        assertEquals(LocalDate.of(2026, 12, 17), j.date) // "வேலிடிட்டி : 17-Dec-26", not the activation date
        assertEquals("0456", j.numberLast4)
        assertEquals(200.0, j.amount!!, 0.0)
        assertEquals(28, j.validityDays)

        // neither is read as money in or out
        assertNull(com.wealthvault.app.domain.sms.TxnSmsParser.parse(airtelTa, "AX-AIRTEL", today))
        assertNull(com.wealthvault.app.domain.sms.TxnSmsParser.parse(jioTa, "JK-JIOPAY", today))
    }

    @Test fun recharge_updates_the_bill_or_adds_one() {
        val zone = ZoneOffset.UTC
        val now = today.atTime(12, 0).toInstant(zone).toEpochMilli()
        // a known Airtel number (by last 4 digits) at the old price and 28 days
        val mine = bill(7, "Airtel prepaid", ExpenseCategory.MOBILE_PREPAID, 349.0, ExpenseFrequency.DAYS_28, LocalDate.of(2026, 12, 20), ref = "0123")
        val inbox = listOf(SmsMessage("AX-AIRTEL", airtelTa, now - 3_600_000), SmsMessage("JK-JIOPAY", jioTa, now - 7_200_000))
        // Jio bill for another number: the Jio SMS must not move it
        val plan = SmsSyncPlanner.plan(inbox, emptyList(), listOf(mine, jioWife), emptyMap(), emptySet(), zone, now)
        val air = plan.billUpdates.single { it.id == 7L }
        assertEquals(LocalDate.of(2027, 1, 22), air.anchorDate)
        assertEquals(1099.0, air.amount, 0.0)
        assertEquals(ExpenseFrequency.DAYS_84, air.frequency)
        assertTrue(plan.billUpdates.none { it.id == jioWife.id })
        // the Jio number isn't tracked yet: a new bill
        val jio = plan.billUpdates.single { it.id == 0L }
        assertEquals("Jio prepaid ••0456", jio.name)
        assertEquals(ExpenseCategory.MOBILE_PREPAID, jio.category)
        assertEquals(200.0, jio.amount, 0.0)
        assertEquals(ExpenseFrequency.DAYS_28, jio.frequency)
        assertEquals(LocalDate.of(2026, 12, 17), jio.anchorDate)
        assertEquals("0456", jio.referenceDigits)
        // the next due after this plan is one cycle later
        assertEquals(LocalDate.of(2026, 12, 17), ExpenseSchedule.nextDue(jio, today))
    }

    @Test fun a_bill_without_a_number_learns_it() {
        val noRef = bill(8, "Jio prepaid", ExpenseCategory.MOBILE_PREPAID, 349.0, ExpenseFrequency.DAYS_28, LocalDate.of(2026, 12, 10))
        val x = PlanExpirySmsParser.parse(jioTa, "JK-JIOPAY", today)!!
        val u = PlanExpirySmsParser.apply(PlanExpirySmsParser.billFor(x, listOf(noRef))!!, x, today)!!
        assertEquals("0456", u.reference)
        assertEquals(200.0, u.amount, 0.0)
        assertEquals(LocalDate.of(2026, 12, 17), u.anchorDate)
    }

    @Test fun inbox_prefilter_lets_recharge_and_expiry_sms_through() {
        val p = com.wealthvault.app.domain.sms.SmsPrefilter
        // the Tamil Airtel SMS has only "ரூ", no "Rs": it used to be dropped before any reader saw it
        assertTrue(p.relevant(airtelTa))
        assertTrue(p.relevant(jioTa))
        // expiry reminders often carry no amount at all
        assertTrue(p.relevant("Your current Jio plan will expire on 14-Dec-2026. Recharge to continue services."))
        assertTrue(p.relevant("Your pack validity for mobile no. 98XXXX3333 ends on 10/03/2027. Airtel"))
        assertTrue(p.relevant("Avl Bal in A/c xxx111: Rs. 1000.00 CR -SBI"))
        assertTrue(!p.relevant("Your OTP for login is 482913. Do not share it."))
        assertTrue(!p.relevant("Happy Deepavali from all of us!"))
    }

    // ---- which bill an Airtel recharge updates (made-up numbers)
    private fun airtelPlan(bills: List<RecurringExpense>): List<RecurringExpense> {
        val zone = ZoneOffset.UTC
        val at = LocalDate.of(2026, 10, 30).atTime(10, 0).toInstant(zone).toEpochMilli()
        val now = today.atTime(12, 0).toInstant(zone).toEpochMilli()
        return SmsSyncPlanner.plan(listOf(SmsMessage("AX-AIRTEL", airtelTa, at)), emptyList(), bills, emptyMap(), emptySet(), zone, now).billUpdates
    }

    @Test fun mobile_recharge_never_touches_the_broadband_bill() {
        val prepaid = bill(21, "Airtel prepaid", ExpenseCategory.MOBILE_PREPAID, 349.0, ExpenseFrequency.DAYS_28, LocalDate.of(2026, 10, 31))
        val xstream = bill(22, "Airtel Xstream", ExpenseCategory.INTERNET_MOBILE, 799.0, ExpenseFrequency.MONTHLY, LocalDate.of(2026, 12, 15))
        val u = airtelPlan(listOf(prepaid, xstream)).single()
        assertEquals(21L, u.id)
        assertEquals(1099.0, u.amount, 0.0)
        assertEquals(ExpenseFrequency.DAYS_84, u.frequency)
        assertEquals(LocalDate.of(2027, 1, 22), u.anchorDate)
        assertEquals("0123", u.reference)
        // the prepaid bill set up for another number: a new bill, and the broadband bill stays as it is
        val other = airtelPlan(listOf(prepaid.copy(reference = "9000000999"), xstream)).single()
        assertEquals(0L, other.id)
        assertEquals(ExpenseCategory.MOBILE_PREPAID, other.category)
    }

    @Test fun several_airtel_numbers_pick_the_one_due_when_the_pack_starts() {
        // the pack starts 31 Oct: the bill due then is the one recharged
        val a = bill(31, "Airtel prepaid", ExpenseCategory.MOBILE_PREPAID, 349.0, ExpenseFrequency.DAYS_28, LocalDate.of(2026, 10, 31)).copy(person = "Wife")
        val b = bill(32, "Airtel prepaid", ExpenseCategory.MOBILE_PREPAID, 199.0, ExpenseFrequency.DAYS_28, LocalDate.of(2026, 11, 14)).copy(person = "Mother")
        assertEquals(31L, airtelPlan(listOf(a, b)).single().id)
        // or the one already at ₹1099
        val c = b.copy(amount = 1099.0, frequency = ExpenseFrequency.DAYS_84)
        assertEquals(32L, airtelPlan(listOf(a.copy(anchorDate = LocalDate.of(2026, 11, 20)), c)).single().id)
    }
}

