import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  ComposedChart,
  Line,
  Pie,
  PieChart,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import type { Coverage, Exposure, Returns } from "./riskTypes";
import { holdingColors } from "./assets";
import { usd } from "./format";
export function ExposureChart({ assets }: { assets: Exposure[] }) {
  const rows = assets
    .filter((a) => a.marketValue !== null)
    .map((a) => ({ name: a.symbol, value: Number(a.marketValue) }));
  const colors = holdingColors(rows.map((r) => r.name));
  return (
    <figure aria-label="Asset and cash exposure chart">
      <ResponsiveContainer width="100%" height={220} minWidth={0}>
        <PieChart accessibilityLayer>
          <Pie
            data={rows}
            dataKey="value"
            nameKey="name"
            innerRadius={60}
            outerRadius={90}
            stroke="#111824"
            isAnimationActive={false}
          >
            {rows.map((r) => (
              <Cell key={r.name} fill={colors[r.name]} />
            ))}
          </Pie>
          <Tooltip
            formatter={(v) => usd(String(v))}
            contentStyle={{
              background: "#111824",
              borderColor: "#455368",
              color: "#e4e8ef",
            }}
          />
        </PieChart>
      </ResponsiveContainer>
      <figcaption className="help">
        Marked USD exposures · cash included. Values and weights listed below.
      </figcaption>
    </figure>
  );
}
export function DistributionChart({ returns }: { returns: Returns }) {
  if (!returns.points.length)
    return (
      <div className="chart-empty">
        <h3>No empirical distribution</h3>
        <p className="help">
          {returns.status === "CASH_ONLY"
            ? "Cash has no asset-price exposure. Zero risk is analytical; no observations are invented."
            : "Choose a complete historical window with price observations."}
        </p>
      </div>
    );
  const values = returns.points.map((p) => Number(p.returnPercent));
  const min = Math.min(...values),
    max = Math.max(...values),
    width = max === min ? 0.01 : (max - min) / 20;
  const rows = Array.from({ length: max === min ? 1 : 20 }, (_, i) => ({
    name: `${(min + i * width).toFixed(2)} to ${(min + (i + 1) * width).toFixed(2)}%`,
    count: 0,
  }));
  for (const v of values)
    rows[Math.min(rows.length - 1, Math.floor((v - min) / width))].count++;
  return (
    <figure aria-label="Historical shock return distribution">
      <ResponsiveContainer width="100%" height={240} minWidth={0}>
        <BarChart
          data={rows}
          accessibilityLayer
          margin={{ left: 0, right: 10, bottom: 10 }}
        >
          <CartesianGrid vertical={false} stroke="#273141" />
          <XAxis
            dataKey="name"
            tick={{ fill: "#a3afc2", fontSize: 10 }}
            interval="preserveStartEnd"
          />
          <YAxis
            allowDecimals={false}
            width={35}
            tick={{ fill: "#a3afc2", fontSize: 10 }}
          />
          <Tooltip
            contentStyle={{
              background: "#111824",
              borderColor: "#455368",
              color: "#e4e8ef",
            }}
          />
          <Bar
            dataKey="count"
            name="Observations"
            fill="#91b7e5"
            radius={[3, 3, 0, 0]}
            isAnimationActive={false}
          />
        </BarChart>
      </ResponsiveContainer>
      <figcaption className="help">
        Daily hypothetical return (% of selected equity). Focus and use arrow
        keys; exact observations are available below.
      </figcaption>
    </figure>
  );
}
export function GainLossChart({
  rows,
  label,
}: {
  rows: { name: string; value: string }[];
  label: string;
}) {
  return (
    <figure aria-label={label}>
      <ResponsiveContainer
        width="100%"
        height={Math.max(210, rows.length * 38)}
        minWidth={0}
      >
        <BarChart
          data={rows.map((r) => ({ ...r, value: Number(r.value) }))}
          layout="vertical"
          accessibilityLayer
          margin={{ left: 5, right: 25 }}
        >
          <CartesianGrid horizontal={false} stroke="#273141" />
          <XAxis
            type="number"
            tick={{ fill: "#a3afc2", fontSize: 10 }}
            tickFormatter={(v) => usd(String(v))}
          />
          <YAxis
            type="category"
            dataKey="name"
            width={110}
            tick={{ fill: "#a3afc2", fontSize: 10 }}
          />
          <Tooltip
            formatter={(v) => usd(String(v))}
            contentStyle={{
              background: "#111824",
              borderColor: "#455368",
              color: "#e4e8ef",
            }}
          />
          <Bar
            dataKey="value"
            name="Hypothetical gain / loss"
            isAnimationActive={false}
          >
            {rows.map((r, i) => (
              <Cell
                key={i}
                fill={Number(r.value) < 0 ? "#f5a7a9" : "#8bd3b7"}
              />
            ))}
          </Bar>
        </BarChart>
      </ResponsiveContainer>
      <figcaption className="help">
        Signed hypothetical gain / loss in USD. Cash contributes $0.00.
      </figcaption>
    </figure>
  );
}
const tooltipStyle = {
  background: "#111824",
  borderColor: "#455368",
  color: "#e4e8ef",
};
const percent = (v: unknown) => `${Number(v).toFixed(2)}%`;
const moneyColor = "#338ced",
  riskColor = "#d28e05",
  breachColor = "#f5a7a9";
export function ContributionChart({
  rows,
}: {
  rows: { symbol: string; weightPercent: string; riskPercent: string }[];
}) {
  return (
    <figure aria-label="Share of money compared with share of risk">
      <ul className="chart-legend">
        <li>
          <i style={{ background: moneyColor }} />
          Share of money
        </li>
        <li>
          <i style={{ background: riskColor }} />
          Share of risk
        </li>
      </ul>
      <ResponsiveContainer
        width="100%"
        height={Math.max(150, rows.length * 44 + 30)}
        minWidth={0}
      >
        <BarChart
          data={rows.map((r) => ({
            name: r.symbol,
            money: Number(r.weightPercent),
            risk: Number(r.riskPercent),
          }))}
          layout="vertical"
          accessibilityLayer
          barGap={2}
          margin={{ left: 0, right: 20 }}
        >
          <CartesianGrid horizontal={false} stroke="#273141" />
          <XAxis
            type="number"
            tick={{ fill: "#a3afc2", fontSize: 10 }}
            tickFormatter={(v) => `${v}%`}
          />
          <YAxis
            type="category"
            dataKey="name"
            width={62}
            interval={0}
            tick={{ fill: "#a3afc2", fontSize: 10 }}
          />
          <Tooltip
            formatter={percent}
            contentStyle={tooltipStyle}
            itemStyle={{ color: "#e4e8ef" }}
            cursor={{ fill: "#27314155" }}
          />
          <ReferenceLine x={0} stroke="#65748b" />
          <Bar
            dataKey="money"
            name="Share of money"
            fill={moneyColor}
            barSize={12}
            radius={[0, 3, 3, 0]}
            isAnimationActive={false}
          />
          <Bar
            dataKey="risk"
            name="Share of risk"
            fill={riskColor}
            barSize={12}
            radius={[0, 3, 3, 0]}
            isAnimationActive={false}
          />
        </BarChart>
      </ResponsiveContainer>
    </figure>
  );
}
export function BacktestChart({ result }: { result: Coverage }) {
  const rows = result.points.map((p) => ({
    date: p.date,
    value: Number(p.returnPercent),
    limit: -Number(p.varPercent),
    breach: p.breach ? Number(p.returnPercent) : null,
  }));
  return (
    <figure
      aria-label={`Daily returns against the ${result.confidence}% VaR estimate`}
    >
      <ul className="chart-legend">
        <li>
          <i className="line" style={{ background: moneyColor }} />
          Daily hypothetical return
        </li>
        <li>
          <i className="line" style={{ background: riskColor }} />
          VaR estimate, shown as a loss
        </li>
        <li>
          <i className="dot" style={{ background: breachColor }} />
          Breach
        </li>
      </ul>
      <ResponsiveContainer width="100%" height={280} minWidth={0}>
        <ComposedChart
          data={rows}
          accessibilityLayer
          margin={{ left: 0, right: 10, bottom: 5 }}
        >
          <CartesianGrid vertical={false} stroke="#273141" />
          <XAxis
            dataKey="date"
            minTickGap={50}
            tick={{ fill: "#a3afc2", fontSize: 10 }}
          />
          <YAxis
            width={42}
            tick={{ fill: "#a3afc2", fontSize: 10 }}
            tickFormatter={(v) => `${v}%`}
          />
          <Tooltip
            formatter={percent}
            contentStyle={tooltipStyle}
            itemStyle={{ color: "#e4e8ef" }}
          />
          <ReferenceLine y={0} stroke="#65748b" />
          <Line
            dataKey="value"
            name="Return"
            stroke={moneyColor}
            strokeWidth={1}
            dot={false}
            activeDot={{ r: 4 }}
            isAnimationActive={false}
          />
          <Line
            dataKey="limit"
            name="VaR estimate"
            stroke={riskColor}
            strokeWidth={2}
            dot={false}
            activeDot={false}
            isAnimationActive={false}
          />
          <Line
            dataKey="breach"
            name="Breach"
            stroke="none"
            dot={{ r: 4, fill: breachColor, stroke: "#111824", strokeWidth: 2 }}
            activeDot={false}
            isAnimationActive={false}
          />
        </ComposedChart>
      </ResponsiveContainer>
      <figcaption className="help">
        One point per tested weekday. Focus and use arrow keys; every breach is
        listed below.
      </figcaption>
    </figure>
  );
}
