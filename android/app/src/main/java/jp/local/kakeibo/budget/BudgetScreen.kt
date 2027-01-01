package jp.local.kakeibo.budget

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import jp.local.kakeibo.UiState
import jp.local.kakeibo.category.categoryIcon
import jp.local.kakeibo.category.forTransactionType
import jp.local.kakeibo.data.TransactionType
import jp.local.kakeibo.navigation.MonthSelector
import jp.local.kakeibo.saveError
import jp.local.kakeibo.yen
import kotlinx.coroutines.launch
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BudgetScreen(
    state: UiState,
    initialMonth: YearMonth,
    onSave: suspend (String, Long, YearMonth, Long?) -> Unit,
    onDelete: suspend (String) -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var monthText by rememberSaveable { mutableStateOf(initialMonth.toString()) }
    val month = YearMonth.parse(monthText)
    val categories = state.categories.forTransactionType(TransactionType.EXPENSE)
    val budgets = rememberMonthlyBudgets(state, month)
    val configured = budgets.associateBy { it.category.uuid }
    val unconfigured = categories.filterNot { it.uuid in configured }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }

    val editing = categories.find { it.uuid == editId }
    val close = { if (editing != null) editId = null else onClose() }
    val listState = rememberLazyListState()
    BackHandler(onBack = close)
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(editing?.let { "${it.name}の予算" } ?: "予算管理", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = close) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, if (editing == null) "家計簿に戻る" else "予算管理に戻る")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colors.primary,
                        titleContentColor = colors.onPrimary,
                        navigationIconContentColor = colors.onPrimary,
                    ),
                )
                if (editing == null) Surface { MonthSelector(month) { monthText = it.toString() } }
            }
        },
    ) { padding ->
        if (editing != null) {
            BudgetEditor(
                name = editing.name,
                status = configured[editing.uuid],
                month = month,
                modifier = Modifier.padding(padding),
                onSave = { base, special -> onSave(editing.uuid, base, month, special) },
                onDelete = { onDelete(editing.uuid) },
                onClose = close,
            )
            return@Scaffold
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (categories.isEmpty()) {
                item { Text("「カテゴリ」で支出カテゴリを作成してください。") }
            }
            items(budgets, key = { it.category.uuid }) { status ->
                Surface(
                    onClick = { editId = status.category.uuid },
                    shape = MaterialTheme.shapes.large,
                    color = colors.surface,
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BudgetProgress(status)
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val label = if (status.overrideAmount == null) "毎月の基本予算" else
                                "${month.monthValue}月のみ変更中（基本 ${status.baseAmount.yen()}）"
                            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.primary)
                            Icon(Icons.Outlined.Edit, "予算を編集", tint = colors.primary)
                        }
                    }
                }
            }
            if (unconfigured.isNotEmpty()) {
                item {
                    Text("予算を設定するカテゴリ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                items(unconfigured, key = { it.uuid }) { category ->
                    Surface(onClick = { editId = category.uuid }, shape = MaterialTheme.shapes.medium) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(categoryIcon(category.name), null, tint = colors.primary)
                            Text(category.name, Modifier.weight(1f))
                            Icon(Icons.Outlined.Add, "予算を追加", tint = colors.primary)
                        }
                    }
                }
            }
            item {
                Text(
                    "予算は月ごとにリセットされます。設定はこの端末だけに保存されます。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BudgetEditor(
    name: String,
    status: BudgetStatus?,
    month: YearMonth,
    modifier: Modifier,
    onSave: suspend (Long, Long?) -> Unit,
    onDelete: suspend () -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var basic by rememberSaveable { mutableStateOf(status?.baseAmount?.toString().orEmpty()) }
    var special by rememberSaveable { mutableStateOf(status?.overrideAmount?.toString().orEmpty()) }
    var useOverride by rememberSaveable { mutableStateOf(status?.overrideAmount != null) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val base = basic.toLongOrNull()?.takeIf { it > 0 }
    val overrideAmount = special.toLongOrNull()?.takeIf { it > 0 && useOverride }
    val valid = base != null && (!useOverride || overrideAmount != null)
    fun submit(write: suspend () -> Unit) {
        if (saving) return
        saving = true
        scope.launch {
            error = saveError("予算設定を変更できませんでした。もう一度お試しください", write)
            saving = false
            if (error == null) onClose()
        }
    }
    Column(
        modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BudgetAmount("毎月の基本予算", basic, !saving) { basic = it }
        Text(
            "個別に設定した月を除き、過去を含むすべての月に適用します。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(shape = MaterialTheme.shapes.medium) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(
                    Modifier.fillMaxWidth().toggleable(
                        value = useOverride,
                        enabled = !saving,
                        role = Role.Checkbox,
                        onValueChange = { useOverride = it },
                    ).padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(checked = useOverride, onCheckedChange = null)
                    Text("${month.year}年${month.monthValue}月だけ変更")
                }
                if (useOverride) {
                    Column(Modifier.padding(bottom = 16.dp)) {
                        BudgetAmount("この月の予算", special, !saving) { special = it }
                    }
                } else if (status?.overrideAmount != null) {
                    Text("保存するとこの月も基本予算に戻ります。", Modifier.padding(bottom = 16.dp))
                }
            }
        }
        if (!deleting) error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            enabled = !saving && valid,
            onClick = { if (base != null) submit { onSave(base, overrideAmount) } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("保存") }
        if (status != null) {
            TextButton(
                enabled = !saving,
                onClick = {
                    deleting = true
                    error = null
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("予算設定を削除", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (deleting) {
        val cancel = {
            if (!saving) {
                deleting = false
                error = null
            }
        }
        AlertDialog(
            onDismissRequest = cancel,
            title = { Text("予算設定を削除") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("「${name}」の基本予算とすべての月の個別設定を削除しますか？")
                    Text("記録済みの支出は残ります。", fontWeight = FontWeight.Bold)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !saving, onClick = { submit(onDelete) }) {
                    Text("削除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(enabled = !saving, onClick = cancel) { Text("キャンセル") } },
        )
    }
}

@Composable
private fun BudgetAmount(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    val invalid = value.isNotEmpty() && (value.toLongOrNull() ?: 0) <= 0
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            val digits = input.replace(",", "").replace("，", "")
            if (digits.all(Char::isDigit)) onChange(digits)
        },
        label = { Text(label) },
        suffix = { Text("円") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        enabled = enabled,
        isError = invalid,
        supportingText = if (invalid) { { Text("1円以上の有効な金額を入力してください") } } else null,
        modifier = Modifier.fillMaxWidth(),
    )
}
