package jp.local.kakeibo

import android.app.Application
import android.app.DatePickerDialog
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import jp.local.kakeibo.budget.BudgetLimit
import jp.local.kakeibo.budget.BudgetPreview
import jp.local.kakeibo.budget.BudgetScreen
import jp.local.kakeibo.budget.CalendarBudgets
import jp.local.kakeibo.budget.budgetCheckedSave
import jp.local.kakeibo.budget.rememberMonthlyBudgets
import jp.local.kakeibo.category.orderedByExpenseFrequency
import jp.local.kakeibo.category.forTransactionType
import jp.local.kakeibo.category.categoryIcon
import jp.local.kakeibo.data.CategoryEntity
import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.TransactionType
import jp.local.kakeibo.expense.coerceDay
import jp.local.kakeibo.expense.dailyTotals
import jp.local.kakeibo.expense.monthlyExpenses
import jp.local.kakeibo.fixedcost.FixedCost
import jp.local.kakeibo.fixedcost.FixedCostReminder
import jp.local.kakeibo.fixedcost.FixedCostScreen
import jp.local.kakeibo.fixedcost.PaymentCandidate
import jp.local.kakeibo.navigation.HouseholdActions
import jp.local.kakeibo.navigation.KakeiboApp
import jp.local.kakeibo.navigation.CalendarLedger
import jp.local.kakeibo.navigation.LedgerMonthPage
import jp.local.kakeibo.navigation.LedgerMonthPager
import jp.local.kakeibo.navigation.LedgerPage
import jp.local.kakeibo.navigation.LedgerScaffold
import jp.local.kakeibo.navigation.LedgerStatusBar
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

data class UiState(
    val expenses: List<ExpenseEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val deletedExpenses: List<ExpenseEntity> = emptyList(),
    val deletedCategories: List<CategoryEntity> = emptyList(),
    val fixedCosts: List<FixedCost> = emptyList(),
    val budgets: List<BudgetLimit> = emptyList(),
)

class MainViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val kakeiboApp = app as KakeiboApplication
    private val fixedCosts = kakeiboApp.fixedCosts
    private val budgets = kakeiboApp.budgets
    private val repository = kakeiboApp.repository

    val state =
        combine(
            repository.expenses,
            repository.categories,
            repository.deletedExpenses,
            repository.deletedCategories,
            fixedCosts.costs,
        ) { expenses, categories, deletedExpenses, deletedCategories, costs ->
            UiState(
                expenses = expenses,
                fixedCosts = costs,
                categories = categories.orderedByExpenseFrequency(expenses),
                deletedExpenses = deletedExpenses,
                deletedCategories = deletedCategories,
            )
        }.combine(budgets.limits) { household, limits ->
            household.copy(budgets = limits)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    internal suspend fun saveBudget(categoryUuid: String, base: Long, month: YearMonth, overrideAmount: Long?) =
        budgets.save(categoryUuid, base, month, overrideAmount)

    internal suspend fun deleteBudget(categoryUuid: String) = budgets.delete(categoryUuid)

    internal suspend fun saveFixedCost(cost: FixedCost) = fixedCosts.save(cost)

    internal suspend fun deleteFixedCost(cost: FixedCost) = fixedCosts.delete(cost)

    internal suspend fun recordPayment(candidate: PaymentCandidate, date: LocalDate, amount: Long) =
        fixedCosts.record(candidate, date, amount)

    fun saveExpense(
        expense: ExpenseEntity?,
        date: LocalDate,
        amount: Long,
        type: String,
        categoryUuid: String,
        memo: String,
    ) = launch {
        repository.saveExpense(expense?.uuid, date, amount, type, categoryUuid, memo, expense?.createdAt)
    }

    fun deleteExpense(expense: ExpenseEntity) = launch { repository.deleteExpense(expense) }

    fun saveCategory(
        category: CategoryEntity?,
        name: String,
        type: String,
    ) = launch { repository.saveCategory(category, name, type) }

    fun deleteCategory(category: CategoryEntity) = launch { repository.deleteCategory(category) }

    fun restoreExpense(expense: ExpenseEntity) = launch { repository.restoreExpense(expense) }

    fun restoreCategory(category: CategoryEntity) = launch { repository.restoreCategory(category) }

    private fun launch(block: suspend () -> Unit) = viewModelScope.launch { block() }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent { KakeiboTheme { KakeiboApp() } }
    }
}

@Composable
fun KakeiboTheme(content: @Composable () -> Unit) {
    val colors = lightColorScheme(
        primary = Color(0xFF176B4D),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFCDEBDD),
        onPrimaryContainer = Color(0xFF073B2A),
        secondary = Color(0xFF815512),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFF8E8C8),
        onSecondaryContainer = Color(0xFF342504),
        tertiary = Color(0xFF5E5A8B),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFE6E3F4),
        onTertiaryContainer = Color(0xFF29264D),
        background = Color(0xFFF3F7F4),
        onBackground = Color(0xFF18201B),
        surface = Color.White,
        onSurface = Color(0xFF18201B),
        surfaceVariant = Color(0xFFE4ECE7),
        onSurfaceVariant = Color(0xFF46534B),
        outline = Color(0xFF738178),
        outlineVariant = Color(0xFFC7D2CB),
        error = Color(0xFFBA1A1A),
    )
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
fun KakeiboScreen(
    viewModel: MainViewModel = viewModel(),
    onFullscreenChange: (Boolean) -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    var editingExpense by remember { mutableStateOf<ExpenseEntity?>(null) }
    var expenseEditorOpen by remember { mutableStateOf(false) }
    var categoryEditorOpen by remember { mutableStateOf(false) }
    var fixedCostsOpen by rememberSaveable { mutableStateOf(false) }
    var budgetsOpen by rememberSaveable { mutableStateOf(false) }
    var budgetsExpanded by rememberSaveable { mutableStateOf(true) }
    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
    var deferred by remember { mutableStateOf(emptySet<String>()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        currentMonth = YearMonth.now()
        deferred = emptySet()
    }
    var page by rememberSaveable { mutableStateOf(LedgerPage.CALENDAR) }
    var reportOpenedFromSummary by rememberSaveable { mutableStateOf(false) }
    var initialExpenseDate by remember { mutableStateOf(LocalDate.now()) }
    var selectedMonthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var selectedDateText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var reportAnchorDateText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var expenseListScrolling by remember { mutableStateOf(false) }
    val selectedMonth = YearMonth.parse(selectedMonthText)
    val selectedDate = LocalDate.parse(selectedDateText)
    val changeMonth: (YearMonth) -> Unit = { month ->
        selectedMonthText = month.toString()
        selectedDateText = month.coerceDay(selectedDate.dayOfMonth).toString()
    }

    val fullscreen = expenseEditorOpen || editingExpense != null || categoryEditorOpen || fixedCostsOpen || budgetsOpen
    LaunchedEffect(fullscreen) { onFullscreenChange(fullscreen) }
    DisposableEffect(Unit) {
        onDispose { onFullscreenChange(false) }
    }

    LedgerStatusBar(page, fullscreen)

    if (budgetsOpen) {
        BudgetScreen(
            state = state,
            initialMonth = selectedMonth,
            onSave = viewModel::saveBudget,
            onDelete = viewModel::deleteBudget,
            onClose = { budgetsOpen = false },
        )
        return
    }

    if (fixedCostsOpen) {
        FixedCostScreen(
            state = state,
            onSave = viewModel::saveFixedCost,
            onDelete = viewModel::deleteFixedCost,
            onRecord = viewModel::recordPayment,
            currentMonth = currentMonth,
            onLater = { deferred = deferred + it },
            onOpenExpense = { expense ->
                fixedCostsOpen = false
                selectedMonthText = YearMonth.from(LocalDate.parse(expense.date)).toString()
                selectedDateText = expense.date
                editingExpense = expense
            },
            onTrash = {
                fixedCostsOpen = false
                page = LedgerPage.TRASH
            },
            onClose = { fixedCostsOpen = false },
        )
        return
    }

    if (expenseEditorOpen || editingExpense != null) {
        val closeEditor = {
            expenseEditorOpen = false
            editingExpense = null
        }
        BackHandler(onBack = closeEditor)
        ExpenseEditorPage(
            current = editingExpense,
            state = state,
            initialDate = initialExpenseDate,
            initialCategoryUuid = "",
            onClose = closeEditor,
            onSave = { expense, date, amount, type, categoryUuid, memo ->
                viewModel.saveExpense(expense, date, amount, type, categoryUuid, memo)
                closeEditor()
            },
            onDelete = { expense ->
                viewModel.deleteExpense(expense)
                closeEditor()
            },
        )
        return
    }

    if (categoryEditorOpen) {
        val closeEditor = { categoryEditorOpen = false }
        BackHandler(onBack = closeEditor)
        CategoryEditorPage(
            categories = state.categories,
            onClose = closeEditor,
            onSave = viewModel::saveCategory,
            onDelete = viewModel::deleteCategory,
        )
        return
    }

    val navigateTo: (LedgerPage) -> Unit = { destination ->
        if (destination == LedgerPage.REPORT && page != LedgerPage.CATEGORY_ANALYSIS) {
            reportAnchorDateText = selectedDateText
            reportOpenedFromSummary = page == LedgerPage.SUMMARY
        } else if (page == LedgerPage.REPORT && (destination == LedgerPage.CALENDAR || destination == LedgerPage.SUMMARY)) {
            selectedMonthText = YearMonth.from(LocalDate.parse(reportAnchorDateText)).toString()
            selectedDateText = reportAnchorDateText
        }
        page = destination
    }
    LedgerScaffold(
        title = stringResource(R.string.app_name),
        page = page,
        onNavigate = navigateTo,
        month = selectedMonth,
        onMonthChange = changeMonth,
        onAdd = {
            initialExpenseDate = selectedDate
            expenseEditorOpen = true
        },
        scrolling = expenseListScrolling,
        backPage = if (page == LedgerPage.REPORT && reportOpenedFromSummary) LedgerPage.SUMMARY else LedgerPage.CALENDAR,
        household = HouseholdActions(
            openFixedCosts = { fixedCostsOpen = true },
            openBudgets = { budgetsOpen = true },
            openCategories = { categoryEditorOpen = true },
        ),
        reminder = {
            FixedCostReminder(
                state = state,
                onRecord = viewModel::recordPayment,
                currentMonth = currentMonth,
                deferred = deferred,
                onLater = { deferred = deferred + it },
                onManage = { fixedCostsOpen = true },
                onTrash = { page = LedgerPage.TRASH },
            )
        },
    ) { modifier ->
        when (page) {
            LedgerPage.TRASH -> TrashScreen(
                state = state,
                modifier = modifier,
                onRestoreExpense = viewModel::restoreExpense,
                onRestoreCategory = viewModel::restoreCategory,
            )
            LedgerPage.REPORT, LedgerPage.CATEGORY_ANALYSIS -> SummaryScreen(
                expenses = state.expenses,
                categories = state.categories,
                initialAnchorDate = LocalDate.parse(reportAnchorDateText),
                onAnchorDateChange = { reportAnchorDateText = it.toString() },
                modifier = modifier,
                categoryAnalysisOpen = page == LedgerPage.CATEGORY_ANALYSIS,
            )
            LedgerPage.SUMMARY -> HouseholdSummaryScreen(
                expenses = state.expenses,
                selectedMonth = selectedMonth,
                onMonthChange = changeMonth,
                onOpenReport = { navigateTo(LedgerPage.REPORT) },
                modifier = modifier,
            )
            LedgerPage.GRAPH -> MonthlyGraphScreen(
                expenses = state.expenses,
                categories = state.categories,
                modifier = modifier,
            )
            LedgerPage.CALENDAR -> LedgerMonthPager(selectedMonth, selectedDate, changeMonth, modifier) { month, date, active ->
                val expenses = remember(state.expenses, month) { state.expenses.monthlyExpenses(month) }
                val totals = remember(expenses) { dailyTotals(expenses) }
                val selected = remember(expenses, date) { expenses.filter { it.date == date.toString() } }
                val budgets = rememberMonthlyBudgets(state, month)
                LedgerMonthPage(
                    month = month,
                    selectedDate = date,
                    ledger = CalendarLedger.HOUSEHOLD,
                    totals = totals,
                    onDateClick = { selectedDateText = it.toString() },
                    isActive = active,
                    onScrollStateChange = { expenseListScrolling = it },
                    monthHeader = if (budgets.isEmpty()) null else {
                        { CalendarBudgets(month, budgets, budgetsExpanded) { budgetsExpanded = !budgetsExpanded } }
                    },
                ) {
                    items(selected, key = { it.uuid }) { expense ->
                        ExpenseRow(
                            expense = expense,
                            categories = state.categories,
                            onEdit = { editingExpense = expense },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrashScreen(
    state: UiState,
    modifier: Modifier = Modifier,
    onRestoreExpense: (ExpenseEntity) -> Unit,
    onRestoreCategory: (CategoryEntity) -> Unit,
) {
    val allCategories = state.categories + state.deletedCategories

    LazyColumn(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp),
    ) {
        item {
            Text(
                "ゴミ箱",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
            )
            Text(
                "復元したデータは次回の同期でサーバーにも反映されます。",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 20.dp),
            )
        }
        if (state.deletedExpenses.isEmpty() && state.deletedCategories.isEmpty()) {
            item { Text("削除済みデータはありません", Modifier.padding(vertical = 24.dp)) }
        }
        if (state.deletedExpenses.isNotEmpty()) {
            item {
                Text("収支", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(state.deletedExpenses, key = { "expense-${it.uuid}" }) { expense ->
                ListItem(
                    headlineContent = { Text(expense.memo.ifBlank { transactionLabel(expense.type) }) },
                    supportingContent = {
                        val category = allCategories.find { it.uuid == expense.categoryUuid }
                        Text("${expense.date}  ${category?.name ?: "未分類"}")
                    },
                    trailingContent = {
                        IconButton(onClick = { onRestoreExpense(expense) }) {
                            Icon(Icons.Outlined.Restore, "収支を復元")
                        }
                    },
                )
                HorizontalDivider()
            }
        }
        if (state.deletedCategories.isNotEmpty()) {
            item {
                Text(
                    "カテゴリ",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 20.dp),
                )
            }
            items(state.deletedCategories, key = { "category-${it.uuid}" }) { category ->
                ListItem(
                    headlineContent = { Text(category.name) },
                    supportingContent = { Text("${transactionLabel(category.type)}カテゴリ") },
                    trailingContent = {
                        IconButton(onClick = { onRestoreCategory(category) }) {
                            Icon(Icons.Outlined.Restore, "カテゴリを復元")
                        }
                    },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ExpenseRow(
    expense: ExpenseEntity,
    categories: List<CategoryEntity>,
    onEdit: () -> Unit,
) {
    val categoryName = categories.find { it.uuid == expense.categoryUuid }?.name ?: "未分類"
    val amountLabel =
        "%s%,d円".format(
            if (expense.type == TransactionType.INCOME) "+" else "-",
            expense.amount,
        )
    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(
                    onClickLabel = "${categoryName}を編集",
                    onClick = onEdit,
                ),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = categoryPastelColor(expense.categoryUuid)),
        border =
            BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f),
            ),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = categoryIcon(categoryName),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(14.dp))
            Text(
                categoryName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                amountLabel,
                style = MaterialTheme.typography.titleLarge,
                color =
                    if (expense.type == TransactionType.INCOME) {
                        incomeColor()
                    } else {
                        expenseColor()
                    },
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpenseEditorPage(
    current: ExpenseEntity?,
    state: UiState,
    initialDate: LocalDate,
    initialCategoryUuid: String,
    onClose: () -> Unit,
    onSave: (ExpenseEntity?, LocalDate, Long, String, String, String) -> Unit,
    onDelete: (ExpenseEntity) -> Unit,
) {
    var date by remember { mutableStateOf(current?.date?.let(LocalDate::parse) ?: initialDate) }
    var amount by remember { mutableStateOf(current?.amount?.toString().orEmpty()) }
    var type by remember { mutableStateOf(current?.type ?: TransactionType.EXPENSE) }
    val categories = state.categories
    val availableCategories = categories.forTransactionType(type)
    var categoryUuid by remember {
        val initialType = current?.type ?: TransactionType.EXPENSE
        val categoriesForInitialType = categories.forTransactionType(initialType)
        mutableStateOf(
            current?.categoryUuid
                ?.takeIf { uuid -> categoriesForInitialType.any { it.uuid == uuid } }
                ?: initialCategoryUuid
                    .takeIf { uuid -> categoriesForInitialType.any { it.uuid == uuid } }
                ?: categoriesForInitialType.firstOrNull()?.uuid.orEmpty(),
        )
    }
    var memo by remember { mutableStateOf(current?.memo.orEmpty()) }
    val month = YearMonth.from(date)
    val budget = rememberMonthlyBudgets(state, month, current?.uuid)
        .find { type == TransactionType.EXPENSE && it.category.uuid == categoryUuid }
    val payment = amount.toLongOrNull()?.takeIf { it > 0 }
    val save = budgetCheckedSave(budget, payment) {
        if (payment != null) onSave(current, date, payment, type, categoryUuid, memo)
    }
    var categoryMenuOpen by remember { mutableStateOf(false) }
    var deleteConfirmationOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val amountFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(amountFocusRequester) {
        if (current == null) {
            amountFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (current == null) "収支を追加" else "収支を編集",
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Outlined.Close, "入力画面を閉じる")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedButton(
                onClick = {
                    DatePickerDialog(
                        context,
                        { _, year, month, day -> date = LocalDate.of(year, month + 1, day) },
                        date.year,
                        date.monthValue - 1,
                        date.dayOfMonth,
                    ).show()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.CalendarMonth, null)
                Spacer(Modifier.width(8.dp))
                Text(date.format(DateTimeFormatter.ofPattern("yyyy年M月d日")))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it.filter(Char::isDigit) },
                    label = { Text("金額") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f).focusRequester(amountFocusRequester),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = type == TransactionType.EXPENSE,
                        onClick = {
                            type = TransactionType.EXPENSE
                            categoryUuid = categories
                                .forTransactionType(TransactionType.EXPENSE)
                                .firstOrNull()
                                ?.uuid
                                .orEmpty()
                        },
                        label = { Text("支出") },
                    )
                    FilterChip(
                        selected = type == TransactionType.INCOME,
                        onClick = {
                            type = TransactionType.INCOME
                            categoryUuid = categories
                                .forTransactionType(TransactionType.INCOME)
                                .firstOrNull()
                                ?.uuid
                                .orEmpty()
                        },
                        label = { Text("収入") },
                    )
                }
            }
            ExposedDropdownMenuBox(
                expanded = categoryMenuOpen,
                onExpandedChange = { categoryMenuOpen = !categoryMenuOpen },
            ) {
                OutlinedTextField(
                    value = availableCategories.find { it.uuid == categoryUuid }?.name.orEmpty(),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("${transactionLabel(type)}カテゴリ") },
                    leadingIcon = {
                        availableCategories.find { it.uuid == categoryUuid }?.let { category ->
                            Icon(categoryIcon(category.name), contentDescription = null)
                        }
                    },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(categoryMenuOpen) },
                    modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                )
                ExposedDropdownMenu(
                    expanded = categoryMenuOpen,
                    onDismissRequest = { categoryMenuOpen = false },
                ) {
                    availableCategories.forEach { category ->
                        DropdownMenuItem(
                            text = { Text(category.name) },
                            leadingIcon = {
                                Icon(categoryIcon(category.name), contentDescription = null)
                            },
                            onClick = {
                                categoryUuid = category.uuid
                                categoryMenuOpen = false
                            },
                        )
                    }
                }
            }
            if (budget != null) {
                BudgetPreview(budget, month, payment, editing = current != null)
            }
            if (availableCategories.isEmpty()) {
                Text(
                    "${transactionLabel(type)}カテゴリを先に作成してください",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            OutlinedTextField(
                value = memo,
                onValueChange = { memo = it },
                label = { Text("メモ") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                enabled = payment != null && availableCategories.any { it.uuid == categoryUuid },
                onClick = save,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text("保存")
            }
            if (current != null) {
                OutlinedButton(
                    onClick = { deleteConfirmationOpen = true },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                ) {
                    Icon(Icons.Outlined.Delete, null)
                    Spacer(Modifier.width(8.dp))
                    Text("この収支を削除")
                }
            }
            Image(
                painter = painterResource(R.drawable.spicky_mascot),
                contentDescription = "スピッキー",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(220.dp),
            )
        }
    }
    if (deleteConfirmationOpen && current != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmationOpen = false },
            title = { Text("収支を削除") },
            text = { Text("この収支を削除しますか？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteConfirmationOpen = false
                        onDelete(current)
                    },
                    colors =
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                ) {
                    Text("削除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmationOpen = false }) {
                    Text("キャンセル")
                }
            },
        )
    }
}

@Composable
private fun incomeColor(): Color = Color(0xFF176B4D)

@Composable
private fun expenseColor(): Color = MaterialTheme.colorScheme.error

private val categoryPastelPalette =
    listOf(
        Color(0xFFE7F4EC),
        Color(0xFFFFF3D6),
        Color(0xFFF0EBFA),
        Color(0xFFE7F1FA),
        Color(0xFFFAE9E7),
        Color(0xFFE3F4F2),
        Color(0xFFF6EBDD),
        Color(0xFFECEEF8),
    )

private fun categoryPastelColor(uuid: String): Color =
    categoryPastelPalette[Math.floorMod(uuid.hashCode(), categoryPastelPalette.size)]

private fun transactionLabel(type: String): String =
    if (type == TransactionType.INCOME) "収入" else "支出"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun CategoryEditorPage(
    categories: List<CategoryEntity>,
    onClose: () -> Unit,
    onSave: (CategoryEntity?, String, String) -> Unit,
    onDelete: (CategoryEntity) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(TransactionType.EXPENSE) }
    var editingCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var categoryPendingDeletion by remember { mutableStateOf<CategoryEntity?>(null) }
    val visibleCategories = categories.forTransactionType(type)

    fun clearEditing() {
        name = ""
        editingCategory = null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("カテゴリ管理", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Outlined.Close, "カテゴリ管理を閉じる")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = type == TransactionType.EXPENSE,
                    enabled = editingCategory == null,
                    onClick = {
                        type = TransactionType.EXPENSE
                        clearEditing()
                    },
                    label = { Text("支出") },
                )
                FilterChip(
                    selected = type == TransactionType.INCOME,
                    enabled = editingCategory == null,
                    onClick = {
                        type = TransactionType.INCOME
                        clearEditing()
                    },
                    label = { Text("収入") },
                )
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(if (editingCategory == null) "新しいカテゴリ名" else "カテゴリ名を編集") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(editingCategory, name.trim(), type)
                    clearEditing()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Icon(
                    if (editingCategory == null) Icons.Outlined.Add else Icons.Outlined.Check,
                    null,
                )
                Spacer(Modifier.width(8.dp))
                Text(if (editingCategory == null) "カテゴリを追加" else "変更を保存")
            }
            if (editingCategory != null) {
                OutlinedButton(
                    onClick = ::clearEditing,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("編集をキャンセル")
                }
            }
            Text(
                "${transactionLabel(type)}カテゴリ",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            if (visibleCategories.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Text(
                        "${transactionLabel(type)}カテゴリはまだありません",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                    items(visibleCategories, key = { it.uuid }) { category ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .combinedClickable(
                                    onClick = {},
                                    onLongClickLabel = "${category.name}を削除",
                                    onLongClick = { categoryPendingDeletion = category },
                                ),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            ListItem(
                                headlineContent = { Text(category.name) },
                                leadingContent = {
                                    Icon(
                                        categoryIcon(category.name),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                supportingContent = {
                                    Text(
                                        if (editingCategory?.uuid == category.uuid) {
                                            "${transactionLabel(category.type)}カテゴリ・編集中"
                                        } else {
                                            "${transactionLabel(category.type)}カテゴリ"
                                        },
                                        color = if (editingCategory?.uuid == category.uuid) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                },
                                trailingContent = {
                                    Row {
                                        IconButton(
                                            onClick = {
                                                editingCategory = category
                                                name = category.name
                                                type = category.type
                                            },
                                        ) {
                                            Icon(Icons.Outlined.Edit, "${category.name}を編集")
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    categoryPendingDeletion?.let { category ->
        AlertDialog(
            onDismissRequest = { categoryPendingDeletion = null },
            title = { Text("カテゴリの削除") },
            text = { Text("「${category.name}」を削除しますか？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(category)
                        if (editingCategory?.uuid == category.uuid) {
                            clearEditing()
                        }
                        categoryPendingDeletion = null
                    },
                ) {
                    Text("Yes")
                }
            },
            dismissButton = {
                TextButton(onClick = { categoryPendingDeletion = null }) {
                    Text("No")
                }
            },
        )
    }
}
