package com.aegis;

import static org.assertj.core.api.Assertions.*;

import com.aegis.market.*;
import com.aegis.portfolio.CostLevel;
import com.aegis.shared.DomainException;
import com.aegis.trading.*;
import com.aegis.trading.TradingService.Side;
import java.math.*;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.*;
import org.junit.jupiter.api.Test;

/** Phase 10 settlement against the tables fixed in docs/PHASE10_PLAN.md. */
class TradingCostsTest {
  private static BigDecimal d(String s) {
    return new BigDecimal(s);
  }

  private static void settles(
      Side side, String quantity, String listed, CostLevel level, String... expected) {
    var s = FinancialMath.settle(side, d(quantity), d(listed), level);
    assertThat(List.of(s.price(), s.fee(), s.slippage(), s.amount()))
        .extracting(BigDecimal::toPlainString)
        .containsExactly(expected);
  }

  @Test
  void ordersMatchThePrototype() {
    settles(Side.BUY, "10", "100.0000", CostLevel.NONE, "100.0000", "0.00", "0.00", "1000.00");
    settles(Side.BUY, "10", "100", CostLevel.TYPICAL, "100.0500", "1.00", "0.50", "1001.50");
    settles(Side.SELL, "10", "100", CostLevel.TYPICAL, "99.9500", "1.00", "0.50", "998.50");
    settles(Side.BUY, "3", "33.3333", CostLevel.HIGH, "33.4166", "5.00", "0.25", "105.25");
    settles(Side.SELL, "0.01", "600", CostLevel.HIGH, "598.5000", "5.00", "0.02", "0.98");
  }

  @Test
  void costsNeverBlockClosingASmallPosition() {
    settles(Side.SELL, "0.01", "3", CostLevel.HIGH, "2.9925", "0.02", "0.00", "0.01");
    // Worth half a cent more than the minimum before slippage and less than it after.
    settles(Side.SELL, "0.0050010", "1", CostLevel.HIGH, "0.9975", "0.00", "0.00", "0.01");
    assertThatThrownBy(
            () -> FinancialMath.settle(Side.SELL, d("0.001"), d("1"), CostLevel.HIGH))
        .isInstanceOf(DomainException.class);
  }

  @Test
  void costsAlwaysWorkAgainstTheOrderAndAddUp() {
    var random = new Random(10);
    for (int i = 0; i < 5000; i++) {
      BigDecimal quantity = BigDecimal.valueOf(1 + random.nextInt(50_000_000), 6);
      BigDecimal listed = BigDecimal.valueOf(10_000 + random.nextInt(9_000_000), 4);
      BigDecimal value = quantity.multiply(listed).setScale(2, RoundingMode.HALF_EVEN);
      if (value.signum() == 0) continue;
      for (CostLevel level : CostLevel.values()) {
        var buy = FinancialMath.settle(Side.BUY, quantity, listed, level);
        var sell = FinancialMath.settle(Side.SELL, quantity, listed, level);
        assertThat(buy.amount().subtract(buy.fee()).subtract(buy.slippage()))
            .isEqualByComparingTo(value);
        assertThat(sell.amount().add(sell.fee()).add(sell.slippage())).isEqualByComparingTo(value);
        assertThat(sell.amount()).isPositive();
        assertThat(buy.slippage()).isNotNegative();
        assertThat(sell.slippage()).isNotNegative();
      }
    }
  }

  @Test
  void frequentTradingMatchesThePrototype() {
    rotate(CostLevel.NONE, "0.00", "0.00", "16258.36");
    rotate(CostLevel.TYPICAL, "49.00", "325.38", "15803.11");
    rotate(CostLevel.HIGH, "245.00", "1525.17", "14091.36");
  }

  /** Everything moves between NOVARA and LEDGRA every 21 closes. */
  private static void rotate(CostLevel level, String fees, String slippage, String value) {
    Map<String, SortedMap<LocalDate, BigDecimal>> prices =
        FactorPrices.generate().stream()
            .filter(p -> !p.date().isBefore(LocalDate.of(2024, 1, 2)))
            .collect(
                Collectors.groupingBy(
                    p -> p.symbol(),
                    Collectors.toMap(p -> p.date(), p -> p.close(), (a, b) -> a, TreeMap::new)));
    var days = List.copyOf(prices.get("NOVARA").keySet());
    BigDecimal cash = d("10000.00"), fee = d("0"), slip = d("0"), quantity = null;
    String held = null;
    int orders = 0;
    for (int i = 0; i < days.size(); i += 21) {
      if (held != null) {
        var sale =
            FinancialMath.settle(Side.SELL, quantity, prices.get(held).get(days.get(i)), level);
        cash = cash.add(sale.amount());
        fee = fee.add(sale.fee());
        slip = slip.add(sale.slippage());
        orders++;
      }
      held = i / 21 % 2 == 0 ? "NOVARA" : "LEDGRA";
      BigDecimal listed = prices.get(held).get(days.get(i));
      BigDecimal price = FinancialMath.settle(Side.BUY, d("1"), listed, level).price();
      quantity = cash.subtract(level.fee()).divide(price, 6, RoundingMode.DOWN);
      var buy = FinancialMath.settle(Side.BUY, quantity, listed, level);
      cash = cash.subtract(buy.amount());
      fee = fee.add(buy.fee());
      slip = slip.add(buy.slippage());
      orders++;
    }
    assertThat(orders).isEqualTo(49);
    assertThat(fee).isEqualByComparingTo(fees);
    assertThat(slip).isEqualByComparingTo(slippage);
    assertThat(cash.add(FinancialMath.gross(quantity, prices.get(held).get(days.getLast()))))
        .isEqualByComparingTo(value);
  }
}
