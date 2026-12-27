import type { Expense, Summary, SummaryBucket, SummaryPeriod } from "./api";

export type RecordLedger = "gambling" | "fx";

export const ledgerLabels: Record<RecordLedger, string>;
export function ledgerForGameType(gameType: string): RecordLedger;

export type GamblingAmounts = {
  stake_amount: number;
  payout_amount: number;
};

export type GamblingRecordForSummary = GamblingAmounts & {
  date: string;
  game_type: string;
  deleted_at?: string | null;
};

export type GamblingTotals = {
  stake: number;
  payout: number;
  balance: number;
  count: number;
};

export function recordsByLedger<T extends GamblingRecordForSummary>(
  records: T[],
  options?: { deleted?: boolean },
): Record<RecordLedger, T[]>;
export function ledgerTotals(records: GamblingAmounts[]): GamblingTotals;
export function dailyTotals(
  records: GamblingRecordForSummary[],
): Map<string, GamblingTotals>;
export function recordPeriodReport(
  records: GamblingRecordForSummary[],
  ledger: RecordLedger,
  period: SummaryPeriod,
  anchor: string,
): Omit<Summary, "buckets"> & {
  buckets: (SummaryBucket & { record_count: number })[];
};
export function ledgerSummary(
  records: GamblingRecordForSummary[],
  ledger: RecordLedger,
  month: string | null,
): {
  hasRecords: boolean;
  totals: GamblingTotals;
  rows: Array<GamblingTotals & { key: string }>;
};
export function householdTotals(
  expenses: Expense[],
): Pick<Summary, "total_income" | "total_expense" | "balance">;
export function combinedSummary(
  household: Pick<Summary, "total_income" | "total_expense" | "balance"> | null,
  records: GamblingRecordForSummary[],
  included?: Record<"household" | RecordLedger, boolean>,
): {
  gambling: GamblingTotals;
  fx: GamblingTotals;
  totalIncome: number;
  totalExpense: number;
  totalBalance: number;
};
export function gamblingMonthRange(month: string): {
  from: string;
  to: string;
};
export function shiftGamblingMonth(month: string, amount: number): string;
