package com.wealthvault.app.domain

import com.wealthvault.app.domain.calc.LoanHistoryCsv
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.domain.model.LoanEventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Creating a loan straight from a CSV (made-up loan). */
class NewLoanFromCsvTest {
    @Test fun the_sample_makes_a_complete_loan() {
        val h = LoanHistoryCsv.parse(LoanHistoryCsv.TEMPLATE, 0)
        assertTrue(h.errors.toString(), h.errors.isEmpty())
        assertTrue(LoanHistoryCsv.missingForNewLoan(h).isEmpty())
        assertEquals("My home loan", h.settings.name)
        assertEquals(LiabilityType.HOME_LOAN, h.settings.loanType)
        val l = LoanHistoryCsv.newLoan(h, h.settings.name!!, h.settings.loanType!!, h.settings.lender!!, 1L)
        assertEquals(0L, l.id)
        assertEquals(2_500_000.0, l.principal, 0.0)
        assertEquals(8.5, l.interestRate, 0.0)
        assertEquals(240, l.tenureMonths)
        assertEquals(LocalDate.of(2024, 4, 10), l.startDate)
        assertEquals(LocalDate.of(2024, 5, 5), l.emiStartDate)
        assertTrue(l.calendarInterest)
        assertEquals("Example Bank", l.lender)
        assertEquals(4, h.events.size)
        assertEquals(2, h.events.count { it.type == LoanEventType.DISBURSEMENT })
    }

    @Test fun export_then_import_recreates_the_loan() {
        val h = LoanHistoryCsv.parse(LoanHistoryCsv.TEMPLATE, 0)
        val l = LoanHistoryCsv.newLoan(h, "Flat loan", LiabilityType.HOME_LOAN, "Example Bank", 1L)
        val again = LoanHistoryCsv.parse(LoanHistoryCsv.export(l, h.events), 0)
        assertEquals("Flat loan", again.settings.name)
        assertEquals(LiabilityType.HOME_LOAN, again.settings.loanType)
        assertEquals(h.events.map { it.date to it.value }, again.events.map { it.date to it.value })
        val l2 = LoanHistoryCsv.newLoan(again, again.settings.name!!, again.settings.loanType!!, again.settings.lender ?: "", 1L)
        assertEquals(l.copy(updatedAt = 0), l2.copy(updatedAt = 0))
    }

    @Test fun a_file_with_only_events_needs_tenure() {
        val text = "date,type,amount,option,note\n2025-01-10,DISBURSEMENT,500000,KEEP_EMI\n2025-01-10,RATE,10.5\n"
        val h = LoanHistoryCsv.parse(text, 0)
        assertEquals(listOf("the tenure (tenure_months)"), LoanHistoryCsv.missingForNewLoan(h))
        val l = LoanHistoryCsv.newLoan(h, "", LiabilityType.PERSONAL_LOAN, "", 1L)
        assertEquals(500_000.0, l.principal, 0.0)  // from the disbursement
        assertEquals(10.5, l.interestRate, 0.0)     // from the first rate line
        assertEquals("Personal loan", l.name)       // no name given
    }

    @Test fun loan_type_words() {
        assertEquals(LiabilityType.HOME_LOAN, LoanHistoryCsv.loanType("Housing loan"))
        assertEquals(LiabilityType.CAR_LOAN, LoanHistoryCsv.loanType("vehicle"))
        assertEquals(LiabilityType.TWO_WHEELER_LOAN, LoanHistoryCsv.loanType("Two-wheeler loan"))
        assertEquals(LiabilityType.EDUCATION_LOAN, LoanHistoryCsv.loanType("EDUCATION_LOAN"))
        assertEquals(LiabilityType.OTHER, LoanHistoryCsv.loanType("chit fund"))
    }
}
