package com.aegis.trading;

import static com.aegis.trading.TradingService.Side.*;

import com.aegis.portfolio.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Nine ordinary trades that give every screen something to show. docs/PHASE11_PLAN.md. */
@Service
public class SamplePortfolio {
  private static final List<TradingService.Request> TRADES =
      List.of(
          order("2024-01-02", BUY, 150, "AEGIDX"),
          order("2024-01-02", BUY, 120, "NOVARA"),
          order("2024-02-05", BUY, 250, "EMBERA"),
          order("2024-03-11", BUY, 120, "VITARO"),
          order("2024-06-03", BUY, 200, "DECKLY"),
          order("2024-09-16", SELL, 50, "NOVARA"),
          order("2024-09-16", BUY, 150, "LOAFLY"),
          order("2025-01-13", BUY, 110, "LEDGRA"),
          order("2025-04-14", SELL, 200, "DECKLY"));

  private final PortfolioService portfolios;
  private final TradingService trading;

  public SamplePortfolio(PortfolioService portfolios, TradingService trading) {
    this.portfolios = portfolios;
    this.trading = trading;
  }

  /** One transaction: a failed trade leaves no portfolio behind. */
  @Transactional(timeout = 15)
  public PortfolioService.View create(UUID user) {
    UUID id =
        portfolios
            .create(user, "Sample portfolio", new BigDecimal("100000.00"), CostLevel.TYPICAL)
            .id();
    for (int i = 0; i < TRADES.size(); i++)
      trading.execute(user, id, "sample-order-" + (i + 1), TRADES.get(i));
    return PortfolioService.View.of(portfolios.owned(user, id));
  }

  private static TradingService.Request order(
      String date, TradingService.Side side, int quantity, String symbol) {
    return new TradingService.Request(
        symbol, side, BigDecimal.valueOf(quantity), LocalDate.parse(date));
  }
}
