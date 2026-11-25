package com.fuwuhyx.campusledger.util;

import java.util.Locale;

/** 金额以整数分存储，仅展示与输入边界转换，不引入浮点。 */
public final class MoneyUtil {

    /** 金额上限（分），与输入框长度限制保持一致 */
    public static final long MAX_FEN = 9999999999L;

    private MoneyUtil() {
    }

    /** 元字符串转分，非法输入返回 -1：非空、纯数字、最多两位小数、大于 0、不超上限 */
    public static long yuanToFen(String input) {
        if (input == null) {
            return -1;
        }
        String s = input.trim();
        if (!s.matches("\\d+(\\.\\d{1,2})?")) {
            return -1;
        }
        // 整数部分超长直接拒绝，避免解析与乘法溢出
        int dot = s.indexOf('.');
        int intLen = dot < 0 ? s.length() : dot;
        if (intLen > 10) {
            return -1;
        }
        try {
            long yuan = Long.parseLong(dot < 0 ? s : s.substring(0, dot));
            int fen = 0;
            if (dot >= 0) {
                String f = s.substring(dot + 1);
                if (f.length() == 1) {
                    f = f + "0";
                }
                fen = Integer.parseInt(f);
            }
            long total = yuan * 100 + fen;
            if (total <= 0 || total > MAX_FEN) {
                return -1;
            }
            return total;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static boolean isValidAmount(String input) {
        return yuanToFen(input) != -1;
    }

    /** 预算使用率（%），参数均为分；预算或支出非正时返回 0。整数运算避免强转溢出 */
    public static long usagePercent(long expenseFen, long budgetFen) {
        if (budgetFen <= 0 || expenseFen <= 0) {
            return 0;
        }
        return expenseFen * 100 / budgetFen;
    }

    /** 1250 -> "12.50" */
    public static String fenToYuan(long fen) {
        long abs = Math.abs(fen);
        String sign = fen < 0 ? "-" : "";
        return sign + (abs / 100) + "."
                + String.format(Locale.US, "%02d", abs % 100);
    }
}
