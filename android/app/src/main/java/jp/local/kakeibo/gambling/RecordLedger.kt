package jp.local.kakeibo.gambling

import jp.local.kakeibo.data.GamblingRecordEntity

/** Both ledgers use the same persisted records and sync cursor, including pre-split data. */
enum class RecordLedger(val label: String) {
    GAMBLING("ギャンブル"),
    FX("FX");

    companion object {
        private val fxName = Regex("[FfＦｆ][XxＸｘ]")

        fun forGameType(gameType: String): RecordLedger =
            if (fxName.matches(gameType.trim())) FX else GAMBLING
    }
}

/** Partition before calculating totals. The same rule applies to the separate trash stream. */
class LedgerRecords(records: Iterable<GamblingRecordEntity> = emptyList()) {
    private val byLedger = records.groupBy { RecordLedger.forGameType(it.gameType) }

    operator fun get(ledger: RecordLedger): List<GamblingRecordEntity> = byLedger[ledger].orEmpty()
}
