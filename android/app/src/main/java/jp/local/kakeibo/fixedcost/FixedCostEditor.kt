package jp.local.kakeibo.fixedcost

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import java.util.UUID
import jp.local.kakeibo.category.categoryIcon
import jp.local.kakeibo.data.CategoryEntity
import kotlinx.coroutines.launch

private fun Modifier.onEnter(action: () -> Unit) = onPreviewKeyEvent { event ->
    if (event.key != Key.Enter && event.key != Key.NumPadEnter) return@onPreviewKeyEvent false
    // Keep the key-up event on the field that received the key-down.
    if (event.type == KeyEventType.KeyUp) action()
    true
}

internal fun String.amountOrNull() = toLongOrNull()?.takeIf { it in 1L..999_999_999L }

@Composable
internal fun AmountField(input: String, label: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    val invalid = input.isNotEmpty() && input.amountOrNull() == null
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = input,
        onValueChange = { text ->
            val digits = text.replace(",", "").replace("，", "")
            if (digits.all(Char::isDigit)) onChange(digits)
        },
        label = { Text(label) },
        suffix = { Text("円") },
        isError = invalid,
        supportingText = if (invalid) { { Text("1円以上、9桁以内で入力してください") } } else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier.fillMaxWidth().onEnter { focus.clearFocus() },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FixedCostEditor(
    cost: FixedCost?,
    categories: List<CategoryEntity>,
    currentMonth: YearMonth,
    onSave: suspend (FixedCost) -> Unit,
    onClose: () -> Unit,
    onSaved: (YearMonth) -> Unit,
) {
    val id = rememberSaveable { cost?.id ?: UUID.randomUUID().toString() }
    var name by rememberSaveable { mutableStateOf(cost?.name.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(cost?.amount?.toString().orEmpty()) }
    var variable by rememberSaveable { mutableStateOf(cost != null && cost.amount == null) }
    var day by rememberSaveable { mutableStateOf(if (cost == null) 1 else cost.day) }
    var start by rememberSaveable { mutableStateOf(cost?.startMonth ?: currentMonth.toString()) }
    var categoryId by rememberSaveable { mutableStateOf(cost?.categoryUuid.orEmpty()) }
    var active by rememberSaveable { mutableStateOf(cost?.active ?: true) }
    var menuOpen by remember { mutableStateOf(false) }
    var pickingDay by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val category = categories.find { it.uuid == categoryId }
    val scope = rememberCoroutineScope()
    val monthly = if (variable) null else amount.amountOrNull()
    val focus = LocalFocusManager.current
    val amountFocus = remember { FocusRequester() }
    val next: () -> Unit = {
        if (variable) focus.clearFocus() else amountFocus.requestFocus()
    }
    BackHandler { if (!saving) onClose() }
    val colors = MaterialTheme.colorScheme
    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedContainerColor = colors.surface,
        focusedContainerColor = colors.surface,
        unfocusedBorderColor = colors.outlineVariant,
    )
    val fieldShape = RoundedCornerShape(12.dp)
    val pickDay = {
        focus.clearFocus()
        pickingDay = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (cost == null) "固定費を追加" else "固定費を編集", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(enabled = !saving, onClick = onClose) { Icon(Icons.Outlined.Close, "入力画面を閉じる") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.primary,
                    titleContentColor = colors.onPrimary,
                    navigationIconContentColor = colors.onPrimary,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
                .imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
                MonthlyPreview(name.trim(), monthly, day, variable, pickDay)
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("項目名") },
                    placeholder = { Text("例：家賃、動画配信サービス") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = if (variable) ImeAction.Done else ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { next() }, onDone = { focus.clearFocus() }),
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().onEnter(next),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    listOf("家賃", "電気代", "通信費", "サブスク").forEach { suggestion ->
                        FilterChip(
                            selected = name == suggestion,
                            onClick = {
                                focus.clearFocus()
                                name = suggestion
                                variable = suggestion == "電気代"
                                categories.find { it.name == suggestion }?.let { categoryId = it.uuid }
                            },
                            leadingIcon = { Icon(categoryIcon(suggestion), null, Modifier.size(18.dp)) },
                            label = { Text(suggestion) },
                            shape = RoundedCornerShape(20.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.primaryContainer,
                                selectedLabelColor = colors.onPrimaryContainer,
                                selectedLeadingIconColor = colors.primary,
                            ),
                        )
                    }
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    listOf("固定額", "毎月変わる").forEachIndexed { index, label ->
                        SegmentedButton(
                            selected = variable == (index == 1),
                            onClick = {
                                focus.clearFocus()
                                variable = index == 1
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                        ) { Text(label) }
                    }
                }
                if (!variable) {
                    AmountField(amount, "月額", Modifier.focusRequester(amountFocus)) { amount = it }
                    Spacer(Modifier.height(16.dp))
                    Surface(
                        onClick = pickDay,
                        shape = fieldShape,
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.CalendarMonth, null, tint = colors.primary)
                            Spacer(Modifier.width(12.dp))
                            Text("支払日", Modifier.weight(1f))
                            Text(day?.let { "毎月${it}日" } ?: "毎月末", fontWeight = FontWeight.Bold, color = colors.primary)
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Outlined.ExpandMore, null, tint = colors.primary)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                ExposedDropdownMenuBox(
                    expanded = menuOpen,
                    onExpandedChange = { menuOpen = it },
                ) {
                    OutlinedTextField(
                        value = category?.name.orEmpty(),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("支出カテゴリ") },
                        placeholder = { Text("カテゴリを選択") },
                        leadingIcon = category?.let { { Icon(categoryIcon(it.name), null) } },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(menuOpen) },
                        colors = fieldColors,
                        shape = fieldShape,
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        categories.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.name) },
                                leadingIcon = { Icon(categoryIcon(option.name), null) },
                                onClick = {
                                    categoryId = option.uuid
                                    menuOpen = false
                                },
                            )
                        }
                    }
                }
                if (category == null) {
                    Text("カテゴリは家計簿のメニューから追加できます", style = MaterialTheme.typography.bodySmall)
                }
                val startMonth = YearMonth.parse(start)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("開始月", Modifier.padding(end = 20.dp))
                    MonthSelector(startMonth) { start = it.toString() }
                }
                if (startMonth > currentMonth) {
                    Text(
                        "開始月までは、支払いの確認や入力漏れのお知らせはありません。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (cost != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("毎月の入力を確認する", Modifier.weight(1f))
                        Switch(checked = active, onCheckedChange = { active = it })
                    }
                }
                error?.let { Text(it, color = colors.error) }
                Spacer(Modifier.height(12.dp))
                Button(
                    enabled = !saving && name.isNotBlank() && (variable || monthly != null) && (category != null || !active),
                    onClick = {
                        if (!saving) {
                            saving = true
                            val settings = FixedCost(
                                id = id,
                                name = name.trim(),
                                categoryUuid = categoryId,
                                startMonth = start,
                                amount = monthly,
                                day = if (variable) null else day,
                                active = active,
                            )
                            scope.launch {
                                error = saveError { onSave(settings) }
                                saving = false
                                if (error == null) onSaved(startMonth)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text("設定を保存", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text(
                    "設定はこの端末に保存されます。支出は毎月の確認後に記録されます。",
                    Modifier.padding(top = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
    if (pickingDay) {
        PaymentDayDialog(
            selected = day,
            onSelect = {
                day = it
                pickingDay = false
            },
            onDismiss = { pickingDay = false },
        )
    }
}

@Composable
private fun MonthlyPreview(name: String, monthly: Long?, day: Int?, variable: Boolean, onPickDay: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(20.dp), color = colors.primaryContainer) {
        Row(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(categoryIcon(name), null, Modifier.size(22.dp))
                    Text(name.ifBlank { "固定費" }, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    if (variable) "毎月変わる" else monthly?.yen() ?: "— 円",
                    fontSize = if ((monthly ?: 0L) >= 10_000_000) 24.sp else 32.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 38.sp,
                )
                Text(
                    if (variable) "月が替わると前月分の入力漏れをお知らせします" else "年間 " + (monthly?.let { (it * 12).yen() } ?: "— 円"),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (!variable) {
                Surface(onClick = onPickDay, shape = RoundedCornerShape(12.dp), color = colors.surface) {
                    Column(Modifier.width(80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(
                            Modifier.fillMaxWidth().background(colors.primary).padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Text("毎月", color = colors.onPrimary, style = MaterialTheme.typography.labelMedium)
                        }
                        Text(
                            day?.let { "${it}日" } ?: "末日",
                            Modifier.padding(vertical = 10.dp),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaymentDayDialog(selected: Int?, onSelect: (Int?) -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text("毎月の支払日", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                (1..31).chunked(5).forEach { days ->
                    Row(Modifier.fillMaxWidth()) {
                        days.forEach { day ->
                            DayOption("${day}日", selected == day, Modifier.weight(1f)) { onSelect(day) }
                        }
                        if (days.size == 1) {
                            DayOption("月末", selected == null, Modifier.weight(4f)) { onSelect(null) }
                        }
                    }
                }
                Text(
                    "指定日がない月は月末に調整します。",
                    Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    )
}

@Composable
private fun DayOption(label: String, selected: Boolean, modifier: Modifier, choose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.selectable(selected = selected, role = Role.RadioButton, onClick = choose),
        color = if (selected) colors.primary else colors.surface,
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center) {
            Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        }
    }
}
