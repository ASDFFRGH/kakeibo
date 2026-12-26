import assert from "node:assert/strict";
import test from "node:test";
import {
  gamblingMonthRange,
  combinedSummary,
  householdTotals,
  dailyTotals,
  ledgerForGameType,
  ledgerSummary,
  ledgerTotals,
  recordsByLedger,
  shiftGamblingMonth,
} from "./gambling-records.mjs";

test("calculates stake, payout, and derived balance", () => {
  assert.deepEqual(
    ledgerTotals([
      { stake_amount: 5000, payout_amount: 8000 },
      { stake_amount: 3000, payout_amount: 0 },
      { stake_amount: 0, payout_amount: 1200 },
    ]),
    { stake: 8000, payout: 9200, balance: 1200, count: 3 },
  );
});

const record = (
  uuid,
  date,
  game_type,
  stake_amount,
  payout_amount,
  deleted_at = null,
) =>
  Object.freeze({
    uuid,
    date,
    game_type,
    stake_amount,
    payout_amount,
    deleted_at,
  });

const records = [
  record("horse", "2026-03-02", "競馬", 1000, 0),
  record("win", "2026-03-02", "FX", 3000, 4000),
  record("loss", "2026-03-02", " ｆＸ　", 400, 0),
  record("payout", "2026-03-04", "Fx", 0, 200),
  record("horse2", "2026-03-04", "競馬", 500, 2000),
  record("pachinko", "2026-03-04", "パチンコ", 2000, 0),
  record("stock", "2026-02-28", "株", 100, 120),
  record("previous", "2026-02-28", "FX", 10, 20),
  record("old", "2026-03-04", "fx", 500, 0, "deleted"),
  record("old2", "2026-03-04", "競馬", 100, 0, "deleted"),
];

test("only exact FX variants are classified as FX without changing existing records", () => {
  for (const name of ["FX", "fx", " ＦＸ　", "ｆx", "Fｘ", "　fX "]) {
    assert.equal(ledgerForGameType(name), "fx");
  }
  for (const name of ["パチンコ", "競馬", "株", "FX関連", "F X", "その他"]) {
    assert.equal(ledgerForGameType(name), "gambling");
  }
  const { gambling, fx } = recordsByLedger(records);
  assert.deepEqual(
    gambling.map((r) => r.uuid),
    ["horse", "horse2", "pachinko", "stock"],
  );
  assert.deepEqual(
    fx.map((r) => r.uuid),
    ["win", "loss", "payout", "previous"],
  );
  assert.equal(fx[1], records[2]);
  assert.deepEqual(dailyTotals(fx).get("2026-03-02"), {
    stake: 3400,
    payout: 4000,
    balance: 600,
    count: 2,
  });
});

test("trash and restoration preserve the ledger and UUID", () => {
  const trash = recordsByLedger(records, { deleted: true });
  assert.deepEqual(trash, { gambling: [records[9]], fx: [records[8]] });
  const restored = { ...trash.fx[0], deleted_at: null };
  assert.deepEqual(recordsByLedger([restored]), {
    gambling: [],
    fx: [restored],
  });
});

test("monthly gambling groups only games in descending order of stake", () => {
  const { rows, totals } = ledgerSummary(records, "gambling", "2026-03");
  assert.deepEqual(rows, [
    { key: "パチンコ", stake: 2000, payout: 0, balance: -2000, count: 1 },
    { key: "競馬", stake: 1500, payout: 2000, balance: 500, count: 2 },
  ]);
  assert.deepEqual(totals, {
    stake: 3500,
    payout: 2000,
    balance: -1500,
    count: 3,
  });
});

test("monthly FX groups trades by date, excluding games and deleted records", () => {
  const { rows, totals } = ledgerSummary(records, "fx", "2026-03");
  assert.deepEqual(rows, [
    { key: "2026-03-04", stake: 0, payout: 200, balance: 200, count: 1 },
    { key: "2026-03-02", stake: 3400, payout: 4000, balance: 600, count: 2 },
  ]);
  assert.deepEqual(totals, {
    stake: 3400,
    payout: 4200,
    balance: 800,
    count: 3,
  });
  assert.equal(ledgerSummary([records[0]], "fx", null).hasRecords, false);
  assert.equal(ledgerSummary(records, "fx", "2026-01").totals.count, 0);
});

test("lifetime breakdowns are independent, newest month first", () => {
  assert.deepEqual(ledgerSummary(records, "gambling", null).rows, [
    { key: "2026-03", stake: 3500, payout: 2000, balance: -1500, count: 3 },
    { key: "2026-02", stake: 100, payout: 120, balance: 20, count: 1 },
  ]);
  assert.deepEqual(ledgerSummary(records, "fx", null).rows, [
    { key: "2026-03", stake: 3400, payout: 4200, balance: 800, count: 3 },
    { key: "2026-02", stake: 10, payout: 20, balance: 10, count: 1 },
  ]);
});

test("combined totals include each active record exactly once", () => {
  const household = { total_income: 10000, total_expense: 2000, balance: 8000 };
  assert.deepEqual(combinedSummary(household, records), {
    gambling: { stake: 3600, payout: 2120, balance: -1480, count: 4 },
    fx: { stake: 3410, payout: 4220, balance: 810, count: 4 },
    totalIncome: 16340,
    totalExpense: 9010,
    totalBalance: 7330,
  });
});

test("returns zero totals for an empty month", () => {
  assert.deepEqual(ledgerTotals([]), {
    stake: 0,
    payout: 0,
    balance: 0,
    count: 0,
  });
});

test("creates inclusive month ranges including leap years", () => {
  assert.deepEqual(gamblingMonthRange("2024-02"), {
    from: "2024-02-01",
    to: "2024-02-29",
  });
});

test("shifts months across year boundaries", () => {
  assert.equal(shiftGamblingMonth("2026-01", -1), "2025-12");
  assert.equal(shiftGamblingMonth("2026-12", 1), "2027-01");
});

test("all-time household totals include multiple years and exclude deleted expenses", () => {
  const household = householdTotals([
    { date: "2024-12-31", type: "income", amount: 5000 },
    { date: "2026-01-01", type: "expense", amount: 700 },
    { date: "2025-12-31", type: "expense", amount: 200, deleted_at: "deleted" },
  ]);
  assert.deepEqual(household, {
    total_income: 5000,
    total_expense: 700,
    balance: 4300,
  });
  assert.equal(
    combinedSummary(household, [
      { game_type: "FX", stake_amount: 100, payout_amount: 750 },
      { game_type: "競馬", stake_amount: 500, payout_amount: 0 },
    ]).totalBalance,
    4450,
  );
});
