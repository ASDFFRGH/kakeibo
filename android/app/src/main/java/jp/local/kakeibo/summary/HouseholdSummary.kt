package jp.local.kakeibo.summary

import jp.local.kakeibo.data.ExpenseEntity
import java.time.LocalDate
import java.time.YearMonth

internal data class HouseholdMonthSummary(val month: YearMonth, val totals: HouseholdTotals)

internal data class HouseholdTotals(
    val totalExpense: Long,
    val totalIncome: Long,
    val expenseCount: Int,
    val incomeCount: Int,
) {
    val balance get() = totalIncome - totalExpense
}

internal data class HouseholdAllTimeSummary(val totals: HouseholdTotals, val months: List<HouseholdMonthSummary>)

internal fun SummaryResult.toHouseholdTotals() = HouseholdTotals(totalExpense, totalIncome, expenseCount, incomeCount)

internal fun householdAllTimeSummary(expenses: List<ExpenseEntity>): HouseholdAllTimeSummary {
    val recordsByMonth = expenses.asSequence()
        .filter { it.deletedAt == null }
        .mapNotNull { expense ->
            runCatching { YearMonth.from(LocalDate.parse(expense.date)) }.getOrNull()?.let { it to expense }
        }
        .groupBy({ it.first }, { it.second })
    val months = recordsByMonth.keys.sortedDescending().map { month ->
        val summary = SummaryCalculator.calculate(SummaryPeriod.MONTH, month.atDay(1), recordsByMonth.getValue(month))
        HouseholdMonthSummary(month, summary.toHouseholdTotals())
    }
    return HouseholdAllTimeSummary(
        totals = HouseholdTotals(
            totalExpense = months.sumOf { it.totals.totalExpense },
            totalIncome = months.sumOf { it.totals.totalIncome },
            expenseCount = months.sumOf { it.totals.expenseCount },
            incomeCount = months.sumOf { it.totals.incomeCount },
        ),
        months = months,
    )
}
