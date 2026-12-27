import { Dices, LayoutList, TrendingUp, WalletCards } from "lucide-react";
import Link from "next/link";
import type { RecordLedger } from "../../lib/gambling-records.mjs";

export function LedgerNavigation({
  active,
  month,
}: {
  active: "household" | RecordLedger | "combined";
  month?: string;
}) {
  const query = month ? `?month=${encodeURIComponent(month)}` : "";

  return (
    <nav className="ledger-navigation" aria-label="台帳の切り替え">
      <Link
        className={active === "household" ? "active" : ""}
        aria-current={active === "household" ? "page" : undefined}
        href={`/${query}`}
      >
        <WalletCards size={18} />
        家計簿
      </Link>
      <Link
        className={active === "gambling" ? "active" : ""}
        aria-current={active === "gambling" ? "page" : undefined}
        href={`/gambling${query}`}
      >
        <Dices size={18} />
        ギャンブル
      </Link>
      <Link
        className={active === "fx" ? "active" : ""}
        aria-current={active === "fx" ? "page" : undefined}
        href={`/fx${query}`}
      >
        <TrendingUp size={18} />
        FX
      </Link>
      <Link
        className={active === "combined" ? "active" : ""}
        aria-current={active === "combined" ? "page" : undefined}
        href={`/combined-summary${query}`}
      >
        <LayoutList size={18} />
        全体サマリー
      </Link>
    </nav>
  );
}
