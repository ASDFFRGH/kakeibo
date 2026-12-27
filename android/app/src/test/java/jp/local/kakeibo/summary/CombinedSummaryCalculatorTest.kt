package jp.local.kakeibo.summary

import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.GamblingRecordEntity
import jp.local.kakeibo.data.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CombinedSummaryCalculatorTest {
    @Test
    fun `each checkbox changes only the combined amounts and count for every period`() {
        val household = SummaryLedger.HOUSEHOLD
        val gambling = SummaryLedger.GAMBLING
        val fx = SummaryLedger.FX
        val expected = mapOf(
            emptySet<SummaryLedger>() to CombinedTotals(0, 0, 0, 0),
            setOf(household) to CombinedTotals(10000, 2000, 8000, 2),
            setOf(gambling) to CombinedTotals(500, 1200, -700, 1),
            setOf(fx) to CombinedTotals(900, 400, 500, 1),
            setOf(household, gambling) to CombinedTotals(10500, 3200, 7300, 3),
            setOf(household, fx) to CombinedTotals(10900, 2400, 8500, 3),
            setOf(gambling, fx) to CombinedTotals(1400, 1600, -200, 2),
            setOf(household, gambling, fx) to CombinedTotals(11400, 3600, 7800, 4),
        )
        for (period in CombinedPeriod.entries) {
            val date = "2026-02-12"
            val result = CombinedSummaryCalculator.calculate(
                period, LocalDate.parse(date),
                listOf(expense("food", date, 2000), expense("pay", date, 10000, TransactionType.INCOME)),
                listOf(
                    gambling("bet", date, 1200, 500),
                    gambling("trade", date, 400, 900).copy(gameType = " Ｆｘ "),
                ),
            )
            expected.forEach { (selected, totals) ->
                assertEquals("$period $selected", totals, result.totalsFor(selected))
            }
            assertEquals(expected[setOf(household)], result.household)
            assertEquals(expected[setOf(gambling)], result.gambling)
            assertEquals(expected[setOf(fx)], result.fx)
            assertEquals(expected[SummaryLedger.entries.toSet()], result.combined)
        }
    }

    @Test
    fun `month summary combines household and gambling cash flow`() {
        val result =
            CombinedSummaryCalculator.calculate(
                period = CombinedPeriod.MONTH,
                anchorDate = LocalDate.parse("2026-02-12"),
                expenses =
                    listOf(
                        expense("food", "2026-02-01", 1_200),
                        expense("salary", "2026-02-10", 50_000, TransactionType.INCOME),
                    ),
                gamblingRecords =
                    listOf(
                        gambling("win", "2026-02-11", stake = 2_000, payout = 3_500),
                        gambling("loss", "2026-02-12", stake = 800, payout = 0),
                    ),
            )

        assertEquals(LocalDate.parse("2026-02-01"), result.from)
        assertEquals(LocalDate.parse("2026-02-28"), result.to)
        assertEquals(50_000, result.household.totalIncome)
        assertEquals(1_200, result.household.totalExpense)
        assertEquals(2, result.household.recordCount)
        assertEquals(3_500, result.gambling.totalIncome)
        assertEquals(2_800, result.gambling.totalExpense)
        assertEquals(700, result.gambling.balance)
        assertEquals(2, result.gambling.recordCount)
        assertEquals(53_500, result.combined.totalIncome)
        assertEquals(4_000, result.combined.totalExpense)
        assertEquals(49_500, result.combined.balance)
        assertEquals(4, result.combined.recordCount)
    }

    @Test
    fun `year summary excludes deleted invalid and outside dates from both sources`() {
        val result =
            CombinedSummaryCalculator.calculate(
                period = CombinedPeriod.YEAR,
                anchorDate = LocalDate.parse("2026-07-01"),
                expenses =
                    listOf(
                        expense("active", "2026-01-01", 100),
                        expense("deleted", "2026-03-01", 1_000, deletedAt = "deleted"),
                        expense("invalid", "not-a-date", 2_000),
                        expense("outside", "2025-12-31", 3_000),
                    ),
                gamblingRecords =
                    listOf(
                        gambling("active", "2026-12-31", stake = 400, payout = 700),
                        gambling("deleted", "2026-06-01", stake = 4_000, payout = 7_000, deletedAt = "deleted"),
                        gambling("invalid", "2026-02-30", stake = 5_000, payout = 9_000),
                        gambling("outside", "2027-01-01", stake = 6_000, payout = 9_000),
                    ),
            )

        assertEquals(LocalDate.parse("2026-01-01"), result.from)
        assertEquals(LocalDate.parse("2026-12-31"), result.to)
        assertEquals(100, result.household.totalExpense)
        assertEquals(1, result.household.recordCount)
        assertEquals(700, result.gambling.totalIncome)
        assertEquals(400, result.gambling.totalExpense)
        assertEquals(1, result.gambling.recordCount)
        assertEquals(700, result.combined.totalIncome)
        assertEquals(500, result.combined.totalExpense)
        assertEquals(200, result.combined.balance)
        assertEquals(2, result.combined.recordCount)
    }

    @Test
    fun `monthly and yearly totals count FX exactly once and preserve household and gambling subtotals`() {
        val records = listOf(
            gambling("horse", "2026-02-01", 500, 0),
            gambling("trade", "2026-02-28", 100, 750).copy(gameType = " ｆX "),
            gambling("later", "2026-03-01", 300, 0).copy(gameType = "FX"),
            gambling("outside", "2025-12-31", 100, 0).copy(gameType = "FX"),
            gambling("deleted", "2026-02-09", 0, 900, deletedAt = "deleted").copy(gameType = "FX"),
        )
        fun summary(period: CombinedPeriod) = CombinedSummaryCalculator.calculate(
            period,
            LocalDate.parse("2026-02-12"),
            listOf(expense("food", "2026-02-01", 100)),
            records,
        )

        val month = summary(CombinedPeriod.MONTH)
        assertEquals(CombinedTotals(0, 100, -100, 1), month.household)
        assertEquals(CombinedTotals(0, 500, -500, 1), month.gambling)
        assertEquals(CombinedTotals(750, 100, 650, 1), month.fx)
        assertEquals(CombinedTotals(750, 700, 50, 3), month.combined)
        val year = summary(CombinedPeriod.YEAR)
        assertEquals(CombinedTotals(750, 400, 350, 2), year.fx)
        assertEquals(CombinedTotals(750, 1_000, -250, 4), year.combined)
    }

    @Test
    fun `all time keeps household totals separate across years and ignores trash and invalid dates`() {
        val result = CombinedSummaryCalculator.calculate(
            CombinedPeriod.ALL,
            LocalDate.parse("2026-01-01"),
            listOf(
                expense("salary", "2024-12-31", 5000, TransactionType.INCOME),
                expense("food", "2027-01-01", 700),
                expense("trash", "2026-01-02", 800, deletedAt = "deleted"),
                expense("invalid", "2025-02-29", 900),
            ),
            listOf(
                gambling("horse", "2025-12-31", 500, 0),
                gambling("trade", "2026-02-28", 100, 750).copy(gameType = "FX"),
            ),
        )

        assertEquals(CombinedTotals(5000, 700, 4300, 2), result.household)
        assertEquals(CombinedTotals(5750, 1300, 4450, 4), result.combined)
    }

    private fun expense(
        uuid: String,
        date: String,
        amount: Long,
        type: String = TransactionType.EXPENSE,
        deletedAt: String? = null,
    ) =
        ExpenseEntity(
            uuid = uuid,
            date = date,
            amount = amount,
            type = type,
            categoryUuid = "category",
            memo = "",
            createdAt = "created",
            updatedAt = "updated",
            deletedAt = deletedAt,
        )

    private fun gambling(
        uuid: String,
        date: String,
        stake: Long,
        payout: Long,
        deletedAt: String? = null,
    ) =
        GamblingRecordEntity(
            uuid = uuid,
            date = date,
            stakeAmount = stake,
            payoutAmount = payout,
            gameType = "競馬",
            memo = "",
            createdAt = "created",
            updatedAt = "updated",
            deletedAt = deletedAt,
        )
}
