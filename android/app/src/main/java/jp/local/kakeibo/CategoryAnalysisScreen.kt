package jp.local.kakeibo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import jp.local.kakeibo.category.categoryIcon
import jp.local.kakeibo.data.CategoryEntity
import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.summary.MonthlyCategoryStatistics
import jp.local.kakeibo.summary.SummaryCalculator
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val analysisWindowSizes = listOf(3, 6, 12)
private val analysisMonthFormatter = DateTimeFormatter.ofPattern("yyyy年M月")

@Composable
internal fun CategoryAnalysisScreen(
    expenses: List<ExpenseEntity>,
    categories: List<CategoryEntity>,
    initialEndMonth: YearMonth,
    initialTransactionType: String,
    modifier: Modifier = Modifier,
) {
    var endMonthText by rememberSaveable { mutableStateOf(initialEndMonth.toString()) }
    var monthCount by rememberSaveable { mutableIntStateOf(12) }
    var transactionType by rememberSaveable { mutableStateOf(initialTransactionType) }
    val endMonth = YearMonth.parse(endMonthText)
    val analysis =
        remember(endMonth, monthCount, expenses, transactionType) {
            SummaryCalculator.monthlyCategoryAnalysis(endMonth, monthCount, expenses, transactionType)
        }
    val categoryNames = remember(categories) { categories.associate { it.uuid to it.name } }
    val amountFormat = remember {
        NumberFormat.getNumberInstance(Locale.JAPAN).apply {
            maximumFractionDigits = 1
            roundingMode = RoundingMode.HALF_UP
        }
    }
    val contentWidth = Modifier.widthIn(max = 760.dp).fillMaxWidth()

    LazyColumn(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            CategoryAnalysisFilters(
                monthCount = monthCount,
                firstMonth = analysis.firstMonth,
                lastMonth = analysis.lastMonth,
                transactionType = transactionType,
                onMonthCountChange = { monthCount = it },
                onEndMonthChange = { endMonthText = it.toString() },
                onTransactionTypeChange = { transactionType = it },
                modifier = contentWidth,
            )
        }
        if (analysis.categories.isEmpty()) {
            item {
                Text(
                    text = "この期間の記録はありません",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = contentWidth.padding(vertical = 28.dp),
                )
            }
        }
        items(analysis.categories, key = { it.categoryUuid }) { category ->
            MonthlyStatisticsCard(
                name = categoryNames[category.categoryUuid] ?: "不明なカテゴリ",
                statistics = category,
                monthCount = monthCount,
                amountFormat = amountFormat,
                modifier = contentWidth,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryAnalysisFilters(
    monthCount: Int,
    firstMonth: YearMonth,
    lastMonth: YearMonth,
    transactionType: String,
    onMonthCountChange: (Int) -> Unit,
    onEndMonthChange: (YearMonth) -> Unit,
    onTransactionTypeChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ReportSegmentedControl(
            selectedType = transactionType,
            onSelectedTypeChange = onTransactionTypeChange,
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            analysisWindowSizes.forEach { count ->
                FilterChip(
                    selected = monthCount == count,
                    onClick = { onMonthCountChange(count) },
                    label = { Text("${count}か月") },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { onEndMonthChange(lastMonth.minusMonths(1)) }) {
                Icon(Icons.Outlined.ChevronLeft, contentDescription = "分析期間を1か月前にずらす")
            }
            Text(
                text = "${firstMonth.format(analysisMonthFormatter)}〜${lastMonth.format(analysisMonthFormatter)}",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            IconButton(onClick = { onEndMonthChange(lastMonth.plusMonths(1)) }) {
                Icon(Icons.Outlined.ChevronRight, contentDescription = "分析期間を1か月後にずらす")
            }
        }
        Text(
            text = "月ごとの合計を集計します。記録のない月は0円として扱います。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MonthlyStatisticsCard(
    name: String,
    statistics: MonthlyCategoryStatistics,
    monthCount: Int,
    amountFormat: NumberFormat,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(categoryIcon(name), null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = "${statistics.monthsWithRecords}/${monthCount}か月に記録",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AnalysisStatistic(
                    "月平均",
                    "${amountFormat.format(statistics.average)}円",
                    Modifier.weight(1f),
                    emphasized = true,
                )
                AnalysisStatistic(
                    "中央値",
                    "${amountFormat.format(statistics.median)}円",
                    Modifier.weight(1f),
                    emphasized = true,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AnalysisStatistic("最小", "${amountFormat.format(statistics.minimum)}円", Modifier.weight(1f))
                AnalysisStatistic("最大", "${amountFormat.format(statistics.maximum)}円", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun AnalysisStatistic(
    label: String,
    amount: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = amount,
            style = if (emphasized) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium,
        )
    }
}
