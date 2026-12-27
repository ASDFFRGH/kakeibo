"use client";

import Link from "next/link";
import {
  ChevronLeft,
  ChevronRight,
  LayoutList,
  List,
  PieChart,
  RefreshCw,
  WalletCards,
} from "lucide-react";
import { Suspense, useCallback, useEffect, useRef, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { api, Summary } from "../../lib/api";
import { localToday } from "../../lib/calendar-date.mjs";
import { householdSummary } from "../../lib/household-summary.mjs";
import { resolveMonth, shiftAnchor } from "../../lib/summary-period.mjs";
import { LedgerNavigation } from "./LedgerNavigation";

const money = new Intl.NumberFormat("ja-JP", {
  style: "currency",
  currency: "JPY",
  maximumFractionDigits: 0,
});

export function HouseholdSummaryPage() {
  return (
    <Suspense fallback={<main className="gambling-page" />}>
      <HouseholdSummary />
    </Suspense>
  );
}

function HouseholdSummary() {
  const searchParams = useSearchParams();
  const router = useRouter();
  const scope = searchParams.get("scope") === "all" ? "all" : "month";
  const month = resolveMonth(searchParams.get("month"), localToday());
  const requestId = useRef(0);
  const [summary, setSummary] = useState<{
    month: string;
    totals: Summary;
  } | null>(null);
  const [all, setAll] = useState<ReturnType<typeof householdSummary> | null>(
    null,
  );
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    const id = ++requestId.current;
    setLoading(true);
    setError("");
    try {
      if (scope === "month") {
        const result = await api.summary("month", `${month}-01`);
        if (id === requestId.current) setSummary({ month, totals: result });
      } else {
        const result = householdSummary(await api.expenses());
        if (id === requestId.current) setAll(result);
      }
    } catch (reason) {
      if (id !== requestId.current) return;
      setError(
        reason instanceof Error ? reason.message : "集計の読込に失敗しました",
      );
    } finally {
      if (id === requestId.current) setLoading(false);
    }
  }, [month, scope]);
  useEffect(() => {
    void load();
  }, [load]);
  const monthQuery = encodeURIComponent(month);
  const totals =
    scope === "month"
      ? summary?.month === month
        ? summary.totals
        : null
      : all?.totals;

  return (
    <main className="gambling-page gambling-summary-page">
      <header className="gambling-header">
        <div className="brand">
          <WalletCards />
          <span>My 家計簿</span>
        </div>
        <div className="gambling-header-actions">
          <button
            className="gambling-icon-button"
            type="button"
            aria-label="集計を再読み込み"
            title="再読み込み"
            disabled={loading}
            onClick={() => void load()}
          >
            <RefreshCw size={18} />
          </button>
          <Link
            className="secondary gambling-back-link"
            href={`/?month=${monthQuery}`}
          >
            <List size={18} />
            カレンダー
          </Link>
        </div>
      </header>
      <LedgerNavigation active="household" month={month} />
      <section className="gambling-heading gambling-summary-heading">
        <div>
          <h1>家計簿のサマリー</h1>
        </div>
        {scope === "month" && (
          <MonthPicker
            month={month}
            setMonth={(nextMonth) =>
              router.replace(`/summary?scope=month&month=${nextMonth}`)
            }
          />
        )}
      </section>
      <nav className="gambling-summary-scopes" aria-label="集計期間">
        <Link
          className={scope === "month" ? "active" : ""}
          aria-current={scope === "month" ? "page" : undefined}
          href={`/summary?scope=month&month=${monthQuery}`}
        >
          月別
        </Link>
        <Link
          className={scope === "all" ? "active" : ""}
          aria-current={scope === "all" ? "page" : undefined}
          href={`/summary?scope=all&month=${monthQuery}`}
        >
          全期間
        </Link>
      </nav>
      {error ? (
        <div className="error gambling-summary-error" role="alert">
          <span>{error}</span>
          <button className="secondary" onClick={() => void load()}>
            再試行
          </button>
        </div>
      ) : loading || !totals ? (
        <section className="gambling-summary-state" aria-live="polite">
          集計を読み込んでいます...
        </section>
      ) : (
        <>
          <section
            className="household-totals"
            aria-label={
              scope === "month"
                ? `${formatMonth(month)}の集計`
                : "これまでの集計"
            }
          >
            <article>
              <span>収入</span>
              <strong className="income-amount">
                {money.format(totals.total_income)}
              </strong>
              <small>{totals.income_count}件</small>
            </article>
            <article>
              <span>支出</span>
              <strong className="expense-amount">
                {money.format(totals.total_expense)}
              </strong>
              <small>{totals.expense_count}件</small>
            </article>
            <article className="gambling-balance-card">
              <span>差引</span>
              <strong
                className={
                  totals.balance >= 0 ? "income-amount" : "expense-amount"
                }
              >
                {signedMoney(totals.balance)}
              </strong>
              <small>{totals.income_count + totals.expense_count}件</small>
            </article>
          </section>
          {scope === "month" ? (
            <div className="household-summary-action">
              <Link className="secondary" href={`/report?month=${monthQuery}`}>
                <PieChart size={18} />
                レポートを見る
              </Link>
            </div>
          ) : all?.rows.length ? (
            <MonthTable rows={all.rows} />
          ) : (
            <section className="gambling-summary-state">
              <LayoutList size={36} aria-hidden="true" />
              <strong>集計できる収支はありません</strong>
            </section>
          )}
        </>
      )}
    </main>
  );
}

function MonthPicker({
  month,
  setMonth,
}: {
  month: string;
  setMonth: (month: string) => void;
}) {
  return (
    <div className="gambling-month-navigation">
      <button
        type="button"
        aria-label="前月"
        onClick={() =>
          setMonth(shiftAnchor(`${month}-01`, "month", -1).slice(0, 7))
        }
      >
        <ChevronLeft />
      </button>
      <label>
        <span className="sr-only">対象月</span>
        <input
          aria-label="対象月"
          type="month"
          value={month}
          onChange={(event) =>
            event.target.value && setMonth(event.target.value)
          }
        />
      </label>
      <button
        type="button"
        aria-label="翌月"
        onClick={() =>
          setMonth(shiftAnchor(`${month}-01`, "month", 1).slice(0, 7))
        }
      >
        <ChevronRight />
      </button>
    </div>
  );
}

function MonthTable({
  rows,
}: {
  rows: Array<ReturnType<typeof householdSummary>["rows"][number]>;
}) {
  return (
    <section
      className="gambling-summary-table household-summary-table"
      aria-labelledby="monthly-summary-title"
    >
      <div className="gambling-records-title">
        <div>
          <LayoutList size={17} aria-hidden="true" />
          <h2 id="monthly-summary-title">月別の内訳</h2>
        </div>
        <small>{rows.length}か月</small>
      </div>
      <div className="gambling-summary-table-head" aria-hidden="true">
        <span>月</span>
        <span>収入</span>
        <span>支出</span>
        <span>差引</span>
        <span>件数</span>
      </div>
      {rows.map((row) => (
        <Link
          className="gambling-summary-row"
          key={row.key}
          href={`/summary?scope=month&month=${row.key}`}
        >
          <strong>{formatMonth(row.key)}</strong>
          <span className="income-amount">
            <small>収入</small>
            {money.format(row.total_income)}
          </span>
          <span className="expense-amount">
            <small>支出</small>
            {money.format(row.total_expense)}
          </span>
          <span
            className={row.balance >= 0 ? "income-amount" : "expense-amount"}
          >
            <small>差引</small>
            {signedMoney(row.balance)}
          </span>
          <span>
            <small>件数</small>
            {row.income_count + row.expense_count}件
          </span>
        </Link>
      ))}
    </section>
  );
}
function formatMonth(month: string) {
  const [year, number] = month.split("-");
  return `${year}年${Number(number)}月`;
}
function signedMoney(value: number) {
  return value === 0
    ? money.format(0)
    : `${value > 0 ? "+" : "-"}${money.format(Math.abs(value))}`;
}
