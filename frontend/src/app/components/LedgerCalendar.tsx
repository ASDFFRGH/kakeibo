"use client";

import { type ReactNode, useRef } from "react";
import Link from "next/link";
import {
  BarChart3,
  CalendarDays,
  ChevronLeft,
  ChevronRight,
  ClipboardList,
  Dices,
  LineChart,
  Menu,
  PieChart,
  Plus,
  RefreshCw,
  Settings,
  Trash2,
  TrendingUp,
  WalletCards,
  X,
} from "lucide-react";
import { monthEnd } from "../../lib/calendar-date.mjs";
import {
  ledgerLabels,
  type RecordLedger,
} from "../../lib/gambling-records.mjs";
import { LedgerNavigation } from "./LedgerNavigation";

type Ledger = "household" | RecordLedger;

export function LedgerHeader({
  ledger,
  month,
  loading,
  onAdd,
  onTrash,
  onReload,
  onCategories,
}: {
  ledger: Ledger;
  month: string;
  loading: boolean;
  onAdd: () => void;
  onTrash: () => void;
  onReload: () => void;
  onCategories?: () => void;
}) {
  const drawer = useRef<HTMLDialogElement>(null);
  const close = () => drawer.current?.close();
  const Icon = { household: WalletCards, gambling: Dices, fx: TrendingUp }[
    ledger
  ];
  const title =
    ledger === "household" ? "My 家計簿" : `${ledgerLabels[ledger]}収支`;
  const summary =
    ledger === "household"
      ? `/summary?month=${month}`
      : `/${ledger}/summary?scope=month&month=${month}`;
  const report =
    ledger === "household" ? summary : `/${ledger}/report?month=${month}`;

  return (
    <>
      <header className="app-topbar">
        <button
          className="menu-button"
          aria-label="メニューを開く"
          aria-haspopup="dialog"
          onClick={() => drawer.current?.showModal()}
        >
          <Menu />
        </button>
        <div className="brand">
          <Icon />
          <span>{title}</span>
        </div>
        <Link
          className="menu-button report-link"
          aria-label="レポートを開く"
          title="レポートを開く"
          href={report}
        >
          <BarChart3 />
        </Link>
        <button className="primary" onClick={onAdd}>
          <Plus size={18} />
          収支を追加
        </button>
      </header>
      <LedgerNavigation active={ledger} month={month} />
      <dialog
        ref={drawer}
        className="app-drawer"
        aria-label={`${title}のメニュー`}
        onClick={(event) => {
          if (event.target === event.currentTarget) close();
        }}
      >
        <nav aria-label="メインメニュー">
          <div className="drawer-title">
            <strong>{title}</strong>
            <button aria-label="メニューを閉じる" onClick={close}>
              <X />
            </button>
          </div>
          <button className="active" aria-current="page" onClick={close}>
            <CalendarDays />
            カレンダー
          </button>
          <Link href={summary} onClick={close}>
            <PieChart />
            サマリー
          </Link>
          {ledger !== "household" && (
            <Link href={report} onClick={close}>
              <BarChart3 />
              レポート
            </Link>
          )}
          {ledger === "household" && (
            <>
              <Link href="/graph" onClick={close}>
                <LineChart />
                グラフ
              </Link>
              <Link href="/monthly-entry" onClick={close}>
                <ClipboardList />
                まとめて入力
              </Link>
              {onCategories && (
                <button
                  onClick={() => {
                    close();
                    onCategories();
                  }}
                >
                  <Settings />
                  カテゴリ
                </button>
              )}
            </>
          )}
          <button
            onClick={() => {
              close();
              onTrash();
            }}
          >
            <Trash2 />
            ゴミ箱
          </button>
          <button
            disabled={loading}
            onClick={() => {
              close();
              onReload();
            }}
          >
            <RefreshCw />
            {loading ? "読み込み中…" : "再読み込み"}
          </button>
        </nav>
      </dialog>
    </>
  );
}

export function LedgerCalendar({
  ledger,
  month,
  selectedDate,
  onShift,
  onSelect,
  renderAmounts,
}: {
  ledger: Ledger;
  month: string;
  selectedDate: string;
  onShift: (delta: number) => void;
  onSelect: (date: string) => void;
  renderAmounts: (date: string) => ReactNode;
}) {
  const [year, monthNumber] = month.split("-").map(Number);
  const firstWeekday = new Date(year, monthNumber - 1, 1).getDay();
  const lastDay = Number(monthEnd(month).slice(8, 10));
  const label = `${year}年${monthNumber}月`;

  return (
    <>
      <section className="calendar-toolbar">
        <button aria-label="前月" onClick={() => onShift(-1)}>
          <ChevronLeft />
        </button>
        <strong>
          <CalendarDays size={23} />
          {label}
        </strong>
        <button aria-label="翌月" onClick={() => onShift(1)}>
          <ChevronRight />
        </button>
      </section>
      <section
        className="calendar-card"
        data-ledger={ledger}
        aria-label={`${label}のカレンダー`}
      >
        <div className="weekday-row" aria-hidden="true">
          {["日", "月", "火", "水", "木", "金", "土"].map((day, index) => (
            <span
              className={index === 0 ? "sunday" : index === 6 ? "saturday" : ""}
              key={day}
            >
              {day}
            </span>
          ))}
        </div>
        <div className="calendar-grid">
          {Array.from({ length: firstWeekday }, (_, index) => (
            <span className="calendar-blank" key={index} />
          ))}
          {Array.from({ length: lastDay }, (_, index) => {
            const date = `${month}-${String(index + 1).padStart(2, "0")}`;
            return (
              <button
                aria-pressed={date === selectedDate}
                key={date}
                onClick={() => onSelect(date)}
              >
                <span>{index + 1}</span>
                {renderAmounts(date)}
              </button>
            );
          })}
        </div>
      </section>
    </>
  );
}
