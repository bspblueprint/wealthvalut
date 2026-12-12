package com.wealthvault.app.domain

import com.wealthvault.app.domain.sms.BankSmsParser
import com.wealthvault.app.domain.sms.DebitSmsParser
import com.wealthvault.app.domain.sms.EpfoSmsParser
import com.wealthvault.app.domain.sms.NpsSmsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NpsSmsParserTest {
    // Real KFintech format (PRAN digits and mobile number changed)
    private val kfintech = "Dear Subscriber, PRAN XXXXXXXX1234 against your mobile 9XXXXXXXXX has a value of " +
        "Rs 8,23,606.22 in Tier I  and Rs 2,933.62 in Tier II - KFNCRA"

    @Test fun parses_kfintech_reply() {
        val r = NpsSmsParser.parse(kfintech)!!
        assertEquals(823606.22, r.tier1!!, 0.001)
        assertEquals(2933.62, r.tier2!!, 0.001)
        assertEquals("1234", r.pranLast4)
    }

    @Test fun tier_one_only() {
        val r = NpsSmsParser.parse("Dear Subscriber, PRAN XXXXXXXX5678 has a value of Rs 1,50,000.00 in Tier I - CRA")!!
        assertEquals(150000.0, r.tier1!!, 0.0)
        assertNull(r.tier2)
    }

    @Test fun tier_label_before_amount() {
        val r = NpsSmsParser.parse("NPS: PRAN XXXX9999 Tier-1 holding value Rs. 5,00,000.50; Tier-2 holding value Rs. 10,000")!!
        assertEquals(500000.5, r.tier1!!, 0.001)
        assertEquals(10000.0, r.tier2!!, 0.001)
    }

    @Test fun other_parsers_ignore_nps_sms() {
        val day = LocalDate.of(2026, 12, 1)
        assertNull(EpfoSmsParser.parse(kfintech))
        assertNull(BankSmsParser.parse(kfintech, "VM-KFNCRA"))
        assertNull(DebitSmsParser.parse(kfintech, "VM-KFNCRA", day))
    }

    @Test fun unrelated_messages_are_ignored() {
        assertNull(NpsSmsParser.parse("Your A/c XX1234 is credited with Rs 5000. Avl Bal Rs 20000"))
    }

    // KFintech contribution credit: no PRAN in it (amounts made up)
    private val contribution = "Your contribution of Rs.5,000.00 has been credited to your NPS Tier-I a/c on 1-Dec-26 " +
        "and valuation of your Tier-I a/c is Rs.1,23,456.78 - KFNCRA"

    @Test fun contribution_credit_without_pran() {
        val r = NpsSmsParser.parse(contribution)!!
        assertEquals(123456.78, r.tier1!!, 0.001) // the valuation, never the contribution
        assertNull(r.tier2)
        assertNull(r.pranLast4)
        assertEquals(5000.0, r.contribution!!, 0.0)
        assertFalse(r.contributionTier2)
        val t2 = NpsSmsParser.parse("Your contribution of Rs.1,000.00 has been credited to your NPS Tier-II a/c on 1-Dec-26 and valuation of your Tier-II a/c is Rs.9,000.00 - KFNCRA")!!
        assertEquals(9000.0, t2.tier2!!, 0.0)
        assertNull(t2.tier1)
        assertTrue(t2.contributionTier2)
        // nothing else reads it as income or a bank balance
        assertNull(BankSmsParser.parse(contribution, "VM-KFNCRA"))
        assertNull(DebitSmsParser.parse(contribution, "VM-KFNCRA", LocalDate.of(2026, 12, 1)))
    }

    @Test fun tier_word_alone_is_not_nps() {
        assertNull(NpsSmsParser.parse("Upgrade to Tier 1 rewards! Spend Rs 5,000 this month"))
    }
}
