package com.sevis.ordersservice.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Money {

    private Money() {}

    public static double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    public static double multiply(double quantity, double unit) {
        return BigDecimal.valueOf(quantity).multiply(BigDecimal.valueOf(unit)).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    public static double percent(double base, double rate) {
        return BigDecimal.valueOf(base).multiply(BigDecimal.valueOf(rate)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP).doubleValue();
    }

    public static double withTax(double taxable, double totalRatePercent) {
        BigDecimal factor = new BigDecimal(1 + totalRatePercent / 100.0);
        return new BigDecimal(taxable).multiply(factor).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    public static double add(double... values) {
        BigDecimal total = BigDecimal.ZERO;
        for (double v : values) total = total.add(BigDecimal.valueOf(v));
        return total.setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    public static double subtract(double a, double b) {
        return BigDecimal.valueOf(a).subtract(BigDecimal.valueOf(b)).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
