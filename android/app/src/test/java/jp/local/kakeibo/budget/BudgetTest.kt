package jp.local.kakeibo.budget

import jp.local.kakeibo.data.CategoryEntity
import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

class BudgetTest {
    @Test
    fun activeExpenseCategoriesIncludeSyncedAndFixedCostsButNotDeletedOrIncome() {
        val categories = listOf(
            category("food"),
            category("deleted", deletedAt = "2026-01-02T00:00:00Z"),
            category("salary", TransactionType.INCOME),
        )
        val limits = listOf(
            BudgetLimit("food", BudgetLimit.RECURRING, 10_000),
            BudgetLimit("deleted", BudgetLimit.RECURRING, 10_000),
            BudgetLimit("salary", BudgetLimit.RECURRING, 10_000),
        )
        val expenses = listOf(
            expense("synced", "2026-01-10", 1_200, synced = true),
            expense("fixed", "2026-01-20", 800, memo = "固定費"),
            expense("deleted-expense", "2026-01-21", 9_000, deletedAt = "deleted"),
            expense("income", "2026-01-22", 50_000, type = TransactionType.INCOME),
        )

        val result = monthlyBudgets(limits, categories, expenses, YearMonth.of(2026, 1))

        assertEquals(listOf("food"), result.map { it.category.uuid })
        assertEquals(2_000L, result.single().used.toLong())
    }

    @Test
    fun selectedMonthOverrideResetsWhenYearChanges() {
        val limits = listOf(
            BudgetLimit("food", BudgetLimit.RECURRING, 10_000),
            BudgetLimit("food", "2026-02", 20_000),
        )
        val expenses = listOf(expense("feb", "2026-02-28", 25_000))
        fun status(month: String) = monthlyBudgets(limits, listOf(category("food")), expenses, YearMonth.parse(month)).single()

        assertEquals(20_000L, status("2026-02").amount)
        assertEquals(-5_000L, status("2026-02").remaining.toLong())
        assertEquals(10_000L, status("2026-03").remaining.toLong())
        assertEquals(10_000L, status("2027-02").amount)
    }

    @Test
    fun editedPaymentReplacesOriginalInSelectedMonthAndCategory() {
        val limits = listOf(BudgetLimit("food", BudgetLimit.RECURRING, 10_000), BudgetLimit("rent", BudgetLimit.RECURRING, 20_000))
        val categories = listOf(category("food"), category("rent"))
        val expenses = listOf(
            expense("editing", "2026-01-10", 4_000),
            expense("other-food", "2026-01-14", 3_000),
            expense("other-month", "2026-02-10", 5_000),
            expense("other-category", "2026-01-11", 6_000, categoryUuid = "rent"),
        )

        fun preview(month: Int, category: String) =
            monthlyBudgets(limits, categories, expenses, YearMonth.of(2026, month), editingUuid = "editing")
                .first { it.category.uuid == category }

        assertEquals(2_000L, preview(1, "food").remainingAfter(5_000).toLong())
        assertEquals(9_000L, preview(1, "rent").remainingAfter(5_000).toLong())
        assertEquals(0L, preview(2, "food").remainingAfter(5_000).toLong())
    }

    @Test
    fun exactLimitDoesNotExceedAndPercentageLevelsUseThresholds() {
        val category = listOf(category("food"))
        fun status(amount: Long) = monthlyBudgets(
            listOf(BudgetLimit("food", BudgetLimit.RECURRING, 100)),
            category,
            listOf(expense("x", "2026-01-01", amount)),
            YearMonth.of(2026, 1),
        ).single()

        assertEquals(BudgetLevel.GREEN, status(69).level)
        assertEquals(BudgetLevel.YELLOW, status(70).level)
        assertEquals(BudgetLevel.YELLOW, status(89).level)
        assertEquals(BudgetLevel.ORANGE, status(90).level)
        assertEquals(BudgetLevel.ORANGE, status(99).level)
        assertEquals(BudgetLevel.RED, status(100).level)
        assertFalse(status(90).exceedsLimit(10))
        assertTrue(status(90).exceedsLimit(11))
        assertTrue(status(100).exceedsLimit(1))
    }

    @Test
    fun restoringExpenseRestoresItsUsageAndRemovingBudgetDoesNotAlterExpense() {
        val saved = expense("payment", "2026-03-01", 900)
        val limits = listOf(BudgetLimit("food", BudgetLimit.RECURRING, 1_000))
        fun statuses(entry: ExpenseEntity, settings: List<BudgetLimit> = limits) =
            monthlyBudgets(settings, listOf(category("food")), listOf(entry), YearMonth.of(2026, 3))

        assertEquals(1_000L, statuses(saved.copy(deletedAt = "deleted")).single().remaining.toLong())
        assertEquals(100L, statuses(saved).single().remaining.toLong())
        assertTrue(statuses(saved, emptyList()).isEmpty())
    }

    @Test
    fun largeTotalsDoNotWrapAndFractionalPercentDoesNotRoundUp() {
        val limit = BudgetLimit("food", BudgetLimit.RECURRING, Long.MAX_VALUE)
        val expense = expense("one", "2026-01-01", Long.MAX_VALUE - 1)
        fun status(vararg entries: ExpenseEntity) =
            monthlyBudgets(listOf(limit), listOf(category("food")), entries.toList(), YearMonth.of(2026, 1)).single()

        assertEquals(BudgetLevel.ORANGE, status(expense).level)
        assertEquals(99, status(expense).percent.toInt())
        assertEquals(-1L, status(expense, expense.copy(uuid = "two", amount = 2)).remaining.toLong())
    }

    @Test
    fun noBudgetsReturnsEmpty() {
        assertTrue(monthlyBudgets(emptyList(), listOf(category("food")), emptyList(), YearMonth.of(2026, 1)).isEmpty())
    }

    private fun category(uuid: String, type: String = TransactionType.EXPENSE, deletedAt: String? = null) =
        CategoryEntity(uuid, uuid, type, "now", "now", deletedAt)

    private fun expense(
        uuid: String,
        date: String,
        amount: Long,
        type: String = TransactionType.EXPENSE,
        categoryUuid: String = "food",
        memo: String = "",
        deletedAt: String? = null,
        synced: Boolean = false,
    ) = ExpenseEntity(uuid, date, amount, type, categoryUuid, memo, "now", "now", deletedAt, synced)
}
