package jp.local.kakeibo.budget

import androidx.room.Entity
import jp.local.kakeibo.data.CategoryEntity
import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.TransactionType
import java.math.BigInteger
import java.time.YearMonth

/** Each category has one recurring limit and optionally one override per ISO year-month. */
@Entity(tableName = "budget_limits", primaryKeys = ["categoryUuid", "month"])
data class BudgetLimit(val categoryUuid: String, val month: String, val amount: Long) {
    companion object {
        const val RECURRING = ""
    }
}

internal enum class BudgetLevel { GREEN, YELLOW, ORANGE, RED }

internal data class BudgetStatus(
    val category: CategoryEntity,
    val baseAmount: Long,
    val overrideAmount: Long?,
    val used: BigInteger,
) {
    val amount = overrideAmount ?: baseAmount
    val remaining = amount.toBigInteger() - used
    // Floor the displayed percentage so a nearly full budget never reads 100%.
    val percent = used * 100.toBigInteger() / amount.toBigInteger()
    val level = when {
        percent >= 100.toBigInteger() -> BudgetLevel.RED
        percent >= 90.toBigInteger() -> BudgetLevel.ORANGE
        percent >= 70.toBigInteger() -> BudgetLevel.YELLOW
        else -> BudgetLevel.GREEN
    }

    fun remainingAfter(payment: Long) = remaining - payment.toBigInteger()

    fun exceedsLimit(payment: Long) = remainingAfter(payment).signum() < 0
}

internal fun monthlyBudgets(
    limits: List<BudgetLimit>,
    categories: List<CategoryEntity>,
    expenses: List<ExpenseEntity>,
    month: YearMonth,
    editingUuid: String? = null,
): List<BudgetStatus> {
    if (limits.isEmpty()) return emptyList()
    val monthKey = month.toString()
    val base = limits.filter { it.month == BudgetLimit.RECURRING }.associateBy { it.categoryUuid }
    val overrides = limits.filter { it.month == monthKey }.associateBy { it.categoryUuid }
    val datePrefix = "$monthKey-"
    // Rebuild from active transactions, including recorded fixed costs and synced expenses.
    // The edited transaction will be replaced, so only its new value should count.
    val totals = expenses.asSequence()
        .filter {
            it.type == TransactionType.EXPENSE && it.deletedAt == null && it.uuid != editingUuid &&
                it.categoryUuid in base && it.date.startsWith(datePrefix)
        }
        .groupingBy { it.categoryUuid }
        .fold(BigInteger.ZERO) { sum, expense -> sum + expense.amount.toBigInteger() }
    return categories.mapNotNull { category ->
        if (category.type != TransactionType.EXPENSE || category.deletedAt != null) return@mapNotNull null
        val basic = base[category.uuid] ?: return@mapNotNull null
        BudgetStatus(category, basic.amount, overrides[category.uuid]?.amount, totals[category.uuid] ?: BigInteger.ZERO)
    }
}
