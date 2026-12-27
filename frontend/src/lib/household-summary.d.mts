export type HouseholdTotals = {
  total_income: number;
  total_expense: number;
  balance: number;
  income_count: number;
  expense_count: number;
};

export type HouseholdSummary = {
  totals: HouseholdTotals;
  rows: Array<HouseholdTotals & { key: string }>;
};

export function householdSummary(
  expenses: Array<{
    date: string;
    amount: number;
    type: "income" | "expense";
    deleted_at: string | null;
  }>,
): HouseholdSummary;
