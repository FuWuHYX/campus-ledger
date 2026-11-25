package com.fuwuhyx.campusledger.db;

import com.fuwuhyx.campusledger.util.MoneyUtil;

import java.util.Locale;
import java.util.Random;

/** 演示数据生成的随机取值与金额换算工具。 */
final class DemoRandom {

    private DemoRandom() {
    }

    static int pickInt(Random random, int... values) {
        return values[random.nextInt(values.length)];
    }

    static String pick(Random random, String... values) {
        return values[random.nextInt(values.length)];
    }

    static long randomFen(double minYuan, double maxYuan, Random random) {
        double unit = Math.pow(random.nextDouble(), 1.5);
        double value = minYuan + unit * Math.max(0, maxYuan - minYuan);
        double rounded = Math.round(value * 2) / 2.0;
        long fen = MoneyUtil.yuanToFen(String.format(Locale.US, "%.2f", rounded));
        return fen > 0 ? fen : 100;
    }

    static long randomFenUniform(double minYuan, double maxYuan, Random random) {
        double value = minYuan + random.nextDouble() * Math.max(0, maxYuan - minYuan);
        double rounded = Math.round(value * 2) / 2.0;
        long fen = MoneyUtil.yuanToFen(String.format(Locale.US, "%.2f", rounded));
        return fen > 0 ? fen : 100;
    }

    static long toFen(int yuan) {
        return MoneyUtil.yuanToFen(String.valueOf(yuan));
    }

    /**
     * 动态预算软因子：月支出占生活费 65% 以内为 1.0，95% 以上压至 0.25，中间线性过渡。
     * 只作用于非必要消费概率，不修改已生成账单，不强制每月结余为正。
     */
    static double budgetFactor(double usage) {
        if (usage <= 0.65) {
            return 1.0;
        }
        if (usage >= 0.95) {
            return 0.25;
        }
        return 1.0 - (usage - 0.65) / 0.30 * 0.75;
    }
}
