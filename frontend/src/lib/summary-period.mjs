import { monthEnd } from "./calendar-date.mjs";

const parseDate = (value) => {
  const [year, month, day] = value.split("-").map(Number);
  return new Date(Date.UTC(year, month - 1, day));
};

const formatDate = (value) => value.toISOString().slice(0, 10);

export const resolveMonth = (value, fallbackDate) =>
  /^\d{4}-(0[1-9]|1[0-2])$/.test(value ?? "")
    ? value
    : fallbackDate.slice(0, 7);

export const shiftAnchor = (anchor, period, amount) => {
  const date = parseDate(anchor);
  if (period === "day") date.setUTCDate(date.getUTCDate() + amount);
  if (period === "week") date.setUTCDate(date.getUTCDate() + amount * 7);
  if (period === "month")
    return formatDate(
      new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth() + amount, 1)),
    );
  if (period === "year")
    return formatDate(new Date(Date.UTC(date.getUTCFullYear() + amount, 0, 1)));
  return formatDate(date);
};

export function periodBounds(anchor, period) {
  if (period === "day") return { from: anchor, to: anchor };
  if (period === "week") {
    const offset = (parseDate(anchor).getUTCDay() + 6) % 7;
    return {
      from: shiftAnchor(anchor, "day", -offset),
      to: shiftAnchor(anchor, "day", 6 - offset),
    };
  }
  if (period === "month") {
    const month = anchor.slice(0, 7);
    return { from: `${month}-01`, to: monthEnd(month) };
  }
  const year = anchor.slice(0, 4);
  return { from: `${year}-01-01`, to: `${year}-12-31` };
}
