package com.aegis.risk;

import com.aegis.analytics.ValuationEngine.*;
import com.aegis.risk.RiskEngine.Shock;
import java.math.*;
import java.util.*;

/** Which holdings drive portfolio volatility, and how they move together. docs/PHASE7_PLAN.md. */
public final class RiskDecomposition {
  private static final int MINIMUM = 30;
  private static final BigDecimal HUNDRED = new BigDecimal("100");
  // Averaging identical returns can leave a rounding residue far below any real price move.
  private static final double NO_MOVEMENT = 1e-12;

  private RiskDecomposition() {}

  public record Contribution(String symbol, BigDecimal weightPercent, BigDecimal riskPercent) {}

  public record Contributions(
      String status,
      List<Contribution> assets,
      BigDecimal diversificationPercent,
      int observations,
      int minimum) {}

  /** Rows and columns follow {@code symbols}; an undefined coefficient is null. */
  public record Correlation(
      String status,
      List<String> symbols,
      List<List<BigDecimal>> values,
      int observations,
      int minimum) {}

  private static String state(String state, int observations) {
    return state.equals("COMPLETE") && observations < MINIMUM ? "INSUFFICIENT_OBSERVATIONS" : state;
  }

  static Contributions contributions(
      String sample, List<Position> held, BigDecimal equity, List<Shock> points) {
    int n = points.size();
    String state = state(sample, n);
    if (!state.equals("COMPLETE")) return new Contributions(state, List.of(), null, n, MINIMUM);
    double[] weights = new double[held.size()];
    double[][] assets = new double[held.size()][];
    double[] portfolio = new double[n];
    for (int i = 0; i < weights.length; i++) {
      weights[i] = held.get(i).marketValue().divide(equity, 18, RoundingMode.HALF_EVEN).doubleValue();
      assets[i] = centered(points, held.get(i).symbol());
      for (int t = 0; t < n; t++) portfolio[t] += weights[i] * assets[i][t];
    }
    double deviation = deviation(portfolio);
    if (deviation < NO_MOVEMENT)
      return new Contributions("ZERO_VOLATILITY", List.of(), null, n, MINIMUM);
    double undiversified = 0, variance = deviation * deviation;
    List<Contribution> result = new ArrayList<>();
    for (int i = 0; i < weights.length; i++) {
      undiversified += weights[i] * deviation(assets[i]);
      double share = weights[i] * covariance(assets[i], portfolio) / variance;
      result.add(
          new Contribution(
              held.get(i).symbol(),
              held.get(i)
                  .marketValue()
                  .multiply(HUNDRED)
                  .divide(equity, 4, RoundingMode.HALF_EVEN),
              decimal(100 * share)));
    }
    return new Contributions(
        state, List.copyOf(result), decimal(100 * (1 - deviation / undiversified)), n, MINIMUM);
  }

  static Correlation correlation(String sample, List<Position> held, List<Shock> points) {
    int n = points.size();
    String state = state(sample, n);
    if (!state.equals("COMPLETE"))
      return new Correlation(state, List.of(), List.of(), n, MINIMUM);
    List<String> symbols = held.stream().map(Position::symbol).toList();
    List<double[]> returns = symbols.stream().map(s -> centered(points, s)).toList();
    double[] deviations = returns.stream().mapToDouble(RiskDecomposition::deviation).toArray();
    List<List<BigDecimal>> rows = new ArrayList<>();
    for (int i = 0; i < deviations.length; i++) {
      List<BigDecimal> row = new ArrayList<>();
      for (int j = 0; j < deviations.length; j++) {
        if (deviations[i] < NO_MOVEMENT || deviations[j] < NO_MOVEMENT) row.add(null);
        else if (i == j) row.add(decimal(1));
        else {
          double value =
              covariance(returns.get(i), returns.get(j)) / (deviations[i] * deviations[j]);
          row.add(decimal(Math.clamp(value, -1, 1)));
        }
      }
      rows.add(Collections.unmodifiableList(row));
    }
    return new Correlation(state, symbols, List.copyOf(rows), n, MINIMUM);
  }

  private static double[] centered(List<Shock> points, String symbol) {
    double[] values =
        points.stream().mapToDouble(p -> p.assetReturns().get(symbol).doubleValue()).toArray();
    double mean = Arrays.stream(values).average().orElseThrow();
    for (int t = 0; t < values.length; t++) values[t] -= mean;
    return values;
  }

  /** Sample covariance of series that already have zero mean. */
  private static double covariance(double[] a, double[] b) {
    double sum = 0;
    for (int t = 0; t < a.length; t++) sum += a[t] * b[t];
    return sum / (a.length - 1);
  }

  private static double deviation(double[] a) {
    return Math.sqrt(covariance(a, a));
  }

  private static BigDecimal decimal(double value) {
    return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_EVEN);
  }
}
