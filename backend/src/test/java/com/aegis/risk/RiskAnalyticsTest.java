package com.aegis.risk;

import static org.assertj.core.api.Assertions.*;

import com.aegis.analytics.ValuationEngine;
import com.aegis.analytics.ValuationEngine.*;
import com.aegis.market.*;
import com.aegis.risk.RiskEngine.*;
import java.math.*;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.*;
import org.junit.jupiter.api.Test;

/** Phase 7 analytics against hand calculations and the values fixed in docs/PHASE7_PLAN.md. */
class RiskAnalyticsTest {
  static final LocalDate START = SyntheticPrices.START, END = SyntheticPrices.END;
  static final LocalDate LOOKBACK = END.minusDays(729);
  static final Map<PriceKey, BigDecimal> PRICES =
      Stream.concat(SyntheticPrices.generate().stream(), FactorPrices.generate().stream())
          .collect(
              Collectors.toUnmodifiableMap(p -> new PriceKey(p.symbol(), p.date()), p -> p.close()));

  static BigDecimal d(String s) {
    return new BigDecimal(s);
  }

  /** Equal 30% holdings and 10% cash at the final close. */
  static Snapshot thirds(String... symbols) {
    List<Event> events = new ArrayList<>();
    for (String symbol : symbols) {
      BigDecimal quantity =
          d("300000000").divide(PRICES.get(new PriceKey(symbol, END)), 6, RoundingMode.HALF_EVEN);
      events.add(new Event(END, symbol, quantity, d("-300000000"), d("300000000"), d("0")));
    }
    return ValuationEngine.timeline(d("1000000000"), END, END, events, PRICES).last();
  }

  static List<BigDecimal> losses(int n) {
    return IntStream.rangeClosed(1, n).mapToObj(BigDecimal::valueOf).toList();
  }

  /** Portfolio of A (weight .5) and B (weight .5) from daily fractional returns. */
  static List<Shock> shocks(double[] a, double[] b) {
    List<Shock> result = new ArrayList<>();
    for (int i = 0; i < a.length; i++) {
      BigDecimal x = BigDecimal.valueOf(a[i]), y = BigDecimal.valueOf(b[i]);
      BigDecimal percent = x.add(y).multiply(d("50"));
      result.add(
          new Shock(START.plusDays(i), percent, percent.negate(), Map.of("A", x, "B", y)));
    }
    return result;
  }

  static List<Position> halves() {
    return ValuationEngine.timeline(
            d("100"),
            END,
            END,
            List.of(
                new Event(END, "A", d("1"), d("-50"), d("50"), d("0")),
                new Event(END, "B", d("1"), d("-50"), d("50"), d("0"))),
            Map.of(new PriceKey("A", END), d("50"), new PriceKey("B", END), d("50")))
        .last()
        .positions();
  }

  static double[] repeat(double... pattern) {
    return IntStream.range(0, 40).mapToDouble(i -> pattern[i % pattern.length]).toArray();
  }

  static Returns returns(double... percents) {
    List<Shock> points = new ArrayList<>();
    for (int i = 0; i < percents.length; i++) {
      BigDecimal r = BigDecimal.valueOf(percents[i]);
      points.add(new Shock(START.plusDays(i), r, r.negate(), Map.of()));
    }
    return new Returns("COMPLETE", percents.length, 0, List.of(), points);
  }

  @Test
  void expectedShortfallAveragesWholeAndFractionalTails() {
    // 5% of 500 is the worst 25: mean of 476..500. 1% is the worst 5: mean of 496..500.
    assertThat(RiskEngine.expectedShortfall(losses(500), d("1000"), 95).usd())
        .isEqualByComparingTo("488");
    assertThat(RiskEngine.expectedShortfall(losses(500), d("1000"), 99).usd())
        .isEqualByComparingTo("498");
    assertThat(RiskEngine.expectedShortfall(losses(500), d("1000"), 99).percent())
        .isEqualByComparingTo("49.8");
    // 5% of 110 is 5.5: (110+109+108+107+106 + .5 × 105) / 5.5 = 107.7272…
    assertThat(RiskEngine.expectedShortfall(losses(110), d("1000"), 95).usd())
        .isEqualByComparingTo("107.73");
  }

  @Test
  void expectedShortfallSharesVarMinimumsFloorAndStates() {
    assertThat(RiskEngine.expectedShortfall(losses(99), d("1000"), 95).status())
        .isEqualTo("INSUFFICIENT_OBSERVATIONS");
    assertThat(RiskEngine.expectedShortfall(losses(499), d("1000"), 99).usd()).isNull();
    assertThat(RiskEngine.expectedShortfall(losses(500), d("0"), 99).status())
        .isEqualTo("ZERO_EQUITY");
    assertThat(
            RiskEngine.expectedShortfall(Collections.nCopies(500, d("-1")), d("1000"), 99).usd())
        .isZero();
  }

  @Test
  void expectedShortfallIsNeverBelowVar() {
    var random = new Random(7);
    for (int n = 500; n < 620; n++) {
      List<BigDecimal> sample =
          random.doubles(n, -50, 40).mapToObj(BigDecimal::valueOf).toList();
      for (int confidence : new int[] {95, 99})
        assertThat(RiskEngine.expectedShortfall(sample, d("1000"), confidence).usd())
            .isGreaterThanOrEqualTo(RiskEngine.var(sample, d("1000"), confidence).usd());
    }
  }

  @Test
  void tailLossesMatchTheIndependentPrototype() {
    var factor = RiskEngine.analyze(thirds("NOVARA", "GRIDUM", "EMBERA"), LOOKBACK, PRICES);
    var classic = RiskEngine.analyze(thirds("ALTA", "BRIM", "COVE"), LOOKBACK, PRICES);
    assertThat(tails(factor)).containsExactly("1.48", "2.16", "2.24", "3.58");
    assertThat(tails(classic)).containsExactly("1.50", "1.95", "2.06", "2.68");
  }

  static List<String> tails(Analysis a) {
    return Stream.of(a.var95(), a.expectedShortfall95(), a.var99(), a.expectedShortfall99())
        .map(v -> v.percent().setScale(2, RoundingMode.HALF_EVEN).toString())
        .toList();
  }

  @Test
  void riskSharesMatchHandCalculationAndTheHedgeIsNegative() {
    // B is always −A/2: portfolio = A/4, so A contributes .5·4 = 200% and B .5·(−2) = −100%.
    var result =
        RiskDecomposition.contributions(
            "COMPLETE", halves(), d("100"), shocks(repeat(.02, -.02), repeat(-.01, .01)));
    assertThat(result.status()).isEqualTo("COMPLETE");
    assertThat(result.assets())
        .extracting(RiskDecomposition.Contribution::riskPercent)
        .containsExactly(d("200.0000"), d("-100.0000"));
    // Portfolio .005 against .5·.02 + .5·.01 = .015 undiversified.
    assertThat(result.diversificationPercent()).isEqualByComparingTo("66.6667");
  }

  @Test
  void riskSharesSumToOneHundredOnTheRealDataset() {
    for (String[] symbols :
        List.of(
            new String[] {"NOVARA", "GRIDUM", "EMBERA"}, new String[] {"ALTA", "BRIM", "COVE"})) {
      var result = RiskEngine.analyze(thirds(symbols), LOOKBACK, PRICES).contributions();
      assertThat(
              result.assets().stream()
                  .mapToDouble(a -> a.riskPercent().doubleValue())
                  .sum())
          .isCloseTo(100, within(.001));
      assertThat(result.assets())
          .allSatisfy(a -> assertThat(a.weightPercent()).isEqualByComparingTo("30"));
      assertThat(result.diversificationPercent()).isBetween(d("0"), d("100"));
    }
  }

  @Test
  void correlationIsSymmetricBoundedAndExactForPerfectPairs() {
    var perfect =
        RiskDecomposition.correlation(
            "COMPLETE", halves(), shocks(repeat(.02, -.02), repeat(-.01, .01)));
    assertThat(perfect.values())
        .containsExactly(
            List.of(d("1.0000"), d("-1.0000")), List.of(d("-1.0000"), d("1.0000")));
    var real =
        RiskEngine.analyze(thirds("NOVARA", "GRIDUM", "EMBERA"), LOOKBACK, PRICES).correlation();
    assertThat(real.symbols()).containsExactly("EMBERA", "GRIDUM", "NOVARA");
    for (int i = 0; i < 3; i++)
      for (int j = 0; j < 3; j++) {
        assertThat(real.values().get(i).get(j)).isEqualTo(real.values().get(j).get(i));
        assertThat(real.values().get(i).get(j)).isBetween(d("-1"), d("1"));
        if (i == j) assertThat(real.values().get(i).get(j)).isEqualByComparingTo("1");
      }
  }

  @Test
  void unavailableAndConstantSamplesAreExplicit() {
    var still = shocks(repeat(0), repeat(.01, -.01));
    var correlation = RiskDecomposition.correlation("COMPLETE", halves(), still);
    assertThat(correlation.values().get(0)).containsExactly(null, null);
    assertThat(correlation.values().get(1)).containsExactly(null, d("1.0000"));
    assertThat(
            RiskDecomposition.contributions(
                    "COMPLETE", halves(), d("100"), shocks(repeat(0), repeat(0)))
                .status())
        .isEqualTo("ZERO_VOLATILITY");
    var few = still.subList(0, 29);
    assertThat(RiskDecomposition.correlation("COMPLETE", halves(), few).status())
        .isEqualTo("INSUFFICIENT_OBSERVATIONS");
    assertThat(
            RiskDecomposition.contributions("MISSING_HISTORY", halves(), d("100"), still).assets())
        .isEmpty();
  }

  @Test
  void kupiecMatchesHandCalculation() {
    // 2·[10 ln(.1/.05) + 90 ln(.9/.95)]
    assertThat(VarBacktest.kupiec(10, 100, .05)).isCloseTo(4.130844, within(1e-5));
    assertThat(VarBacktest.kupiec(5, 100, .05)).isCloseTo(0, within(1e-12));
    assertThat(VarBacktest.kupiec(0, 100, .05)).isCloseTo(-200 * Math.log(.95), within(1e-9));
  }

  @Test
  void backtestCountsBreachesAndMatchesThePrototype() {
    var returns =
        RiskEngine.analyze(thirds("NOVARA", "GRIDUM", "EMBERA"), START, PRICES).returns();
    var at95 = VarBacktest.run(returns, 95);
    var at99 = VarBacktest.run(returns, 99);
    assertThat(List.of(at95.tested(), at95.breaches())).containsExactly(792, 44);
    assertThat(List.of(at99.tested(), at99.breaches())).containsExactly(542, 5);
    assertThat(at95.expected()).isEqualByComparingTo("39.6");
    assertThat(at99.expected()).isEqualByComparingTo("5.42");
    assertThat(List.of(at95.verdict(), at99.verdict())).containsOnly("CONSISTENT");
    assertThat(at95.points()).filteredOn(VarBacktest.Point::breach).hasSize(44);
  }

  @Test
  void backtestVerdictsAndStrictBreachBoundary() {
    // Every loss equals its own estimate, so nothing is strictly worse: far too few breaches.
    double[] equal = new double[600];
    Arrays.fill(equal, -1);
    assertThat(VarBacktest.run(returns(equal), 95).breaches()).isZero();
    assertThat(VarBacktest.run(returns(equal), 95).verdict()).isEqualTo("TOO_FEW");
    // Losses that grow every day always exceed the past.
    double[] growing = IntStream.range(0, 600).mapToDouble(i -> -1 - i * .01).toArray();
    assertThat(VarBacktest.run(returns(growing), 95).breaches()).isEqualTo(350);
    assertThat(VarBacktest.run(returns(growing), 95).verdict()).isEqualTo("TOO_MANY");
  }

  @Test
  void backtestNeverUsesTheTestedDayOrLaterPrices() {
    var snapshot = thirds("NOVARA", "GRIDUM", "EMBERA");
    var original = VarBacktest.run(RiskEngine.analyze(snapshot, START, PRICES).returns(), 95);
    LocalDate changed = LocalDate.of(2024, 6, 3);
    Map<PriceKey, BigDecimal> later = new HashMap<>(PRICES);
    later.replaceAll((key, price) -> key.date().isBefore(changed) ? price : d("1"));
    var altered = VarBacktest.run(RiskEngine.analyze(snapshot, START, later).returns(), 95);
    var before =
        original.points().stream().filter(p -> p.date().isBefore(changed)).toList();
    assertThat(before).hasSizeGreaterThan(300);
    assertThat(altered.points().subList(0, before.size())).isEqualTo(before);
    // The crash day itself changes its loss but not the estimate made for it.
    var crash = altered.points().get(before.size());
    assertThat(crash.varPercent())
        .isEqualByComparingTo(original.points().get(before.size()).varPercent());
    assertThat(crash.breach()).isTrue();
  }

  @Test
  void backtestStatesAreExplicit() {
    assertThat(VarBacktest.run(returns(new double[349]), 95).status())
        .isEqualTo("INSUFFICIENT_OBSERVATIONS");
    assertThat(VarBacktest.run(returns(new double[749]), 99).minimum()).isEqualTo(750);
    assertThat(VarBacktest.run(returns(new double[350]), 95).status())
        .isEqualTo("ZERO_VOLATILITY");
    var gap = new Returns("MISSING_HISTORY", 1042, 2, List.of(), List.of());
    var result = VarBacktest.run(gap, 95);
    assertThat(result.status()).isEqualTo("MISSING_HISTORY");
    assertThat(result.breaches()).isNull();
    assertThat(result.verdict()).isNull();
  }
}
