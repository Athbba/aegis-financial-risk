package com.aegis.risk;

import static org.assertj.core.api.Assertions.*;

import com.aegis.analytics.ValuationEngine;
import com.aegis.analytics.ValuationEngine.*;
import com.aegis.market.*;
import com.aegis.risk.RiskEngine.*;
import com.aegis.shared.DomainException;
import java.math.*;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;

/** Phase 8 against hand calculations and the values fixed in docs/PHASE8_PLAN.md. */
class MarketStressTest {
  static final LocalDate START = SyntheticPrices.START, END = SyntheticPrices.END;
  static final Map<PriceKey, BigDecimal> PRICES = RiskAnalyticsTest.PRICES;
  static final BigDecimal FALL = d("-10");

  static BigDecimal d(String s) {
    return new BigDecimal(s);
  }

  /** The same percentage of equity in each symbol at the date's close, the rest in cash. */
  static Snapshot portfolio(
      LocalDate date, Map<PriceKey, BigDecimal> prices, int percent, String... symbols) {
    List<Event> events = new ArrayList<>();
    BigDecimal amount = BigDecimal.valueOf(percent * 10_000_000L);
    for (String symbol : symbols) {
      BigDecimal quantity =
          amount.divide(prices.get(new PriceKey(symbol, date)), 6, RoundingMode.HALF_EVEN);
      events.add(new Event(date, symbol, quantity, amount.negate(), amount, d("0")));
    }
    return ValuationEngine.timeline(d("1000000000"), date, date, events, prices).last();
  }

  static MarketStress.Result run(int percent, String... symbols) {
    return MarketStress.run(portfolio(END, PRICES, percent, symbols), START, PRICES, FALL);
  }

  static MarketStress.Sensitivity of(MarketStress.Result r, String symbol) {
    return r.assets().stream().filter(a -> a.symbol().equals(symbol)).findFirst().orElseThrow();
  }

  static void near(BigDecimal actual, double expected, double tolerance) {
    assertThat(actual.doubleValue()).isCloseTo(expected, within(tolerance));
  }

  @Test
  void slopeMarginAndExplainedShareMatchHandCalculation() {
    // x = 1,2,3,4 and y = 2,4,5,8: Sxx 5, Sxy 9.5, Syy 18.75. Slope 1.9, SSE 0.7, R² .962667,
    // margin 1.96 × √(0.35 / 5) = 0.518567.
    var fit = MarketStress.fit("A", new double[] {2, 4, 5, 8}, new double[] {1, 2, 3, 4}, 4);
    assertThat(fit.sensitivity()).isEqualByComparingTo("1.9");
    assertThat(fit.marginOfError()).isEqualByComparingTo("0.5186");
    assertThat(fit.explainedPercent()).isEqualByComparingTo("96.2667");
    // Only the first n observations count.
    assertThat(
            MarketStress.fit("A", new double[] {2, 4, 5, 8, 900}, new double[] {1, 2, 3, 4, 5}, 4))
        .isEqualTo(fit);
  }

  @Test
  void sensitivitiesMatchThePrototype() {
    var r = run(10, "NOVARA", "GRIDUM", "EMBERA", "FLUXIA", "ALTA", "AEGIDX");
    assertThat(r.status()).isEqualTo("COMPLETE");
    assertThat(r.observations()).isEqualTo(1042);
    Object[][] expected = {
      {"NOVARA", 1.5780, .0846, 56.24},
      {"GRIDUM", .7378, .0521, 42.51},
      {"EMBERA", 1.2075, .0980, 35.95},
      {"FLUXIA", .4372, .0499, 22.08},
      {"ALTA", .0352, .1552, .02},
      {"AEGIDX", 1.0, 0.0, 100.0}
    };
    for (var row : expected) {
      var actual = of(r, (String) row[0]);
      near(actual.sensitivity(), (double) row[1], .000101);
      near(actual.marginOfError(), (double) row[2], .000101);
      near(actual.explainedPercent(), (double) row[3], .0051);
    }
  }

  @Test
  void portfolioMovesAndReplaysMatchThePrototype() {
    check(run(30, "NOVARA", "GRIDUM", "EMBERA"), 1.0570, -10.57, -9,
        new double[][] {{-7.68, -6.93}, {-4.14, -4.58}, {-9.12, -9.62}});
    check(run(40, "NOVARA", "PIXLEN"), 1.1900, -11.90, -8,
        new double[][] {{-9.17, -7.26}, {-6.02, -5.08}, {-11.15, -10.76}});
    check(run(40, "LOAFLY", "FLUXIA"), .3825, -3.82, -8,
        new double[][] {{-2.18, -2.71}, {-1.67, -1.66}, {-3.86, -3.42}});
  }

  private static void check(
      MarketStress.Result r, double sensitivity, double linked, double same, double[][] replays) {
    near(r.portfolio().sensitivity(), sensitivity, .000101);
    near(r.linked().gainLossPercent(), linked, .0101);
    near(r.sameShock().gainLossPercent(), same, .0001);
    assertThat(r.replays())
        .extracting(MarketStress.Replay::name)
        .containsExactly("March 2023", "August 2024", "April 2025");
    assertThat(r.replays())
        .extracting(MarketStress.Replay::observations)
        .containsExactly(310, 675, 850);
    double[] market = {-6.60, -4.31, -9.02};
    for (int i = 0; i < 3; i++) {
      near(r.replays().get(i).marketPercent(), market[i], .0051);
      near(r.replays().get(i).actual().gainLossPercent(), replays[i][0], .0101);
      near(r.replays().get(i).estimated().gainLossPercent(), replays[i][1], .0101);
    }
  }

  @Test
  void estimatesRecoverTheGeneratingModelAndBeatOneShockForAll() {
    String[] symbols =
        FactorPrices.STOCKS.stream().map(FactorPrices.Stock::symbol).toArray(String[]::new);
    var r = run(5, symbols);
    double average =
        FactorPrices.STOCKS.stream()
            .mapToDouble(FactorPrices.Stock::beta)
            .average()
            .orElseThrow();
    for (var stock : FactorPrices.STOCKS)
      near(of(r, stock.symbol()).sensitivity(), stock.beta() / average, .10);
    double linked = 0, same = 0;
    for (var replay : r.replays())
      for (int i = 0; i < symbols.length; i++) {
        double actual = replay.actual().assets().get(i).shockPercent().doubleValue();
        linked +=
            Math.abs(replay.estimated().assets().get(i).shockPercent().doubleValue() - actual);
        same += Math.abs(replay.marketPercent().doubleValue() - actual);
      }
    assertThat(linked / 48).isCloseTo(1.06, within(.0051));
    assertThat(same / 48).isCloseTo(2.36, within(.0051));
  }

  @Test
  void everyReplayedFallIsAWholeRunOfScriptedFalls() {
    List<LocalDate> replayed = new ArrayList<>();
    for (var fall : MarketStress.FALLS)
      fall.first().datesUntil(fall.last().plusDays(1)).forEach(replayed::add);
    assertThat(replayed)
        .containsExactlyInAnyOrderElementsOf(
            FactorPrices.SHOCKS.entrySet().stream()
                .filter(e -> e.getValue() < 0)
                .map(Map.Entry::getKey)
                .toList());
  }

  @Test
  void aReplayEstimateNeverUsesTheFallOrLaterPrices() {
    var snapshot = portfolio(END, PRICES, 30, "NOVARA", "GRIDUM", "EMBERA");
    var before = MarketStress.run(snapshot, START, PRICES, FALL);
    for (int i = 0; i < 3; i++) {
      LocalDate first = MarketStress.FALLS.get(i).first();
      Map<PriceKey, BigDecimal> changed = new HashMap<>(PRICES);
      // Distort every later stock price; leave the index alone so the market move is the same.
      for (String symbol : List.of("NOVARA", "GRIDUM", "EMBERA"))
        first
            .datesUntil(END.plusDays(1))
            .forEach(
                day ->
                    changed.computeIfPresent(
                        new PriceKey(symbol, day),
                        (k, v) -> v.multiply(BigDecimal.valueOf(1 + day.getDayOfMonth() % 7))));
      var after = MarketStress.run(snapshot, START, changed, FALL);
      assertThat(after.replays().get(i).estimated())
          .isEqualTo(before.replays().get(i).estimated());
      assertThat(after.replays().get(i).actual()).isNotEqualTo(before.replays().get(i).actual());
      assertThat(after.assets()).isNotEqualTo(before.assets());
    }
  }

  @Test
  void onlyFallsThatEndedByTheSelectedDateAreReplayed() {
    for (var entry :
        Map.of("2023-03-14", 0, "2023-03-15", 1, "2024-08-06", 2, "2025-04-08", 2, "2025-04-09", 3)
            .entrySet()) {
      LocalDate date = LocalDate.parse(entry.getKey());
      var r = MarketStress.run(portfolio(date, PRICES, 30, "NOVARA"), START, PRICES, FALL);
      assertThat(r.replays()).as(entry.getKey()).hasSize(entry.getValue());
    }
  }

  @Test
  void shocksStopAtTotalLossAndContributionsReconcile() {
    // An asset that always moves three times as far as the index.
    Map<PriceKey, BigDecimal> prices = new HashMap<>();
    LocalDate end = START.plusDays(120);
    BigDecimal index = d("100"), asset = d("100");
    int i = 0;
    for (LocalDate day = START; !day.isAfter(end); day = day.plusDays(1)) {
      if (!RiskEngine.weekday(day)) continue;
      BigDecimal move = d(i++ % 2 == 0 ? "0.01" : "-0.01");
      index = index.multiply(BigDecimal.ONE.add(move)).setScale(12, RoundingMode.HALF_EVEN);
      asset =
          asset
              .multiply(BigDecimal.ONE.add(move.multiply(d("3"))))
              .setScale(12, RoundingMode.HALF_EVEN);
      prices.put(new PriceKey("AEGIDX", day), index);
      prices.put(new PriceKey("TRIPLE", day), asset);
    }
    while (!RiskEngine.weekday(end)) end = end.minusDays(1);
    var r = MarketStress.run(portfolio(end, prices, 50, "TRIPLE"), START, prices, d("-50"));
    near(of(r, "TRIPLE").sensitivity(), 3, .0001);
    assertThat(r.linked().assets().getFirst().shockPercent()).isEqualByComparingTo("-100");
    assertThat(r.linked().assets().getFirst().stressedValue()).isZero();
    assertThat(r.linked().stressedValue()).isEqualByComparingTo(r.linked().cash());

    var mixed = run(30, "NOVARA", "GRIDUM", "EMBERA").linked();
    assertThat(
            mixed.assets().stream()
                .map(StressAsset::gainLoss)
                .reduce(BigDecimal.ZERO, BigDecimal::add))
        .isEqualByComparingTo(mixed.gainLoss());
    assertThat(mixed.currentValue().add(mixed.gainLoss()))
        .isEqualByComparingTo(mixed.stressedValue());
  }

  @Test
  void marketMoveIsBounded() {
    var snapshot = portfolio(END, PRICES, 30, "NOVARA");
    for (String move : List.of("-50", "50", "0", "-12.3456"))
      assertThat(MarketStress.run(snapshot, START, PRICES, d(move)).status())
          .isEqualTo("COMPLETE");
    for (BigDecimal move : Arrays.asList(null, d("-50.0001"), d("50.0001"), d("1.00001")))
      assertThatThrownBy(() -> MarketStress.run(snapshot, START, PRICES, move))
          .isInstanceOf(DomainException.class);
  }
}
