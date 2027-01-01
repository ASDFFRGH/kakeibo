package jp.local.kakeibo.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.withTransaction
import jp.local.kakeibo.budget.BudgetLimit
import kotlinx.coroutines.flow.Flow
import java.time.YearMonth

@Dao
internal interface BudgetDao {
    @Query("SELECT * FROM budget_limits")
    fun observe(): Flow<List<BudgetLimit>>

    @Upsert
    suspend fun save(limit: BudgetLimit)

    @Query("DELETE FROM budget_limits WHERE categoryUuid = :categoryUuid AND month = :month")
    suspend fun clearOverride(categoryUuid: String, month: String)

    @Query("DELETE FROM budget_limits WHERE categoryUuid = :categoryUuid")
    suspend fun delete(categoryUuid: String)
}

@Database(entities = [BudgetLimit::class], version = 1, exportSchema = false)
internal abstract class BudgetDatabase : RoomDatabase() {
    abstract fun limits(): BudgetDao
}

internal class BudgetRepository(private val database: BudgetDatabase, private val categories: CategoryDao) {
    private val dao = database.limits()
    val limits = dao.observe()

    suspend fun save(categoryUuid: String, baseAmount: Long, month: YearMonth, overrideAmount: Long?) {
        require(baseAmount > 0 && (overrideAmount == null || overrideAmount > 0)) { "予算は1円以上で入力してください" }
        val category = categories.find(categoryUuid)
        require(category != null && category.type == TransactionType.EXPENSE && category.deletedAt == null) {
            "支出カテゴリを選び直してください"
        }
        database.withTransaction {
            dao.save(BudgetLimit(categoryUuid, BudgetLimit.RECURRING, baseAmount))
            if (overrideAmount == null) {
                dao.clearOverride(categoryUuid, month.toString())
            } else {
                dao.save(BudgetLimit(categoryUuid, month.toString(), overrideAmount))
            }
        }
    }

    suspend fun delete(categoryUuid: String) = dao.delete(categoryUuid)
}
