package jp.local.kakeibo.summary

import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.GamblingRecordEntity
import jp.local.kakeibo.data.TransactionType
import jp.local.kakeibo.gambling.LedgerRecords
import jp.local.kakeibo.gambling.RecordLedger
import jp.local.kakeibo.gambling.calculateLedgerTotals
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class CombinedPeriod(val displayName: String) {
    MONTH(SummaryPeriod.MONTH.displayName),
    YEAR(SummaryPeriod.YEAR.displayName),
    ALL("全期間"),
    ;

    fun shift(anchor: LocalDate, amount: Long): LocalDate =
        when (this) {
            MONTH -> anchor.plusMonths(amount)
            YEAR -> anchor.plusYears(amount)
            ALL -> anchor
        }
}

enum class SummaryLedger(val label: String) {
    HOUSEHOLD("家計簿"),
    GAMBLING(RecordLedger.GAMBLING.label),
    FX(RecordLedger.FX.label),
}

/** Amounts and the number of source records included in one part of a combined summary. */
data class CombinedTotals(
    val totalIncome: Long,
    val totalExpense: Long,
    val balance: Long,
    val recordCount: Int,
)

data class CombinedSummaryResult(
    val period: CombinedPeriod,
    val anchorDate: LocalDate,
    val from: LocalDate,
    val to: LocalDate,
    val household: CombinedTotals,
    val gambling: CombinedTotals,
    val fx: CombinedTotals,
) {
    val combined: CombinedTotals get() = totalsFor(SummaryLedger.entries.toSet())

    operator fun get(ledger: SummaryLedger): CombinedTotals = when (ledger) {
        SummaryLedger.HOUSEHOLD -> household
        SummaryLedger.GAMBLING -> gambling
        SummaryLedger.FX -> fx
    }

    fun totalsFor(included: Set<SummaryLedger>): CombinedTotals {
        val parts = included.map(::get)
        return CombinedTotals(
            totalIncome = parts.sumOf { it.totalIncome },
            totalExpense = parts.sumOf { it.totalExpense },
            balance = parts.sumOf { it.balance },
            recordCount = parts.sumOf { it.recordCount },
        )
    }
}

/** Stakes are expenses and payouts are income. Count each source record exactly once. */
object CombinedSummaryCalculator {
    fun calculate(
        period: CombinedPeriod,
        anchorDate: LocalDate,
        expenses: Iterable<ExpenseEntity>,
        gamblingRecords: Iterable<GamblingRecordEntity>,
    ): CombinedSummaryResult {
        val (from, to) = bounds(period, anchorDate)
        val household = householdMetrics(expenses, from, to)
        val ledgers = LedgerRecords(
            gamblingRecords.filter { record ->
                val date = record.date.toLocalDateOrNull()
                record.deletedAt == null && date != null && date in from..to
            },
        )
        val gambling = ledgerMetrics(ledgers[RecordLedger.GAMBLING])
        val fx = ledgerMetrics(ledgers[RecordLedger.FX])
        return CombinedSummaryResult(
            period = period,
            anchorDate = anchorDate,
            from = from,
            to = to,
            household = household,
            gambling = gambling,
            fx = fx,
        )
    }

    private fun householdMetrics(
        expenses: Iterable<ExpenseEntity>,
        from: LocalDate,
        to: LocalDate,
    ): CombinedTotals {
        var income = 0L
        var expense = 0L
        var count = 0
        expenses.forEach { transaction ->
            val date = transaction.date.toLocalDateOrNull()
            if (transaction.deletedAt != null || date == null || date < from || date > to) return@forEach

            if (transaction.type == TransactionType.INCOME) income += transaction.amount else expense += transaction.amount
            count++
        }
        return metrics(income, expense, count)
    }

    private fun ledgerMetrics(records: List<GamblingRecordEntity>): CombinedTotals {
        val totals = calculateLedgerTotals(records)
        return metrics(totals.totalPayout, totals.totalStake, records.size)
    }

    private fun metrics(income: Long, expense: Long, count: Int) =
        CombinedTotals(
            totalIncome = income,
            totalExpense = expense,
            balance = income - expense,
            recordCount = count,
        )

    private fun bounds(period: CombinedPeriod, anchorDate: LocalDate): Pair<LocalDate, LocalDate> =
        when (period) {
            CombinedPeriod.ALL -> LocalDate.MIN to LocalDate.MAX
            CombinedPeriod.MONTH -> {
                val from = anchorDate.withDayOfMonth(1)
                from to from.with(TemporalAdjusters.lastDayOfMonth())
            }
            CombinedPeriod.YEAR -> {
                val from = anchorDate.withDayOfYear(1)
                from to anchorDate.with(TemporalAdjusters.lastDayOfYear())
            }
        }

    private fun String.toLocalDateOrNull(): LocalDate? = runCatching(LocalDate::parse).getOrNull()
}
