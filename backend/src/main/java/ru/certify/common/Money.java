package ru.certify.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

public final class Money {

    private Money() {
    }

    public static long commission(long amount, BigDecimal rate) {
        return BigDecimal.valueOf(amount).multiply(rate).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    public static int discountPercent(long faceOrBalance, long price) {
        if (faceOrBalance <= 0) {
            return 0;
        }
        return BigDecimal.valueOf(faceOrBalance - price).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(faceOrBalance), 0, RoundingMode.HALF_UP).intValue();
    }

    public static String rub(long kopecks) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.of("ru"));
        symbols.setGroupingSeparator(' ');
        DecimalFormat format = new DecimalFormat("#,##0", symbols);
        String value = format.format(kopecks / 100);
        long rest = Math.abs(kopecks % 100);
        if (rest != 0) {
            value = value + "," + String.format("%02d", rest);
        }
        return value + " ₽";
    }
}
