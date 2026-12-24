package com.aegis.analytics;

import com.aegis.analytics.ValuationEngine.Point;
import com.aegis.analytics.ValuationEngine.Status;
import java.math.*;
import java.time.*;
import java.util.*;

/** Compares portfolio value with the same money held in an index. docs/PHASE9_PLAN.md. */
public final class BenchmarkEngine {
  static final int MINIMUM = 30;
  private static final BigDecimal HUNDRED = new BigDecimal("100");
  private static final RoundingMode ROUND = RoundingMode.HALF_EVEN;

  private BenchmarkEngine() {}

  public record Drop(BigDecimal percent, LocalDate peakDate, LocalDate troughDate) {}

  public record Value(LocalDate date, BigDecimal portfolio, BigDecimal benchmark) {}

  /** {@code from} and {@code to} are the first and last closes compared. */
  public record Comparison(
      String status,
      LocalDate from,
      LocalDate to,
      BigDecimal portfolioReturnPercent,
      BigDecimal benchmarkReturnPercent,
      BigDecimal differencePoints,
      Drop portfolioDrop,
      Drop benchmarkDrop,
      BigDecimal trackingErrorPercent,
      int observations,
      int minimum,
      List<Value> points) {}

  public static Comparison compare(List<Point> values, Map<LocalDate, BigDecimal> index) {
    var weekdays =
        values.stream()
            .filter(p -> p.date().getDayOfWeek().getValue() <= DayOfWeek.FRIDAY.getValue())
            .toList();
    LocalDate from = weekdays.isEmpty() ? null : weekdays.getFirst().date(),
        to = weekdays.isEmpty() ? null : weekdays.getLast().date();
    int n = Math.max(0, weekdays.size() - 1);
    String status = "COMPLETE";
    if (n < 1) status = "INSUFFICIENT_OBSERVATIONS";
    else if (weekdays.stream().anyMatch(p -> p.status() != Status.COMPLETE))
      status = "MISSING_VALUATIONS";
    else if (weekdays.stream()
        .map(p -> index.get(p.date()))
        .anyMatch(close -> close == null || close.signum() <= 0)) status = "MISSING_BENCHMARK";
    else if (weekdays.stream().anyMatch(p -> p.totalValue().signum() <= 0)) status = "ZERO_VALUE";
    if (!status.equals("COMPLETE"))
      return new Comparison(
          status, from, to, null, null, null, null, null, null, n, MINIMUM, List.of());

    var dates = weekdays.stream().map(Point::date).toList();
    var portfolio = weekdays.stream().map(Point::totalValue).toList();
    var closes = dates.stream().map(index::get).toList();
    List<Value> points = new ArrayList<>();
    for (int t = 0; t < dates.size(); t++)
      points.add(
          new Value(
              dates.get(t),
              portfolio.get(t),
              portfolio.getFirst().multiply(closes.get(t)).divide(closes.getFirst(), 2, ROUND)));
    BigDecimal own = change(portfolio), market = change(closes);
    return new Comparison(
        status,
        from,
        to,
        own,
        market,
        own.subtract(market),
        drop(dates, portfolio),
        drop(dates, closes),
        n < MINIMUM ? null : trackingError(portfolio, closes),
        n,
        MINIMUM,
        List.copyOf(points));
  }

  private static BigDecimal change(List<BigDecimal> series) {
    return ValuationEngine.percent(
        series.getLast().subtract(series.getFirst()), series.getFirst());
  }

  /** Largest fall from an earlier peak; both dates are the first close when nothing fell. */
  private static Drop drop(List<LocalDate> dates, List<BigDecimal> series) {
    BigDecimal peak = series.getFirst(), worst = BigDecimal.ZERO;
    LocalDate running = dates.getFirst(), peakDate = running, troughDate = running;
    for (int t = 0; t < series.size(); t++) {
      BigDecimal value = series.get(t);
      if (value.compareTo(peak) > 0) {
        peak = value;
        running = dates.get(t);
      }
      BigDecimal decline = peak.subtract(value).divide(peak, 18, ROUND);
      if (decline.compareTo(worst) > 0) {
        worst = decline;
        peakDate = running;
        troughDate = dates.get(t);
      }
    }
    return new Drop(worst.multiply(HUNDRED).setScale(4, ROUND), peakDate, troughDate);
  }

  private static BigDecimal trackingError(List<BigDecimal> portfolio, List<BigDecimal> closes) {
    double[] gaps = new double[portfolio.size() - 1];
    for (int t = 0; t < gaps.length; t++)
      gaps[t] =
          portfolio
              .get(t + 1)
              .divide(portfolio.get(t), 18, ROUND)
              .subtract(closes.get(t + 1).divide(closes.get(t), 18, ROUND))
              .doubleValue();
    double mean = Arrays.stream(gaps).average().orElseThrow(), sum = 0;
    for (double gap : gaps) sum += (gap - mean) * (gap - mean);
    return BigDecimal.valueOf(100 * Math.sqrt(252 * sum / (gaps.length - 1))).setScale(4, ROUND);
  }
}
