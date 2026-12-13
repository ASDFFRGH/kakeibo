package jp.local.kakeibo.summary

import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.TransactionType
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

enum class SummaryPeriod(
    val displayName: String,
) {
    MONTH("月別"),
    YEAR("年別"),
    ;

    fun shift(
        anchor: LocalDate,
        amount: Long,
    ): LocalDate =
        when (this) {
            MONTH -> anchor.plusMonths(amount)
            YEAR -> anchor.plusYears(amount)
        }
}

data class CategorySummary(
    val categoryUuid: String,
    val expenseAmount: Long = 0,
    val incomeAmount: Long = 0,
    val balance: Long = 0,
    val expenseCount: Int = 0,
    val incomeCount: Int = 0,
)

data class SummaryResult(
    val period: SummaryPeriod,
    val anchorDate: LocalDate,
    val from: LocalDate,
    val to: LocalDate,
    val totalExpense: Long,
    val totalIncome: Long,
    val balance: Long,
    val expenseCount: Int,
    val incomeCount: Int,
    val categories: List<CategorySummary>,
)

data class MonthlyCategoryAnalysis(
    val firstMonth: YearMonth,
    val lastMonth: YearMonth,
    val categories: List<MonthlyCategoryStatistics>,
)

data class MonthlyCategoryStatistics(
    val categoryUuid: String,
    val average: BigDecimal,
    val median: BigDecimal,
    val minimum: BigDecimal,
    val maximum: BigDecimal,
    val monthsWithRecords: Int,
)

object SummaryCalculator {
    fun calculate(
        period: SummaryPeriod,
        anchorDate: LocalDate,
        expenses: List<ExpenseEntity>,
        categoryUuids: List<String> = emptyList(),
    ): SummaryResult {
        val (from, to) = bounds(period, anchorDate)
        val categories =
            categoryUuids
                .distinct()
                .associateWithTo(linkedMapOf()) { CategorySummary(categoryUuid = it) }
        var totalExpense = 0L
        var totalIncome = 0L
        var expenseCount = 0
        var incomeCount = 0

        expenses.forEach { expense ->
            if (validDateInRange(expense, from, to) == null) {
                return@forEach
            }
            val category =
                categories.getOrPut(expense.categoryUuid) {
                    CategorySummary(categoryUuid = expense.categoryUuid)
                }
            if (expense.isIncome) {
                val incomeAmount = category.incomeAmount + expense.amount
                categories[expense.categoryUuid] =
                    category.copy(
                        incomeAmount = incomeAmount,
                        balance = incomeAmount - category.expenseAmount,
                        incomeCount = category.incomeCount + 1,
                    )
                totalIncome += expense.amount
                incomeCount++
            } else {
                val expenseAmount = category.expenseAmount + expense.amount
                categories[expense.categoryUuid] =
                    category.copy(
                        expenseAmount = expenseAmount,
                        balance = category.incomeAmount - expenseAmount,
                        expenseCount = category.expenseCount + 1,
                    )
                totalExpense += expense.amount
                expenseCount++
            }
        }

        return SummaryResult(
            period = period,
            anchorDate = anchorDate,
            from = from,
            to = to,
            totalExpense = totalExpense,
            totalIncome = totalIncome,
            balance = totalIncome - totalExpense,
            expenseCount = expenseCount,
            incomeCount = incomeCount,
            categories = categories.values.toList(),
        )
    }

    fun categoryRecords(
        expenses: List<ExpenseEntity>,
        categoryUuid: String,
        transactionType: String,
        from: LocalDate,
        to: LocalDate,
    ): List<ExpenseEntity> {
        val isIncome = transactionType == TransactionType.INCOME
        return expenses
            .asSequence()
            .filter { it.categoryUuid == categoryUuid && it.isIncome == isIncome }
            .mapNotNull { expense ->
                validDateInRange(expense, from, to)?.let { date -> date to expense }
            }
            .sortedWith(
                compareByDescending<Pair<LocalDate, ExpenseEntity>> { (date, _) -> date }
                    .thenByDescending { (_, expense) -> expense.createdAt },
            )
            .map { (_, expense) -> expense }
            .toList()
    }

    fun monthlyCategoryAnalysis(
        endMonth: YearMonth,
        monthCount: Int,
        expenses: List<ExpenseEntity>,
        transactionType: String,
    ): MonthlyCategoryAnalysis {
        require(monthCount > 0) { "monthCount must be positive" }

        val firstMonth = endMonth.minusMonths(monthCount.toLong() - 1)
        val from = firstMonth.atDay(1)
        val to = endMonth.atEndOfMonth()
        val isIncome = transactionType == TransactionType.INCOME
        val totalsByCategory = linkedMapOf<String, MutableMap<YearMonth, BigDecimal>>()

        expenses.forEach { expense ->
            if (expense.isIncome != isIncome) return@forEach
            val date = validDateInRange(expense, from, to) ?: return@forEach

            val monthlyTotals = totalsByCategory.getOrPut(expense.categoryUuid) { linkedMapOf() }
            val month = YearMonth.from(date)
            monthlyTotals[month] =
                (monthlyTotals[month] ?: BigDecimal.ZERO).add(BigDecimal.valueOf(expense.amount))
        }

        val months = List(monthCount) { firstMonth.plusMonths(it.toLong()) }
        val categories =
            totalsByCategory.map { (categoryUuid, monthlyTotals) ->
                val sortedSamples = months.map { monthlyTotals[it] ?: BigDecimal.ZERO }.sorted()
                val total = monthlyTotals.values.fold(BigDecimal.ZERO) { sum, amount -> sum.add(amount) }
                val midpoint = monthCount / 2
                val median =
                    if (monthCount % 2 == 1) {
                        sortedSamples[midpoint]
                    } else {
                        sortedSamples[midpoint - 1].add(sortedSamples[midpoint]).divide(BigDecimal.valueOf(2))
                    }
                MonthlyCategoryStatistics(
                    categoryUuid = categoryUuid,
                    average = total.divide(BigDecimal.valueOf(monthCount.toLong()), MathContext.DECIMAL128),
                    median = median,
                    minimum = sortedSamples.first(),
                    maximum = sortedSamples.last(),
                    monthsWithRecords = monthlyTotals.size,
                )
            }.sortedWith(
                compareByDescending<MonthlyCategoryStatistics> { it.average }
                    .thenBy { it.categoryUuid },
            )

        return MonthlyCategoryAnalysis(firstMonth, endMonth, categories)
    }

    private val ExpenseEntity.isIncome: Boolean
        get() = type == TransactionType.INCOME

    private fun validDateInRange(
        expense: ExpenseEntity,
        from: LocalDate,
        to: LocalDate,
    ): LocalDate? {
        if (expense.deletedAt != null) return null
        val date = runCatching { LocalDate.parse(expense.date) }.getOrNull()
        return date?.takeIf { it >= from && it <= to }
    }

    private fun bounds(
        period: SummaryPeriod,
        anchorDate: LocalDate,
    ): Pair<LocalDate, LocalDate> =
        when (period) {
            SummaryPeriod.MONTH -> {
                val from = anchorDate.withDayOfMonth(1)
                from to from.with(TemporalAdjusters.lastDayOfMonth())
            }
            SummaryPeriod.YEAR -> {
                val from = anchorDate.withDayOfYear(1)
                from to anchorDate.with(TemporalAdjusters.lastDayOfYear())
            }
        }
}
