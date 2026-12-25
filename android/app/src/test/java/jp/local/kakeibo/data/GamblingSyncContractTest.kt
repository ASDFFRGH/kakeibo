package jp.local.kakeibo.data

import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import jp.local.kakeibo.gambling.LedgerRecords
import jp.local.kakeibo.gambling.RecordLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GamblingSyncContractTest {
    @Test
    fun `sync request uses independent envelope and excludes local sync state`() {
        val record =
            GamblingRecordEntity(
                uuid = "record",
                date = "2026-09-04",
                stakeAmount = 1_000,
                payoutAmount = 1_500,
                gameType = "競馬",
                memo = "メモ",
                createdAt = "2026-09-04T00:00:00Z",
                updatedAt = "2026-09-04T00:01:00Z",
                deletedAt = "2026-09-04T00:02:00Z",
                isSynced = false,
            )
        val gson = GsonBuilder().excludeFieldsWithoutExposeAnnotation().create()

        val json =
            JsonParser.parseString(
                gson.toJson(
                    GamblingSyncRequest(
                        lastSyncedAt = "2026-09-03T00:00:00Z",
                        records = listOf(record),
                    ),
                ),
            ).asJsonObject

        assertEquals(setOf("last_synced_at", "records"), json.keySet())
        val encodedRecord = json.getAsJsonArray("records").single().asJsonObject
        assertEquals(
            setOf(
                "uuid",
                "date",
                "stake_amount",
                "payout_amount",
                "game_type",
                "memo",
                "created_at",
                "updated_at",
                "deleted_at",
            ),
            encodedRecord.keySet(),
        )
        assertFalse(encodedRecord.has("is_synced"))
        assertTrue(json.get("last_synced_at").isJsonPrimitive)
    }

    @Test
    fun `legacy FX survives sync decoding and restoration without changing ledger or identity`() {
        val gson = GsonBuilder().excludeFieldsWithoutExposeAnnotation().create()
        val response = gson.fromJson(
            """
            {
              "success": true, "server_time": "2026-09-05T00:00:00Z", "synced": [],
              "data": { "records": [{
                "uuid": "40000000-0000-4000-8000-000000000002",
                "date": "2026-09-04", "stake_amount": 1000, "payout_amount": 1500,
                "game_type": "Ｆｘ", "memo": "ドル円",
                "created_at": "2026-09-04T00:00:00Z",
                "updated_at": "2026-09-04T00:01:00Z",
                "deleted_at": "2026-09-04T00:01:00Z"
              }]}
            }
            """.trimIndent(),
            GamblingSyncResponse::class.java,
        )
        val trash = LedgerRecords(response.data.records)
        assertTrue(trash[RecordLedger.GAMBLING].isEmpty())
        val deleted = trash[RecordLedger.FX].single().copy(isSynced = true)
        val restored = deleted.restoredAt("2026-09-06T00:00:00Z")
        assertEquals(deleted.copy(updatedAt = restored.updatedAt, deletedAt = null, isSynced = false), restored)
        val outgoing = gson.toJsonTree(GamblingSyncRequest(response.serverTime, listOf(restored))).asJsonObject
        val record = outgoing.getAsJsonArray("records").single().asJsonObject
        assertEquals("40000000-0000-4000-8000-000000000002", record["uuid"].asString)
        assertEquals("Ｆｘ", record["game_type"].asString)
        assertEquals("ドル円", record["memo"].asString)
        assertFalse(record.has("deleted_at"))
        assertFalse(record.has("is_synced"))
    }
}
