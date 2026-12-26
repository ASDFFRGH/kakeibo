import { monthEnd } from "./calendar-date.mjs";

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

export function combinedSummary(household, records) {
  const ledgers = recordsByLedger(records);
  const gambling = ledgerTotals(ledgers.gambling);
  const fx = ledgerTotals(ledgers.fx);
  return {
    gambling,
    fx,
    totalIncome: (household?.total_income ?? 0) + gambling.payout + fx.payout,
    totalExpense: (household?.total_expense ?? 0) + gambling.stake + fx.stake,
    totalBalance: (household?.balance ?? 0) + gambling.balance + fx.balance,
  };
}

export function gamblingMonthRange(month) {
  return { from: `${month}-01`, to: monthEnd(month) };
}

export function shiftGamblingMonth(month, amount) {
  const [year, monthNumber] = month.split("-").map(Number);
  const shifted = new Date(Date.UTC(year, monthNumber - 1 + amount, 1));
  return `${shifted.getUTCFullYear()}-${String(shifted.getUTCMonth() + 1).padStart(2, "0")}`;
}
