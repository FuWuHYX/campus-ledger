package com.fuwuhyx.campusledger.analysis;

/** 月底消费预测结果，只读计算，不写回记账与预算表。 */
public class ForecastResult {

    public static final int RELIABILITY_LOW = 0;
    public static final int RELIABILITY_MEDIUM = 1;
    public static final int RELIABILITY_HIGH = 2;

    public boolean available;
    public String month;

    public long actualFen;
    public long dailyAvgFen;
    public long historyDailyAvgFen;
    public int daysElapsed;
    public int daysInMonth;
    public int remainingDays;
    public long predictedFen;

    public int reliability = RELIABILITY_LOW;
    public String reliabilityText = "可靠性较低";

    /** 0 表示本月未设置预算 */
    public long budgetFen;
    /** 预算减已消费，可为负 */
    public long remainingBudgetFen;
    /** 预计月底超出预算的金额，未超支时为 0 */
    public long projectedOverspendFen;

    public String explanation;
}
