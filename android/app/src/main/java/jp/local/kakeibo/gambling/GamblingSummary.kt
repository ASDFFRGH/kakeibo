package jp.local.kakeibo.gambling

import jp.local.kakeibo.data.GamblingRecordEntity
import java.time.LocalDate
import java.time.YearMonth

data class LedgerTotals(
    val totalStake: Long,
    val totalPayout: Long,
    val balance: Long,
)

data class LedgerBreakdown(
    val key: String,
    val totals: LedgerTotals,
    val count: Int,
)

data class LedgerSummary(
    val totals: LedgerTotals,
    val count: Int,
    val rows: List<LedgerBreakdown>,
)

enum class GamblingInputError(
    val message: String,
) {
    NEGATIVE_STAKE("投資額は0円以上で入力してください"),
    NEGATIVE_PAYOUT("回収額は0円以上で入力してください"),
    EMPTY_AMOUNTS("投資額または回収額を入力してください"),
    BLANK_GAME_TYPE("種目を入力してください"),
}

fun validateGamblingInput(
    stakeAmount: Long,
    payoutAmount: Long,
    gameType: String,
): GamblingInputError? =
    when {
        stakeAmount < 0 -> GamblingInputError.NEGATIVE_STAKE
        payoutAmount < 0 -> GamblingInputError.NEGATIVE_PAYOUT
        stakeAmount == 0L && payoutAmount == 0L -> GamblingInputError.EMPTY_AMOUNTS
        gameType.isBlank() -> GamblingInputError.BLANK_GAME_TYPE
        else -> null
    }

fun requireValidGamblingInput(
    stakeAmount: Long,
    payoutAmount: Long,
    gameType: String,
) {
    val error = validateGamblingInput(stakeAmount, payoutAmount, gameType)
    require(error == null) { error?.message.orEmpty() }
}

fun calculateLedgerTotals(records: Iterable<GamblingRecordEntity>): LedgerTotals {
    var totalStake = 0L
    var totalPayout = 0L
    records.forEach { record ->
        if (record.deletedAt == null) {
            totalStake += record.stakeAmount
            totalPayout += record.payoutAmount
        }
    }
    return LedgerTotals(
        totalStake = totalStake,
        totalPayout = totalPayout,
        balance = totalPayout - totalStake,
    )
}

/** All-time reports group by month. Monthly reports group games by type and FX by trading day. */
fun calculateLedgerSummary(
    ledgers: LedgerRecords,
    ledger: RecordLedger,
    month: YearMonth? = null,
): LedgerSummary {
    val selected = ledgers[ledger].filter {
        it.deletedAt == null && (month == null || it.yearMonthOrNull() == month)
    }
    val rows = when {
        month == null ->
            selected.breakdownBy { it.yearMonthOrNull()?.toString() }.sortedByDescending { it.key }
        ledger == RecordLedger.FX ->
            selected.breakdownBy { it.date }.sortedByDescending { it.key }
        else ->
            selected.breakdownBy { it.gameType.trim().ifBlank { "未分類" } }
                .sortedWith(compareByDescending<LedgerBreakdown> { it.totals.totalStake }.thenBy { it.key })
    }
    return LedgerSummary(calculateLedgerTotals(selected), selected.size, rows)
}

private fun List<GamblingRecordEntity>.breakdownBy(
    key: (GamblingRecordEntity) -> String?,
): List<LedgerBreakdown> =
    groupBy(key).mapNotNull { (name, group) ->
        // An invalid legacy date must not introduce a fictitious month.
        name?.let { LedgerBreakdown(it, calculateLedgerTotals(group), group.size) }
    }

private fun GamblingRecordEntity.yearMonthOrNull(): YearMonth? =
    runCatching { YearMonth.from(LocalDate.parse(date)) }.getOrNull()
