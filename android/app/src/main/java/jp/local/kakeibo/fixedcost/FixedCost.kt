package jp.local.kakeibo.fixedcost

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.TransactionType
import jp.local.kakeibo.expense.coerceDay
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/** A null amount means pay-as-billed. A null day on a fixed amount means month end. */
@Entity(tableName = "fixed_costs", indices = [Index(value = ["name"], unique = true)])
data class FixedCost(
    @PrimaryKey val id: String,
    val name: String,
    val categoryUuid: String,
    val startMonth: String,
    val amount: Long?,
    val day: Int?,
    val active: Boolean = true,
) {
    fun startsBy(month: YearMonth) = YearMonth.parse(startMonth) <= month

    fun dueDate(month: YearMonth): LocalDate = day?.let { month.coerceDay(it) } ?: month.atEndOfMonth()

    // Keep this namespace stable. The ordinary expense is the only payment record, including after sync.
    fun expenseId(month: YearMonth): String =
        UUID.nameUUIDFromBytes("kakeibo:fixed-cost:$id:$month".toByteArray(Charsets.UTF_8)).toString()

    fun validate() {
        require(name.isNotBlank() && name == name.trim() && categoryUuid.isNotBlank()) { "項目名と支出カテゴリを指定してください" }
        require(amount == null || amount > 0L) { "月額は1円以上で入力してください" }
        require(day == null || amount != null && day in 1..31) { "支払日を確認してください" }
        YearMonth.parse(startMonth)
    }
}

internal data class PaymentCandidate(val cost: FixedCost, val month: YearMonth) {
    val uuid = cost.expenseId(month)

    fun validatePayment(date: LocalDate, amount: Long, currentMonth: YearMonth) {
        require(cost.active && cost.startsBy(month) && month <= currentMonth) { "対象月と設定を確認してください" }
        require(amount > 0 && YearMonth.from(date) == month) { "対象月内の支払日と1円以上の金額を入力してください" }
        require(cost.amount == null || (amount == cost.amount && date == cost.dueDate(month))) {
            "金額と支払日を再確認してください"
        }
    }
}

// The current month also acts as the settings list. Keep historical payments visible after a start date edit.
internal fun costsForMonth(
    costs: List<FixedCost>,
    month: YearMonth,
    current: YearMonth,
    expenses: Map<String, ExpenseEntity>,
): List<FixedCost> = if (month == current) {
    costs.sortedBy { if (it.startsBy(month)) "" else it.startMonth }
} else {
    costs.filter { it.startsBy(month) || it.expenseId(month) in expenses }
}

// Always finish checking the previous month before suggesting the current month's fixed amounts.
internal fun nextPayment(
    costs: List<FixedCost>,
    current: YearMonth,
    expenses: Map<String, ExpenseEntity>,
    deferred: Set<String>,
): PaymentCandidate? {
    for (month in listOf(current.minusMonths(1), current)) {
        for (cost in costs) {
            if (!cost.active || !cost.startsBy(month) || (month == current && cost.amount == null)) continue
            val candidate = PaymentCandidate(cost, month)
            val expense = expenses[candidate.uuid]
            if (candidate.uuid in deferred) continue
            if (expense == null || expense.deletedAt != null || expense.type != TransactionType.EXPENSE) return candidate
        }
    }
    return null
}
