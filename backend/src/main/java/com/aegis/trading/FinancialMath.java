package com.aegis.trading;

import com.aegis.portfolio.CostLevel;
import com.aegis.shared.DomainException;
import java.math.*;
import java.util.*;

/** Pure decimal accounting. Settlement/cost are USD cents using HALF_EVEN. */
public final class FinancialMath {
  private static final BigDecimal CENT = new BigDecimal("0.01");

  private FinancialMath() {}

  public record Lot(UUID id, BigDecimal quantity, BigDecimal cost) {}

  public record Consumption(UUID lotId, BigDecimal quantity, BigDecimal cost) {}

  public record Sale(
      List<Consumption> consumptions, BigDecimal totalCost, BigDecimal realizedPnl) {}

  /** {@code price} after slippage, and the cash {@code amount} that moves after all costs. */
  public record Settlement(
      BigDecimal price, BigDecimal fee, BigDecimal slippage, BigDecimal amount) {}

  public static Settlement settle(
      TradingService.Side side, BigDecimal quantity, BigDecimal listed, CostLevel costs) {
    boolean buy = side == TradingService.Side.BUY;
    BigDecimal value = gross(quantity, listed);
    if (costs == CostLevel.NONE)
      return new Settlement(listed, costs.fee(), new BigDecimal("0.00"), value);
    BigDecimal rate = costs.slippagePercent().movePointLeft(2);
    BigDecimal price =
        listed
            .multiply(BigDecimal.ONE.add(buy ? rate : rate.negate()))
            .setScale(4, RoundingMode.HALF_EVEN);
    BigDecimal traded = quantity.multiply(price).setScale(2, RoundingMode.HALF_EVEN);
    BigDecimal fee = costs.fee();
    if (!buy) {
      // Costs never block closing a small position: at least one cent is received.
      traded = traded.max(CENT);
      fee = fee.min(traded.subtract(CENT));
    }
    return new Settlement(
        price,
        fee,
        traded.subtract(value).abs(),
        buy ? traded.add(fee) : traded.subtract(fee));
  }

  public static BigDecimal gross(BigDecimal quantity, BigDecimal price) {
    if (quantity.signum() <= 0 || price.signum() <= 0)
      throw DomainException.invalid("INVALID_ORDER", "Quantity and price must be positive.");
    BigDecimal total = quantity.multiply(price).setScale(2, RoundingMode.HALF_EVEN);
    if (total.signum() <= 0)
      throw DomainException.invalid(
          "ORDER_TOO_SMALL", "Order value must round to at least USD 0.01.");
    return total;
  }

  public static Sale fifo(List<Lot> lots, BigDecimal quantity, BigDecimal proceeds) {
    if (quantity.signum() <= 0)
      throw DomainException.invalid("INVALID_QUANTITY", "Quantity must be positive.");
    BigDecimal available =
        lots.stream().map(Lot::quantity).reduce(BigDecimal.ZERO, BigDecimal::add);
    if (available.compareTo(quantity) < 0)
      throw DomainException.invalid("INSUFFICIENT_HOLDINGS", "You cannot sell more than you own.");
    BigDecimal remaining = quantity;
    BigDecimal totalCost = new BigDecimal("0.00");
    List<Consumption> consumed = new ArrayList<>();
    for (Lot lot : lots) {
      if (remaining.signum() == 0) break;
      BigDecimal taken = remaining.min(lot.quantity());
      BigDecimal cost =
          taken.compareTo(lot.quantity()) == 0
              ? lot.cost()
              : lot.cost().multiply(taken).divide(lot.quantity(), 2, RoundingMode.HALF_EVEN);
      consumed.add(new Consumption(lot.id(), taken, cost));
      totalCost = totalCost.add(cost);
      remaining = remaining.subtract(taken);
    }
    return new Sale(List.copyOf(consumed), totalCost, proceeds.subtract(totalCost));
  }
}
