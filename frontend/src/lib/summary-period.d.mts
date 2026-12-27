export type SummaryPeriod = "day" | "week" | "month" | "year";

export function periodBounds(
  anchor: string,
  period: SummaryPeriod,
): { from: string; to: string };

export function resolveMonth(
  value: string | null,
  fallbackDate: string,
): string;

export function shiftAnchor(
  anchor: string,
  period: SummaryPeriod,
  amount: number,
): string;
