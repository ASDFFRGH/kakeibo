package jp.local.kakeibo.summary

import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

class SummaryCalculatorTest {
    @Test
    fun `month summary excludes deleted and out of range transactions`() {
        val expenses =
            listOf(
                expense("2026-02-01", 100, categoryUuid = "food"),
                expense("2026-02-28", 200, categoryUuid = "food"),
                expense("2026-02-10", 5000, type = jp.local.kakeibo.data.TransactionType.INCOME, categoryUuid = "salary"),
                expense("2026-02-14", 300, deletedAt = "2026-02-15T00:00:00Z"),
                expense("2026-03-01", 400),
            )

        val result = SummaryCalculator.calculate(SummaryPeriod.MONTH, LocalDate.parse("2026-02-10"), expenses)

        assertEquals(300, result.totalExpense)
        assertEquals(5000, result.totalIncome)
        assertEquals(2, result.expenseCount)
        assertEquals(2, result.categories.size)
        assertEquals(300, result.categories.first { it.categoryUuid == "food" }.expenseAmount)
        assertEquals(5000, result.categories.first { it.categoryUuid == "salary" }.incomeAmount)
    }

    @Test
    fun `year summary groups transactions by category`() {
        val expenses =
            listOf(
                expense("2026-01-31", 1000, categoryUuid = "food"),
                expense("2026-07-14", 2500, categoryUuid = "rent"),
                expense("2026-07-15", 500, categoryUuid = "food"),
                expense("2025-12-31", 9000, categoryUuid = "food"),
            )

        val result = SummaryCalculator.calculate(SummaryPeriod.YEAR, LocalDate.parse("2026-07-14"), expenses)

        assertEquals(4000, result.totalExpense)
        assertEquals(2, result.categories.size)
        assertEquals(1500, result.categories.first { it.categoryUuid == "food" }.expenseAmount)
        assertEquals(2500, result.categories.first { it.categoryUuid == "rent" }.expenseAmount)
    }

    @Test
    fun `summary separates income expense and balance`() {
        val transactions =
            listOf(
                expense("2026-07-14", 1000),
                expense("2026-07-14", 5000, type = jp.local.kakeibo.data.TransactionType.INCOME),
            )

        val result = SummaryCalculator.calculate(SummaryPeriod.MONTH, LocalDate.parse("2026-07-14"), transactions)

        assertEquals(1000, result.totalExpense)
        assertEquals(5000, result.totalIncome)
        assertEquals(4000, result.balance)
        assertEquals(1, result.expenseCount)
        assertEquals(1, result.incomeCount)
        assertEquals(4000, result.categories.single().balance)
    }

    @Test
    fun `summary includes requested categories with zero amounts`() {
        val result =
            SummaryCalculator.calculate(
                period = SummaryPeriod.MONTH,
                anchorDate = LocalDate.parse("2026-07-14"),
                expenses = listOf(expense("2026-07-14", 1000, categoryUuid = "food")),
                categoryUuids = listOf("food", "daily", "food"),
            )

        assertEquals(listOf("food", "daily"), result.categories.map { it.categoryUuid })
        assertEquals(1000, result.categories.first { it.categoryUuid == "food" }.expenseAmount)
        assertEquals(0, result.categories.first { it.categoryUuid == "daily" }.expenseAmount)
        assertEquals(0, result.categories.first { it.categoryUuid == "daily" }.expenseCount)
    }

    @Test
    fun `category records use the same inclusion and type rules as summary`() {
        val transactions =
            listOf(
                expense("2026-02-01", 100, categoryUuid = "food", uuid = "first"),
                expense("2026-02-15", 50, type = "legacy", categoryUuid = "food", uuid = "legacy"),
                expense(
                    "2026-02-28", 200, categoryUuid = "food", uuid = "latest",
                    createdAt = "2026-02-02T00:00:00Z",
                ),
                expense(
                    "2026-02-28", 300, categoryUuid = "food", uuid = "earlier",
                    createdAt = "2026-02-01T00:00:00Z",
                ),
                expense(
                    "2026-02-28", 900, type = TransactionType.INCOME,
                    categoryUuid = "food", uuid = "income",
                ),
                expense("2026-02-28", 400, categoryUuid = "other", uuid = "other-category"),
                expense(
                    "2026-02-28", 500, categoryUuid = "food",
                    deletedAt = "2026-03-01T00:00:00Z", uuid = "deleted",
                ),
                expense("not-a-date", 600, categoryUuid = "food", uuid = "invalid"),
                expense("2026-03-01", 700, categoryUuid = "food", uuid = "out-of-range"),
            )
        val from = LocalDate.parse("2026-02-01")
        val to = LocalDate.parse("2026-02-28")

        val summary = SummaryCalculator.calculate(SummaryPeriod.MONTH, from, transactions)
        val expenseRecords =
            SummaryCalculator.categoryRecords(transactions, "food", TransactionType.EXPENSE, from, to)
        val incomeRecords =
            SummaryCalculator.categoryRecords(transactions, "food", TransactionType.INCOME, from, to)
        val category = summary.categories.first { it.categoryUuid == "food" }

        assertEquals(listOf("latest", "earlier", "legacy", "first"), expenseRecords.map { it.uuid })
        assertEquals(category.expenseCount, expenseRecords.size)
        assertEquals(category.expenseAmount, expenseRecords.sumOf { it.amount })
        assertEquals(listOf("income"), incomeRecords.map { it.uuid })
        assertEquals(category.incomeCount, incomeRecords.size)
        assertEquals(category.incomeAmount, incomeRecords.sumOf { it.amount })
    }

    @Test
    fun `monthly category analysis uses calendar month totals including zero months`() {
        val expenses =
            listOf(
                expense("2026-01-05", 1, categoryUuid = "food"),
                expense("2026-01-20", 2, categoryUuid = "food"),
                expense("2026-03-10", 4, categoryUuid = "food"),
                expense("2026-02-12", 1, categoryUuid = "rent"),
                expense("2026-02-14", 8, type = TransactionType.INCOME, categoryUuid = "food"),
                expense("2026-04-14", 4, type = TransactionType.INCOME, categoryUuid = "food"),
                expense("2026-01-01", 99, categoryUuid = "food", deletedAt = "2026-01-02T00:00:00Z"),
                expense("invalid", 99, categoryUuid = "food"),
                expense("2025-12-31", 99, categoryUuid = "food"),
                expense("2026-05-01", 99, categoryUuid = "food"),
            )

        val expenseAnalysis =
            SummaryCalculator.monthlyCategoryAnalysis(
                endMonth = YearMonth.of(2026, 4),
                monthCount = 4,
                expenses = expenses,
                transactionType = TransactionType.EXPENSE,
            )
        val food = expenseAnalysis.categories.first { it.categoryUuid == "food" }
        val rent = expenseAnalysis.categories.first { it.categoryUuid == "rent" }

        assertEquals(YearMonth.of(2026, 1), expenseAnalysis.firstMonth)
        assertEquals(YearMonth.of(2026, 4), expenseAnalysis.lastMonth)
        assertEquals(listOf("food", "rent"), expenseAnalysis.categories.map { it.categoryUuid })
        assertEquals(BigDecimal("1.75"), food.average)
        assertEquals(BigDecimal("1.5"), food.median)
        assertEquals(BigDecimal.ZERO, food.minimum)
        assertEquals(BigDecimal("4"), food.maximum)
        assertEquals(2, food.monthsWithRecords)
        assertEquals(BigDecimal("0.25"), rent.average)
        assertEquals(BigDecimal.ZERO, rent.median)
        assertEquals(1, rent.monthsWithRecords)

        val threeMonthFood =
            SummaryCalculator.monthlyCategoryAnalysis(
                endMonth = YearMonth.of(2026, 3),
                monthCount = 3,
                expenses = expenses,
                transactionType = TransactionType.EXPENSE,
            ).categories.first { it.categoryUuid == "food" }
        assertEquals(BigDecimal("3"), threeMonthFood.median)

        val incomeAnalysis =
            SummaryCalculator.monthlyCategoryAnalysis(
                endMonth = YearMonth.of(2026, 4),
                monthCount = 4,
                expenses = expenses,
                transactionType = TransactionType.INCOME,
            )
        val incomeFood = incomeAnalysis.categories.single()
        assertEquals("food", incomeFood.categoryUuid)
        assertEquals(BigDecimal("3"), incomeFood.average)
        assertEquals(BigDecimal("2"), incomeFood.median)
        assertEquals(2, incomeFood.monthsWithRecords)
    }

    private fun expense(
        date: String,
        amount: Long,
        deletedAt: String? = null,
        type: String = jp.local.kakeibo.data.TransactionType.EXPENSE,
        categoryUuid: String = "10000000-0000-4000-8000-000000000001",
        uuid: String = "$date-$amount",
        createdAt: String = "2026-01-01T00:00:00Z",
    ) = ExpenseEntity(
        uuid = uuid,
        date = date,
        amount = amount,
        type = type,
        categoryUuid = categoryUuid,
        memo = "test",
        createdAt = createdAt,
        updatedAt = "2026-01-01T00:00:00Z",
        deletedAt = deletedAt,
    )
}
