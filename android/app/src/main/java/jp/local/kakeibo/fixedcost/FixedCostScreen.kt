package jp.local.kakeibo.fixedcost

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jp.local.kakeibo.UiState
import jp.local.kakeibo.category.categoryIcon
import jp.local.kakeibo.category.forTransactionType
import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.TransactionType
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.util.Locale

internal fun YearMonth.label() = "${year}年${monthValue}月"
internal fun Long.yen() = "%,d円".format(Locale.JAPAN, this)

@Composable
internal fun expenseIndex(state: UiState) = remember(state.expenses, state.deletedExpenses) {
    (state.deletedExpenses + state.expenses).associateBy { it.uuid }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FixedCostScreen(
    state: UiState,
    onSave: suspend (FixedCost) -> Unit,
    onDelete: suspend (FixedCost) -> Unit,
    onRecord: RecordPayment,
    currentMonth: YearMonth,
    onLater: (String) -> Unit,
    onOpenExpense: (ExpenseEntity) -> Unit,
    onTrash: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val categories = state.categories.forTransactionType(TransactionType.EXPENSE)
    val costs = state.fixedCosts
    val expenses = expenseIndex(state)
    var monthText by rememberSaveable(currentMonth) { mutableStateOf(currentMonth.toString()) }
    val month = minOf(YearMonth.parse(monthText), currentMonth)
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var review by remember { mutableStateOf<PaymentCandidate?>(null) }
    var pendingDeletion by remember { mutableStateOf<FixedCost?>(null) }
    BackHandler(onBack = onClose)
    if (editId != null) {
        val cost = costs.find { it.id == editId }
        if (editId == "" || cost != null) {
            FixedCostEditor(
                cost, categories, currentMonth, onSave,
                onClose = { editId = null },
                onSaved = { start ->
                    if (month < start) monthText = minOf(start, currentMonth).toString()
                    editId = null
                },
            )
        }
        return
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("固定費", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "家計簿に戻る") }
                },
                actions = {
                    TextButton(onClick = { editId = "" }) {
                        Icon(Icons.Outlined.Add, null, tint = colors.onPrimary)
                        Text("追加", color = colors.onPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.primary,
                    titleContentColor = colors.onPrimary,
                    navigationIconContentColor = colors.onPrimary,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (costs.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(Icons.Outlined.EventRepeat, null, tint = colors.primary)
                        Text("毎月の支払いを管理", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("家賃などの定額も、電気代など月ごとに変わる支払いも、確認してから支出に記録できます。")
                        Button(onClick = { editId = "" }) { Text("固定費を追加") }
                    }
                }
            } else {
                item {
                    MonthSelector(month, currentMonth) { monthText = it.toString() }
                }
                val visible = costsForMonth(costs, month, currentMonth, expenses)
                if (visible.isEmpty()) {
                    item { Text("この月に開始済みの固定費はありません") }
                }
                items(visible, key = { it.id }) { cost ->
                    val candidate = PaymentCandidate(cost, month)
                    val category = categories.find { it.uuid == cost.categoryUuid }
                    FixedCostCard(
                        candidate = candidate,
                        expense = expenses[candidate.uuid],
                        categoryName = category?.name,
                        onEdit = { editId = cost.id },
                        onRequestDelete = { pendingDeletion = cost },
                        onReview = { review = candidate },
                        onOpenExpense = onOpenExpense,
                        onTrash = onTrash,
                    )
                }
                item {
                    Text(
                        "設定だけでは支出に反映されません。記録した支出はカレンダーから編集できます。\n項目名を長押しすると設定を削除できます。",
                        Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
    review?.let { candidate ->
        PaymentDialog(candidate, onRecord, onLater, onDismiss = { review = null })
    }
    pendingDeletion?.let { cost ->
        DeleteFixedCostDialog(cost, onDelete, onDismiss = { pendingDeletion = null })
    }
}

@Composable
private fun DeleteFixedCostDialog(
    cost: FixedCost,
    onDelete: suspend (FixedCost) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!deleting) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("固定費の設定を削除") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("「${cost.name}」の設定を削除しますか？")
                Text("毎月の確認とお知らせが止まります。\n削除した設定は元に戻せません。")
                Text("記録済みの支出は家計簿に残ります。", fontWeight = FontWeight.Bold)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        dismissButton = {
            TextButton(enabled = !deleting, onClick = onDismiss) { Text("キャンセル") }
        },
        confirmButton = {
            TextButton(
                enabled = !deleting,
                onClick = {
                    if (!deleting) {
                        deleting = true
                        scope.launch {
                            error = saveError("削除できませんでした。もう一度お試しください") { onDelete(cost) }
                            deleting = false
                            if (error == null) onDismiss()
                        }
                    }
                },
            ) { Text("設定を削除", color = MaterialTheme.colorScheme.error) }
        },
    )
}

@Composable
internal fun MonthSelector(month: YearMonth, latest: YearMonth? = null, onChange: (YearMonth) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onChange(month.minusMonths(1)) }) { Icon(Icons.Outlined.ChevronLeft, "前月") }
        Text(month.label(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        IconButton(enabled = latest == null || month < latest, onClick = { onChange(month.plusMonths(1)) }) {
            Icon(Icons.Outlined.ChevronRight, "翌月")
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FixedCostCard(
    candidate: PaymentCandidate,
    expense: ExpenseEntity?,
    categoryName: String?,
    onEdit: () -> Unit,
    onRequestDelete: () -> Unit,
    onReview: () -> Unit,
    onOpenExpense: (ExpenseEntity) -> Unit,
    onTrash: () -> Unit,
) {
    val (cost, month) = candidate
    val colors = MaterialTheme.colorScheme
    val upcoming = !cost.startsBy(month)
    val paid = expense?.takeIf { it.deletedAt == null && it.type == TransactionType.EXPENSE }
    Surface(
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().combinedClickable(
                onClick = onEdit,
                onClickLabel = "${cost.name}の設定を編集",
                onLongClick = onRequestDelete,
                onLongClickLabel = "${cost.name}の設定を削除",
            ).padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(categoryIcon(cost.name), null, tint = colors.primary)
                Column(Modifier.weight(1f)) {
                    Text(cost.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val description = when {
                        !cost.active -> "確認を停止中"
                        categoryName == null -> "カテゴリを選び直してください"
                        categoryName != cost.name -> categoryName
                        cost.amount == null -> "変動額"
                        else -> "固定額"
                    }
                    Text(description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    if (upcoming && expense != null) {
                        Text("設定の開始月　${YearMonth.parse(cost.startMonth).label()}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "${cost.name}の設定を編集") }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    val amount = expense?.amount ?: cost.amount
                    Text(amount?.yen() ?: "毎月変わる", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val detail = when {
                        paid != null -> paid.date.replace("-", "/") + " 支払い"
                        expense?.deletedAt != null -> "ゴミ箱にあります"
                        expense != null -> "収入に変更されています"
                        upcoming -> "${YearMonth.parse(cost.startMonth).label()}から"
                        !cost.active -> "停止中"
                        cost.amount == null -> "未入力"
                        else -> cost.dueDate(month).toString().replace("-", "/") + " 支払い予定"
                    }
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                when {
                    paid != null -> TextButton(onClick = { onOpenExpense(paid) }) {
                        Text("記録済み", fontWeight = FontWeight.Bold)
                    }
                    expense?.deletedAt != null -> TextButton(onClick = onTrash) { Text("ゴミ箱を開く") }
                    expense != null -> TextButton(onClick = { onOpenExpense(expense) }) { Text("収支を確認") }
                    upcoming -> Surface(shape = RoundedCornerShape(16.dp), color = colors.primaryContainer) {
                        Text(
                            if (cost.active) "開始予定" else "停止中",
                            Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    !cost.active || categoryName == null -> TextButton(onClick = onEdit) { Text("設定を編集") }
                    else -> Button(onClick = onReview) { Text(if (cost.amount == null) "金額を入力" else "確認する") }
                }
            }
        }
    }
}
