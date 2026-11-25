package com.fuwuhyx.campusledger.db;

import java.util.Calendar;

/** 单日生成上下文：缓存日期字段与当日非必要消费计数。 */
final class DemoDailyContext {
    Calendar day;
    String date;
    int dayOfMonth;
    int dayOfWeek;
    boolean weekend;
    double nonEssential;          // 月内分布系数（前半月 0.90 / 后半月 1.10）
    int nonEssentialConsumed;     // 当天已触发的非必要消费次数（最多 2）

    static DemoDailyContext of(Calendar day) {
        DemoDailyContext ctx = new DemoDailyContext();
        ctx.day = (Calendar) day.clone();
        ctx.date = DemoDates.dateOf(day);
        ctx.dayOfMonth = day.get(Calendar.DAY_OF_MONTH);
        ctx.dayOfWeek = day.get(Calendar.DAY_OF_WEEK);
        ctx.weekend = ctx.dayOfWeek == Calendar.SATURDAY
                || ctx.dayOfWeek == Calendar.SUNDAY;
        // 月内分布系数：非必要消费前半月略节制（0.90），后半月略高（1.10）。
        // 只影响概率，不影响金额；必要餐饮不受影响。
        ctx.nonEssential = ctx.dayOfMonth <= 15 ? 0.90 : 1.10;
        ctx.nonEssentialConsumed = 0;
        return ctx;
    }

    private DemoDailyContext() {
    }
}
