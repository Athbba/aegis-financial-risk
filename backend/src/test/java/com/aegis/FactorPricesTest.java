package com.aegis;

import static org.assertj.core.api.Assertions.*;

import com.aegis.market.*;
import com.aegis.market.SyntheticPrices.Price;
import java.math.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Acceptance ranges come from docs/PHASE6_PLAN.md and were fixed before the generator existed. */
class FactorPricesTest {
  static final List<Price> PRICES = FactorPrices.generate();
  static final Map<String, List<Price>> PATHS = paths(PRICES);

  static Map<String, List<Price>> paths(List<Price> prices) {
    return prices.stream()
        .collect(Collectors.groupingBy(Price::symbol, LinkedHashMap::new, Collectors.toList()));
  }

  static double[] returns(List<Price> path) {
    double[] result = new double[path.size() - 1];
    for (int t = 1; t < path.size(); t++)
      result[t - 1] =
          path.get(t).close().doubleValue() / path.get(t - 1).close().doubleValue() - 1;
    return result;
  }

  static double[] returns(String symbol) {
    return returns(PATHS.get(symbol));
  }

  static double covariance(double[] a, double[] b) {
    double meanA = Arrays.stream(a).average().orElseThrow();
    double meanB = Arrays.stream(b).average().orElseThrow();
    double sum = 0;
    for (int t = 0; t < a.length; t++) sum += (a[t] - meanA) * (b[t] - meanB);
    return sum / (a.length - 1);
  }

  static double deviation(double[] a) {
    return Math.sqrt(covariance(a, a));
  }

  static double annualVolatility(String symbol) {
    return deviation(returns(symbol)) * Math.sqrt(252);
  }

  /** Volatility of an equal daily split as a share of the members' average volatility. */
  static double retainedVolatility(List<double[]> members) {
    double[] split = new double[members.getFirst().length];
    for (double[] member : members)
      for (int t = 0; t < split.length; t++) split[t] += member[t] / members.size();
    return deviation(split)
        / members.stream().mapToDouble(FactorPricesTest::deviation).average().orElseThrow();
  }

  static String checksum(List<Price> prices) throws Exception {
    var digest = MessageDigest.getInstance("SHA-256");
    for (var p : prices)
      digest.update(
          (p.symbol() + "," + p.date() + "," + p.close().toPlainString() + "\n")
              .getBytes(StandardCharsets.UTF_8));
    return HexFormat.of().formatHex(digest.digest());
  }

  @Test
  void publishedDatasetsNeverChange() throws Exception {
    assertThat(checksum(SyntheticPrices.generate()))
        .isEqualTo("282c0eea2e32d5624edbe67a6a3a517efea71627ffac8a5c0b7d3ea610f2ab0a");
    assertThat(checksum(PRICES))
        .isEqualTo("ea67820076c28d02a12908b8084edd3baaa70c335d73d5661ca9dfa3660c8471");
  }

  @Test
  void datasetIsReproduciblePositiveAndWeekdayOnly() {
    assertThat(PRICES).isEqualTo(FactorPrices.generate()).hasSize(17_731);
    assertThat(PATHS).hasSize(17).allSatisfy((symbol, path) -> assertThat(path).hasSize(1043));
    assertThat(PATHS.keySet()).allMatch(symbol -> symbol.matches("[A-Z]{6}"));
    assertThat(PRICES)
        .allSatisfy(
            p -> {
              assertThat(p.close()).isPositive().hasScaleOf(4);
              assertThat(p.date().getDayOfWeek()).isNotIn(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
              assertThat(p.date()).isBetween(SyntheticPrices.START, SyntheticPrices.END);
            });
  }

  @Test
  void stocksShareMarketRiskAndSectorsShareMore() {
    List<Double> within = new ArrayList<>(), across = new ArrayList<>();
    for (var a : FactorPrices.STOCKS)
      for (var b : FactorPrices.STOCKS) {
        if (a.symbol().compareTo(b.symbol()) >= 0) continue;
        double[] x = returns(a.symbol()), y = returns(b.symbol());
        (a.sector().equals(b.sector()) ? within : across)
            .add(covariance(x, y) / deviation(x) / deviation(y));
      }
    assertThat(within).hasSize(8);
    assertThat(across).hasSize(112);
    assertThat(within.stream().mapToDouble(x -> x).average().orElseThrow()).isBetween(.50, .65);
    assertThat(across.stream().mapToDouble(x -> x).average().orElseThrow()).isBetween(.30, .45);
  }

  @Test
  void volatilityIsPlausibleForStocksAndLowerForTheIndex() {
    assertThat(annualVolatility(FactorPrices.INDEX)).isBetween(.11, .17);
    assertThat(FactorPrices.STOCKS)
        .allSatisfy(s -> assertThat(annualVolatility(s.symbol())).isBetween(.08, .35));
  }

  @Test
  void worstIndexDayIsAScriptedShock() {
    double[] index = returns(FactorPrices.INDEX);
    int worst = 0;
    for (int t = 1; t < index.length; t++) if (index[t] < index[worst]) worst = t;
    assertThat(index[worst]).isBetween(-.07, -.04);
    assertThat(FactorPrices.SHOCKS)
        .containsKey(PATHS.get(FactorPrices.INDEX).get(worst + 1).date());
  }

  @Test
  void diversificationHelpsLessThanWithIndependentAssets() {
    assertThat(
            retainedVolatility(
                List.of(returns("NOVARA"), returns("GRIDUM"), returns("EMBERA"))))
        .isBetween(.70, .85);
    assertThat(
            retainedVolatility(
                paths(SyntheticPrices.generate()).values().stream()
                    .map(FactorPricesTest::returns)
                    .toList()))
        .isCloseTo(.61, within(.01));
  }

  @Test
  void indexIsRecomputableFromPublishedCloses() {
    var index = PATHS.get(FactorPrices.INDEX);
    assertThat(index.getFirst().close()).isEqualByComparingTo("100");
    for (int t = 1; t < index.size(); t++) {
      BigDecimal sum = BigDecimal.ZERO;
      for (var stock : FactorPrices.STOCKS) {
        var path = PATHS.get(stock.symbol());
        assertThat(path.get(t).date()).isEqualTo(index.get(t).date());
        sum =
            sum.add(
                path.get(t)
                    .close()
                    .divide(path.get(t - 1).close(), 18, RoundingMode.HALF_EVEN)
                    .subtract(BigDecimal.ONE));
      }
      BigDecimal mean = sum.divide(new BigDecimal("16"), 18, RoundingMode.HALF_EVEN);
      assertThat(index.get(t).close())
          .isEqualByComparingTo(
              index
                  .get(t - 1)
                  .close()
                  .multiply(BigDecimal.ONE.add(mean))
                  .setScale(4, RoundingMode.HALF_EVEN));
    }
  }
}
