package jp.local.kakeibo.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import jp.local.kakeibo.expense.DayTotals
import jp.local.kakeibo.expense.calendarDates
import jp.local.kakeibo.expense.coerceDay
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private const val MONTH_PAGER_PAGE_COUNT = 2_401
private const val MONTH_PAGER_INITIAL_PAGE = MONTH_PAGER_PAGE_COUNT / 2

internal enum class CalendarLedger(val background: Color) {
    HOUSEHOLD(Color(0xFFECF8F0)),
    GAMBLING(Color(0xFFFFF0DC)),
    FX(Color(0xFFE1EFFF)),
}

@Composable
internal fun MonthSelector(
    selectedMonth: YearMonth,
    onMonthChange: (YearMonth) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onMonthChange(selectedMonth.minusMonths(1)) }) {
            Icon(Icons.Outlined.ChevronLeft, "前月")
        }
        BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            val showCalendarIcon = maxWidth >= 136.dp
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showCalendarIcon) {
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    selectedMonth.format(DateTimeFormatter.ofPattern("yyyy年M月")),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        IconButton(onClick = { onMonthChange(selectedMonth.plusMonths(1)) }) {
            Icon(Icons.Outlined.ChevronRight, "翌月")
        }
    }
}

@Composable
internal fun LedgerMonthPager(
    selectedMonth: YearMonth,
    selectedDate: LocalDate,
    onMonthChange: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (YearMonth, LocalDate, Boolean) -> Unit,
) {
    val pagerAnchorMonth = YearMonth.parse(rememberSaveable { selectedMonth.toString() })
    val currentOnMonthChange by rememberUpdatedState(onMonthChange)
    val pagerState =
        rememberPagerState(
            initialPage = MONTH_PAGER_INITIAL_PAGE,
            pageCount = { MONTH_PAGER_PAGE_COUNT },
        )

    LaunchedEffect(pagerState, pagerAnchorMonth) {
        snapshotFlow { pagerState.settledPage }
            .collect { page ->
                val pageMonth =
                    pagerAnchorMonth.plusMonths((page - MONTH_PAGER_INITIAL_PAGE).toLong())
                currentOnMonthChange(pageMonth)
            }
    }
    LaunchedEffect(selectedMonth, pagerAnchorMonth) {
        val monthOffset = ChronoUnit.MONTHS.between(pagerAnchorMonth, selectedMonth)
        val targetPage = MONTH_PAGER_INITIAL_PAGE.toLong() + monthOffset
        if (
            targetPage in 0 until MONTH_PAGER_PAGE_COUNT.toLong() &&
            pagerState.currentPage != targetPage.toInt()
        ) {
            pagerState.animateScrollToPage(targetPage.toInt())
        }
    }

    HorizontalPager(state = pagerState, modifier = modifier.fillMaxSize()) { page ->
        val month = pagerAnchorMonth.plusMonths((page - MONTH_PAGER_INITIAL_PAGE).toLong())
        content(month, month.coerceDay(selectedDate.dayOfMonth), page == pagerState.settledPage)
    }
}

@Composable
internal fun LedgerMonthPage(
    month: YearMonth,
    selectedDate: LocalDate,
    ledger: CalendarLedger,
    totals: Map<LocalDate, DayTotals>,
    onDateClick: (LocalDate) -> Unit,
    isActive: Boolean,
    onScrollStateChange: (Boolean) -> Unit,
    monthHeader: (@Composable () -> Unit)? = null,
    rows: LazyListScope.() -> Unit,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(listState, isActive, selectedDate !in totals) {
        if (!isActive) return@LaunchedEffect
        if (selectedDate !in totals) {
            onScrollStateChange(false)
            return@LaunchedEffect
        }
        snapshotFlow { listState.isScrollInProgress }
            .collect(onScrollStateChange)
    }

    MonthColumn(monthHeader) { dayHeight ->
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = ledger.background,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            MonthlyBalance(ledger, totals)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            MonthCalendar(
                month = month,
                selectedDate = selectedDate,
                totals = totals,
                onDateClick = onDateClick,
                dayHeight = dayHeight,
            )
        }
        Text(
            selectedDate.format(DateTimeFormatter.ofPattern("M月d日（E）", Locale.JAPANESE)),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
        if (selectedDate !in totals) {
            Card(
                modifier = Modifier.fillMaxWidth().weight(1f).padding(12.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Text(
                        "この日の収支はありません\n収支を追加ボタンから登録できます",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = rows,
            )
        }
    }
}

@Composable
private fun MonthColumn(
    monthHeader: (@Composable () -> Unit)?,
    content: @Composable ColumnScope.(Dp) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Keep the day list bounded even when the optional header expands beyond the screen.
        val available = if (monthHeader == null) maxHeight else maxHeight - 48.dp
        val dayHeight = ((available - 240.dp) / 6).coerceIn(48.dp, 64.dp)
        if (monthHeader == null && available >= 620.dp) {
            Column(Modifier.fillMaxSize()) { content(dayHeight) }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                monthHeader?.invoke()
                Column(Modifier.fillMaxWidth().height(available.coerceAtLeast(620.dp))) { content(dayHeight) }
            }
        }
    }
}

@Composable
private fun MonthCalendar(
    month: YearMonth,
    selectedDate: LocalDate,
    totals: Map<LocalDate, DayTotals>,
    onDateClick: (LocalDate) -> Unit,
    dayHeight: Dp,
) {
    val (weeks, emptyWeekCount) = remember(month) {
        val calendarWeeks = calendarDates(month).chunked(7)
        val visibleWeeks = calendarWeeks.dropLastWhile { week -> week.all { it == null } }
        visibleWeeks to (calendarWeeks.size - visibleWeeks.size)
    }
    val weekDays = listOf("日", "月", "火", "水", "木", "金", "土")
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        // Reserve the unused weeks above the grid so the daily details keep their position.
        if (emptyWeekCount > 0) {
            Spacer(Modifier.height(dayHeight * emptyWeekCount))
        }
        Row(Modifier.fillMaxWidth()) {
            weekDays.forEachIndexed { index, label ->
                Text(
                    label,
                    textAlign = TextAlign.Center,
                    color = when (index) {
                        0 -> MaterialTheme.colorScheme.error
                        6 -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                )
            }
        }
        weeks.forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    if (date == null) {
                        Spacer(Modifier.weight(1f).height(dayHeight))
                    } else {
                        val dayTotal = totals[date]
                        val isSelected = date == selectedDate
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = dayHeight)
                                .padding(1.dp)
                                .then(
                                    if (isSelected) {
                                        val shape = RoundedCornerShape(8.dp)
                                        Modifier.background(MaterialTheme.colorScheme.primaryContainer, shape)
                                            .border(1.dp, MaterialTheme.colorScheme.primary, shape)
                                    } else Modifier,
                                )
                                .semantics { selected = isSelected }
                                .clickable { onDateClick(date) }
                                .padding(horizontal = 3.dp, vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                date.dayOfMonth.toString(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            )
                            dayTotal?.expense?.takeIf { it > 0 }?.let {
                                CalendarAmountText("-¥%,d".format(it), MaterialTheme.colorScheme.error)
                            }
                            dayTotal?.income?.takeIf { it > 0 }?.let {
                                CalendarAmountText("+¥%,d".format(it), MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarAmountText(
    text: String,
    color: Color,
) {
    val textMeasurer = rememberTextMeasurer()
    val baseStyle = MaterialTheme.typography.labelSmall

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availableWidth = constraints.maxWidth
        val fittedFontSize = remember(text, availableWidth, baseStyle) {
            val preferredSize = baseStyle.fontSize.value
            val measuredWidth =
                textMeasurer.measure(
                    text = text,
                    style = baseStyle,
                    maxLines = 1,
                    softWrap = false,
                ).size.width

            if (availableWidth <= 0 || measuredWidth <= availableWidth) {
                baseStyle.fontSize
            } else {
                (preferredSize * availableWidth / measuredWidth * 0.98f).sp
            }
        }

        Text(
            text = text,
            color = color,
            style = baseStyle.copy(fontSize = fittedFontSize),
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun MonthlyBalance(ledger: CalendarLedger, totals: Map<LocalDate, DayTotals>) {
    val income = totals.values.sumOf { it.income }
    val expense = totals.values.sumOf { it.expense }
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.secondaryContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceAround,
    ) {
        if (ledger == CalendarLedger.HOUSEHOLD) {
            BalanceItem("収入", income, colors.primary)
            BalanceItem("支出", expense, colors.error)
        } else {
            BalanceItem("投資", expense, colors.error)
            BalanceItem("回収", income, colors.primary)
        }
        BalanceItem("収支", income - expense, if (income >= expense) colors.primary else colors.error)
    }
}

@Composable
private fun BalanceItem(label: String, amount: Long, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("¥%,d".format(amount), color = color, fontWeight = FontWeight.Bold)
    }
}
