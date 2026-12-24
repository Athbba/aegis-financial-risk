import type { Portfolio } from "./api";

// Exact integer arithmetic with the server's rounding (HALF_EVEN), so the preview matches
// settlement to the cent. The server still decides; see docs/PHASE10_PLAN.md.
const units = (value: string, decimals: number): bigint | null => {
  const m = /^(\d+)(?:\.(\d*))?$/.exec(value.trim());
  if (!m || /[1-9]/.test((m[2] ?? "").slice(decimals))) return null;
  return BigInt(m[1] + (m[2] ?? "").slice(0, decimals).padEnd(decimals, "0"));
};
const divide = (n: bigint, d: bigint) => {
  const q = n / d,
    twice = (n % d) * 2n;
  return twice > d || (twice === d && q % 2n === 1n) ? q + 1n : q;
};
const text = (value: bigint, decimals: number) => {
  const digits = value.toString().padStart(decimals + 1, "0");
  return `${digits.slice(0, -decimals)}.${digits.slice(-decimals)}`;
};

/** Null while the quantity is not a valid order. */
export function previewOrder(
  side: "BUY" | "SELL",
  quantity: string,
  listed: string,
  costs: Pick<Portfolio, "orderFee" | "slippagePercent">,
) {
  const q = units(quantity, 6),
    p = units(listed, 4),
    rate = units(costs.slippagePercent, 4);
  let fee = units(costs.orderFee, 2);
  if (q === null || p === null || rate === null || fee === null) return null;
  // Quantity has 6 decimals and price 4, so their product has 8 more than cents.
  if (divide(q * p, 10n ** 8n) === 0n) return null;
  const whole = 10n ** 6n,
    price = divide(p * (side === "BUY" ? whole + rate : whole - rate), whole);
  let traded = divide(q * price, 10n ** 8n);
  if (side === "SELL") {
    if (traded < 1n) traded = 1n;
    if (fee > traded - 1n) fee = traded - 1n;
  }
  return {
    price: text(price, 4),
    fee: text(fee, 2),
    amount: text(side === "BUY" ? traded + fee : traded - fee, 2),
  };
}
