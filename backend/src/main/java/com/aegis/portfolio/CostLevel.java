package com.aegis.portfolio;

import java.math.BigDecimal;

/** Teaching values, fixed per portfolio at creation. docs/PHASE10_PLAN.md. */
public enum CostLevel {
  NONE("0.00", "0.00"),
  TYPICAL("1.00", "0.05"),
  HIGH("5.00", "0.25");

  private final BigDecimal fee, slippagePercent;

  CostLevel(String fee, String slippagePercent) {
    this.fee = new BigDecimal(fee);
    this.slippagePercent = new BigDecimal(slippagePercent);
  }

  /** USD per order. */
  public BigDecimal fee() {
    return fee;
  }

  /** How far the price moves against the order, in percent. */
  public BigDecimal slippagePercent() {
    return slippagePercent;
  }
}
