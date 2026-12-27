"use client";

import {
  createContext,
  useContext,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { api } from "../../lib/api";
import { recordsByLedger } from "../../lib/gambling-records.mjs";
import { orderCategoriesByExpenseFrequency } from "../../lib/category-order.mjs";

async function fetchLedgers() {
  const [categories, expenses, records] = await Promise.all([
    api.categories(),
    api.expenses(),
    api.gamblingRecords(),
  ]);
  return {
    categories: orderCategoriesByExpenseFrequency(categories, expenses),
    expenses,
    ...recordsByLedger(records),
  };
}

type Snapshot = Awaited<ReturnType<typeof fetchLedgers>>;
const LedgerSync = createContext<{
  snapshot: Snapshot | null;
  syncing: boolean;
  sync: () => Promise<void>;
  error: string;
} | null>(null);

export function LedgerSyncProvider({ children }: { children: ReactNode }) {
  const [snapshot, setSnapshot] = useState<Snapshot | null>(null);
  const [syncing, setSyncing] = useState(false);
  const [error, setError] = useState("");
  const running = useRef(false);
  async function sync() {
    if (running.current) return;
    running.current = true;
    setSyncing(true);
    setError("");
    try {
      setSnapshot(await fetchLedgers());
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : "同期に失敗しました");
    } finally {
      running.current = false;
      setSyncing(false);
    }
  }
  return (
    <LedgerSync.Provider value={{ snapshot, syncing, sync, error }}>
      {children}
    </LedgerSync.Provider>
  );
}

export function useLedgerSync() {
  const value = useContext(LedgerSync);
  if (!value) throw new Error("LedgerSyncProvider is required");
  return value;
}
