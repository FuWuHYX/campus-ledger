package com.fuwuhyx.campusledger.analysis;

import com.fuwuhyx.campusledger.db.RecordDao;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 消费习惯分析结果，全部字段由 AnalysisEngine 从真实记录计算。 */
public class ConsumptionInsight {

    public String month;
    public boolean hasData;

    public long totalExpense;
    public long totalIncome;
    public int expenseCount;
    public int incomeCount;
    /** 分 */
    public long dailyAvg;
    /** 分 */
    public long avgPerExpense;
    /** 用于日均计算的已过自然日数 */
    public int daysElapsed;

    public long maxExpense;
    public String maxExpenseCategory;
    public String maxExpenseDate;

    public String topAmountCategory;
    public long topAmount;
    public int topAmountPercent;
    /** 该分类在近三个月支出中的占比；无历史数据时为 -1 */
    public int topCategoryBaselinePercent = -1;
    public String topCountCategory;
    public int topCount;

    /** 当月支出分类汇总（金额降序），供报告消费结构使用 */
    public List<RecordDao.CategorySum> categorySums = new ArrayList<>();

    /** 同日同分类消费达到爆发阈值的分类名 */
    public List<String> burstCategoryNames = new ArrayList<>();

    /** 较上月增长超过阈值的分类及增长百分比 */
    public Map<String, Integer> categoryGrowthPercents = new LinkedHashMap<>();

    public long weekdayExpense;
    public int weekdayCount;
    public long weekdayDailyAvg;
    public long weekendExpense;
    public int weekendCount;
    public long weekendDailyAvg;

    /** 上月无有效数据时为 null，避免错误计算增长率 */
    public Long prevExpense;
    public Integer expenseChangePercent;
}
