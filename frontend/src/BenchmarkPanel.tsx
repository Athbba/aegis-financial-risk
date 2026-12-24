import { lazy, Suspense, useEffect, useState } from "react";
import { api } from "./api";
import type { Benchmark, Comparison } from "./analyticsTypes";
import { message } from "./format";
import { Term } from "./riskUi";
import { Notice } from "./ui";
const BenchmarkChart = lazy(() =>
  import("./Charts").then((m) => ({ default: m.BenchmarkChart })),
);
const reasons = {
  MISSING_VALUATIONS:
    "The portfolio has no complete value on at least one weekday in this range.",
  MISSING_BENCHMARK:
    "The index has no closing price on at least one weekday in this range.",
  INSUFFICIENT_OBSERVATIONS: "Choose a range with at least two weekday closes.",
  ZERO_VALUE: "The portfolio value is zero, so a return is undefined.",
};
const signed = (v: string) => {
  const rounded = (Math.round(Number(v) * 100) / 100 + 0).toFixed(2);
  return Number(rounded) > 0 ? `+${rounded}` : rounded;
};
const tone = (v: string) =>
  Number(signed(v)) === 0 ? "" : Number(v) > 0 ? "positive" : "negative";

export function BenchmarkPanel({
  id,
  from,
  to,
  revision,
  onCompareSince,
}: {
  id: string;
  from: string;
  to: string;
  revision: number;
  onCompareSince: (date: string) => void;
}) {
  const [data, setData] = useState<Benchmark | null>(null),
    [error, setError] = useState(""),
    [retry, setRetry] = useState(0);
  useEffect(() => {
    let cancelled = false;
    setData(null);
    setError("");
    api<Benchmark>(`/portfolios/${id}/benchmark?from=${from}&to=${to}`)
      .then((result) => {
        if (!cancelled) setData(result);
      })
      .catch((e) => {
        if (!cancelled) setError(message(e));
      });
    return () => {
      cancelled = true;
    };
  }, [id, from, to, revision, retry]);
  const first = data?.firstTradeDate ?? null,
    start = data?.comparison.from ?? from;
  return (
    <section
      className="panel benchmark-panel"
      aria-label="Benchmark comparison"
    >
      <div className="section-heading">
        <div>
          <p className="eyebrow">AGAINST THE MARKET</p>
          <h2>Did you beat the index?</h2>
        </div>
        <span className="badge">AEGIDX</span>
      </div>
      {error ? (
        <Notice error>
          {error}{" "}
          <button
            className="text-button"
            onClick={() => setRetry((n) => n + 1)}
          >
            Retry comparison
          </button>
        </Notice>
      ) : !data ? (
        <p className="table-message" role="status">
          Comparing with the index…
        </p>
      ) : (
        <>
          {data.comparison.status === "COMPLETE" ? (
            <Result comparison={data.comparison} />
          ) : (
            <p className="help">
              Comparison unavailable. {reasons[data.comparison.status]}
            </p>
          )}
          {first === null ? (
            <p className="help">
              This portfolio hasn’t traded yet, so it is all cash.
            </p>
          ) : (
            first > start &&
            (first < to ? (
              <p className="help">
                This range includes cash held before your first trade on {first}
                .{" "}
                <button
                  className="text-button"
                  onClick={() => onCompareSince(first)}
                >
                  Compare since my first trade
                </button>
              </p>
            ) : (
              <p className="help">
                Your first trade was on {first}, so there is nothing invested to
                compare before that close.
              </p>
            ))
          )}
          <p className="risk-caveat">
            Beating the index over one period isn’t proof of skill, and a higher
            return with a bigger drop took more risk. The index has no trading
            costs, so a real fund would do slightly worse.
          </p>
        </>
      )}
    </section>
  );
}

function Result({ comparison: c }: { comparison: Comparison }) {
  const rows = [
    ["Your portfolio", c.portfolioReturnPercent!, c.portfolioDrop!],
    ["AEGIDX index fund", c.benchmarkReturnPercent!, c.benchmarkDrop!],
  ] as const;
  return (
    <>
      <p className="benchmark-difference">
        <strong
          className={tone(c.differencePoints!)}
          data-testid="benchmark-difference"
        >
          {signed(c.differencePoints!)} points
        </strong>
        <span className="muted">
          {Number(signed(c.differencePoints!)) === 0
            ? "level with"
            : Number(c.differencePoints) > 0
              ? "ahead of"
              : "behind"}{" "}
          the index, {c.from} to {c.to}
        </span>
      </p>
      <Suspense
        fallback={
          <p className="table-message" role="status">
            Loading chart…
          </p>
        }
      >
        <BenchmarkChart points={c.points} />
      </Suspense>
      <div
        className="table-scroll"
        tabIndex={0}
        role="region"
        aria-label="Returns and worst drops table"
      >
        <table>
          <caption className="sr-only">
            Return and worst drop of the portfolio and the index
          </caption>
          <thead>
            <tr>
              <th>Holding</th>
              <th className="numeric">Return</th>
              <th className="numeric">Worst drop</th>
            </tr>
          </thead>
          <tbody>
            {rows.map(([name, gain, drop]) => (
              <tr key={name}>
                <td>{name}</td>
                <td className={`numeric ${tone(gain)}`}>{signed(gain)}%</td>
                <td className="numeric">
                  {signed(`-${drop.percent}`)}%
                  {Number(drop.percent) > 0 && (
                    <small className="row-sub">
                      {drop.peakDate} to {drop.troughDate}
                    </small>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="help">
        Tracking error{" "}
        <Term name="Tracking error">
          How differently the portfolio and the index moved from day to day, as
          a yearly figure. 0% means they moved together. It doesn’t say which
          did better.
        </Term>{" "}
        <b data-testid="tracking-error">
          {c.trackingErrorPercent === null
            ? `needs ${c.minimum} daily returns; this range has ${c.observations}`
            : `${Number(c.trackingErrorPercent).toFixed(2)}% a year`}
        </b>
      </p>
    </>
  );
}
