package jp.local.kakeibo.budget

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jp.local.kakeibo.UiState
import jp.local.kakeibo.category.categoryIcon
import jp.local.kakeibo.yen
import java.math.BigInteger
import java.time.YearMonth

private fun BigInteger.balanceLabel() = if (signum() < 0) "${abs().yen()}超過" else "残り ${yen()}"

@Composable
internal fun rememberMonthlyBudgets(state: UiState, month: YearMonth, editingUuid: String? = null) =
    remember(state.budgets, state.categories, state.expenses, month, editingUuid) {
        monthlyBudgets(state.budgets, state.categories, state.expenses, month, editingUuid)
    }

@Composable
internal fun BudgetProgress(status: BudgetStatus, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val barColor = when (status.level) {
        BudgetLevel.GREEN -> colors.primary
        BudgetLevel.YELLOW -> Color(0xFFE5B400)
        BudgetLevel.ORANGE -> Color(0xFFEB7400)
        BudgetLevel.RED -> colors.error
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(categoryIcon(status.category.name), null, Modifier.size(20.dp), tint = colors.primary)
            Text(status.category.name, Modifier.weight(1f), fontWeight = FontWeight.Bold)
            Text(
                status.remaining.balanceLabel(),
                color = if (status.level == BudgetLevel.RED) colors.error else colors.onSurface,
                fontWeight = FontWeight.Bold,
            )
        }
        LinearProgressIndicator(
            progress = { (status.used.toFloat() / status.amount).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(7.dp),
            color = barColor,
            trackColor = colors.surfaceVariant,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${status.used.yen()} / ${status.amount.yen()}",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Text("${status.percent}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun CalendarBudgets(
    month: YearMonth,
    budgets: List<BudgetStatus>,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val exceeded = budgets.count { it.remaining.signum() < 0 }
    Surface(color = colors.surface) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle).heightIn(min = 48.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("${month.monthValue}月の予算", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Text(
                    if (exceeded > 0) "${exceeded}件超過" else "${budgets.size}件",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (exceeded > 0) colors.error else colors.primary,
                )
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    if (expanded) "予算を折りたたむ" else "予算を表示",
                )
            }
            if (expanded) {
                budgets.forEach { status ->
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    BudgetProgress(status, Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                }
            }
        }
    }
}

@Composable
internal fun BudgetPreview(status: BudgetStatus, month: YearMonth, payment: Long?, editing: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "${month.monthValue}月の予算　${status.amount.yen()}",
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant,
            )
            Text(status.remaining.balanceLabel() + if (editing) "（編集中の支出を除く）" else "")
            if (payment != null && payment > 0) {
                Text(
                    "登録後　${status.remainingAfter(payment).balanceLabel()}",
                    color = if (status.exceedsLimit(payment)) colors.error else colors.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** Both the ordinary editor and fixed-cost confirmation use the same strict upper bound. */
@Composable
internal fun budgetCheckedSave(status: BudgetStatus?, payment: Long?, onSave: () -> Unit): () -> Unit {
    var confirming by remember(status, payment) { mutableStateOf(false) }
    val exceeds = status != null && payment != null && status.exceedsLimit(payment)
    if (confirming && status != null && payment != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("予算を超過します") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(status.category.name, fontWeight = FontWeight.Bold)
                    Text("月間予算　${status.amount.yen()}")
                    Text("使用済み　${status.used.yen()}")
                    Text("今回の支出　${payment.yen()}")
                    Text(
                        "超過金額　${status.remainingAfter(payment).abs().yen()}",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("このまま登録しますか？")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onSave()
                }) { Text("登録する") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("キャンセル") } },
        )
    }
    return { if (exceeds) confirming = true else onSave() }
}
