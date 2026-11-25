package com.fuwuhyx.campusledger.analysis;

import java.util.ArrayList;
import java.util.List;

/** 消费周期统计：周一至周日日均、工作日/周末对比、高峰日期。 */
public class CycleStats {

    public static class PeakDay {
        public final String date;
        public final String weekdayLabel;
        public final long amountFen;

        public PeakDay(String date, String weekdayLabel, long amountFen) {
            this.date = date;
            this.weekdayLabel = weekdayLabel;
            this.amountFen = amountFen;
        }
    }

    public boolean hasData;
    public String periodText;
    public int expenseCount;

    /** 下标 0=周一 ... 6=周日 */
    public final long[] weekdayAvg = new long[7];
    public final long[] weekdayTotal = new long[7];
    /** 统计区间内该星期几出现的天数 */
    public final int[] weekdayDays = new int[7];

    public long weekdayDailyAvg;
    public long weekendDailyAvg;
    public long weekdayTotalFen;
    public long weekendTotalFen;

    public final List<PeakDay> peaks = new ArrayList<>();

    public String summary;
    public String insufficientHint;
}
