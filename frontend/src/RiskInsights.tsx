import { lazy, Suspense, useEffect, useState } from "react";
import { api } from "./api";
import type { Backtest, Correlation, Coverage, RiskSummary } from "./riskTypes";
import { message } from "./format";
import { Notice, Pagination } from "./ui";
import { pct, reason, TableScroll, Term } from "./riskUi";
const ContributionChart = lazy(() =>
  import("./RiskCharts").then((m) => ({ default: m.ContributionChart })),
);
const BacktestChart = lazy(() =>
  import("./RiskCharts").then((m) => ({ default: m.BacktestChart })),
);
const unavailable = (v: {
  status: string;
  observations: number;
  minimum: number;
}) =>
  `${reason(v.status)}${
    v.status === "INSUFFICIENT_OBSERVATIONS"
      ? ` · ${v.observations}/${v.minimum} required`
      : ""
  }`;

export function ContributionPanel({
  analysis,
}: {
  analysis: RiskSummary["analysis"];
}) {
  const { contributions } = analysis;
  const cash = analysis.assets.find((a) => a.symbol === "CASH");
  const rows = [
    ...contributions.assets,
    { symbol: "CASH", weightPercent: cash?.weightPercent, riskPercent: "0" },
  ].map((r) => ({ ...r, weightPercent: r.weightPercent ?? "0" }));
  return (
    <section className="panel risk-panel" aria-label="Risk contribution">
      <div className="section-heading">
        <h3>Where the risk comes from</h3>
        <Term name="Risk contribution">
          Each holding’s share of portfolio variance: its weight × its
          covariance with the portfolio ÷ portfolio variance. Shares sum to
          100%. A negative share offset the other holdings in this sample.
        </Term>
      </div>
      {contributions.status !== "COMPLETE" ? (
        <p className="help">
          Risk contribution unavailable. {unavailable(contributions)}
        </p>
      ) : (
        <>
          <p className="help">
            Volatility is{" "}
            <b data-testid="risk-diversification">
              {pct(contributions.diversificationPercent)}
            </b>{" "}
            lower than these holdings would have without diversification.
          </p>
          <Suspense fallback={<p role="status">Loading contribution chart…</p>}>
            <ContributionChart rows={rows} />
          </Suspense>
          <TableScroll label="Money share and risk share by holding, scrollable">
            <table aria-label="Money share and risk share by holding">
              <thead>
                <tr>
                  <th>Asset</th>
                  <th>Share of money</th>
                  <th>Share of risk</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((r) => (
                  <tr key={r.symbol}>
                    <td>{r.symbol}</td>
                    <td>{pct(r.weightPercent)}</td>
                    <td>{pct(r.riskPercent)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableScroll>
        </>
      )}
    </section>
  );
}

const neutral = [43, 52, 68],
  together = [42, 108, 184],
  opposite = [176, 74, 66];
/** Diverging fill: neutral at zero, stronger as holdings move together or apart. */
function correlationFill(value: number) {
  const pole = value < 0 ? opposite : together,
    strength = Math.min(1, Math.abs(value));
  return `rgb(${neutral.map((n, i) => Math.round(n + (pole[i] - n) * strength)).join(", ")})`;
}
export function CorrelationPanel({
  correlation,
}: {
  correlation: Correlation;
}) {
  const { symbols, values } = correlation;
  return (
    <section className="panel risk-panel" aria-label="Correlation">
      <div className="section-heading">
        <h3>How holdings move together</h3>
        <Term name="Correlation">
          Pearson correlation of daily returns. 1 means two holdings always
          moved together, 0 means no linear link, and −1 means they moved in
          opposite directions.
        </Term>
      </div>
      {correlation.status !== "COMPLETE" ? (
        <p className="help">
          Correlation unavailable. {unavailable(correlation)}
        </p>
      ) : (
        <>
          <ul className="chart-legend">
            {[
              ["Move apart (−1)", -1],
              ["No link (0)", 0],
              ["Move together (+1)", 1],
            ].map(([label, value]) => (
              <li key={label}>
                <i style={{ background: correlationFill(Number(value)) }} />
                {label}
              </li>
            ))}
          </ul>
          <div
            className="correlation-scroll"
            role="region"
            aria-label="Correlation matrix, scrollable"
            tabIndex={0}
          >
            <table className="correlation" aria-label="Correlation matrix">
              <thead>
                <tr>
                  <th scope="col">Asset</th>
                  {symbols.map((s) => (
                    <th key={s} scope="col">
                      {s}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {symbols.map((row, i) => (
                  <tr key={row}>
                    <th scope="row">{row}</th>
                    {symbols.map((column, j) => {
                      const value = values[i][j];
                      return (
                        <td
                          key={column}
                          title={`${row} and ${column}: ${value === null ? "undefined, price never moved" : Number(value).toFixed(2)}`}
                          style={{
                            background: correlationFill(Number(value ?? 0)),
                          }}
                        >
                          {value === null ? "n/a" : Number(value).toFixed(2)}
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="help">
            {symbols.length === 1
              ? "Add a second holding to compare how they move."
              : `${correlation.observations} aligned daily returns. In real markets, correlations change over time and often rise in a crisis.`}
          </p>
        </>
      )}
    </section>
  );
}

const verdicts = {
  CONSISTENT: "Consistent with the VaR estimate",
  TOO_MANY: "Too many breaches · VaR was too low",
  TOO_FEW: "Too few breaches · VaR was too cautious",
};
export function BacktestPanel({ id, date }: { id: string; date: string }) {
  const [data, setData] = useState<Backtest | null>(null),
    [error, setError] = useState(""),
    [retry, setRetry] = useState(0),
    [confidence, setConfidence] = useState(95);
  useEffect(() => {
    let cancelled = false;
    setData(null);
    setError("");
    api<Backtest>(`/portfolios/${id}/risk/backtest?date=${date}`)
      .then((result) => {
        if (!cancelled) setData(result);
      })
      .catch((e) => {
        if (!cancelled) setError(message(e));
      });
    return () => {
      cancelled = true;
    };
  }, [id, date, retry]);
  const result = data?.results.find((r) => r.confidence === confidence);
  return (
    <section
      className="panel risk-panel backtest-panel"
      aria-label="VaR backtest"
    >
      <div className="section-heading">
        <h3>Did the VaR estimate hold up?</h3>
        <Term name="VaR backtest">
          For each past day, VaR is estimated from earlier days only, then
          compared with that day’s hypothetical loss. A breach is a loss larger
          than the estimate.
        </Term>
      </div>
      <p className="help">
        Applies the selected date’s holdings to every price since simulation
        start, whatever lookback is chosen. It checks the method, not your
        trading history.
      </p>
      <div className="scenario-buttons" role="group" aria-label="Confidence">
        {[95, 99].map((c) => (
          <button
            key={c}
            className="subtle"
            aria-pressed={confidence === c}
            onClick={() => setConfidence(c)}
          >
            {c}% VaR
          </button>
        ))}
      </div>
      {error ? (
        <Notice error>
          {error}{" "}
          <button
            className="text-button"
            onClick={() => setRetry((r) => r + 1)}
          >
            Retry VaR backtest
          </button>
        </Notice>
      ) : !result ? (
        <p role="status">Testing past estimates…</p>
      ) : result.status !== "COMPLETE" ? (
        <p className="help">Backtest unavailable. {unavailable(result)}</p>
      ) : (
        <BacktestResult key={confidence} result={result} />
      )}
    </section>
  );
}
function BacktestResult({ result }: { result: Coverage }) {
  const [page, setPage] = useState(0);
  const breaches = result.points.filter((p) => p.breach);
  return (
    <>
      <div className="backtest-result">
        <strong data-testid="backtest-breaches">
          {result.breaches} breaches in {result.tested} days
        </strong>
        <span className="muted">
          About {Number(result.expected).toFixed(1)} expected
        </span>
        <span className="badge" data-testid="backtest-verdict">
          {result.verdict && verdicts[result.verdict]}
        </span>
      </div>
      <Suspense fallback={<p role="status">Loading backtest chart…</p>}>
        <BacktestChart result={result} />
      </Suspense>
      <p className="risk-caveat">
        Kupiec statistic {Number(result.statistic).toFixed(2)}; above{" "}
        {result.critical} the count differs from what {result.confidence}% VaR
        implies. The test ignores clustering, so look for breaches bunched
        together.
        {result.confidence === 99 &&
          " So few breaches are expected at 99% that this verdict is weak evidence."}
      </p>
      {breaches.length > 0 && (
        <details>
          <summary>List all {breaches.length} breaches</summary>
          <TableScroll label="VaR breaches, scrollable">
            <table aria-label="VaR breaches">
              <thead>
                <tr>
                  <th>Date</th>
                  <th>Hypothetical return</th>
                  <th>VaR estimate</th>
                </tr>
              </thead>
              <tbody>
                {breaches.slice(page * 20, page * 20 + 20).map((p) => (
                  <tr key={p.date}>
                    <td>{p.date}</td>
                    <td>{pct(p.returnPercent)}</td>
                    <td>{pct(p.varPercent)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableScroll>
          <Pagination
            page={page}
            size={20}
            total={breaches.length}
            onPage={setPage}
          />
        </details>
      )}
    </>
  );
}
