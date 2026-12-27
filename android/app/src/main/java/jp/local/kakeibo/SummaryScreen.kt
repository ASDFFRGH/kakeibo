package jp.local.kakeibo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import jp.local.kakeibo.data.CategoryEntity
import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.TransactionType
import jp.local.kakeibo.category.categoryIcon
import jp.local.kakeibo.gambling.LedgerRecords
import jp.local.kakeibo.gambling.RecordLedger
import jp.local.kakeibo.summary.PeriodReport
import jp.local.kakeibo.summary.ReportDetail
import jp.local.kakeibo.summary.ReportGroup
import jp.local.kakeibo.summary.SummaryPeriod
import jp.local.kakeibo.summary.householdReport
import jp.local.kakeibo.summary.recordReport
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val REPORT_PAGER_PAGE_COUNT = 2_401
private const val REPORT_PAGER_INITIAL_PAGE = REPORT_PAGER_PAGE_COUNT / 2

@Composable
fun SummaryScreen(
    expenses: List<ExpenseEntity>,
    categories: List<CategoryEntity>,
    initialAnchorDate: LocalDate,
    onAnchorDateChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    categoryAnalysisOpen: Boolean = false,
) {
    var period by rememberSaveable { mutableStateOf(SummaryPeriod.MONTH) }
    var transactionType by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }
    val reportState = rememberSaveableStateHolder()
    if (categoryAnalysisOpen) {
        val reportMonth = YearMonth.from(initialAnchorDate)
        val currentMonth = YearMonth.now()
        val analysisEndMonth =
            when {
                period == SummaryPeriod.MONTH -> reportMonth
                reportMonth.year == currentMonth.year -> currentMonth
                else -> reportMonth.withMonth(12)
            }
        CategoryAnalysisScreen(
            expenses = expenses,
            categories = categories,
            initialEndMonth = analysisEndMonth,
            initialTransactionType = transactionType,
            modifier = modifier,
        )
    } else {
        reportState.SaveableStateProvider("report") {
            ReportContent(
                period = period,
                onPeriodChange = { period = it },
                transactionType = transactionType,
                onTransactionTypeChange = { transactionType = it },
                labels = ReportLabels.HOUSEHOLD,
                initialAnchorDate = initialAnchorDate,
                onAnchorDateChange = onAnchorDateChange,
                modifier = modifier,
            ) { date ->
                remember(expenses, categories, period, date, transactionType) {
                    householdReport(expenses, categories, period, date, transactionType)
                }
            }
        }
    }
}

@Composable
internal fun RecordReportScreen(
    ledgers: LedgerRecords,
    ledger: RecordLedger,
    initialAnchorDate: LocalDate,
    onAnchorDateChange: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    var period by rememberSaveable { mutableStateOf(SummaryPeriod.MONTH) }
    var transactionType by rememberSaveable { mutableStateOf(TransactionType.EXPENSE) }
    ReportContent(
        period = period,
        onPeriodChange = { period = it },
        transactionType = transactionType,
        onTransactionTypeChange = { transactionType = it },
        labels = ReportLabels.RECORD,
        initialAnchorDate = initialAnchorDate,
        onAnchorDateChange = onAnchorDateChange,
        modifier = modifier,
    ) { date ->
        remember(ledgers, ledger, period, date, transactionType) {
            recordReport(ledgers, ledger, period, date, transactionType)
        }
    }
}

internal enum class ReportLabels(val expense: String, val income: String) {
    HOUSEHOLD("支出", "収入"),
    RECORD("投資額", "回収額");

    fun label(type: String) = if (type == TransactionType.INCOME) income else expense
}

@Composable
private fun ReportContent(
    period: SummaryPeriod,
    onPeriodChange: (SummaryPeriod) -> Unit,
    transactionType: String,
    onTransactionTypeChange: (String) -> Unit,
    labels: ReportLabels,
    initialAnchorDate: LocalDate,
    onAnchorDateChange: (LocalDate) -> Unit,
    modifier: Modifier,
    reportFor: @Composable (LocalDate) -> PeriodReport,
) {
    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ReportControls(period, onPeriodChange, transactionType, onTransactionTypeChange, labels)
        key(period) {
            SummaryPeriodPager(
                period = period,
                transactionType = transactionType,
                labels = labels,
                initialAnchorDate = initialAnchorDate,
                onAnchorDateChange = onAnchorDateChange,
                modifier = Modifier.weight(1f),
                reportFor = reportFor,
            )
        }
    }
}

@Composable
private fun SummaryPeriodPager(
    period: SummaryPeriod,
    transactionType: String,
    labels: ReportLabels,
    initialAnchorDate: LocalDate,
    onAnchorDateChange: (LocalDate) -> Unit,
    modifier: Modifier,
    reportFor: @Composable (LocalDate) -> PeriodReport,
) {
    val baseDateText = rememberSaveable { initialAnchorDate.toString() }
    val baseDate = remember(baseDateText) { LocalDate.parse(baseDateText) }
    val pagerState =
        rememberPagerState(
            initialPage = REPORT_PAGER_INITIAL_PAGE,
            pageCount = { REPORT_PAGER_PAGE_COUNT },
        )
    val scope = rememberCoroutineScope()
    val label = labels.label(transactionType)

    LaunchedEffect(pagerState, period, baseDate) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                onAnchorDateChange(
                    period.shift(baseDate, (page - REPORT_PAGER_INITIAL_PAGE).toLong()),
                )
            }
    }

    HorizontalPager(
        state = pagerState,
        modifier = modifier.fillMaxWidth(),
        beyondViewportPageCount = 1,
    ) { page ->
        val anchorDate = period.shift(baseDate, (page - REPORT_PAGER_INITIAL_PAGE).toLong())
        val summary = reportFor(anchorDate)
        val breakdown = summary.breakdown
        val total = if (transactionType == TransactionType.INCOME) summary.totalIncome else summary.totalExpense
        var selectedKey by remember(transactionType) { mutableStateOf<String?>(null) }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 28.dp),
        ) {
            item {
                PeriodStrip(
                    period = period,
                    anchorDate = anchorDate,
                    onPrevious = {
                        if (page > 0) {
                            scope.launch { pagerState.animateScrollToPage(page - 1) }
                        }
                    },
                    onNext = {
                        if (page < REPORT_PAGER_PAGE_COUNT - 1) {
                            scope.launch { pagerState.animateScrollToPage(page + 1) }
                        }
                    },
                )
            }
            item {
                ReportOverview(
                    summary = summary,
                    transactionType = transactionType,
                    labels = labels,
                )
            }
            item {
                Text(
                    text = "${label}の内訳",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
            if (breakdown.isEmpty()) {
                item {
                    Text(
                        text = "この期間の${label}はありません",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
                    )
                }
            } else {
                items(breakdown, key = { it.key }) { item ->
                    BreakdownRow(
                        item = item,
                        total = total,
                        transactionType = transactionType,
                        onClick = { selectedKey = item.key },
                    )
                }
            }
        }

        selectedKey?.let { key ->
            breakdown.find { it.key == key }?.let { group ->
                CategoryRecordsSheet(
                    categoryName = group.name,
                    periodName = periodLabel(period, anchorDate),
                    transactionType = transactionType,
                    label = label,
                    records = remember(group) { group.details() },
                    onDismiss = { selectedKey = null },
                )
            }
        }
    }
}

@Composable
private fun PeriodStrip(
    period: SummaryPeriod,
    anchorDate: LocalDate,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    val dates = listOf(period.shift(anchorDate, -1), anchorDate, period.shift(anchorDate, 1))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(top = 8.dp),
    ) {
        dates.forEachIndexed { index, date ->
            val selected = index == 1
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = !selected) {
                        if (index == 0) onPrevious() else onNext()
                    }
                    .padding(top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = periodLabel(period, date),
                    color =
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                )
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        ),
                )
            }
        }
    }
}

@Composable
private fun ReportControls(
    period: SummaryPeriod,
    onPeriodChange: (SummaryPeriod) -> Unit,
    transactionType: String,
    onTransactionTypeChange: (String) -> Unit,
    labels: ReportLabels,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ReportSegmentedControl(
            selectedType = transactionType,
            onSelectedTypeChange = onTransactionTypeChange,
            labels = labels,
            modifier = Modifier.weight(1f),
        )
        FilterChip(
            selected = period == SummaryPeriod.YEAR,
            onClick = {
                onPeriodChange(
                    if (period == SummaryPeriod.MONTH) SummaryPeriod.YEAR else SummaryPeriod.MONTH,
                )
            },
            label = { Text(if (period == SummaryPeriod.MONTH) "月" else "年") },
        )
    }
}

@Composable
internal fun ReportSegmentedControl(
    selectedType: String,
    onSelectedTypeChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    labels: ReportLabels = ReportLabels.HOUSEHOLD,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.selectableGroup()) {
            listOf(TransactionType.EXPENSE to labels.expense, TransactionType.INCOME to labels.income).forEach { (type, label) ->
                val selected = selectedType == type
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Transparent
                            },
                        ).selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelectedTypeChange(type) },
                        )
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color =
                            if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReportOverview(
    summary: PeriodReport,
    transactionType: String,
    labels: ReportLabels,
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        val chartSize = if (maxWidth < 360.dp) 148.dp else 176.dp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DonutChart(
                items = summary.breakdown,
                label = labels.label(transactionType),
                size = chartSize,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SummaryMetric(labels.income, summary.totalIncome, ReportIncomeColor)
                SummaryMetric(labels.expense, summary.totalExpense, ReportExpenseColor)
                SummaryMetric(
                    "収支",
                    summary.balance,
                    if (summary.balance >= 0) ReportIncomeColor else ReportExpenseColor,
                )
            }
        }
    }
}

@Composable
private fun DonutChart(
    items: List<ReportGroup>,
    label: String,
    size: Dp,
) {
    val total = items.sumOf { it.amount }
    val segments = remember(items) { donutSegments(items) }
    val chartDescription =
        if (items.isEmpty()) {
            "${label}の内訳なし"
        } else {
            items.joinToString(
                prefix = "${label}の内訳。 ",
                separator = "、",
            ) { "${it.name} ${formatCurrency(it.amount)}" }
        }
    Box(
        modifier = Modifier.size(size).semantics { contentDescription = chartDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(14.dp)) {
            val strokeWidth = 30.dp.toPx()
            if (total == 0L) {
                drawArc(
                    color = ReportChartTrack,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(strokeWidth, cap = StrokeCap.Butt),
                )
            } else {
                var startAngle = -90f
                segments.forEach { segment ->
                    val sweep = segment.amount.toFloat() / total.toFloat() * 360f
                    drawArc(
                        color = segment.color,
                        startAngle = startAngle,
                        sweepAngle = (sweep - 1f).coerceAtLeast(0.5f),
                        useCenter = false,
                        style = Stroke(strokeWidth, cap = StrokeCap.Butt),
                    )
                    startAngle += sweep
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                compactCurrency(total),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun SummaryMetric(
    label: String,
    amount: Long,
    color: Color,
) {
    Column(horizontalAlignment = Alignment.End, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Text(
            formatCurrency(amount),
            color = color,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun BreakdownRow(
    item: ReportGroup,
    total: Long,
    transactionType: String,
    onClick: () -> Unit,
) {
    val percentage = if (total == 0L) 0 else (item.amount * 100 / total).toInt()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = "明細を表示",
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(48.dp).background(categoryColor(item.key), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = categoryIcon(item.name),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            Text(
                "$percentage% ・ ${item.count}件",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Text(
            text = reportSignedCurrency(item.amount, transactionType),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    HorizontalDivider(
        modifier = Modifier.padding(start = 82.dp, end = 20.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryRecordsSheet(
    categoryName: String,
    periodName: String,
    transactionType: String,
    label: String,
    records: List<ReportDetail>,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        contentWindowInsets = { WindowInsets.safeDrawing },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = categoryName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            IconButton(
                onClick = {
                    scope.launch {
                        sheetState.hide()
                        onDismiss()
                    }
                },
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "明細を閉じる")
            }
        }
        Text(
            text = "${periodName}の${label} ・ ${records.size}件",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            if (records.isEmpty()) {
                item {
                    Text(
                        text = "この期間の明細はありません",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                    )
                }
            } else {
                items(records, key = { it.uuid }) { record ->
                    CategoryRecordRow(record = record, transactionType = transactionType)
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryRecordRow(
    record: ReportDetail,
    transactionType: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = LocalDate.parse(record.date).format(ReportRecordDateFormatter),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = reportSignedCurrency(record.amount, transactionType),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        if (record.memo.isNotBlank()) {
            Text(
                text = record.memo,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun donutSegments(items: List<ReportGroup>): List<DonutSegment> {
    if (items.size <= 6) {
        return items.map { DonutSegment(it.name, it.amount, categoryColor(it.key)) }
    }
    val primary = items.take(5).map { DonutSegment(it.name, it.amount, categoryColor(it.key)) }
    val other = DonutSegment("その他", items.drop(5).sumOf { it.amount }, ReportOtherColor)
    return primary + other
}

private fun categoryColor(categoryUuid: String): Color {
    val index = ((categoryUuid.hashCode().toLong() and 0x7fffffff) % ReportPalette.size).toInt()
    return ReportPalette[index]
}

private fun periodLabel(
    period: SummaryPeriod,
    date: LocalDate,
): String =
    when (period) {
        SummaryPeriod.MONTH -> date.format(DateTimeFormatter.ofPattern("yyyy年M月"))
        SummaryPeriod.YEAR -> date.format(DateTimeFormatter.ofPattern("yyyy年"))
    }

private fun formatCurrency(amount: Long): String = "%,d円".format(amount)

private fun reportSignedCurrency(
    amount: Long,
    transactionType: String,
): String =
    when {
        amount == 0L -> formatCurrency(amount)
        transactionType == TransactionType.EXPENSE -> "-${formatCurrency(amount)}"
        else -> "+${formatCurrency(amount)}"
    }

private fun compactCurrency(amount: Long): String =
    when {
        amount >= 100_000_000 -> "%.1f億円".format(amount / 100_000_000.0)
        amount >= 10_000 -> "%.1f万円".format(amount / 10_000.0)
        else -> formatCurrency(amount)
    }

private data class DonutSegment(
    val name: String,
    val amount: Long,
    val color: Color,
)

private val ReportIncomeColor = Color(0xFF1976D2)
private val ReportExpenseColor = Color(0xFFE13D35)
private val ReportChartTrack = Color(0xFFE5E7EB)
private val ReportOtherColor = Color(0xFF8A94A6)
private val ReportRecordDateFormatter = DateTimeFormatter.ofPattern("M月d日")
private val ReportPalette =
    listOf(
        Color(0xFFF04438),
        Color(0xFFE91E63),
        Color(0xFFFFC928),
        Color(0xFF009F92),
        Color(0xFF159DE4),
        Color(0xFF673AB7),
        Color(0xFFB8D622),
        Color(0xFFEF6C00),
    )
