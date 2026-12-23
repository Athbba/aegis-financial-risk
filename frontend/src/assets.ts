import type { Quote } from "./api";

const classic = "Classic (uncorrelated)";
const index = "Index fund";
const rank = (group: string) =>
  group === index ? 0 : group === classic ? 2 : 1;

/** Index fund first, sectors alphabetically, then the original independent assets. */
export function groupAssets(assets: Quote[]): [string, Quote[]][] {
  const groups = new Map<string, Quote[]>();
  for (const asset of assets) {
    const group = asset.datasetVersion.startsWith("synthetic-v1")
      ? classic
      : asset.sector;
    groups.set(group, [...(groups.get(group) ?? []), asset]);
  }
  return [...groups].sort(
    ([a], [b]) => rank(a) - rank(b) || a.localeCompare(b),
  );
}

const cashColor = "#d28e05";
// Ordered so neighbouring slices stay distinguishable with colour-vision deficiency.
const assetColors = [
  "#e24d8b",
  "#0aac23",
  "#9887ef",
  "#eb6263",
  "#338ced",
  "#e76624",
  "#00a888",
];
// Further holdings share a neutral; the adjacent value list identifies them.
const otherColor = "#8a94a8";

/** One colour per holding, the same in every chart that lists the same holdings. */
export function holdingColors(symbols: string[]): Record<string, string> {
  const colors: Record<string, string> = { CASH: cashColor };
  symbols
    .filter((symbol) => symbol !== "CASH")
    .forEach((symbol, i) => (colors[symbol] = assetColors[i] ?? otherColor));
  return colors;
}
