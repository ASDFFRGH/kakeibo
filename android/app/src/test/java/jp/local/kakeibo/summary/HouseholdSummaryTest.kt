package jp.local.kakeibo.summary

import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth

class HouseholdSummaryTest {
    @Test
    fun `all time rows are newest first and ignore deleted invalid records`() {
        val expenses = listOf(
            expense("2026-01-05", 100),
            expense("2026-03-08", 300, TransactionType.INCOME),
            expense("2026-03-20", 50),
            expense("2026-02-02", 999, deletedAt = "2026-02-03T00:00:00Z"),
            expense("not-a-date", 999),
        )

        val summary = householdAllTimeSummary(expenses)

        assertEquals(listOf(YearMonth.of(2026, 3), YearMonth.of(2026, 1)), summary.months.map { it.month })
        assertEquals(250, summary.months.first().totals.balance)
        assertEquals(150, summary.totals.totalExpense)
        assertEquals(300, summary.totals.totalIncome)
        assertEquals(150, summary.totals.balance)
        assertEquals(2, summary.totals.expenseCount)
        assertEquals(1, summary.totals.incomeCount)
    }

    private fun expense(date: String, amount: Long, type: String = TransactionType.EXPENSE, deletedAt: String? = null) =
        ExpenseEntity(
            uuid = "$date-$amount-$type",
            date = date,
            amount = amount,
            type = type,
            categoryUuid = "category",
            memo = "",
            createdAt = "2026-01-01T00:00:00Z",
            updatedAt = "2026-01-01T00:00:00Z",
            deletedAt = deletedAt,
        )
}
