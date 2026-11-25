package com.fuwuhyx.campusledger.analysis;

/** 动态预算模拟结果，仅存在于内存，不写入预算表。 */
public class BudgetSimulation {

    public long simulatedBudgetFen;
    public long actualExpenseFen;
    /** 模拟总预算 - 已消费，可为负 */
    public long remainingFen;
    public long forecastFen;
    /** 预计月底支出超出模拟预算的金额，未超出时为 0 */
    public long projectedOverFen;

    public String advice;
}
