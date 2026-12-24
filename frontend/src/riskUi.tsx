import { useId } from "react";
import type { ReactNode } from "react";
import { usd } from "./format";
export const pct = (v: string | null) =>
  v === null ? "Unavailable" : `${Number(v).toFixed(2)}%`;
export const money = (v: string | null) =>
  v === null ? "Unavailable" : usd(v);
export const reason = (s: string) =>
  ({
    COMPLETE: "Complete aligned sample",
    CASH_ONLY: "Cash only · zero asset-price exposure",
    MISSING_PRICES: "Exact selected-date prices are missing",
    MISSING_HISTORY: "Missing weekday history · sample estimates unavailable",
    MISSING_VALUATIONS: "Incomplete weekday equity history",
    ZERO_EQUITY: "Zero equity · percentage undefined",
    INSUFFICIENT_OBSERVATIONS: "Insufficient observations",
    ZERO_VOLATILITY: "Prices never moved in this sample",
  })[s] ?? s;
export function Term({
  name,
  children,
}: {
  name: string;
  children: ReactNode;
}) {
  const id = useId();
  return (
    <span className="risk-term">
      <button
        type="button"
        aria-label={`Explain ${name}`}
        aria-describedby={id}
      >
        ?
      </button>
      <span id={id} role="tooltip">
        {children}
      </span>
    </span>
  );
}
/** Wide tables scroll sideways on small screens, so the scroller must take keyboard focus. */
export function TableScroll({
  label,
  children,
}: {
  label: string;
  children: ReactNode;
}) {
  return (
    <div className="table-wrap" role="group" aria-label={label} tabIndex={0}>
      {children}
    </div>
  );
}
