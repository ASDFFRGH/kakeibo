"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { Suspense, useCallback, useEffect, useRef, useState } from "react";
import {
  CalendarDays,
  ChevronLeft,
  ChevronRight,
  Dices,
  List,
  TrendingUp,
  RefreshCw,
  WalletCards,
} from "lucide-react";
import { api, Summary, SummaryPeriod } from "../../lib/api";
import { localToday } from "../../lib/calendar-date.mjs";
import {
  ledgerLabels,
  recordPeriodReport,
  type RecordLedger,
} from "../../lib/gambling-records.mjs";
import {
  periodBounds,
  resolveMonth,
  shiftAnchor,
} from "../../lib/summary-period.mjs";
import { LedgerNavigation } from "./LedgerNavigation";

const periods: { value: SummaryPeriod; label: string }[] = [
  { value: "day", label: "日別" },
  { value: "week", label: "週別" },
  { value: "month", label: "月別" },
  { value: "year", label: "年別" },
];
type Ledger = "household" | RecordLedger;
const money = new Intl.NumberFormat("ja-JP", {
  style: "currency",
  currency: "JPY",
});

export function PeriodReportPage({ ledger }: { ledger: Ledger }) {
  return (
    <Suspense fallback={<main />}>
      <PeriodReport ledger={ledger} />
    </Suspense>
  );
}

function PeriodReport({ ledger }: { ledger: Ledger }) {
  const LedgerIcon = {
    household: WalletCards,
    gambling: Dices,
    fx: TrendingUp,
  }[ledger];
  const household = ledger === "household";
  const title = household ? "My 家計簿" : `${ledgerLabels[ledger]}収支`;
  const requestId = useRef(0);
  const searchParams = useSearchParams();
  const [period, setPeriod] = useState<SummaryPeriod>(() => {
    const value = searchParams.get("period");
    return value === "day" || value === "week" || value === "year"
      ? value
      : "month";
  });
  const [anchor, setAnchor] = useState(
    () => `${resolveMonth(searchParams.get("month"), localToday())}-01`,
  );
  const [summary, setSummary] = useState<
    Summary | ReturnType<typeof recordPeriodReport> | null
  >(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    const id = ++requestId.current;
    setLoading(true);
    setSummary(null);
    setError("");
    try {
      const { from, to } = periodBounds(anchor, period);
      const result = household
        ? await api.summary(period, anchor)
        : recordPeriodReport(
            await api.gamblingRecords(`?from=${from}&to=${to}`),
            ledger,
            period,
            anchor,
          );
      if (id === requestId.current) setSummary(result);
    } catch (reason) {
      if (id !== requestId.current) return;
      setError(reason instanceof Error ? reason.message : "読込に失敗しました");
    } finally {
      if (id === requestId.current) setLoading(false);
    }
  }, [anchor, period, household, ledger]);

  useEffect(() => {
    void load();
  }, [load]);

  return (
    <main>
      <header>
        <div className="brand">
          <LedgerIcon />
          <span>{title}</span>
        </div>
        <Link
          className="secondary"
          href={`/${household ? "" : ledger}?month=${anchor.slice(0, 7)}`}
        >
          <List size={18} />
          カレンダー
        </Link>
      </header>

      <LedgerNavigation active={ledger} month={anchor.slice(0, 7)} />

      <section className="summary-heading">
        <div>
          <span>
            {household
              ? "家計簿のレポート"
              : `${ledgerLabels[ledger]}のレポート`}
          </span>
          <h1>収支の推移</h1>
        </div>
        <button className="icon" title="再読み込み" onClick={() => void load()}>
          <RefreshCw size={18} />
        </button>
      </section>

      <section className="summary-controls" aria-label="集計期間">
        <div className="summary-tabs">
          {periods.map((option) => (
            <button
              className={period === option.value ? "active" : ""}
              key={option.value}
              aria-pressed={period === option.value}
              onClick={() => setPeriod(option.value)}
            >
              {option.label}
            </button>
          ))}
        </div>
        <div className="period-navigation">
          <button
            aria-label="前の期間"
            onClick={() => setAnchor(shiftAnchor(anchor, period, -1))}
          >
            <ChevronLeft />
          </button>
          <label>
            <CalendarDays size={18} />
            <input
              type="date"
              aria-label="対象日"
              required
              value={anchor}
              onChange={(event) =>
                event.target.value && setAnchor(event.target.value)
              }
            />
          </label>
          <button
            aria-label="次の期間"
            onClick={() => setAnchor(shiftAnchor(anchor, period, 1))}
          >
            <ChevronRight />
          </button>
        </div>
      </section>

      {error && <div className="error">{error}</div>}
      {loading ? (
        <div className="summary-empty">読み込み中...</div>
      ) : summary ? (
        <>
          <section className="summary-result">
            <span>{rangeLabel(summary)}</span>
            <strong>差引 {money.format(summary.balance)}</strong>
            <div className="summary-totals">
              <span className="income-amount">
                {household ? "収入" : "回収額"} +
                {money.format(summary.total_income)}（{summary.income_count}件）
              </span>
              <span className="expense-amount">
                {household ? "支出" : "投資額"} -
                {money.format(summary.total_expense)}（{summary.expense_count}
                件）
              </span>
            </div>
          </section>
          {summary.expense_count + summary.income_count === 0 ? (
            <div className="summary-empty">この期間の収支はありません</div>
          ) : (
            <section className="summary-breakdown">
              {summary.buckets.map((bucket) => (
                <div className="summary-bucket" key={bucket.key}>
                  <div>
                    <span>{bucketLabel(summary.period, bucket.key)}</span>
                    <small>
                      {"record_count" in bucket
                        ? bucket.record_count
                        : bucket.expense_count + bucket.income_count}
                      件
                    </small>
                  </div>
                  <div className="bucket-totals">
                    <span className="income-amount">
                      +{money.format(bucket.income_amount)}
                    </span>
                    <span className="expense-amount">
                      -{money.format(bucket.expense_amount)}
                    </span>
                  </div>
                  <strong>{money.format(bucket.balance)}</strong>
                </div>
              ))}
            </section>
          )}
        </>
      ) : null}
    </main>
  );
}

function rangeLabel(summary: Summary) {
  if (summary.from === summary.to) return summary.from;
  return `${summary.from} 〜 ${summary.to}`;
}

function bucketLabel(period: SummaryPeriod, key: string) {
  if (period === "year") return `${Number(key.slice(5, 7))}月`;
  return new Date(`${key}T00:00:00`).toLocaleDateString("ja-JP", {
    month: "numeric",
    day: "numeric",
    weekday: "short",
  });
}
