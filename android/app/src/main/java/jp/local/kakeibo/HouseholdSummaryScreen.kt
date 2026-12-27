package jp.local.kakeibo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.navigation.MonthSelector
import jp.local.kakeibo.summary.HouseholdTotals
import jp.local.kakeibo.summary.SummaryCalculator
import jp.local.kakeibo.summary.SummaryPeriod
import jp.local.kakeibo.summary.householdAllTimeSummary
import jp.local.kakeibo.summary.toHouseholdTotals
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private enum class HouseholdSummaryMode(val label: String) {
    MONTH("月別"),
    ALL("全期間"),
}

@Composable
internal fun HouseholdSummaryScreen(
    expenses: List<ExpenseEntity>,
    selectedMonth: YearMonth,
    onMonthChange: (YearMonth) -> Unit,
    onOpenReport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var mode by rememberSaveable { mutableStateOf(HouseholdSummaryMode.MONTH) }
    val allTime = if (mode == HouseholdSummaryMode.ALL) remember(expenses) { householdAllTimeSummary(expenses) } else null
    val totals = allTime?.totals ?: remember(expenses, selectedMonth) {
        SummaryCalculator.calculate(SummaryPeriod.MONTH, selectedMonth.atDay(1), expenses).toHouseholdTotals()
    }
    val monthFormat = remember { DateTimeFormatter.ofPattern("yyyy年M月") }
    val colors = MaterialTheme.colorScheme

    Box(
        modifier = modifier.fillMaxSize().background(colors.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                TabRow(selectedTabIndex = mode.ordinal) {
                    HouseholdSummaryMode.entries.forEach { option ->
                        Tab(selected = mode == option, onClick = { mode = option }, text = { Text(option.label) })
                    }
                }
            }
            if (allTime == null) item { MonthSelector(selectedMonth, onMonthChange) }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = colors.primaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    HouseholdAmounts(
                        title = if (allTime == null) "${selectedMonth.format(monthFormat)}の合計" else "これまでの合計",
                        totals = totals,
                    )
                }
            }
            if (allTime == null) {
                item {
                    Button(onClick = onOpenReport, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.BarChart, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                        Text("レポートを見る")
                    }
                }
            } else {
                item { Text("月別の内訳", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                if (allTime.months.isEmpty()) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "集計対象となる収支はありません",
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
                items(allTime.months, key = { it.month.toString() }) { row ->
                    Card(
                        onClick = {
                            onMonthChange(row.month)
                            mode = HouseholdSummaryMode.MONTH
                        },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        HouseholdAmounts(row.month.format(monthFormat), row.totals)
                    }
                }
            }
        }
    }
}

@Composable
private fun HouseholdAmounts(title: String, totals: HouseholdTotals) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HouseholdMetric("収入", totals.totalIncome, colors.primary, Modifier.weight(1f), count = totals.incomeCount)
            HouseholdMetric("支出", totals.totalExpense, colors.error, Modifier.weight(1f), count = totals.expenseCount)
            HouseholdMetric(
                "差引",
                totals.balance,
                if (totals.balance < 0) colors.error else colors.primary,
                Modifier.weight(1f),
                signed = true,
            )
        }
    }
}

@Composable
private fun HouseholdMetric(
    label: String,
    amount: Long,
    color: Color,
    modifier: Modifier,
    count: Int? = null,
    signed: Boolean = false,
) {
    val amountText = "%,d円".format(amount)
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            if (signed && amount > 0) "+$amountText" else amountText,
            style = MaterialTheme.typography.bodyMedium,
            color = color,
            fontWeight = FontWeight.Bold,
        )
        if (count != null) {
            Text("${count}件", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
