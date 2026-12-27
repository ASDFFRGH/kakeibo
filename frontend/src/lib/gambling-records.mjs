import { monthEnd } from "./calendar-date.mjs";
import { periodBounds, shiftAnchor } from "./summary-period.mjs";

export const ledgerLabels = { gambling: "ギャンブル", fx: "FX" };

// Classify the original game_type without rewriting existing records or sync data.
export function ledgerForGameType(gameType) {
  return /^[FfＦｆ][XxＸｘ]$/.test(gameType.trim()) ? "fx" : "gambling";
}

export function recordsByLedger(records, { deleted = false } = {}) {
  const ledgers = { gambling: [], fx: [] };
  for (const record of records) {
    if ((record.deleted_at != null) === deleted) {
      ledgers[ledgerForGameType(record.game_type)].push(record);
    }
  }
  return ledgers;
}

function emptyTotals() {
  return { stake: 0, payout: 0, balance: 0, count: 0 };
}

function addRecord(totals, record) {
  totals.stake += record.stake_amount;
  totals.payout += record.payout_amount;
  totals.balance += record.payout_amount - record.stake_amount;
  totals.count += 1;
  return totals;
}

export function ledgerTotals(records) {
  return records.reduce(addRecord, emptyTotals());
}

function totalsBy(records, keyFor) {
  const groups = new Map();
  for (const record of records) {
    const key = keyFor(record);
    groups.set(key, addRecord(groups.get(key) ?? emptyTotals(), record));
  }
  return groups;
}

export function dailyTotals(records) {
  return totalsBy(records, (record) => record.date);
}

// Match the household report's time buckets. A trade with both amounts is one record.
export function recordPeriodReport(records, ledger, period, anchor) {
  const { from, to } = periodBounds(anchor, period);
  const step = period === "year" ? "month" : "day";
  const buckets = new Map();
  for (let date = from; date <= to; date = shiftAnchor(date, step, 1)) {
    const key = step === "month" ? date.slice(0, 7) : date;
    const end = step === "month" ? monthEnd(key) : date;
    buckets.set(key, {
      key,
      from: date,
      to: end,
      expense_amount: 0,
      income_amount: 0,
      balance: 0,
      expense_count: 0,
      income_count: 0,
      record_count: 0,
    });
    if (end === to) break;
  }
  const report = {
    period,
    anchor_date: anchor,
    from,
    to,
    buckets: [...buckets.values()],
    total_expense: 0,
    total_income: 0,
    balance: 0,
    expense_count: 0,
    income_count: 0,
  };
  for (const record of recordsByLedger(records)[ledger]) {
    const key = step === "month" ? record.date.slice(0, 7) : record.date;
    const bucket = buckets.get(key);
    if (!bucket || record.date < bucket.from || record.date > bucket.to)
      continue;
    bucket.expense_amount += record.stake_amount;
    bucket.income_amount += record.payout_amount;
    bucket.balance = bucket.income_amount - bucket.expense_amount;
    bucket.record_count++;
    if (record.stake_amount > 0) bucket.expense_count++;
    if (record.payout_amount > 0) bucket.income_count++;
  }
  for (const bucket of report.buckets) {
    report.total_expense += bucket.expense_amount;
    report.total_income += bucket.income_amount;
    report.balance += bucket.balance;
    report.expense_count += bucket.expense_count;
    report.income_count += bucket.income_count;
  }
  return report;
}

export function ledgerSummary(records, ledger, month) {
  const active = recordsByLedger(records)[ledger];
  const selected = month
    ? active.filter((record) => record.date.startsWith(`${month}-`))
    : active;
  const byGame = month && ledger === "gambling";
  const groups = !month
    ? totalsBy(selected, (record) => record.date.slice(0, 7))
    : byGame
      ? totalsBy(selected, (record) => record.game_type.trim() || "未分類")
      : dailyTotals(selected);
  const rows = [...groups].map(([key, totals]) => ({ key, ...totals }));
  rows.sort((a, b) =>
    byGame
      ? b.stake - a.stake || a.key.localeCompare(b.key, "ja")
      : b.key.localeCompare(a.key),
  );
  return {
    hasRecords: active.length > 0,
    totals: ledgerTotals(selected),
    rows,
  };
}

export function householdTotals(expenses) {
  let income = 0;
  let expense = 0;
  for (const record of expenses) {
    if (record.deleted_at) continue;
    if (record.type === "income") income += record.amount;
    else expense += record.amount;
  }
  return {
    total_income: income,
    total_expense: expense,
    balance: income - expense,
  };
}

export function combinedSummary(
  household,
  records,
  included = { household: true, gambling: true, fx: true },
) {
  const ledgers = recordsByLedger(records);
  const gambling = ledgerTotals(ledgers.gambling);
  const fx = ledgerTotals(ledgers.fx);
  let totalIncome = included.household ? (household?.total_income ?? 0) : 0;
  let totalExpense = included.household ? (household?.total_expense ?? 0) : 0;
  let totalBalance = included.household ? (household?.balance ?? 0) : 0;
  const totals = { gambling, fx };
  for (const ledger of ["gambling", "fx"]) {
    if (!included[ledger]) continue;
    totalIncome += totals[ledger].payout;
    totalExpense += totals[ledger].stake;
    totalBalance += totals[ledger].balance;
  }
  return { gambling, fx, totalIncome, totalExpense, totalBalance };
}

export function gamblingMonthRange(month) {
  return { from: `${month}-01`, to: monthEnd(month) };
}

export function shiftGamblingMonth(month, amount) {
  const [year, monthNumber] = month.split("-").map(Number);
  const shifted = new Date(Date.UTC(year, monthNumber - 1 + amount, 1));
  return `${shifted.getUTCFullYear()}-${String(shifted.getUTCMonth() + 1).padStart(2, "0")}`;
}
