"use client";

import Link from "next/link";
import {
  ChevronLeft,
  ChevronRight,
  Dices,
  LayoutList,
  List,
  TrendingUp,
  RefreshCw,
} from "lucide-react";
import { Suspense, useCallback, useEffect, useMemo, useState } from "react";
import { useSearchParams } from "next/navigation";
import { LedgerNavigation } from "./LedgerNavigation";
import { api, GamblingRecord } from "../../lib/api";
import { localToday } from "../../lib/calendar-date.mjs";
import {
  ledgerLabels,
  ledgerSummary,
  type GamblingTotals,
  type RecordLedger,
  shiftGamblingMonth,
} from "../../lib/gambling-records.mjs";
import { resolveMonth } from "../../lib/summary-period.mjs";

const money = new Intl.NumberFormat("ja-JP", {
  style: "currency",
  currency: "JPY",
  maximumFractionDigits: 0,
});

export function RecordSummaryPage({ ledger }: { ledger: RecordLedger }) {
  return (
    <Suspense fallback={<main className="gambling-page" />}>
      <LedgerSummary ledger={ledger} />
    </Suspense>
  );
}

function LedgerSummary({ ledger }: { ledger: RecordLedger }) {
  const LedgerIcon = ledger === "fx" ? TrendingUp : Dices;
  const searchParams = useSearchParams();
  const scope = searchParams.get("scope") === "all" ? "all" : "month";
  const [month, setMonth] = useState(() =>
    resolveMonth(searchParams.get("month"), localToday()),
  );
  const [records, setRecords] = useState<GamblingRecord[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      setRecords(await api.gamblingRecords());
    } catch (reason) {
      setError(
        reason instanceof Error ? reason.message : "集計の読込に失敗しました",
      );
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const { hasRecords, totals, rows } = useMemo(
    () => ledgerSummary(records, ledger, scope === "month" ? month : null),
    [ledger, month, records, scope],
  );
  const monthQuery = encodeURIComponent(month);

  return (
    <main className="gambling-page gambling-summary-page">
      <header className="gambling-header">
        <div className="brand">
          <LedgerIcon />
          <span>{ledgerLabels[ledger]}収支</span>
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
            href={`/${ledger}?month=${monthQuery}`}
          >
            <List size={18} />
            カレンダー
          </Link>
        </div>
      </header>

      <LedgerNavigation active={ledger} month={month} />

      <section className="gambling-heading gambling-summary-heading">
        <div>
          <span>記録をまとめて確認</span>
          <h1>{ledgerLabels[ledger]}収支のサマリー</h1>
          <p>
            月別では{ledger === "fx" ? "取引日" : "種目"}
            ごとに、全期間では月ごとに収支を確認できます。
          </p>
        </div>
        {scope === "month" && <MonthPicker month={month} setMonth={setMonth} />}
      </section>

      <nav className="gambling-summary-scopes" aria-label="集計期間">
        <Link
          className={scope === "month" ? "active" : ""}
          aria-current={scope === "month" ? "page" : undefined}
          href={`/${ledger}/summary?scope=month&month=${monthQuery}`}
        >
          月別
        </Link>
        <Link
          className={scope === "all" ? "active" : ""}
          aria-current={scope === "all" ? "page" : undefined}
          href={`/${ledger}/summary?scope=all&month=${monthQuery}`}
        >
          全期間
        </Link>
      </nav>

      {error && (
        <div className="error gambling-summary-error" role="alert">
          <span>{error}</span>
          <button
            className="secondary"
            type="button"
            onClick={() => void load()}
          >
            再試行
          </button>
        </div>
      )}

      {loading ? (
        <section className="gambling-summary-state" aria-live="polite">
          集計を読み込んでいます...
        </section>
      ) : error ? null : !hasRecords ? (
        <section className="gambling-summary-state">
          <LedgerIcon size={36} aria-hidden="true" />
          <strong>集計できる記録はありません</strong>
          <span>記録を追加すると、ここで収支の傾向を確認できます。</span>
          <Link className="primary" href={`/${ledger}?month=${monthQuery}`}>
            記録を追加
          </Link>
        </section>
      ) : (
        <>
          <section
            className="gambling-totals"
            aria-label={
              scope === "month"
                ? `${formatMonth(month)}の集計`
                : "これまでの集計"
            }
          >
            <article>
              <span>投資額</span>
              <strong className="expense-amount">
                {money.format(totals.stake)}
              </strong>
            </article>
            <article>
              <span>回収額</span>
              <strong className="income-amount">
                {money.format(totals.payout)}
              </strong>
            </article>
            <article className="gambling-balance-card">
              <span>収支</span>
              <strong className={balanceClass(totals.balance)}>
                {signedMoney(totals.balance)}
              </strong>
              <small>{totals.count}件</small>
            </article>
          </section>

          {scope === "month" &&
            (totals.count === 0 ? (
              <section className="gambling-summary-state gambling-summary-no-records">
                <strong>{formatMonth(month)}の記録はありません</strong>
                <Link
                  className="secondary"
                  href={`/${ledger}?month=${monthQuery}`}
                >
                  <List size={18} />
                  カレンダー
                </Link>
              </section>
            ) : (
              <SummaryTable
                title={ledger === "fx" ? "取引日別の内訳" : "種目別の内訳"}
                label={ledger === "fx" ? "取引日" : "種目"}
                rows={rows.map((row) => ({
                  ...row,
                  label: ledger === "fx" ? formatDay(row.key) : row.key,
                }))}
              />
            ))}
          {scope === "all" && (
            <SummaryTable
              title="月別の内訳"
              label="月"
              rows={rows.map((row) => ({
                ...row,
                label: formatMonth(row.key),
              }))}
            />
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
        onClick={() => setMonth(shiftGamblingMonth(month, -1))}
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
        onClick={() => setMonth(shiftGamblingMonth(month, 1))}
      >
        <ChevronRight />
      </button>
    </div>
  );
}

function SummaryTable({
  title,
  label,
  rows,
}: {
  title: string;
  label: string;
  rows: Array<GamblingTotals & { key: string; label: string }>;
}) {
  return (
    <section
      className="gambling-summary-table"
      aria-labelledby={`${title}-title`}
    >
      <div className="gambling-records-title">
        <div>
          <LayoutList size={17} aria-hidden="true" />
          <h2 id={`${title}-title`}>{title}</h2>
        </div>
        <small>{rows.length}件</small>
      </div>
      <div className="gambling-summary-table-head" aria-hidden="true">
        <span>{label}</span>
        <span>投資額</span>
        <span>回収額</span>
        <span>収支</span>
        <span>件数</span>
      </div>
      {rows.map((row) => (
        <article className="gambling-summary-row" key={row.key}>
          <strong>{row.label}</strong>
          <span className="gambling-stake">
            <small>投資額</small>
            {money.format(row.stake)}
          </span>
          <span className="gambling-payout">
            <small>回収額</small>
            {money.format(row.payout)}
          </span>
          <strong className={balanceClass(row.balance)}>
            <small>収支</small>
            {signedMoney(row.balance)}
          </strong>
          <span>
            <small>件数</small>
            {row.count}件
          </span>
        </article>
      ))}
    </section>
  );
}

function formatDay(date: string) {
  const [, month, day] = date.split("-");
  return `${Number(month)}月${Number(day)}日`;
}
function formatMonth(month: string) {
  const [year, monthNumber] = month.split("-");
  return `${year}年${Number(monthNumber)}月`;
}
function balanceClass(value: number) {
  return value >= 0 ? "income-amount" : "expense-amount";
}
function signedMoney(value: number) {
  return value === 0
    ? money.format(0)
    : `${value > 0 ? "+" : "-"}${money.format(Math.abs(value))}`;
}
