package com.fuwuhyx.campusledger.analysis;

import java.util.List;

/** 月度消费报告数据，字段均为展示用文案或原始金额（分）。 */
public class MonthlyReport {

    public String month;
    public long income;
    public long expense;
    public long balance;
    public int count;
    public String topCategoryText;
    public String compareText;
    public String budgetText;
    public String dailyAvgText;
    public String categoryStructure;
    public String summary;
    public List<RiskWarning> risks;
    public List<SavingSuggestion> suggestions;
}
