package com.aegis.risk;

import com.aegis.analytics.ValuationEngine.*;
import com.aegis.market.FactorPrices;
import com.aegis.risk.RiskEngine.*;
import com.aegis.shared.DomainException;
import java.math.*;
import java.time.LocalDate;
import java.util.*;

/** Moves each holding by its estimated sensitivity to the index fund. docs/PHASE8_PLAN.md. */
public final class MarketStress {
  static final int MINIMUM = 60;
  private static final BigDecimal HUNDRED = new BigDecimal("100");
  private static final BigDecimal LIMIT = new BigDecimal("50");
  private static final RoundingMode ROUND = RoundingMode.HALF_EVEN;
  // Averaging identical returns can leave a rounding residue far below any real price move.
  private static final double NO_MOVEMENT = 1e-20;

  private MarketStress() {}

  record Fall(String name, LocalDate first, LocalDate last) {}

  /** Runs of consecutive scripted falls in {@link FactorPrices#SHOCKS}. */
  static final List<Fall> FALLS =
      List.of(
          new Fall("March 2023", LocalDate.of(2023, 3, 14), LocalDate.of(2023, 3, 15)),
          new Fall("August 2024", LocalDate.of(2024, 8, 6), LocalDate.of(2024, 8, 6)),
          new Fall("April 2025", LocalDate.of(2025, 4, 8), LocalDate.of(2025, 4, 9)));

  /** {@code explainedPercent} is null when the price never moved. */
  public record Sensitivity(
      String symbol,
      BigDecimal sensitivity,
      BigDecimal marginOfError,
      BigDecimal explainedPercent) {}

  /** Estimated uses only returns before {@code from}. */
  public record Replay(
      String name,
      LocalDate from,
      LocalDate to,
      BigDecimal marketPercent,
      int observations,
      StressResult actual,
      StressResult estimated) {}

  public record Result(
      String status,
      String index,
      LocalDate from,
      LocalDate date,
      BigDecimal movePercent,
      int observations,
      int minimum,
      Sensitivity portfolio,
      List<Sensitivity> assets,
      StressResult linked,
      StressResult sameShock,
      List<Replay> replays) {}

  /** {@code prices} must hold the index as well as every held asset. */
  public static Result run(
      Snapshot s, LocalDate from, Map<PriceKey, BigDecimal> prices, BigDecimal move) {
    if (move == null || move.scale() > 4 || move.abs().compareTo(LIMIT) > 0)
      throw DomainException.invalid(
          "INVALID_MARKET_MOVE",
          "Choose a market move from -50% to +50% with at most 4 decimals.");
    if (s.totalValue() == null) return unavailable("MISSING_PRICES", s, from, move, 0);
    var held = RiskEngine.held(s);
    if (held.isEmpty()) {
      var unchanged = RiskEngine.reprice(s, new Scenario("Market move", move, Map.of()));
      return new Result(
          s.totalValue().signum() == 0 ? "ZERO_EQUITY" : "CASH_ONLY",
          FactorPrices.INDEX,
          from,
          s.date(),
          move,
          0,
          MINIMUM,
          null,
          List.of(),
          unchanged,
          unchanged,
          List.of());
    }
    if (s.totalValue().signum() == 0) return unavailable("ZERO_EQUITY", s, from, move, 0);

    List<LocalDate> dates =
        from.datesUntil(s.date().plusDays(1)).filter(RiskEngine::weekday).toList();
    double[] market = returns(FactorPrices.INDEX, dates, prices);
    Map<String, double[]> assets = new LinkedHashMap<>();
    for (var p : held) assets.put(p.symbol(), returns(p.symbol(), dates, prices));
    if (market == null || assets.containsValue(null))
      return unavailable("MISSING_HISTORY", s, from, move, 0);
    if (market.length < MINIMUM)
      return unavailable("INSUFFICIENT_OBSERVATIONS", s, from, move, market.length);

    double[] portfolio = new double[market.length];
    for (var p : held) {
      double weight = p.marketValue().divide(s.totalValue(), 18, ROUND).doubleValue();
      double[] asset = assets.get(p.symbol());
      for (int t = 0; t < portfolio.length; t++) portfolio[t] += weight * asset[t];
    }
    var sensitivities = estimate(assets, market, market.length);
    return new Result(
        "COMPLETE",
        FactorPrices.INDEX,
        from,
        s.date(),
        move,
        market.length,
        MINIMUM,
        fit("PORTFOLIO", portfolio, market, market.length),
        sensitivities,
        linked("Market-linked", s, sensitivities, move),
        RiskEngine.reprice(s, new Scenario("Same shock", move, Map.of())),
        replays(s, held, dates, prices, assets, market));
  }

  private static Result unavailable(
      String status, Snapshot s, LocalDate from, BigDecimal move, int observations) {
    return new Result(
        status,
        FactorPrices.INDEX,
        from,
        s.date(),
        move,
        observations,
        MINIMUM,
        null,
        List.of(),
        null,
        null,
        List.of());
  }

  private static List<Replay> replays(
      Snapshot s,
      List<Position> held,
      List<LocalDate> dates,
      Map<PriceKey, BigDecimal> prices,
      Map<String, double[]> assets,
      double[] market) {
    List<Replay> result = new ArrayList<>();
    for (Fall fall : FALLS) {
      int first = dates.indexOf(fall.first()), last = dates.indexOf(fall.last());
      // Return t runs from date t to date t + 1, so first - 1 returns end before the fall.
      if (last < 0 || first - 1 < MINIMUM) continue;
      LocalDate before = dates.get(first - 1);
      Map<String, BigDecimal> moves = new HashMap<>();
      for (var p : held) moves.put(p.symbol(), move(p.symbol(), before, fall.last(), prices));
      BigDecimal index = move(FactorPrices.INDEX, before, fall.last(), prices);
      result.add(
          new Replay(
              fall.name(),
              fall.first(),
              fall.last(),
              index,
              first - 1,
              RiskEngine.reprice(s, new Scenario(fall.name(), index, moves)),
              linked(fall.name(), s, estimate(assets, market, first - 1), index)));
    }
    return List.copyOf(result);
  }

  private static StressResult linked(
      String name, Snapshot s, List<Sensitivity> sensitivities, BigDecimal move) {
    Map<String, BigDecimal> shocks = new HashMap<>();
    for (var x : sensitivities)
      shocks.put(
          x.symbol(),
          x.sensitivity().multiply(move).setScale(4, ROUND).max(HUNDRED.negate()));
    return RiskEngine.reprice(s, new Scenario(name, move, shocks));
  }

  private static BigDecimal move(
      String symbol, LocalDate before, LocalDate last, Map<PriceKey, BigDecimal> prices) {
    return prices
        .get(new PriceKey(symbol, last))
        .divide(prices.get(new PriceKey(symbol, before)), 18, ROUND)
        .subtract(BigDecimal.ONE)
        .multiply(HUNDRED)
        .setScale(4, ROUND);
  }

  /** Null when any weekday close is missing. */
  private static double[] returns(
      String symbol, List<LocalDate> dates, Map<PriceKey, BigDecimal> prices) {
    double[] result = new double[Math.max(0, dates.size() - 1)];
    BigDecimal previous = null;
    for (int i = 0; i < dates.size(); i++) {
      BigDecimal price = prices.get(new PriceKey(symbol, dates.get(i)));
      if (price == null || price.signum() <= 0) return null;
      if (i > 0)
        result[i - 1] = price.divide(previous, 18, ROUND).subtract(BigDecimal.ONE).doubleValue();
      previous = price;
    }
    return result;
  }

  private static List<Sensitivity> estimate(
      Map<String, double[]> assets, double[] market, int observations) {
    return assets.entrySet().stream()
        .map(e -> fit(e.getKey(), e.getValue(), market, observations))
        .toList();
  }

  /** Least-squares slope of the first {@code n} returns on the market's. */
  static Sensitivity fit(String symbol, double[] asset, double[] market, int n) {
    double meanAsset = Arrays.stream(asset, 0, n).sum() / n;
    double meanMarket = Arrays.stream(market, 0, n).sum() / n;
    double xx = 0, xy = 0, yy = 0;
    for (int t = 0; t < n; t++) {
      double x = market[t] - meanMarket, y = asset[t] - meanAsset;
      xx += x * x;
      xy += x * y;
      yy += y * y;
    }
    if (yy < NO_MOVEMENT || xx < NO_MOVEMENT)
      return new Sensitivity(symbol, decimal(0), decimal(0), null);
    double slope = xy / xx, unexplained = Math.max(0, yy - slope * xy);
    return new Sensitivity(
        symbol,
        decimal(slope),
        decimal(1.96 * Math.sqrt(unexplained / (n - 2) / xx)),
        decimal(100 * (1 - unexplained / yy)));
  }

  private static BigDecimal decimal(double value) {
    return BigDecimal.valueOf(value).setScale(4, ROUND);
  }
}
