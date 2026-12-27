package jp.local.kakeibo

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.GamblingRecordEntity
import jp.local.kakeibo.summary.CombinedSummaryCalculator
import jp.local.kakeibo.summary.CombinedSummaryResult
import jp.local.kakeibo.summary.CombinedTotals
import jp.local.kakeibo.summary.CombinedPeriod
import jp.local.kakeibo.summary.SummaryLedger
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class CombinedSummaryUiState(
    val expenses: List<ExpenseEntity> = emptyList(),
    val gamblingRecords: List<GamblingRecordEntity> = emptyList(),
)

class CombinedSummaryViewModel(app: Application) : AndroidViewModel(app) {
    private val kakeiboApp = app as KakeiboApplication

    val state = combine(
        kakeiboApp.repository.expenses,
        kakeiboApp.gamblingRepository.records,
    ) { expenses, gamblingRecords ->
        CombinedSummaryUiState(expenses, gamblingRecords)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CombinedSummaryUiState())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CombinedSummaryRoute(viewModel: CombinedSummaryViewModel = viewModel()) {
    val state by viewModel.state.collectAsState()
    var periodName by rememberSaveable { mutableStateOf(CombinedPeriod.MONTH.name) }
    var anchorDateText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val period = CombinedPeriod.valueOf(periodName)
    val anchorDate = LocalDate.parse(anchorDateText)
    val summary = remember(period, anchorDate, state) {
        CombinedSummaryCalculator.calculate(
            period = period,
            anchorDate = anchorDate,
            expenses = state.expenses,
            gamblingRecords = state.gamblingRecords,
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("全体サマリー", fontWeight = FontWeight.Bold) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        },
    ) { padding ->
        CombinedSummaryContent(
            summary = summary,
            period = period,
            anchorDate = anchorDate,
            onPeriodChange = { periodName = it.name },
            onAnchorDateChange = { anchorDateText = it.toString() },
            modifier = Modifier.padding(padding),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CombinedSummaryContent(
    summary: CombinedSummaryResult,
    period: CombinedPeriod,
    anchorDate: LocalDate,
    onPeriodChange: (CombinedPeriod) -> Unit,
    onAnchorDateChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    var included by rememberSaveable { mutableStateOf(SummaryLedger.entries.toSet()) }
    LazyColumn(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CombinedPeriod.entries.forEach { option ->
                        FilterChip(
                            selected = option == period,
                            onClick = { onPeriodChange(option) },
                            label = { Text(option.displayName) },
                        )
                    }
                }
                if (period != CombinedPeriod.ALL) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { onAnchorDateChange(period.shift(anchorDate, -1)) }) {
                            Icon(Icons.Outlined.ChevronLeft, contentDescription = "前の期間")
                        }
                        Text(
                            if (period == CombinedPeriod.MONTH) {
                                anchorDate.format(DateTimeFormatter.ofPattern("yyyy年M月"))
                            } else {
                                anchorDate.format(DateTimeFormatter.ofPattern("yyyy年"))
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        IconButton(onClick = { onAnchorDateChange(period.shift(anchorDate, 1)) }) {
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "次の期間")
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                Text("合計に含める", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    SummaryLedger.entries.forEach { ledger ->
                        val checked = ledger in included
                        Row(
                            modifier = Modifier
                                .toggleable(
                                    value = checked,
                                    role = Role.Checkbox,
                                    onValueChange = { selected ->
                                        included = if (selected) included + ledger else included - ledger
                                    },
                                )
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Text(ledger.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                SummaryTotalsCard(
                    title = if (included.isEmpty()) "合計（選択なし）" else "合計",
                    totals = summary.totalsFor(included),
                    emphasized = true,
                )
            }
        }
        item {
            Text(
                "内訳",
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        SummaryLedger.entries.forEach { ledger ->
            item {
                val household = ledger == SummaryLedger.HOUSEHOLD
                SummaryTotalsCard(
                    title = if (household && period == CombinedPeriod.ALL) "家計簿（全期間）" else ledger.label,
                    totals = summary[ledger],
                    incomeLabel = if (household) "収入" else "回収",
                    expenseLabel = if (household) "支出" else "投資",
                    excluded = ledger !in included,
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                )
            }
        }
        item {
            Text(
                "ギャンブル・FXを選ぶと、回収額を収入、投資額を支出に加えます。",
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun SummaryTotalsCard(
    title: String,
    totals: CombinedTotals,
    modifier: Modifier = Modifier,
    incomeLabel: String = "収入",
    expenseLabel: String = "支出",
    emphasized: Boolean = false,
    excluded: Boolean = false,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (emphasized) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (excluded) {
                    Text(
                        "合計対象外",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            MetricRow(incomeLabel, totals.totalIncome, MaterialTheme.colorScheme.primary)
            MetricRow(expenseLabel, totals.totalExpense, MaterialTheme.colorScheme.error)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MetricRow(
                "収支",
                totals.balance,
                if (totals.balance >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                signed = true,
                emphasized = true,
            )
        }
    }
}

@Composable
private fun MetricRow(
    label: String,
    amount: Long,
    color: Color,
    signed: Boolean = false,
    emphasized: Boolean = false,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp).weight(1f))
        Text(
            text = if (signed && amount > 0) "+%,d円".format(amount) else "%,d円".format(amount),
            color = color,
            style = if (emphasized) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}
