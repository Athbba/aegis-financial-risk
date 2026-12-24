import type { Valuation } from "./analyticsTypes";
export type Metric = {
  status: string;
  value: string | null;
  observations: number;
  minimum: number;
};
export type VaR = {
  status: string;
  usd: string | null;
  percent: string | null;
  observations: number;
  minimum: number;
};
export type Exposure = {
  symbol: string;
  marketValue: string | null;
  weightPercent: string | null;
  dailyVolatility: Metric;
};
export type Returns = {
  status: string;
  candidatePairs: number;
  missingPairs: number;
  missingPrices: { symbol: string; date: string }[];
  points: {
    date: string;
    returnPercent: string;
    lossUsd: string;
    assetReturns: Record<string, string>;
  }[];
};
export type Contributions = {
  status: string;
  assets: { symbol: string; weightPercent: string; riskPercent: string }[];
  diversificationPercent: string | null;
  observations: number;
  minimum: number;
};
export type Correlation = {
  status: string;
  symbols: string[];
  values: (string | null)[][];
  observations: number;
  minimum: number;
};
export type Coverage = {
  status: string;
  confidence: number;
  window: number;
  observations: number;
  minimum: number;
  tested: number;
  breaches: number | null;
  expected: string | null;
  statistic: string | null;
  critical: string;
  verdict: "CONSISTENT" | "TOO_MANY" | "TOO_FEW" | null;
  points: {
    date: string;
    returnPercent: string;
    varPercent: string;
    breach: boolean;
  }[];
};
export type Backtest = { from: string; date: string; results: Coverage[] };
export type RiskSummary = {
  from: string;
  date: string;
  lookbackDays: number;
  currency: "USD";
  valuation: Valuation;
  analysis: {
    returns: Returns;
    dailyVolatility: Metric;
    annualVolatility: Metric;
    var95: VaR;
    var99: VaR;
    expectedShortfall95: VaR;
    expectedShortfall99: VaR;
    assets: Exposure[];
    concentration: string | null;
    contributions: Contributions;
    correlation: Correlation;
  };
  drawdown: {
    status: string;
    percent: string | null;
    peakDate: string | null;
    troughDate: string | null;
    observations: number;
    missingDates: string[];
  };
};
export type Scenario = {
  name: string;
  commonShockPercent: string;
  overrides: Record<string, string>;
};
export type StressResult = {
  name: string;
  commonShockPercent: string;
  cash: string;
  currentValue: string;
  stressedValue: string;
  gainLoss: string;
  gainLossPercent: string | null;
  assets: {
    symbol: string;
    shockPercent: string;
    currentPrice: string;
    stressedPrice: string;
    currentValue: string;
    stressedValue: string;
    gainLoss: string;
  }[];
};
export type Sensitivity = {
  symbol: string;
  sensitivity: string;
  marginOfError: string;
  explainedPercent: string | null;
};
export type MarketStress = {
  status: string;
  index: string;
  from: string;
  date: string;
  movePercent: string;
  observations: number;
  minimum: number;
  portfolio: Sensitivity | null;
  assets: Sensitivity[];
  linked: StressResult | null;
  sameShock: StressResult | null;
  replays: {
    name: string;
    from: string;
    to: string;
    marketPercent: string;
    observations: number;
    actual: StressResult;
    estimated: StressResult;
  }[];
};
