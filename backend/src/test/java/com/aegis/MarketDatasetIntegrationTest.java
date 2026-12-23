package com.aegis;

import static org.assertj.core.api.Assertions.*;

import com.aegis.analytics.*;
import com.aegis.auth.*;
import com.aegis.market.*;
import com.aegis.portfolio.*;
import com.aegis.risk.*;
import com.aegis.trading.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Both datasets on real PostgreSQL, including the upgrade of a database that holds only v1. */
@SpringBootTest
@Testcontainers
class MarketDatasetIntegrationTest {
  @Container @ServiceConnection
  static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

  static final List<String> TABLES =
      List.of(
          "app_user",
          "portfolio",
          "asset",
          "historical_price",
          "executed_order",
          "position_lot",
          "sell_allocation",
          "cash_ledger",
          "audit_event");

  @Autowired JdbcTemplate jdbc;
  @Autowired UserRepository users;
  @Autowired PortfolioService portfolios;
  @Autowired TradingService trading;
  @Autowired AnalyticsService analytics;
  @Autowired RiskService risk;
  @Autowired MarketService market;
  @Autowired SyntheticDataLoader loader;

  record Fixture(UUID user, UUID portfolio) {}

  Fixture fixture(String cash) {
    var user =
        users.saveAndFlush(
            new AppUser(
                UUID.randomUUID(), UUID.randomUUID() + "@example.test", "unused", Instant.now()));
    return new Fixture(
        user.getId(),
        portfolios.create(user.getId(), "Dataset fixture", new BigDecimal(cash)).id());
  }

  void trade(
      Fixture f, String symbol, TradingService.Side side, String quantity, LocalDate date) {
    trading.execute(
        f.user(),
        f.portfolio(),
        UUID.randomUUID().toString(),
        new TradingService.Request(symbol, side, new BigDecimal(quantity), date));
  }

  /** The README journey: 10 ALTA bought, 4 sold the next day. */
  Fixture readmeJourney() {
    var f = fixture("1000");
    trade(f, "ALTA", TradingService.Side.BUY, "10", LocalDate.of(2024, 1, 2));
    trade(f, "ALTA", TradingService.Side.SELL, "4", LocalDate.of(2024, 1, 3));
    return f;
  }

  Map<String, String> rows(String excludingVersion) {
    Map<String, String> result = new LinkedHashMap<>();
    for (String table : TABLES) {
      String filter =
          switch (table) {
            case "asset" -> " where dataset_version<>'" + excludingVersion + "'";
            case "historical_price" ->
                " where asset_symbol not in (select symbol from asset where dataset_version='"
                    + excludingVersion
                    + "')";
            default -> "";
          };
      result.put(
          table,
          jdbc.queryForObject(
              "select count(*)||':'||md5(coalesce(string_agg(to_jsonb(t)::text,',' order by"
                  + " to_jsonb(t)::text),'')) from "
                  + table
                  + " t"
                  + filter,
              String.class));
    }
    return result;
  }

  long priceCount(String version) {
    return jdbc.queryForObject(
        "select count(*) from historical_price p join asset a on a.symbol=p.asset_symbol where"
            + " a.dataset_version=?",
        Long.class,
        version);
  }

  @Test
  void upgradingAVersionOneDatabaseChangesNoExistingRecordOrValuation() {
    var f = readmeJourney();
    jdbc.update(
        "delete from historical_price where asset_symbol in (select symbol from asset where"
            + " dataset_version=?)",
        FactorPrices.VERSION);
    jdbc.update("delete from asset where dataset_version=?", FactorPrices.VERSION);
    var before = rows(FactorPrices.VERSION);
    var date = LocalDate.of(2024, 1, 8);
    var valuation = analytics.valuation(f.user(), f.portfolio(), date);
    assertThat(market.quotes(date)).extracting(MarketService.Quote::symbol).hasSize(3);

    loader.run(null);
    loader.run(null);

    assertThat(rows(FactorPrices.VERSION)).isEqualTo(before);
    assertThat(analytics.valuation(f.user(), f.portfolio(), date)).isEqualTo(valuation);
    assertThat(valuation.totalValue()).isEqualByComparingTo("997.52");
    assertThat(priceCount(SyntheticPrices.VERSION)).isEqualTo(3_129);
    assertThat(priceCount(FactorPrices.VERSION)).isEqualTo(17_731);
    assertThat(market.quotes(date)).hasSize(20).allSatisfy(q -> assertThat(q.closePrice()).isNotNull());
  }

  @Test
  void newStocksAndTheIndexFundTradeAndSupportFullRiskAnalysis() {
    var f = fixture("100000");
    var start = SyntheticPrices.START;
    trade(f, "NOVARA", TradingService.Side.BUY, "50", start);
    trade(f, "GRIDUM", TradingService.Side.BUY, "100", start);
    trade(f, FactorPrices.INDEX, TradingService.Side.BUY, "200", start);
    trade(f, "ALTA", TradingService.Side.BUY, "10", start);
    var summary = risk.summary(f.user(), f.portfolio(), SyntheticPrices.END, 1461);
    assertThat(summary.valuation().positions()).hasSize(4);
    assertThat(summary.analysis().returns().status()).isEqualTo("COMPLETE");
    assertThat(summary.analysis().returns().points()).hasSize(1042);
    assertThat(summary.analysis().var99().usd())
        .isGreaterThan(summary.analysis().var95().usd())
        .isPositive();
    assertThat(summary.drawdown().status()).isEqualTo("COMPLETE");
  }
}
