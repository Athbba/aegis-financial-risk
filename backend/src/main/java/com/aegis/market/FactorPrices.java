package com.aegis.market;

import com.aegis.market.SyntheticPrices.Price;
import com.aegis.shared.SimulationCalendar;
import java.math.*;
import java.time.*;
import java.util.*;

/**
 * Second fictional dataset: stocks share market and sector risk. See docs/PHASE6_PLAN.md. Never
 * represents exchange observations.
 */
public final class FactorPrices {
  public static final String VERSION = "synthetic-v2-seed-73200";
  public static final String INDEX = "AEGIDX";
  public static final String INDEX_SECTOR = "Index fund";
  private static final long SEED = 73200;
  private static final RoundingMode ROUND = RoundingMode.HALF_EVEN;

  public record Stock(
      String symbol,
      String name,
      String sector,
      double beta,
      double sectorVolatility,
      double companyVolatility,
      double initial) {}

  /** Append only: a stock's position selects its random stream. */
  public static final List<Stock> STOCKS =
      List.of(
          stock("NOVARA", "Novara Computing", "Technology", 1.35, .006, .011, 140),
          stock("PIXLEN", "Pixlen Displays", "Technology", 1.25, .006, .010, 85),
          stock("GRIDUM", "Gridum Networks", "Infrastructure", .70, .004, .006, 60),
          stock("SPANTA", "Spanta Bridges", "Infrastructure", .80, .004, .007, 95),
          stock("EMBERA", "Embera Fuels", "Energy", 1.05, .010, .010, 48),
          stock("TIDEON", "Tideon Offshore", "Energy", .95, .010, .011, 72),
          stock("LEDGRA", "Ledgra Bank", "Financials", 1.15, .006, .007, 110),
          stock("TILLMO", "Tillmo Payments", "Financials", 1.20, .006, .009, 54),
          stock("VITARO", "Vitaro Medicines", "Healthcare", .75, .005, .008, 130),
          stock("CURELL", "Curell Diagnostics", "Healthcare", .65, .005, .010, 66),
          stock("LOAFLY", "Loafly Foods", "Consumer Staples", .50, .004, .006, 58),
          stock("SOAPEN", "Soapen Household", "Consumer Staples", .55, .004, .006, 77),
          stock("ROAMIO", "Roamio Travel", "Consumer Discretionary", 1.25, .006, .011, 90),
          stock("DECKLY", "Deckly Outdoor", "Consumer Discretionary", 1.15, .006, .010, 42),
          stock("FLUXIA", "Fluxia Electric", "Utilities", .40, .004, .006, 64),
          stock("DAMORA", "Damora Water", "Utilities", .45, .004, .006, 51));

  /** Invented market moves. They replace that day's ordinary market return. */
  public static final Map<LocalDate, Double> SHOCKS =
      Map.of(
          LocalDate.of(2023, 3, 14), -.055,
          LocalDate.of(2023, 3, 15), -.030,
          LocalDate.of(2023, 3, 17), .025,
          LocalDate.of(2024, 8, 6), -.045,
          LocalDate.of(2025, 4, 8), -.060,
          LocalDate.of(2025, 4, 9), -.050,
          LocalDate.of(2025, 4, 14), .055);

  private FactorPrices() {}

  private static Stock stock(
      String symbol,
      String name,
      String sector,
      double beta,
      double sectorVolatility,
      double companyVolatility,
      double initial) {
    return new Stock(
        symbol, name + " (fictional)", sector, beta, sectorVolatility, companyVolatility, initial);
  }

  public static List<Price> generate() {
    List<LocalDate> dates =
        SimulationCalendar.START
            .datesUntil(SimulationCalendar.END.plusDays(1))
            .filter(
                d ->
                    d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY)
            .toList();
    double[] market = market(dates);
    Map<String, double[]> sectors = new HashMap<>();
    for (String sector : new TreeSet<>(STOCKS.stream().map(Stock::sector).toList()))
      sectors.put(sector, normals(SEED * 1000 + sectors.size(), dates.size()));

    List<Price> result = new ArrayList<>();
    List<BigDecimal[]> paths = new ArrayList<>();
    for (Stock stock : STOCKS) {
      double[] sector = sectors.get(stock.sector());
      double[] company = normals(SEED * 1000 + 100 + paths.size(), dates.size());
      double sectorVolatility = stock.sectorVolatility(),
          companyVolatility = stock.companyVolatility();
      double drag =
          (sectorVolatility * sectorVolatility + companyVolatility * companyVolatility) / 2;
      BigDecimal[] path = new BigDecimal[dates.size()];
      path[0] = close(stock.initial());
      for (int t = 1; t < path.length; t++) {
        double logReturn =
            stock.beta() * market[t]
                + sectorVolatility * sector[t]
                + companyVolatility * company[t]
                - drag;
        path[t] = close(Math.max(1, path[t - 1].doubleValue() * StrictMath.exp(logReturn)));
      }
      paths.add(path);
      add(result, stock.symbol(), dates, path);
    }
    add(result, INDEX, dates, index(paths, dates.size()));
    return List.copyOf(result);
  }

  private static double[] market(List<LocalDate> dates) {
    double[] draws = normals(SEED, dates.size());
    double[] returns = new double[dates.size()];
    for (int t = 1; t < returns.length; t++) {
      LocalDate date = dates.get(t);
      boolean turbulent = date.getYear() == 2023 && date.getMonthValue() <= 9;
      double ordinary = turbulent ? -.0009 + .0125 * draws[t] : .00055 + .0075 * draws[t];
      returns[t] = SHOCKS.getOrDefault(date, ordinary);
    }
    return returns;
  }

  /** Equal-weighted and rebalanced daily, from rounded closes so anyone can recompute it. */
  private static BigDecimal[] index(List<BigDecimal[]> paths, int days) {
    BigDecimal[] index = new BigDecimal[days];
    index[0] = close(100);
    for (int t = 1; t < days; t++) {
      BigDecimal sum = BigDecimal.ZERO;
      for (BigDecimal[] path : paths) sum = sum.add(path[t].divide(path[t - 1], 18, ROUND));
      BigDecimal growth = sum.divide(BigDecimal.valueOf(paths.size()), 18, ROUND);
      index[t] = index[t - 1].multiply(growth).setScale(4, ROUND);
    }
    return index;
  }

  /** Index 0 is the opening observation and has no return. */
  private static double[] normals(long seed, int days) {
    Random random = new Random(seed);
    double[] values = new double[days];
    for (int t = 1; t < days; t++) values[t] = random.nextGaussian();
    return values;
  }

  private static BigDecimal close(double value) {
    return BigDecimal.valueOf(value).setScale(4, ROUND);
  }

  private static void add(
      List<Price> result, String symbol, List<LocalDate> dates, BigDecimal[] path) {
    for (int t = 0; t < path.length; t++) result.add(new Price(symbol, dates.get(t), path[t]));
  }
}
