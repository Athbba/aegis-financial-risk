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
import com.aegis.trading.SamplePortfolio;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Phase 11 against the values fixed in docs/PHASE11_PLAN.md. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class SamplePortfolioIntegrationTest {
  @Container @ServiceConnection
  static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

  @Autowired JdbcTemplate jdbc;
  @Autowired UserRepository users;
  @Autowired SamplePortfolio sample;
  @Autowired PortfolioService portfolios;
  @Autowired AnalyticsService analytics;
  @Autowired ReconciliationService reconciliation;
  @Autowired MockMvc mvc;

  AppUser account() {
    return users.saveAndFlush(
        new AppUser(
            UUID.randomUUID(), UUID.randomUUID() + "@example.test", "test-no-login", Instant.now()));
  }

  @Test
  void theSampleMatchesThePrototype() {
    var owner = account().getId();
    var view = sample.create(owner);
    assertThat(view.cash()).isEqualByComparingTo("27619.90");
    assertThat(view.costLevel()).isEqualTo(CostLevel.TYPICAL);
    var end = LocalDate.of(2025, 12, 31);
    var p = analytics.performance(owner, view.id(), LocalDate.of(2024, 1, 2), end);
    assertThat(p.summary().marketValue()).isEqualByComparingTo("95866.50");
    assertThat(p.summary().totalValue()).isEqualByComparingTo("123486.40");
    assertThat(p.summary().realizedPnl()).isEqualByComparingTo("1134.16");
    assertThat(p.summary().totalPnl()).isEqualByComparingTo("23486.40");
    assertThat(p.costs().trades()).isEqualTo(9);
    assertThat(p.costs().fees()).isEqualByComparingTo("9.00");
    assertThat(p.costs().slippage()).isEqualByComparingTo("50.40");
    // One sale with a profit and one with a loss.
    assertThat(
            jdbc.queryForList(
                "select realized_pnl from executed_order where portfolio_id=? and side='SELL'"
                    + " order by price_date",
                BigDecimal.class,
                view.id()))
        .usingElementComparator(BigDecimal::compareTo)
        .containsExactly(new BigDecimal("2082.56"), new BigDecimal("-948.40"));
    assertThat(reconciliation.reconcile(owner, view.id()).status()).isEqualTo("CONSISTENT");
  }

  @Test
  void aFailedTradeLeavesNothingBehind() {
    var owner = account().getId();
    var date = LocalDate.of(2025, 4, 14);
    var price =
        jdbc.queryForObject(
            "select close_price from historical_price where asset_symbol='DECKLY' and price_date=?",
            BigDecimal.class,
            date);
    var before = counts();
    jdbc.update(
        "delete from historical_price where asset_symbol='DECKLY' and price_date=?", date);
    try {
      assertThatThrownBy(() -> sample.create(owner)).isInstanceOf(DomainException.class);
    } finally {
      jdbc.update(
          "insert into historical_price(asset_symbol,price_date,close_price) values('DECKLY',?,?)",
          date,
          price);
    }
    assertThat(portfolios.list(owner, 0, 10).total()).isZero();
    assertThat(counts()).isEqualTo(before);
  }

  private List<Long> counts() {
    return List.of("portfolio", "executed_order", "position_lot", "cash_ledger", "audit_event")
        .stream()
        .map(table -> jdbc.queryForObject("select count(*) from " + table, Long.class))
        .toList();
  }

  @Test
  void theRouteNeedsASessionAndCreatesAPrivatePortfolio() throws Exception {
    mvc.perform(post("/api/portfolios/sample").with(csrf())).andExpect(status().isUnauthorized());
    AppUser owner = account(), other = account();
    mvc.perform(post("/api/portfolios/sample").with(user(owner.getEmail())))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/portfolios/sample").with(user(owner.getEmail())).with(csrf()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.name").value("Sample portfolio"))
        .andExpect(jsonPath("$.cash").value("27619.90"));
    var id = portfolios.list(owner.getId(), 0, 10).items().getFirst().id();
    mvc.perform(get("/api/portfolios/" + id).with(user(other.getEmail())))
        .andExpect(status().isNotFound());
  }
}
