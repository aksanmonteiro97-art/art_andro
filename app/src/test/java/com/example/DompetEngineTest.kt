package com.example

import com.example.data.AccountDoc
import com.example.data.CategoryDoc
import com.example.data.InterestPeriod
import com.example.data.RecurringFrequency
import com.example.data.TransactionDoc
import com.example.domain.DompetEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DompetEngineTest {
    private val a1 = AccountDoc(id = "a1", type = "cash", name = "Cash", initialBalance = 1_000_000L)
    private val a2 = AccountDoc(id = "a2", type = "bank", name = "Bank", initialBalance = 500_000L)
    private val cIn = CategoryDoc(id = "c1", type = "in", name = "Gaji")
    private val cOut = CategoryDoc(id = "c2", type = "out", name = "Makan")

    @Test
    fun incomeAndExpenseAdjustBalance() {
        val txs = listOf(
            TransactionDoc(id = "t1", type = "in", amount = 250_000L, categoryId = "c1", accountId = "a1", date = "2026-12-30"),
            TransactionDoc(id = "t2", type = "out", amount = 150_000L, categoryId = "c2", accountId = "a1", date = "2026-12-30"),
        )
        val balances = DompetEngine.computeBalances(listOf(a1, a2), txs)
        assertEquals(1_100_000L, balances["a1"])
        assertEquals(500_000L, balances["a2"])
    }

    @Test
    fun transferAppliesAmountAndFee() {
        val txs = listOf(
            TransactionDoc(id = "t1", type = "transfer", amount = 100_000L, fromAccountId = "a1", toAccountId = "a2", fee = 5_000L, date = "2026-12-30")
        )
        val balances = DompetEngine.computeBalances(listOf(a1, a2), txs)
        assertEquals(895_000L, balances["a1"])
        assertEquals(600_000L, balances["a2"])
    }

    @Test
    fun negativeBalanceGuardRejectsInsufficientFunds() {
        val txs = listOf(
            TransactionDoc(id = "t1", type = "out", amount = 1_500_000L, categoryId = "c2", accountId = "a1", date = "2026-12-30")
        )
        val neg = DompetEngine.findNegativeAccount(listOf(a1, a2), txs, allowNegative = false, setOf("a1"))
        assertNotNull(neg)
        assertEquals("Cash", neg?.name)

        val allowed = DompetEngine.findNegativeAccount(listOf(a1, a2), txs, allowNegative = true, setOf("a1"))
        assertNull(allowed)
    }

    @Test
    fun recurringDateClampsEndOfMonthAndLeapYear() {
        assertEquals("2026-02-28", DompetEngine.nextRecurringDate("2026-01-31", RecurringFrequency.MONTHLY))
        assertEquals("2024-02-29", DompetEngine.nextRecurringDate("2024-01-31", RecurringFrequency.MONTHLY))
        assertEquals("2026-01-08", DompetEngine.nextRecurringDate("2026-01-01", RecurringFrequency.WEEKLY))
    }

    @Test
    fun csvEscapeNeutralizesFormulaInjection() {
        assertEquals("normal", DompetEngine.csvEscape("normal"))
        assertEquals("'=SUM(A1)", DompetEngine.csvEscape("=SUM(A1)"))
        assertEquals("'+100", DompetEngine.csvEscape("+100"))
        assertEquals("\"a,b\"", DompetEngine.csvEscape("a,b"))
        assertEquals("\"a\"\"b\"", DompetEngine.csvEscape("a\"b"))
    }

    @Test
    fun indonesianFormattingAndDecimalParsingWork() {
        assertEquals("Rp5.000.000", DompetEngine.formatRupiah(5_000_000L * 100L))
        assertEquals("-Rp50.000", DompetEngine.formatRupiah(-50_000L * 100L))
        assertEquals("Rp0,05", DompetEngine.formatRupiah(5L))
        assertEquals("Rp50.000,45", DompetEngine.formatRupiah(5_000_045L))
        assertEquals(0.5, DompetEngine.parseDecimalIndonesian("0,5"), 0.0001)
        assertEquals(-50_000L * 100L, DompetEngine.parseRupiahInput("-50.000", allowNegative = true))
        assertEquals(5_000_045L, DompetEngine.parseRupiahInput("50.000,45"))
        assertEquals(5_000_050L, DompetEngine.parseRupiahInput("50.000,5"))
        assertEquals("50.000,45", DompetEngine.formatMoneyTyping("50000,456"))
        assertEquals("0,5", DompetEngine.formatMoneyTyping(",5"))
        assertEquals("125000.45", DompetEngine.formatCsvAmount(12_500_045L))
        assertEquals("125000", DompetEngine.formatCsvAmount(12_500_000L))
    }

    @Test
    fun transferValidationRejectsSameAccount() {
        val tx = TransactionDoc(id = "t1", type = "transfer", amount = 50_000L * 100L, fromAccountId = "a1", toAccountId = "a1", date = "2026-12-30")
        val errs = DompetEngine.validateTransaction(tx, listOf(a1, a2), listOf(cIn, cOut))
        assertTrue(errs.any { it.contains("tidak boleh sama") })
    }

    @Test
    fun interestMathUsesExactDecimalAndRejectsNaN() {
        assertEquals(0.0, DompetEngine.sanitizeInterestRate(Double.NaN), 0.0)
        assertEquals(0.0, DompetEngine.sanitizeInterestRate(Double.POSITIVE_INFINITY), 0.0)
        assertEquals(0L, DompetEngine.computeInterestAmount(1_000_000L * 100L, Double.NaN))
        assertEquals(0L, DompetEngine.computeInterestAmount(-500_000L * 100L, 5.0))
        // Exact decimal: 10_000_000.00 * 0.3% = 30_000.00 (no floating-point drift)
        assertEquals(30_000L * 100L, DompetEngine.computeInterestAmount(10_000_000L * 100L, 0.3))
        // HALF_UP rounding: 100 * 0.5% = 0.5 -> 1
        assertEquals(1L, DompetEngine.computeInterestAmount(100L, 0.5))
    }

    @Test
    fun withholdingTaxFollowsThresholdAndHalfUpRounding() {
        val threshold = DompetEngine.TAX_THRESHOLD_SEN
        assertEquals(0L, DompetEngine.computeWithholdingTax(10_000L, threshold, taxWithheld = true))
        assertEquals(0L, DompetEngine.computeWithholdingTax(10_000L, threshold + 1L, taxWithheld = false))
        assertEquals(2_000L, DompetEngine.computeWithholdingTax(10_000L, threshold + 1L, taxWithheld = true))
        // 3 * 20 / 100 = 0.6 -> 1 sen
        assertEquals(1L, DompetEngine.computeWithholdingTax(3L, threshold + 1L, taxWithheld = true))
    }

    @Test
    fun strictDateAndMonthValidationRejectsImpossibleDates() {
        assertTrue(DompetEngine.isValidDate("2024-02-29"))
        assertTrue(!DompetEngine.isValidDate("2026-02-29"))
        assertTrue(!DompetEngine.isValidDate("2026-02-31"))
        assertTrue(!DompetEngine.isValidDate("2026-13-01"))
        assertTrue(!DompetEngine.isValidMonth("2026-00"))
        assertTrue(!DompetEngine.isValidMonth("2026-13"))
        assertEquals("Kemarin", DompetEngine.formatDateLabel("2026-03-08", "2026-03-09"))
    }

    @Test
    fun formatRupiahHandlesLongMinValueWithoutDoubleNegative() {
        assertEquals("-Rp92.233.720.368.547.758,08", DompetEngine.formatRupiah(Long.MIN_VALUE))
    }

    @Test
    fun csvEscapeBlocksLeadingWhitespaceAndFullWidthFormulas() {
        assertEquals("'  =SUM(A1)", DompetEngine.csvEscape("  =SUM(A1)"))
        assertEquals("'＝cmd", DompetEngine.csvEscape("＝cmd"))
        assertEquals("'\t=1+1", DompetEngine.csvEscape("\t=1+1"))
        assertEquals("'|calc", DompetEngine.csvEscape("|calc"))
    }

    @Test
    fun validationRejectsAmountAboveCap() {
        val tx = TransactionDoc(
            id = "t-cap",
            type = "in",
            amount = DompetEngine.MAX_AMOUNT + 1L,
            categoryId = "c1",
            accountId = "a1",
            date = "2026-12-30",
        )
        assertTrue(DompetEngine.validateTransaction(tx, listOf(a1, a2), listOf(cIn, cOut)).isNotEmpty())
    }

    @Test
    fun annualAndEffectiveInterestConversionsUseExactDecimal() {
        assertEquals(0.25, DompetEngine.effectiveRateFromAnnual(3.0, InterestPeriod.MONTHLY), 0.000001)
        assertEquals(0.01, DompetEngine.effectiveRateFromAnnual(3.65, InterestPeriod.DAILY), 0.000001)
        assertEquals(0.01, DompetEngine.effectiveRateFromAnnual(3.65, InterestPeriod.DAILY_MONTHLY_28), 0.000001)
        assertEquals(0.0, DompetEngine.effectiveRateFromAnnual(Double.NaN, InterestPeriod.MONTHLY), 0.0)
        assertEquals(0.0, DompetEngine.effectiveRateFromAnnual(-2.0, InterestPeriod.DAILY), 0.0)

        assertEquals(3.0, DompetEngine.annualEquivalentPercent(0.25, InterestPeriod.MONTHLY), 0.001)
        assertEquals(3.65, DompetEngine.annualEquivalentPercent(0.01, InterestPeriod.DAILY), 0.001)
        assertEquals(3.65, DompetEngine.annualEquivalentPercent(0.01, InterestPeriod.DAILY_MONTHLY_28), 0.001)

        assertEquals("0", DompetEngine.formatInterestRateShort(0.0))
        assertEquals("3", DompetEngine.formatInterestRateShort(3.0))
        assertEquals("0,25", DompetEngine.formatInterestRateShort(0.25))
        assertEquals("0,01", DompetEngine.formatInterestRateShort(0.0100))
    }

    @Test
    fun formatRupiahSupportsOptionalTwoDecimalDisplay() {
        assertEquals("Rp1.250.000", DompetEngine.formatRupiah(1_250_000L * 100L, showDecimals = false))
        assertEquals("Rp1.250.000,00", DompetEngine.formatRupiah(1_250_000L * 100L, showDecimals = true))
        assertEquals("-Rp50.000,00", DompetEngine.formatRupiah(-50_000L * 100L, showDecimals = true))
        assertEquals("1.250.000,00", DompetEngine.formatPlainNumber(1_250_000L * 100L, showDecimals = true))
        assertEquals("1.250.000,45", DompetEngine.formatInputFromMinor(125_000_045L))
        assertEquals("1.250.000", DompetEngine.formatInputFromMinor(125_000_000L))
    }
}

