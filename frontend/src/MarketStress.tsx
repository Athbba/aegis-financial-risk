import { lazy, Suspense, useEffect, useState } from "react";
import { api } from "./api";
import type { MarketStress, Sensitivity } from "./riskTypes";
import { message } from "./format";
import { Notice } from "./ui";
import { money, pct, reason, TableScroll, Term } from "./riskUi";
const GainLossChart = lazy(() =>
  import("./RiskCharts").then((m) => ({ default: m.GainLossChart })),
);
const presets = [
  ["Market dip", "-10"],
  ["Market crash", "-30"],
  ["Market rally", "10"],
];
const two = (v: string) => (Math.round(Number(v) * 100) / 100 + 0).toFixed(2);
const signed = (v: string) => `${Number(v) > 0 ? "+" : ""}${pct(v)}`;

export function MarketStressPanel({
  id,
  date,
  move,
  onMove,
}: {
  id: string;
  date: string;
  move: string;
  onMove: (move: string) => void;
}) {
  const [data, setData] = useState<MarketStress | null>(null),
    [error, setError] = useState(""),
    [retry, setRetry] = useState(0);
  useEffect(() => {
    let cancelled = false;
    setError("");
    const timer = setTimeout(() => {
      api<MarketStress>(
        `/portfolios/${id}/risk/market-stress?date=${date}&movePercent=${move}`,
      )
        .then((result) => {
          if (!cancelled) setData(result);
        })
        .catch((e) => {
          if (!cancelled) {
            setData(null);
            setError(message(e));
          }
        });
    }, 250);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [id, date, move, retry]);
  // Never show the last answer beside a newer slider position.
  const current =
    data && Number(data.movePercent) === Number(move) ? data : null;
  return (
    <>
      <div className="stress-layout">
        <div className="stress-controls">
          <label>
            Market move <output>{move}%</output>
            <input
              aria-label="Market move"
              type="range"
              min="-50"
              max="50"
              step="1"
              value={move}
              onChange={(e) => onMove(e.target.value)}
            />
          </label>
          <div className="stress-scale">
            <span>−50%</span>
            <span>+50%</span>
          </div>
          <div className="scenario-buttons">
            {presets.map(([name, value]) => (
              <button
                key={name}
                className="subtle"
                onClick={() => onMove(value)}
              >
                {name} {value}%
              </button>
            ))}
          </div>
          <p className="help">
            The market is the AEGIDX index fund. Each holding moves by its own
            sensitivity, estimated from past prices.
          </p>
        </div>
        <div className="stress-results" aria-live="polite">
          {error ? (
            <Notice error>
              {error}{" "}
              <button
                className="text-button"
                onClick={() => setRetry((r) => r + 1)}
              >
                Retry market stress
              </button>
            </Notice>
          ) : !current ? (
            <p role="status">Calculating market move…</p>
          ) : !current.linked || !current.sameShock ? (
            <p className="help">
              Market-linked stress unavailable. {reason(current.status)}
              {current.status === "INSUFFICIENT_OBSERVATIONS"
                ? ` · ${current.observations}/${current.minimum} required`
                : ""}
            </p>
          ) : (
            <>
              <p className="eyebrow">
                Market {signed(current.movePercent)} / {current.date}
              </p>
              <div className="stress-value">
                <span>
                  Current equity <b>{money(current.linked.currentValue)}</b>
                </span>
                <span aria-hidden="true">→</span>
                <span>
                  Stressed equity{" "}
                  <b data-testid="market-value">
                    {money(current.linked.stressedValue)}
                  </b>
                </span>
              </div>
              <p
                className={`stress-change ${Number(current.linked.gainLoss) < 0 ? "negative" : "positive"}`}
                data-testid="market-change"
              >
                {money(current.linked.gainLoss)} /{" "}
                {pct(current.linked.gainLossPercent)}
                <small>
                  If every holding moved {signed(current.movePercent)} instead:{" "}
                  {money(current.sameShock.gainLoss)} /{" "}
                  {pct(current.sameShock.gainLossPercent)}
                </small>
              </p>
              {current.linked.assets.length > 0 ? (
                <Suspense fallback={<p role="status">Loading chart…</p>}>
                  <GainLossChart
                    label="Market move gain and loss by holding"
                    rows={current.linked.assets.map((a) => ({
                      name: a.symbol,
                      value: a.gainLoss,
                    }))}
                  />
                </Suspense>
              ) : (
                <p className="help">
                  Cash-only portfolio: a market move leaves its value unchanged.
                </p>
              )}
            </>
          )}
        </div>
      </div>
      {current?.status === "COMPLETE" && <Details data={current} />}
      <p className="risk-caveat">
        Covers market moves only, not news about one company or sector.
        Sensitivities are fixed in this simulated data; real ones change, often
        in a crisis. The largest fall in the data is about 9% over two days, so
        large moves are rough estimates, not forecasts.
      </p>
    </>
  );
}

function Details({ data }: { data: MarketStress }) {
  const unlinked = data.assets
    .filter((a) => Math.abs(Number(a.sensitivity)) < Number(a.marginOfError))
    .map((a) => a.symbol);
  const row = (s: Sensitivity, label: string, shock: string, usd: string) => (
    <tr key={label}>
      <td>{label}</td>
      <td>
        {two(s.sensitivity)} ± {two(s.marginOfError)}
      </td>
      <td>{pct(s.explainedPercent)}</td>
      <td>{pct(shock)}</td>
      <td>{money(usd)}</td>
    </tr>
  );
  return (
    <>
      <div className="stress-breakdown">
        <div className="section-heading">
          <h3>How strongly each holding follows the market</h3>
          <Term name="Market sensitivity">
            How much a holding tends to move when the market moves 1%, also
            called beta. The ± is an approximate 95% margin of error. Explained
            by market is the share of its daily movement that follows the index.
          </Term>
        </div>
        <TableScroll label="Market sensitivity by holding, scrollable">
          <table aria-label="Market sensitivity by holding">
            <thead>
              <tr>
                <th>Asset</th>
                <th>Sensitivity</th>
                <th>Explained by market</th>
                <th>Estimated move</th>
                <th>Gain / loss</th>
              </tr>
            </thead>
            <tbody>
              {data.assets.map((s) => {
                const a = data.linked!.assets.find(
                  (x) => x.symbol === s.symbol,
                )!;
                return row(s, s.symbol, a.shockPercent, a.gainLoss);
              })}
              {data.portfolio &&
                row(
                  data.portfolio,
                  "Portfolio, with cash",
                  data.linked!.gainLossPercent!,
                  data.linked!.gainLoss,
                )}
            </tbody>
          </table>
        </TableScroll>
        <p className="help">
          Estimated from {data.observations.toLocaleString("en-US")} daily
          returns since {data.from}, whatever lookback is chosen.
          {unlinked.length > 0 &&
            ` No clear link to the market: ${unlinked.join(", ")}. The margin of error includes zero, so a market move says little about ${unlinked.length === 1 ? "it" : "them"}. The classic stocks ALTA, BRIM and COVE were created without market risk.`}
        </p>
      </div>
      <div className="stress-breakdown">
        <div className="section-heading">
          <h3>Replay past market falls</h3>
          <Term name="Past market falls">
            Applies each holding’s actual move in that fall to the holdings you
            have on the selected date, as a share of equity. The estimate uses
            only prices from before the fall, so the gap shows how far off this
            method would have been.
          </Term>
        </div>
        {data.replays.length === 0 ? (
          <p className="help">
            No scripted market fall had ended by {data.date}. The first ended on
            2023-03-15.
          </p>
        ) : (
          <TableScroll label="Past market falls, scrollable">
            <table className="replays" aria-label="Past market falls">
              <thead>
                <tr>
                  <th>Fall</th>
                  <th>Market</th>
                  <th>Actual</th>
                  <th>Estimated</th>
                </tr>
              </thead>
              <tbody>
                {data.replays.map((r) => (
                  <tr key={r.name}>
                    <td>{r.name}</td>
                    <td>{pct(r.marketPercent)}</td>
                    <td>{pct(r.actual.gainLossPercent)}</td>
                    <td>{pct(r.estimated.gainLossPercent)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableScroll>
        )}
      </div>
    </>
  );
}
