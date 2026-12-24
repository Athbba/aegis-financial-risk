package com.aegis.risk;

import com.aegis.risk.RiskEngine.Returns;
import java.math.*;
import java.time.LocalDate;
import java.util.*;

/** Rolling out-of-sample check of historical VaR. See docs/PHASE7_PLAN.md. */
public final class VarBacktest {
  /** 5% critical value of chi-square with one degree of freedom. */
  static final BigDecimal CRITICAL = new BigDecimal("3.841");

  private VarBacktest() {}

  public record Point(
      LocalDate date, BigDecimal returnPercent, BigDecimal varPercent, boolean breach) {}

  public record Coverage(
      String status,
      int confidence,
      int window,
      int observations,
      int minimum,
      int tested,
      Integer breaches,
      BigDecimal expected,
      BigDecimal statistic,
      BigDecimal critical,
      String verdict,
      List<Point> points) {}

  public static Coverage run(Returns returns, int confidence) {
    if (confidence != 95 && confidence != 99)
      throw new IllegalArgumentException("Supported confidence: 95 or 99");
    int window = confidence == 95 ? 250 : 500, minimum = window + (confidence == 95 ? 100 : 250);
    var sample = returns.points();
    int n = sample.size();
    String state = returns.status();
    if (state.equals("COMPLETE")) {
      if (n < minimum) state = "INSUFFICIENT_OBSERVATIONS";
      else if (sample.stream().allMatch(p -> p.lossUsd().signum() == 0)) state = "ZERO_VOLATILITY";
    }
    if (!state.equals("COMPLETE"))
      return new Coverage(
          state, confidence, window, n, minimum, 0, null, null, null, CRITICAL, null, List.of());
    List<Point> points = new ArrayList<>();
    int breaches = 0;
    for (int day = window; day < n; day++) {
      // Strictly earlier returns only: the tested day never informs its own estimate.
      BigDecimal estimate =
          RiskEngine.nearestRank(
              sample.subList(day - window, day).stream()
                  .map(p -> p.returnPercent().negate())
                  .toList(),
              confidence);
      var tested = sample.get(day);
      boolean breach = tested.returnPercent().negate().compareTo(estimate) > 0;
      if (breach) breaches++;
      points.add(
          new Point(
              tested.date(),
              tested.returnPercent().setScale(4, RoundingMode.HALF_EVEN),
              estimate.setScale(4, RoundingMode.HALF_EVEN),
              breach));
    }
    int tested = points.size();
    BigDecimal expected =
        BigDecimal.valueOf((long) tested * (100 - confidence)).movePointLeft(2).setScale(2);
    double statistic = kupiec(breaches, tested, (100 - confidence) / 100.0);
    return new Coverage(
        state,
        confidence,
        window,
        n,
        minimum,
        tested,
        breaches,
        expected,
        BigDecimal.valueOf(statistic).setScale(4, RoundingMode.HALF_EVEN),
        CRITICAL,
        statistic <= CRITICAL.doubleValue()
            ? "CONSISTENT"
            : BigDecimal.valueOf(breaches).compareTo(expected) > 0 ? "TOO_MANY" : "TOO_FEW",
        List.copyOf(points));
  }

  /** Kupiec proportion-of-failures likelihood ratio. */
  static double kupiec(int breaches, int tested, double probability) {
    double ratio =
        2
            * (logLikelihood(breaches, tested, (double) breaches / tested)
                - logLikelihood(breaches, tested, probability));
    return Math.max(0, ratio);
  }

  private static double logLikelihood(int breaches, int tested, double probability) {
    int kept = tested - breaches;
    return (breaches == 0 ? 0 : breaches * Math.log(probability))
        + (kept == 0 ? 0 : kept * Math.log(1 - probability));
  }
}
