package com.aegis;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.aegis.analytics.AnalyticsService;
import com.aegis.auth.*;
import com.aegis.operations.ReconciliationService;
import com.aegis.portfolio.*;
import com.aegis.shared.DomainException;
import com.aegis.trading.*;
import com.aegis.trading.TradingService.Side;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TradingCostsIntegrationTest {
  @Container @ServiceConnection
  static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

  @Autowired JdbcTemplate jdbc;
  @Autowired UserRepository users;
  @Autowired PortfolioService portfolios;
  @Autowired TradingService trading;
  @Autowired AnalyticsService analytics;
  @Autowired ReconciliationService reconciliation;
  @Autowired MockMvc mvc;

  record Fixture(UUID user, String email, UUID portfolio) {}

  static BigDecimal d(String s) {
    return new BigDecimal(s);
  }

  static LocalDate day(int day) {
    return LocalDate.of(2024, 1, day);
  }

  @BeforeEach
  void prices() {
    jdbc.update(
        "insert into asset values('COST','COST','Test','USD','phase10-fixture') on conflict do"
            + " nothing");
    for (var price : Map.of(2, "100", 3, "110", 4, "120").entrySet())
      jdbc.update(
          "insert into historical_price(asset_symbol,price_date,close_price) values('COST',?,?) on"
              + " conflict do nothing",
          day(price.getKey()),
          d(price.getValue()));
  }

  Fixture fixture(String cash, CostLevel level) {
    String email = UUID.randomUUID() + "@example.test";
    var user =
        users.saveAndFlush(new AppUser(UUID.randomUUID(), email, "test-no-login", Instant.now()));
    return new Fixture(
        user.getId(),
        email,
        portfolios.create(user.getId(), "Costs test", d(cash), level).id());
  }

  TradingService.Execution trade(Fixture f, Side side, String quantity, int date, String key) {
    return trading.execute(
        f.user(),
        f.portfolio(),
        key,
        new TradingService.Request("COST", side, d(quantity), day(date)));
  }

  @Test
  void costsFlowThroughCashLotsLedgerAndPerformance() {
    var f = fixture("10000", CostLevel.TYPICAL);
    var free = fixture("10000", CostLevel.NONE);
    for (var x : List.of(f, free)) {
      trade(x, Side.BUY, "10", 2, "costs-buy-1");
      trade(x, Side.SELL, "4", 3, "costs-sell-1");
    }
    // Buy: 10 × 100.05 + 1 = 1001.50. Sell: 4 × 109.945 − 1 = 438.78. Cost sold: 400.60.
    var detail = portfolios.detail(f.user(), f.portfolio());
    assertThat(detail.portfolio().cash()).isEqualByComparingTo("9437.28");
    assertThat(detail.holdings().getFirst().costBasis()).isEqualByComparingTo("600.90");
    var p = analytics.performance(f.user(), f.portfolio(), day(2), day(4));
    assertThat(p.summary().realizedPnl()).isEqualByComparingTo("38.18");
    assertThat(p.summary().unrealizedPnl()).isEqualByComparingTo("119.10");
    assertThat(p.summary().totalPnl()).isEqualByComparingTo("157.28");
    // Slippage: 0.50 on the buy and 0.22 on the sale.
    assertThat(p.costs().trades()).isEqualTo(2);
    assertThat(p.costs().fees()).isEqualByComparingTo("2.00");
    assertThat(p.costs().slippage()).isEqualByComparingTo("0.72");
    assertThat(p.costs().total()).isEqualByComparingTo("2.72");
    var same = analytics.performance(free.user(), free.portfolio(), day(2), day(4));
    assertThat(same.costs().total()).isZero();
    assertThat(p.costs().pnlBeforeCosts())
        .isEqualByComparingTo(same.summary().totalPnl())
        .isEqualByComparingTo("160.00");
    // Costs after the valuation date do not count yet.
    assertThat(
            analytics.performance(f.user(), f.portfolio(), day(2), day(2)).costs().total())
        .isEqualByComparingTo("1.50");
    for (var x : List.of(f, free))
      assertThat(reconciliation.reconcile(x.user(), x.portfolio()).status())
          .isEqualTo("CONSISTENT");
  }

  @Test
  void repeatingAnOrderChargesNothingAgainAndClosingADustPositionWorks() {
    var f = fixture("1000", CostLevel.HIGH);
    var first = trade(f, Side.BUY, "0.02", 2, "costs-repeat");
    var again = trade(f, Side.BUY, "0.02", 2, "costs-repeat");
    assertThat(again.id()).isEqualTo(first.id());
    assertThat(again.fee()).isEqualByComparingTo("5.00");
    assertThat(portfolios.owned(f.user(), f.portfolio()).getCash()).isEqualByComparingTo("993.00");
    // Worth 2.20, less than the USD 5 fee, so one cent is received.
    var sale = trade(f, Side.SELL, "0.02", 3, "costs-dust-sale");
    assertThat(sale.grossAmount()).isEqualByComparingTo("0.01");
    assertThat(sale.realizedPnl()).isEqualByComparingTo("-6.99");
    assertThat(reconciliation.reconcile(f.user(), f.portfolio()).status()).isEqualTo("CONSISTENT");
  }

  @Test
  void cashMustCoverTheCostsToo() {
    var f = fixture("1001.49", CostLevel.TYPICAL);
    assertThatThrownBy(() -> trade(f, Side.BUY, "10", 2, "costs-short"))
        .isInstanceOfSatisfying(
            DomainException.class, e -> assertThat(e.code()).isEqualTo("INSUFFICIENT_CASH"));
    assertThat(portfolios.owned(f.user(), f.portfolio()).getCash()).isEqualByComparingTo("1001.49");
    trade(fixture("1001.50", CostLevel.TYPICAL), Side.BUY, "10", 2, "costs-exact");
  }

  @Test
  void anUnexplainedAmountFailsReconciliation() {
    var f = fixture("10000", CostLevel.TYPICAL);
    trade(f, Side.BUY, "10", 2, "costs-tamper");
    jdbc.execute("alter table executed_order disable trigger immutable_orders");
    try {
      jdbc.update("update executed_order set fee=0 where portfolio_id=?", f.portfolio());
    } finally {
      jdbc.execute("alter table executed_order enable trigger immutable_orders");
    }
    var report = reconciliation.reconcile(f.user(), f.portfolio());
    assertThat(report.status()).isEqualTo("INCONSISTENT");
    assertThat(report.checks().stream().filter(c -> !c.passed()))
        .singleElement()
        .satisfies(c -> assertThat(c.name()).contains("Fees and slippage"));
  }

  @Test
  void theLevelIsOptionalValidatedAndReportedByTheApi() throws Exception {
    var f = fixture("1000", CostLevel.NONE);
    for (var body :
        Map.of("\"HIGH\"", "HIGH", "null", "NONE", "\"TYPICAL\"", "TYPICAL").entrySet())
      mvc.perform(create(f, ",\"costLevel\":" + body.getKey()))
          .andExpect(status().isCreated())
          .andExpect(jsonPath("$.costLevel").value(body.getValue()));
    mvc.perform(create(f, ""))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.costLevel").value("NONE"))
        .andExpect(jsonPath("$.orderFee").value("0.00"))
        .andExpect(jsonPath("$.slippagePercent").value("0.00"));
    mvc.perform(create(f, ",\"costLevel\":\"FREE\"")).andExpect(status().isBadRequest());
  }

  private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder create(
      Fixture f, String extra) {
    return post("/api/portfolios")
        .with(user(f.email()))
        .with(csrf())
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"name\":\"Level\",\"initialCash\":\"1000\"" + extra + "}");
  }
}
