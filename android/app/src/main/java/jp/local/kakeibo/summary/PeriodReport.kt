package jp.local.kakeibo.summary

import jp.local.kakeibo.data.CategoryEntity
import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.GamblingRecordEntity
import jp.local.kakeibo.data.TransactionType
import jp.local.kakeibo.gambling.LedgerRecords
import jp.local.kakeibo.gambling.RecordLedger
import jp.local.kakeibo.gambling.calculateLedgerTotals
import java.time.LocalDate
import java.time.YearMonth

internal data class PeriodReport(
    val totalExpense: Long,
    val totalIncome: Long,
    val breakdown: List<ReportGroup>,
) {
    val balance get() = totalIncome - totalExpense
}

internal class ReportGroup(
    val key: String,
    val name: String,
    val amount: Long,
    val count: Int,
    val details: () -> List<ReportDetail>,
)

internal data class ReportDetail(val uuid: String, val date: String, val amount: Long, val memo: String)

internal fun householdReport(
    expenses: List<ExpenseEntity>,
    categories: List<CategoryEntity>,
    period: SummaryPeriod,
    anchorDate: LocalDate,
    transactionType: String,
): PeriodReport {
    val byId = categories.associateBy { it.uuid }
    val summary = SummaryCalculator.calculate(period, anchorDate, expenses, byId.keys.toList())
    val income = transactionType == TransactionType.INCOME
    val groups = summary.categories.mapNotNull { row ->
        val category = byId[row.categoryUuid]
        val amount = if (income) row.incomeAmount else row.expenseAmount
        if (category != null && category.type != transactionType) return@mapNotNull null
        if (category == null && amount <= 0) return@mapNotNull null
        ReportGroup(
            key = row.categoryUuid,
            name = category?.name ?: "不明なカテゴリ",
            amount = amount,
            count = if (income) row.incomeCount else row.expenseCount,
        ) {
            SummaryCalculator.categoryRecords(
                expenses, row.categoryUuid, transactionType, summary.from, summary.to,
            ).map { ReportDetail(it.uuid, it.date, it.amount, it.memo) }
        }
    }
    return PeriodReport(summary.totalExpense, summary.totalIncome, groups.sortedByDescending { it.amount })
}

internal fun recordReport(
    ledgers: LedgerRecords,
    ledger: RecordLedger,
    period: SummaryPeriod,
    anchorDate: LocalDate,
    transactionType: String,
): PeriodReport {
    val month = YearMonth.from(anchorDate)
    val records = ledgers[ledger].filter { record ->
        if (record.deletedAt != null) return@filter false
        val date = runCatching { LocalDate.parse(record.date) }.getOrNull() ?: return@filter false
        when (period) {
            SummaryPeriod.MONTH -> YearMonth.from(date) == month
            SummaryPeriod.YEAR -> date.year == anchorDate.year
        }
    }
    val totals = calculateLedgerTotals(records)
    fun amount(record: GamblingRecordEntity) =
        if (transactionType == TransactionType.INCOME) record.payoutAmount else record.stakeAmount

    // A single record can contribute to both sides, but zero amounts have no share or details.
    val groups = records.filter { amount(it) > 0 }.groupBy {
        when {
            ledger == RecordLedger.GAMBLING -> it.gameType.trim().ifBlank { "未分類" }
            period == SummaryPeriod.MONTH -> it.date
            else -> it.date.take(7)
        }
    }.map { (key, entries) ->
        val name = when {
            ledger == RecordLedger.GAMBLING -> key
            period == SummaryPeriod.MONTH -> LocalDate.parse(key).let { "${it.monthValue}月${it.dayOfMonth}日" }
            else -> "${YearMonth.parse(key).monthValue}月"
        }
        ReportGroup(key, name, entries.sumOf(::amount), entries.size) {
            entries.sortedWith(compareByDescending<GamblingRecordEntity> { it.date }.thenByDescending { it.createdAt })
                .map { ReportDetail(it.uuid, it.date, amount(it), it.memo) }
        }
    }
    return PeriodReport(totals.totalStake, totals.totalPayout, groups.sortedByDescending { it.amount })
}
