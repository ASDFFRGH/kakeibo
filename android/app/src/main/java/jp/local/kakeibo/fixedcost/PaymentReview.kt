package jp.local.kakeibo.fixedcost

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jp.local.kakeibo.UiState
import jp.local.kakeibo.budget.BudgetPreview
import jp.local.kakeibo.budget.budgetCheckedSave
import jp.local.kakeibo.budget.rememberMonthlyBudgets
import jp.local.kakeibo.category.categoryIcon
import jp.local.kakeibo.data.TransactionType
import jp.local.kakeibo.saveError
import jp.local.kakeibo.yen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal typealias RecordPayment = suspend (PaymentCandidate, LocalDate, Long) -> Unit

private val dateFormat = DateTimeFormatter.ofPattern("yyyy年M月d日（E）", Locale.JAPAN)

@Composable
internal fun FixedCostReminder(
    state: UiState,
    onRecord: RecordPayment,
    currentMonth: YearMonth,
    deferred: Set<String>,
    onLater: (String) -> Unit,
    onManage: () -> Unit,
    onTrash: () -> Unit,
) {
    if (state.fixedCosts.isEmpty()) return
    val expenses = expenseIndex(state)
    val candidate = nextPayment(state.fixedCosts, currentMonth, expenses, deferred) ?: return
    val (cost, month) = candidate
    val existing = expenses[candidate.uuid]
    val missingCategory = state.categories.none { it.uuid == cost.categoryUuid && it.type == TransactionType.EXPENSE }
    val overdue = month < currentMonth
    val subject = "${month.monthValue}月分の${cost.name}"
    val colors = MaterialTheme.colorScheme
    var reviewing by remember(candidate) { mutableStateOf(false) }
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(candidate, reviewing) {
        if (!reviewing) {
            val timeout = accessibility?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = 15_000,
                containsIcons = true,
                containsText = true,
                containsControls = true,
            ) ?: 15_000L
            delay(timeout)
            onLater(candidate.uuid)
        }
    }
    val (message, action) = when {
        existing?.deletedAt != null -> "${subject}はゴミ箱にあります" to "ゴミ箱を開く"
        existing != null -> "${subject}の収支を確認してください" to "固定費を開く"
        missingCategory -> "${cost.name}のカテゴリを選び直してください" to "設定を開く"
        overdue -> "${subject}が未入力です" to if (cost.amount == null) "金額を入力" else "確認する"
        else -> "${subject}を確認してください" to "金額と日付を確認"
    }
    Surface(
        modifier = Modifier.padding(12.dp).widthIn(max = 520.dp).fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 4.dp,
        color = if (overdue) colors.secondaryContainer else colors.primaryContainer,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(categoryIcon(cost.name), null)
                Text(message, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { onLater(candidate.uuid) }) { Text("あとで") }
                Button(onClick = {
                    when {
                        existing?.deletedAt != null -> onTrash()
                        existing != null || missingCategory -> onManage()
                        else -> reviewing = true
                    }
                }) { Text(action) }
            }
        }
    }
    if (reviewing) {
        PaymentDialog(state, candidate, onRecord, onLater, onDismiss = { reviewing = false })
    }
}

@Composable
internal fun PaymentDialog(
    state: UiState,
    candidate: PaymentCandidate,
    onRecord: RecordPayment,
    onLater: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val (cost, month) = candidate
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var input by rememberSaveable(candidate.uuid) { mutableStateOf("") }
    var day by rememberSaveable(candidate.uuid) {
        mutableIntStateOf(minOf(month.atEndOfMonth(), LocalDate.now()).dayOfMonth)
    }
    val amount = cost.amount ?: input.amountOrNull()
    val date = if (cost.amount == null) month.atDay(day) else cost.dueDate(month)
    val budget = rememberMonthlyBudgets(state, month).find { it.category.uuid == cost.categoryUuid }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = colors.surface,
        title = { Text("${month.label()}分の${cost.name}", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (cost.amount != null) {
                    Text(cost.amount.yen(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("支払日　" + date.format(dateFormat))
                    Text("この金額と支払日で支出を記録しますか？")
                } else {
                    AmountField(input, "支払った金額", onChange = { input = it })
                    OutlinedButton(
                        onClick = {
                            val zone = ZoneId.systemDefault()
                            DatePickerDialog(
                                context, { _, _, _, selected -> day = selected },
                                date.year, date.monthValue - 1, date.dayOfMonth,
                            ).apply {
                                datePicker.minDate = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
                                datePicker.maxDate = month.atEndOfMonth().atStartOfDay(zone).toInstant().toEpochMilli()
                            }.show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("支払日　" + date.format(dateFormat)) }
                }
                if (budget != null) BudgetPreview(budget, month, amount)
                error?.let { Text(it, color = colors.error) }
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = {
                onLater(candidate.uuid)
                onDismiss()
            }) { Text("あとで") }
        },
        confirmButton = {
            Button(
                enabled = !saving && amount != null,
                onClick = budgetCheckedSave(budget, amount) {
                    if (!saving && amount != null) {
                        saving = true
                        scope.launch {
                            error = saveError { onRecord(candidate, date, amount) }
                            saving = false
                            if (error == null) onDismiss()
                        }
                    }
                },
            ) { Text(if (cost.amount == null) "記録する" else "OK（記録する）") }
        },
    )
}
