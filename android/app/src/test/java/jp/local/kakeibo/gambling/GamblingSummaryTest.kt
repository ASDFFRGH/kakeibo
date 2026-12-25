package jp.local.kakeibo.gambling

import jp.local.kakeibo.data.GamblingRecordEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth

class GamblingSummaryTest {
    @Test
    fun `totals use payout minus stake and ignore deleted records`() {
        val records =
            listOf(
                record(uuid = "win", stake = 1_000, payout = 1_500),
                record(uuid = "loss", stake = 2_000, payout = 0),
                record(uuid = "deleted", stake = 5_000, payout = 10_000, deletedAt = "deleted"),
            )

        val totals = calculateLedgerTotals(records)

        assertEquals(3_000, totals.totalStake)
        assertEquals(1_500, totals.totalPayout)
        assertEquals(-1_500, totals.balance)
    }

    @Test
    fun `empty records have zero totals`() {
        assertEquals(
            LedgerTotals(totalStake = 0, totalPayout = 0, balance = 0),
            calculateLedgerTotals(emptyList()),
        )
    }

    @Test
    fun `game type summaries filter to month and group active records`() {
        val records =
            listOf(
                record(uuid = "horse", date = "2026-09-04", stake = 1_000, payout = 1_500, gameType = "競馬"),
                record(uuid = "slot", date = "2026-09-05", stake = 2_000, payout = 0, gameType = "スロット"),
                record(uuid = "august", date = "2026-08-31", stake = 10_000, payout = 20_000, gameType = "競馬"),
                record(uuid = "deleted", date = "2026-09-06", stake = 9_000, payout = 0, gameType = "競馬", deletedAt = "deleted"),
            )

        val summaries = calculateLedgerSummary(LedgerRecords(records), RecordLedger.GAMBLING, YearMonth.of(2026, 9)).rows

        assertEquals(listOf("スロット", "競馬"), summaries.map { it.key })
        assertEquals(2_000, summaries[0].totals.totalStake)
        assertEquals(-2_000, summaries[0].totals.balance)
        assertEquals(1_000, summaries[1].totals.totalStake)
        assertEquals(1_500, summaries[1].totals.totalPayout)
    }

    @Test
    fun `month summaries are newest first and exclude deleted and invalid dates`() {
        val records =
            listOf(
                record(uuid = "sep", date = "2026-09-04", stake = 1_000, payout = 1_500),
                record(uuid = "aug", date = "2026-08-31", stake = 2_000, payout = 0),
                record(uuid = "invalid", date = "not-a-date", stake = 9_000, payout = 0),
                record(uuid = "deleted", date = "2026-10-01", stake = 9_000, payout = 0, deletedAt = "deleted"),
            )

        val summaries = calculateLedgerSummary(LedgerRecords(records), RecordLedger.GAMBLING).rows

        assertEquals(listOf("2026-09", "2026-08"), summaries.map { it.key })
        assertEquals(1_500, summaries.first().totals.totalPayout)
        assertEquals(2_000, summaries.last().totals.totalStake)
    }

    @Test
    fun `legacy game types belong to exactly one ledger without rewriting records`() {
        val fx = listOf("FX", "fx", " ＦＸ　", "ｆx", "Fｘ", "　fX ")
        val others = listOf("パチンコ", "競馬", "株", "FX関連", "F X", "その他")
        val records = (fx + others).map { record(it, stake = 100, payout = 50, gameType = it) }
        val ledgers = LedgerRecords(records)
        assertEquals(records.take(fx.size), ledgers[RecordLedger.FX])
        assertEquals(records.drop(fx.size), ledgers[RecordLedger.GAMBLING])
    }

    @Test
    fun `summaries use separate records for games and trading days across months`() {
        val deleted = record("deleted", stake = 9_000, payout = 0, gameType = "FX", deletedAt = "deleted")
        val ledgers = LedgerRecords(
            listOf(
                record("horse", stake = 500, payout = 800),
                record("slot", stake = 800, payout = 100, gameType = "パチンコ"),
                record("win", stake = 100, payout = 200, gameType = "Ｆｘ"),
                record("loss", stake = 300, payout = 0, gameType = "FX"),
                record("profit", "2026-09-05", 0, 150, "fx"),
                record("aug", "2026-08-31", 25, 50, "FX"),
                deleted,
            ),
        )
        val month = YearMonth.of(2026, 9)
        val gambling = calculateLedgerSummary(ledgers, RecordLedger.GAMBLING, month)
        val fx = calculateLedgerSummary(ledgers, RecordLedger.FX, month)
        assertEquals(listOf("パチンコ", "競馬"), gambling.rows.map { it.key })
        assertEquals(listOf("2026-09-05", "2026-09-04"), fx.rows.map { it.key })
        assertEquals(2, fx.rows.last().count)
        assertEquals(LedgerTotals(400, 200, -200), fx.rows.last().totals)
        assertEquals(LedgerTotals(1_300, 900, -400), gambling.totals)
        assertEquals(LedgerTotals(400, 350, -50), fx.totals)
        val allFx = calculateLedgerSummary(ledgers, RecordLedger.FX)
        assertEquals(LedgerTotals(425, 400, -25), allFx.totals)
        assertEquals(listOf(3, 1), allFx.rows.map { it.count })
        assertEquals(4, allFx.count)
    }

    private fun record(
        uuid: String,
        date: String = "2026-09-04",
        stake: Long,
        payout: Long,
        gameType: String = "競馬",
        deletedAt: String? = null,
    ) = GamblingRecordEntity(
        uuid = uuid,
        date = date,
        stakeAmount = stake,
        payoutAmount = payout,
        gameType = gameType,
        memo = "",
        createdAt = "created",
        updatedAt = "updated",
        deletedAt = deletedAt,
    )
}
