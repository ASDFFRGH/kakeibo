import assert from "node:assert/strict";
import test from "node:test";
import { householdSummary } from "./household-summary.mjs";

test("groups active household entries by month, newest first", () => {
  const { totals, rows } = householdSummary([
    { date: "2026-02-01", amount: 1000, type: "income", deleted_at: null },
    { date: "2026-03-02", amount: 400, type: "expense", deleted_at: null },
    { date: "2026-03-03", amount: 600, type: "income", deleted_at: null },
    { date: "2026-04-01", amount: 900, type: "expense", deleted_at: "deleted" },
  ]);
  assert.deepEqual(totals, {
    total_income: 1600,
    total_expense: 400,
    balance: 1200,
    income_count: 2,
    expense_count: 1,
  });
  assert.deepEqual(rows, [
    {
      key: "2026-03",
      total_income: 600,
      total_expense: 400,
      balance: 200,
      income_count: 1,
      expense_count: 1,
    },
    {
      key: "2026-02",
      total_income: 1000,
      total_expense: 0,
      balance: 1000,
      income_count: 1,
      expense_count: 0,
    },
  ]);
});
