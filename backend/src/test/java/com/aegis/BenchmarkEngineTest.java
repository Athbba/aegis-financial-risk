package com.aegis;

import static org.assertj.core.api.Assertions.*;

import com.aegis.analytics.*;
import com.aegis.analytics.ValuationEngine.*;
import com.aegis.market.*;
import com.aegis.risk.RiskEngine;
import java.math.*;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.*;
import org.junit.jupiter.api.Test;

/** Phase 9 against hand calculations and the values fixed in docs/PHASE9_PLAN.md. */
class BenchmarkEngineTest {
  static final LocalDate BUY = LocalDate.of(2024, 1, 2), END = SyntheticPrices.END;
  static final Map<PriceKey, BigDecimal> PRICES =
      Stream.concat(SyntheticPrices.generate().stream(), FactorPrices.generate().stream())
          .collect(
              Collectors.toUnmodifiableMap(p -> new PriceKey(p.symbol(), p.date()), p -> p.close()));

  static BigDecimal d(String s) {
    return new BigDecimal(s);
  }

  static Map<LocalDate, BigDecimal> index(LocalDate from, LocalDate to) {
    return from.datesUntil(to.plusDays(1))
        .filter(day -> PRICES.containsKey(new PriceKey("AEGIDX", day)))
        .collect(Collectors.toMap(day -> day, day -> PRICES.get(new PriceKey("AEGIDX", day))));
  }

  /** USD 10,000 with the same percentage in each symbol, bought at the 2024-01-02 close. */
  static List<Point> points(LocalDate from, LocalDate to, int percent, String... symbols) {
    List<Event> events = new ArrayList<>();
    for (String symbol : symbols) {
      BigDecimal price = PRICES.get(new PriceKey(symbol, BUY));
      BigDecimal quantity =
          BigDecimal.valueOf(percent * 100L).divide(price, 6, RoundingMode.DOWN);
      BigDecimal gross = quantity.multiply(price).setScale(2, RoundingMode.HALF_EVEN);
      events.add(new Event(BUY, symbol, quantity, gross.negate(), gross, d("0")));
    }
    return ValuationEngine.timeline(d("10000"), from, to, events, PRICES).points();
  }

  static void near(BigDecimal actual, double expected) {
    assertThat(actual.doubleValue()).isCloseTo(expected, within(.0101));
  }

  static Point point(int day, String value) {
    BigDecimal v = value == null ? null : d(value);
    return new Point(
        LocalDate.of(2024, 1, day),
        value == null ? Status.MISSING_PRICES : Status.COMPLETE,
        d("0"),
        v,
        v,
        d("0"),
        v,
        v,
        null,
        List.of());
  }

  @Test
  void valuesReturnsDropsAndDifferenceMatchHandCalculation() {
    // Tue–Thu. Portfolio 200 → 220 → 198 (−1%, drop 10%); index 50 → 45 → 60 (+20%, drop 10%).
    var r =
        BenchmarkEngine.compare(
            List.of(point(2, "200"), point(3, "220"), point(4, "198")),
            Map.of(
                LocalDate.of(2024, 1, 2), d("50"),
                LocalDate.of(2024, 1, 3), d("45"),
                LocalDate.of(2024, 1, 4), d("60")));
    assertThat(r.status()).isEqualTo("COMPLETE");
    assertThat(r.points())
        .extracting(p -> p.benchmark().toPlainString())
        .containsExactly("200.00", "180.00", "240.00");
    assertThat(r.portfolioReturnPercent()).isEqualByComparingTo("-1");
    assertThat(r.benchmarkReturnPercent()).isEqualByComparingTo("20");
    assertThat(r.differencePoints()).isEqualByComparingTo("-21");
    assertThat(r.portfolioDrop())
        .isEqualTo(
            new BenchmarkEngine.Drop(
                d("10.0000"), LocalDate.of(2024, 1, 3), LocalDate.of(2024, 1, 4)));
    assertThat(r.benchmarkDrop())
        .isEqualTo(
            new BenchmarkEngine.Drop(
                d("10.0000"), LocalDate.of(2024, 1, 2), LocalDate.of(2024, 1, 3)));
    // Two daily pairs are enough for returns but not for a tracking error.
    assertThat(r.trackingErrorPercent()).isNull();
    assertThat(r.observations()).isEqualTo(2);
  }

  @Test
  void comparisonsMatchThePrototype() {
    check(30, 40.99, 15.66, 9.40, "NOVARA", "GRIDUM", "EMBERA");
    check(40, 48.53, 13.68, 12.29, "NOVARA", "PIXLEN");
    check(40, 1.41, 11.33, 10.08, "LOAFLY", "FLUXIA");
  }

  private static void check(
      int percent, double gain, double drop, double tracking, String... symbols) {
    var values = points(BUY, END, percent, symbols);
    var r = BenchmarkEngine.compare(values, index(BUY, END));
    assertThat(r.points()).hasSize(522);
    near(r.portfolioReturnPercent(), gain);
    near(r.benchmarkReturnPercent(), 31.60);
    near(r.differencePoints(), gain - 31.60);
    near(r.portfolioDrop().percent(), drop);
    near(r.benchmarkDrop().percent(), 10.51);
    near(r.trackingErrorPercent(), tracking);
    var drawdown = RiskEngine.drawdown(BUY, END, values);
    assertThat(r.portfolioDrop())
        .isEqualTo(
            new BenchmarkEngine.Drop(
                drawdown.percent(), drawdown.peakDate(), drawdown.troughDate()));
  }

  @Test
  void holdingTheIndexMatchesItAndCashEarnsNothing() {
    var same = BenchmarkEngine.compare(points(BUY, END, 100, "AEGIDX"), index(BUY, END));
    near(same.differencePoints(), 0);
    near(same.trackingErrorPercent(), 0);
    var cash = BenchmarkEngine.compare(points(BUY, END, 0), index(BUY, END));
    assertThat(cash.portfolioReturnPercent()).isZero();
    assertThat(cash.portfolioDrop().percent()).isZero();
    near(cash.differencePoints(), -31.60);
  }

  @Test
  void weekendEndpointsUseTheClosesInsideTheRange() {
    // Saturday 6 January to Sunday 21 January 2024.
    LocalDate from = LocalDate.of(2024, 1, 6), to = LocalDate.of(2024, 1, 21);
    var r = BenchmarkEngine.compare(points(from, to, 50, "NOVARA"), index(from, to));
    assertThat(r.status()).isEqualTo("COMPLETE");
    assertThat(r.from()).isEqualTo("2024-01-08");
    assertThat(r.to()).isEqualTo("2024-01-19");
    assertThat(r.points()).hasSize(10);
  }

  @Test
  void trackingErrorNeedsThirtyDailyPairs() {
    // 30 weekdays give 29 pairs, 31 give 30.
    assertThat(tracking(LocalDate.of(2024, 2, 12))).isNull();
    assertThat(tracking(LocalDate.of(2024, 2, 13))).isPositive();
  }

  private static BigDecimal tracking(LocalDate to) {
    return BenchmarkEngine.compare(points(BUY, to, 50, "NOVARA"), index(BUY, to))
        .trackingErrorPercent();
  }

  @Test
  void unavailableComparisonsAreExplicit() {
    var closes =
        Map.of(LocalDate.of(2024, 1, 2), d("50"), LocalDate.of(2024, 1, 3), d("45"));
    assertState(List.of(point(2, "200")), closes, "INSUFFICIENT_OBSERVATIONS");
    assertState(List.of(point(6, "200"), point(7, "200")), closes, "INSUFFICIENT_OBSERVATIONS");
    assertState(List.of(), closes, "INSUFFICIENT_OBSERVATIONS");
    assertState(List.of(point(2, "200"), point(3, null)), closes, "MISSING_VALUATIONS");
    assertState(
        List.of(point(2, "200"), point(3, "210"), point(4, "210")), closes, "MISSING_BENCHMARK");
    assertState(List.of(point(2, "0"), point(3, "0")), closes, "ZERO_VALUE");
  }

  private static void assertState(
      List<Point> values, Map<LocalDate, BigDecimal> closes, String expected) {
    var r = BenchmarkEngine.compare(values, closes);
    assertThat(r.status()).isEqualTo(expected);
    assertThat(r.portfolioReturnPercent()).isNull();
    assertThat(r.differencePoints()).isNull();
    assertThat(r.points()).isEmpty();
  }
}
