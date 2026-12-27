function emptyTotals() {
  return {
    total_income: 0,
    total_expense: 0,
    balance: 0,
    income_count: 0,
    expense_count: 0,
  };
}

function addExpense(totals, expense) {
  if (expense.type === "income") {
    totals.total_income += expense.amount;
    totals.income_count += 1;
  } else {
    totals.total_expense += expense.amount;
    totals.expense_count += 1;
  }
  totals.balance = totals.total_income - totals.total_expense;
}

export function householdSummary(expenses) {
  const totals = emptyTotals();
  const groups = new Map();
  for (const expense of expenses) {
    if (expense.deleted_at != null) continue;
    const month = expense.date.slice(0, 7);
    const monthTotals = groups.get(month) ?? emptyTotals();
    addExpense(monthTotals, expense);
    groups.set(month, monthTotals);
    addExpense(totals, expense);
  }
  const rows = [...groups].map(([key, totals]) => ({ key, ...totals }));
  rows.sort((a, b) => b.key.localeCompare(a.key));
  return { totals, rows };
}
