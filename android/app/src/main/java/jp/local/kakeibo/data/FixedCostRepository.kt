package jp.local.kakeibo.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.withTransaction
import jp.local.kakeibo.fixedcost.FixedCost
import jp.local.kakeibo.fixedcost.PaymentCandidate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.YearMonth

@Dao
internal interface FixedCostDao {
    @Query("SELECT * FROM fixed_costs ORDER BY active DESC, name")
    fun observe(): Flow<List<FixedCost>>

    @Query("SELECT * FROM fixed_costs WHERE id = :id")
    suspend fun find(id: String): FixedCost?

    @Query("SELECT EXISTS(SELECT 1 FROM fixed_costs WHERE name = :name AND id != :id)")
    suspend fun duplicate(name: String, id: String): Boolean

    @Upsert
    suspend fun save(cost: FixedCost)

    @Delete
    suspend fun delete(cost: FixedCost)
}

// Deliberately separate from the versioned, synchronized household database.
@Database(entities = [FixedCost::class], version = 1, exportSchema = false)
internal abstract class FixedCostDatabase : RoomDatabase() {
    abstract fun definitions(): FixedCostDao
}

internal class FixedCostRepository(
    private val definitions: FixedCostDao,
    private val household: AppDatabase,
    private val repository: KakeiboRepository,
) {
    val costs = definitions.observe()
    private val writes = Mutex()

    suspend fun save(cost: FixedCost) = writes.withLock {
        cost.validate()
        require(!definitions.duplicate(cost.name, cost.id)) { "同じ名前の固定費が登録されています" }
        if (cost.active) checkCategory(cost)
        definitions.save(cost)
    }

    suspend fun delete(cost: FixedCost) = writes.withLock {
        requireCurrent(cost)
        // Only remove the local definition. Its payments remain ordinary, independently synced expenses.
        definitions.delete(cost)
    }

    private suspend fun requireCurrent(cost: FixedCost) {
        require(cost == definitions.find(cost.id)) { "設定が変わりました。もう一度確認してください" }
    }

    suspend fun record(candidate: PaymentCandidate, date: LocalDate, amount: Long) = writes.withLock {
        val cost = candidate.cost
        requireCurrent(cost)
        candidate.validatePayment(date, amount, YearMonth.now())
        household.withTransaction {
            checkCategory(cost)
            // Include trashed rows. Reusing a deleted ID would silently overwrite a recoverable payment.
            require(household.expenses().find(candidate.uuid) == null) { "記録済みです。収支またはゴミ箱を確認してください" }
            repository.saveExpense(candidate.uuid, date, amount, TransactionType.EXPENSE, cost.categoryUuid, cost.name)
        }
    }

    private suspend fun checkCategory(cost: FixedCost) {
        val category = household.categories().find(cost.categoryUuid)
        require(category != null && category.deletedAt == null && category.type == TransactionType.EXPENSE) {
            "固定費の設定で支出カテゴリを選び直してください"
        }
    }
}
