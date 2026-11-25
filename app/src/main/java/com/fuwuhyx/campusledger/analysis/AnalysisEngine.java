package com.fuwuhyx.campusledger.analysis;

import com.fuwuhyx.campusledger.db.RecordDao;
import com.fuwuhyx.campusledger.model.MonthlyBudget;
import com.fuwuhyx.campusledger.model.Record;
import com.fuwuhyx.campusledger.util.DateUtil;
import com.fuwuhyx.campusledger.util.MoneyUtil;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 本地规则引擎：只消费 DAO 统计结果，不直接操作数据库。
 * 所有阈值集中在本类常量，便于调整。
 */
public final class AnalysisEngine {

    /** 单笔偏高：金额达到单笔平均的倍数且不低于最低金额，且消费笔数足够才触发 */
    public static final int SINGLE_EXPENSE_RATIO = 3;
    public static final long SINGLE_EXPENSE_MIN_FEN = 5000;
    public static final int MIN_RECORDS_FOR_SINGLE_RULE = 3;
    /** 单分类支出占比过高阈值（%） */
    public static final int CATEGORY_HIGH_PERCENT = 40;
    /** 分类占比需高出自身历史基线多少个百分点才提醒 */
    public static final int CATEGORY_SHARE_DELTA = 10;
    /** 当月支出比上月明显增加阈值（%） */
    public static final int MONTH_GROWTH_PERCENT = 20;
    /** 预算使用率预警阈值（%），与预算模块口径一致 */
    public static final int BUDGET_WARN_PERCENT = 80;
    /** 单分类较上月增长提醒阈值（%） */
    public static final int CATEGORY_GROWTH_PERCENT = 50;
    /** 同日同分类集中消费笔数阈值 */
    public static final int BURST_SAME_DAY_COUNT = 3;

    /** 异常检测：同分类历史样本下限，达到后才使用均值+标准差/MAD 基线 */
    public static final int ANOMALY_MIN_SAMPLES = 5;
    /** 异常检测：历史不足时的默认单笔大额阈值（分） */
    public static final long ANOMALY_DEFAULT_LARGE_FEN = 20000;
    /** 单笔异常最低金额（分），过滤小额误报 */
    public static final long ANOMALY_MIN_AMOUNT_FEN = 3000;
    /** 单笔异常：不低于历史均值的倍数 */
    public static final double ANOMALY_MEAN_RATIO = 2.5;
    /** 单笔异常：标准差倍数 */
    public static final double ANOMALY_SIGMA = 2.0;
    /** 单日集中：达到历史日均倍数 */
    public static final double DAILY_BURST_RATIO = 3.0;
    /** 单日集中最低金额（分） */
    public static final long DAILY_BURST_MIN_FEN = 15000;
    /** 单日多笔消费笔数阈值 */
    public static final int DAILY_MANY_COUNT = 4;
    /** 分类突增：增长率阈值（%） */
    public static final int ANOMALY_CATEGORY_GROWTH_PERCENT = 50;
    /** 分类突增：相对历史月均的最低增量（分） */
    public static final long ANOMALY_CATEGORY_MIN_INCREASE_FEN = 10000;
    /** 建立单日基线所需的历史记录数 */
    public static final int ANOMALY_MIN_HISTORY_RECORDS = 8;

    private AnalysisEngine() {
    }

    /**
     * @param records            当月全部记账记录（本人）
     * @param categorySums       当月支出分类汇总（金额降序）
     * @param prevCategorySums   上月同期支出分类汇总，用于分类环比
     * @param historyCategorySums 本月之前三个月的支出分类汇总，用于计算占比基线
     * @param prevExpense        上月同期总支出，无有效数据传 null
     */
    public static ConsumptionInsight analyze(List<Record> records,
                                             List<RecordDao.CategorySum> categorySums,
                                             List<RecordDao.CategorySum> prevCategorySums,
                                             List<RecordDao.CategorySum> historyCategorySums,
                                             String month, int daysElapsed, Long prevExpense) {
        ConsumptionInsight insight = new ConsumptionInsight();
        if (month == null) {
            month = DateUtil.currentMonth();
        }
        if (records == null) {
            records = Collections.emptyList();
        }
        if (categorySums == null) {
            categorySums = Collections.emptyList();
        }
        if (prevCategorySums == null) {
            prevCategorySums = Collections.emptyList();
        }
        if (daysElapsed < 0) {
            daysElapsed = 0;
        }
        insight.month = month;
        insight.prevExpense = prevExpense;
        insight.daysElapsed = daysElapsed;

        long expense = 0;
        long income = 0;
        long weekdayExpense = 0;
        long weekendExpense = 0;
        long maxExpense = 0;
        int weekdayCount = 0;
        int weekendCount = 0;
        String maxCategory = null;
        String maxDate = null;
        Map<String, Integer> countByCategory = new LinkedHashMap<>();

        for (Record r : records) {
            if (r.getType() == Record.TYPE_INCOME) {
                income += r.getAmount();
                insight.incomeCount++;
                continue;
            }
            expense += r.getAmount();
            insight.expenseCount++;
            if (r.getAmount() > maxExpense) {
                maxExpense = r.getAmount();
                maxCategory = r.getCategoryName();
                maxDate = r.getRecordDate();
            }
            if (isWeekend(r.getRecordDate())) {
                weekendExpense += r.getAmount();
                weekendCount++;
            } else {
                weekdayExpense += r.getAmount();
                weekdayCount++;
            }
            String name = r.getCategoryName() == null ? "未知" : r.getCategoryName();
            Integer old = countByCategory.get(name);
            countByCategory.put(name, old == null ? 1 : old + 1);
        }

        insight.totalExpense = expense;
        insight.totalIncome = income;
        insight.hasData = insight.expenseCount > 0;
        insight.dailyAvg = daysElapsed > 0 ? expense / daysElapsed : 0;
        insight.avgPerExpense = insight.expenseCount > 0 ? expense / insight.expenseCount : 0;
        insight.maxExpense = maxExpense;
        insight.maxExpenseCategory = maxCategory;
        insight.maxExpenseDate = maxDate;

        if (!categorySums.isEmpty() && expense > 0) {
            RecordDao.CategorySum top = categorySums.get(0);
            insight.topAmountCategory = top.categoryName;
            insight.topAmount = top.amount;
            insight.topAmountPercent = (int) (top.amount * 100 / expense);
        }
        // 占比基线：该分类在近三个月支出中占多少，用于区分"刚需天然高"与"真的异常增高"
        if (insight.topAmountCategory != null && historyCategorySums != null
                && !historyCategorySums.isEmpty()) {
            long historyTotal = 0;
            long historyTop = 0;
            for (RecordDao.CategorySum sum : historyCategorySums) {
                historyTotal += sum.amount;
                if (insight.topAmountCategory.equals(sum.categoryName)) {
                    historyTop = sum.amount;
                }
            }
            if (historyTotal > 0) {
                insight.topCategoryBaselinePercent = (int) (historyTop * 100 / historyTotal);
            }
        }
        String topCountName = null;
        int topCount = 0;
        for (Map.Entry<String, Integer> e : countByCategory.entrySet()) {
            if (e.getValue() > topCount) {
                topCount = e.getValue();
                topCountName = e.getKey();
            }
        }
        insight.topCountCategory = topCountName;
        insight.topCount = topCount;

        insight.categorySums.addAll(categorySums);

        // 同日同分类集中消费检测
        Map<String, Integer> burstCounts = new LinkedHashMap<>();
        for (Record r : records) {
            if (r.getType() != Record.TYPE_EXPENSE) {
                continue;
            }
            String name = r.getCategoryName() == null ? "未知" : r.getCategoryName();
            Integer old = burstCounts.get(r.getRecordDate() + "|" + name);
            burstCounts.put(r.getRecordDate() + "|" + name, old == null ? 1 : old + 1);
        }
        Set<String> burstNames = new LinkedHashSet<>();
        for (Map.Entry<String, Integer> e : burstCounts.entrySet()) {
            if (e.getValue() >= BURST_SAME_DAY_COUNT) {
                burstNames.add(e.getKey().split("\\|", 2)[1]);
            }
        }
        insight.burstCategoryNames.addAll(burstNames);

        // 分类支出环比检测，上月该分类无数据时不判定
        Map<String, Long> prevAmounts = new LinkedHashMap<>();
        for (RecordDao.CategorySum prevSum : prevCategorySums) {
            prevAmounts.put(prevSum.categoryName, prevSum.amount);
        }
        for (RecordDao.CategorySum cur : categorySums) {
            Long prevAmount = prevAmounts.get(cur.categoryName);
            if (prevAmount != null && prevAmount > 0) {
                int growth = clampPercent((cur.amount - prevAmount) * 100 / prevAmount);
                if (growth >= CATEGORY_GROWTH_PERCENT) {
                    insight.categoryGrowthPercents.put(cur.categoryName, growth);
                }
            }
        }

        int weekendDays = countWeekendDays(month, daysElapsed);
        int weekdayDays = daysElapsed - weekendDays;
        insight.weekdayExpense = weekdayExpense;
        insight.weekdayCount = weekdayCount;
        insight.weekdayDailyAvg = weekdayDays > 0 ? weekdayExpense / weekdayDays : 0;
        insight.weekendExpense = weekendExpense;
        insight.weekendCount = weekendCount;
        insight.weekendDailyAvg = weekendDays > 0 ? weekendExpense / weekendDays : 0;

        if (prevExpense != null && prevExpense > 0) {
            insight.expenseChangePercent = clampPercent((expense - prevExpense) * 100 / prevExpense);
        }
        return insight;
    }

    public static List<RiskWarning> detectRisks(ConsumptionInsight insight, MonthlyBudget budget) {
        List<RiskWarning> list = new ArrayList<>();
        if (insight == null) {
            return list;
        }
        if (!insight.hasData) {
            list.add(new RiskWarning(RiskWarning.LEVEL_INFO, "暂无消费数据",
                    "本月还没有支出记录，记账后可获得更准确的分析。"));
            return list;
        }
        // 规则 1：单笔消费明显偏高（笔数不足时不下结论）
        if (insight.expenseCount >= MIN_RECORDS_FOR_SINGLE_RULE
                && insight.avgPerExpense > 0
                && insight.maxExpense >= insight.avgPerExpense * SINGLE_EXPENSE_RATIO
                && insight.maxExpense >= SINGLE_EXPENSE_MIN_FEN) {
            long ratio = insight.avgPerExpense > 0
                    ? Math.round((double) insight.maxExpense / insight.avgPerExpense) : 0;
            String maxCategory = insight.maxExpenseCategory == null ? "未知" : insight.maxExpenseCategory;
            String maxDate = insight.maxExpenseDate == null ? "日期未知" : insight.maxExpenseDate;
            list.add(new RiskWarning(RiskWarning.LEVEL_WARN, "单笔消费提醒",
                    "单笔最高消费 ¥" + MoneyUtil.fenToYuan(insight.maxExpense)
                            + "（" + maxCategory + "，" + maxDate
                            + "）约为单笔平均值 ¥" + MoneyUtil.fenToYuan(insight.avgPerExpense)
                            + " 的 " + ratio + " 倍，建议关注近期大额支出。"));
        }
        // 规则 2：单分类占比高于自身历史水平（餐饮等刚需占比天然高，只看绝对值会每月重复提醒）
        boolean shareHigh = insight.topAmountPercent >= CATEGORY_HIGH_PERCENT;
        if (shareHigh && insight.topCategoryBaselinePercent >= 0) {
            shareHigh = insight.topAmountPercent
                    >= insight.topCategoryBaselinePercent + CATEGORY_SHARE_DELTA;
        }
        if (shareHigh) {
            String baselineText = insight.topCategoryBaselinePercent >= 0
                    ? "，高于近三个月平均 " + insight.topCategoryBaselinePercent + "%" : "";
            String category = insight.topAmountCategory == null ? "该分类" : insight.topAmountCategory;
            list.add(new RiskWarning(RiskWarning.LEVEL_WARN, "分类占比提醒",
                    "「" + category + "」消费占总支出的 "
                            + insight.topAmountPercent + "%" + baselineText
                            + "，建议关注该类支出结构。"));
        }
        // 规则 3：当月支出明显高于上月（上月无数据不判定）
        if (insight.expenseChangePercent != null
                && insight.expenseChangePercent >= MONTH_GROWTH_PERCENT) {
            list.add(new RiskWarning(RiskWarning.LEVEL_WARN, "支出增长提醒",
                    "本月支出比上月增加 " + insight.expenseChangePercent + "%，建议回顾新增支出来源。"));
        }
        // 规则 4：预算使用情况，口径与预算模块一致（percent = 支出*100/预算）
        if (budget == null || budget.getAmount() <= 0) {
            list.add(new RiskWarning(RiskWarning.LEVEL_INFO, "预算未设置",
                    "本月尚未设置预算，可在「预算管理」中设置以启用预算预警。"));
        } else {
            long percent = MoneyUtil.usagePercent(insight.totalExpense, budget.getAmount());
            if (percent >= 100) {
                list.add(new RiskWarning(RiskWarning.LEVEL_DANGER, "预算超支",
                        "本月支出已超出预算 ¥"
                                + MoneyUtil.fenToYuan(insight.totalExpense - budget.getAmount())
                                + "，建议控制后续非必要支出。"));
            } else if (percent >= BUDGET_WARN_PERCENT) {
                list.add(new RiskWarning(RiskWarning.LEVEL_WARN, "预算预警",
                        "预算已使用 " + percent + "%，剩余 ¥"
                                + MoneyUtil.fenToYuan(budget.getAmount() - insight.totalExpense)
                                + "，请注意消费节奏。"));
            } else {
                list.add(new RiskWarning(RiskWarning.LEVEL_INFO, "预算正常",
                        "预算已使用 " + percent + "%，处于安全范围。"));
            }
        }
        // 规则 5：同一分类单日集中消费（笔数达到阈值才提醒）
        for (String name : insight.burstCategoryNames) {
            list.add(new RiskWarning(RiskWarning.LEVEL_WARN, "单日集中消费提醒",
                    "分类「" + name + "」在单日内消费达 " + BURST_SAME_DAY_COUNT
                            + " 笔及以上，建议回顾是否为计划内支出。"));
        }
        // 规则 6：单分类支出较上月明显增长（上月该分类无数据时不判定）
        for (Map.Entry<String, Integer> e : insight.categoryGrowthPercents.entrySet()) {
            list.add(new RiskWarning(RiskWarning.LEVEL_WARN, "分类增长提醒",
                    "「" + e.getKey() + "」本月支出比上月增加 " + e.getValue()
                            + "%，建议关注该类别变化。"));
        }
        return list;
    }

    public static List<SavingSuggestion> buildSuggestions(ConsumptionInsight insight,
                                                          MonthlyBudget budget) {
        List<SavingSuggestion> list = new ArrayList<>();
        if (insight == null) {
            return list;
        }
        if (!insight.hasData) {
            list.add(new SavingSuggestion("继续记录消费，数据越多分析越准确。"));
            return list;
        }
        boolean shareHigh = insight.topAmountPercent >= CATEGORY_HIGH_PERCENT
                && (insight.topCategoryBaselinePercent < 0
                || insight.topAmountPercent >= insight.topCategoryBaselinePercent
                + CATEGORY_SHARE_DELTA);
        if (shareHigh) {
            if ("餐饮".equals(insight.topAmountCategory)) {
                list.add(new SavingSuggestion("餐饮支出占总支出的 " + insight.topAmountPercent
                        + "%，建议适当规划每周餐饮预算，减少外卖频率。",
                        SavingSuggestion.ACTION_CATEGORY_RECORDS, "餐饮", "查看餐饮记录"));
            } else if ("娱乐".equals(insight.topAmountCategory)) {
                list.add(new SavingSuggestion("娱乐支出占比达 " + insight.topAmountPercent
                        + "%，建议关注娱乐类消费频率，合理安排课余活动开销。",
                        SavingSuggestion.ACTION_CATEGORY_RECORDS, "娱乐", "查看娱乐记录"));
            } else if ("购物".equals(insight.topAmountCategory)) {
                list.add(new SavingSuggestion("购物支出占比达 " + insight.topAmountPercent
                        + "%，建议大件商品先加入心愿单，避免冲动消费。",
                        SavingSuggestion.ACTION_CATEGORY_RECORDS, "购物", "查看购物记录"));
            } else {
                list.add(new SavingSuggestion("「" + insight.topAmountCategory + "」支出占比达 "
                        + insight.topAmountPercent + "%，建议为该类别设定每周消费上限。",
                        SavingSuggestion.ACTION_CATEGORY_RECORDS, insight.topAmountCategory,
                        "查看该类记录"));
            }
        }
        if (insight.expenseCount >= MIN_RECORDS_FOR_SINGLE_RULE
                && insight.avgPerExpense > 0
                && insight.maxExpense >= insight.avgPerExpense * SINGLE_EXPENSE_RATIO
                && insight.maxExpense >= SINGLE_EXPENSE_MIN_FEN) {
            list.add(new SavingSuggestion("存在明显大额消费，建议检查其必要性，必要时拆分为多次小额支出。",
                    SavingSuggestion.ACTION_MONTH_RECORDS, null, "查看本月记录"));
        }
        if (budget != null && budget.getAmount() > 0) {
            long percent = MoneyUtil.usagePercent(insight.totalExpense, budget.getAmount());
            if (percent >= BUDGET_WARN_PERCENT) {
                list.add(new SavingSuggestion("预算已使用 " + percent
                        + "%，建议本月剩余时间优先满足必要开支。",
                        SavingSuggestion.ACTION_BUDGET, null, "去调整预算"));
            }
        }
        if (insight.expenseChangePercent != null && insight.expenseChangePercent <= -10) {
            list.add(new SavingSuggestion("本月支出比上月减少 " + (-insight.expenseChangePercent)
                    + "%，消费控制效果不错，请继续保持。"));
        }
        if (list.isEmpty()) {
            list.add(new SavingSuggestion("本月消费整体平稳，保持现有消费习惯即可。"));
        }
        return list;
    }

    public static MonthlyReport buildReport(ConsumptionInsight insight, MonthlyBudget budget,
                                            List<RiskWarning> risks,
                                            List<SavingSuggestion> suggestions) {
        MonthlyReport report = new MonthlyReport();
        report.month = insight.month;
        report.income = insight.totalIncome;
        report.expense = insight.totalExpense;
        report.balance = insight.totalIncome - insight.totalExpense;
        report.count = insight.expenseCount;
        report.risks = risks;
        report.suggestions = suggestions;

        if (insight.hasData && insight.topAmountCategory != null) {
            report.topCategoryText = "「" + insight.topAmountCategory + "」（¥"
                    + MoneyUtil.fenToYuan(insight.topAmount) + "，占 "
                    + insight.topAmountPercent + "%）";
        } else {
            report.topCategoryText = "暂无支出数据";
        }
        if (insight.expenseChangePercent == null) {
            report.compareText = "上月无消费数据，暂无法对比";
        } else if (insight.expenseChangePercent >= 0) {
            report.compareText = "比上月增加 " + insight.expenseChangePercent + "%";
        } else {
            report.compareText = "比上月减少 " + (-insight.expenseChangePercent) + "%";
        }
        if (budget == null || budget.getAmount() <= 0) {
            report.budgetText = "本月未设置预算";
        } else {
            long percent = MoneyUtil.usagePercent(insight.totalExpense, budget.getAmount());
            report.budgetText = "已使用 " + percent + "%（¥"
                    + MoneyUtil.fenToYuan(insight.totalExpense) + " / ¥"
                    + MoneyUtil.fenToYuan(budget.getAmount()) + "）";
        }
        // 与统计页日均口径一致：总支出 / 已过自然日数
        report.dailyAvgText = insight.hasData
                ? "¥" + MoneyUtil.fenToYuan(insight.dailyAvg)
                        + "（按已过 " + insight.daysElapsed + " 天计）"
                : "--";
        report.categoryStructure = buildCategoryStructure(insight);
        if (!insight.hasData) {
            if (insight.totalIncome > 0) {
                report.summary = "本月暂无消费记录，收入 ¥"
                        + MoneyUtil.fenToYuan(insight.totalIncome)
                        + "，记账后可生成完整月度报告。";
            } else {
                report.summary = "本月暂无消费记录，记账后可生成完整月度报告。";
            }
        } else {
            String balanceText = report.balance < 0
                    ? "-¥" + MoneyUtil.fenToYuan(Math.abs(report.balance))
                    : "¥" + MoneyUtil.fenToYuan(report.balance);
            StringBuilder sb = new StringBuilder();
            sb.append("本月共消费 ").append(insight.expenseCount).append(" 笔，支出 ¥")
                    .append(MoneyUtil.fenToYuan(insight.totalExpense))
                    .append("，收入 ¥").append(MoneyUtil.fenToYuan(insight.totalIncome))
                    .append("，结余 ").append(balanceText)
                    .append("。");
            if (insight.topAmountCategory != null) {
                sb.append("最大消费类别为「").append(insight.topAmountCategory).append("」（")
                        .append(insight.topAmountPercent).append("%）。");
            }
            if (insight.expenseChangePercent != null) {
                if (insight.expenseChangePercent >= 0) {
                    sb.append("支出较上月增加 ").append(insight.expenseChangePercent).append("%。");
                } else {
                    sb.append("支出较上月减少 ").append(-insight.expenseChangePercent).append("%。");
                }
            }
            report.summary = sb.toString();
        }
        return report;
    }

    /** 消费结构：前三大分类 + 其余合计，占比基于真实支出 */
    private static String buildCategoryStructure(ConsumptionInsight insight) {
        if (!insight.hasData || insight.categorySums.isEmpty()) {
            return "暂无支出数据";
        }
        StringBuilder sb = new StringBuilder();
        long covered = 0;
        int top = Math.min(3, insight.categorySums.size());
        for (int i = 0; i < top; i++) {
            RecordDao.CategorySum sum = insight.categorySums.get(i);
            if (i > 0) {
                sb.append("、");
            }
            sb.append(sum.categoryName == null ? "未知" : sum.categoryName).append(" ")
                    .append(sum.amount * 100 / insight.totalExpense).append("%");
            covered += sum.amount;
        }
        long rest = insight.totalExpense - covered;
        if (rest > 0) {
            sb.append("、其他 ").append(rest * 100 / insight.totalExpense).append("%");
        }
        return sb.toString();
    }

    /**
     * 个性化异常消费检测：以本人近三个月同分类记录建立基线。
     * 样本 ≥ 5 时使用 均值+2σ / 中位数+3×1.4826×MAD / 均值×2.5 三者的较大值作为阈值；
     * 样本不足时退化为默认单笔 ≥ ¥200 规则，并在结果中标记 historyInsufficient。
     *
     * @param historyRecords 本月之前的本人历史记录
     * @param currentRecords 当前选中月份的全部记录
     * @param historyDays    历史月份的日历天数合计，用于计算历史日均
     */
    public static List<AnomalyItem> detectAnomalies(List<Record> historyRecords,
                                                    List<Record> currentRecords,
                                                    int historyDays, int daysElapsed, int daysInMonth) {
        List<AnomalyItem> list = new ArrayList<>();
        if (currentRecords == null || currentRecords.isEmpty()) {
            return list;
        }
        Map<String, List<Long>> historyByCategory = new HashMap<>();
        Map<String, Long> historyCategoryTotals = new HashMap<>();
        Map<String, Set<String>> historyCategoryMonths = new HashMap<>();
        long historyExpense = 0;
        int historyCount = 0;
        if (historyRecords != null) {
            for (Record r : historyRecords) {
                if (r.getType() != Record.TYPE_EXPENSE) {
                    continue;
                }
                String name = categoryName(r);
                List<Long> amounts = historyByCategory.get(name);
                if (amounts == null) {
                    amounts = new ArrayList<>();
                    historyByCategory.put(name, amounts);
                }
                amounts.add(r.getAmount());
                Long total = historyCategoryTotals.get(name);
                historyCategoryTotals.put(name, total == null ? r.getAmount() : total + r.getAmount());
                Set<String> months = historyCategoryMonths.get(name);
                if (months == null) {
                    months = new HashSet<>();
                    historyCategoryMonths.put(name, months);
                }
                String date = r.getRecordDate();
                if (date != null && date.length() >= 7) {
                    months.add(date.substring(0, 7));
                }
                historyExpense += r.getAmount();
                historyCount++;
            }
        }

        Map<String, Long> currentCategoryTotals = new LinkedHashMap<>();
        Map<String, Long> dailyTotals = new HashMap<>();
        Map<String, Integer> dailyCounts = new HashMap<>();
        long currentExpense = 0;
        int currentCount = 0;
        for (Record r : currentRecords) {
            if (r.getType() != Record.TYPE_EXPENSE) {
                continue;
            }
            String name = categoryName(r);
            Long total = currentCategoryTotals.get(name);
            currentCategoryTotals.put(name, total == null ? r.getAmount() : total + r.getAmount());
            String date = r.getRecordDate() == null ? "" : r.getRecordDate();
            Long daily = dailyTotals.get(date);
            dailyTotals.put(date, daily == null ? r.getAmount() : daily + r.getAmount());
            Integer count = dailyCounts.get(date);
            dailyCounts.put(date, count == null ? 1 : count + 1);
            currentExpense += r.getAmount();
            currentCount++;
        }
        if (currentCount == 0) {
            return list;
        }

        Set<String> seen = new HashSet<>();
        long currentAvg = currentExpense / currentCount;

        // 规则 1：单笔大额消费
        for (Record r : currentRecords) {
            if (r.getType() != Record.TYPE_EXPENSE) {
                continue;
            }
            String name = categoryName(r);
            String date = r.getRecordDate() == null ? "" : r.getRecordDate();
            List<Long> samples = historyByCategory.get(name);
            int n = samples == null ? 0 : samples.size();
            long amount = r.getAmount();
            if (n >= ANOMALY_MIN_SAMPLES) {
                double mean = mean(samples);
                double sd = stdDev(samples, mean);
                double median = median(samples);
                double mad = mad(samples, median);
                double robust = median + 3 * 1.4826 * mad;
                double threshold = Math.max(mean * ANOMALY_MEAN_RATIO,
                        Math.max(mean + ANOMALY_SIGMA * sd, robust));
                if (amount >= ANOMALY_MIN_AMOUNT_FEN && amount >= threshold) {
                    if (!seen.add("single|" + (r.getId() > 0 ? r.getId() : name + date + amount))) {
                        continue;
                    }
                    long ratio = mean > 0 ? Math.round((double) amount / mean) : 0;
                    list.add(new AnomalyItem(RiskWarning.LEVEL_WARN, "单笔大额消费", amount,
                            "历史「" + name + "」单笔均值 ¥" + MoneyUtil.fenToYuan(Math.round(mean))
                                    + "，中位数 ¥" + MoneyUtil.fenToYuan(Math.round(median))
                                    + "（" + n + " 笔样本）",
                            "该笔 ¥" + MoneyUtil.fenToYuan(amount) + " 约为个人历史均值的 " + ratio
                                    + " 倍" + (mad > 0
                                    ? "，MAD 稳健基线 ¥" + MoneyUtil.fenToYuan(Math.round(robust)) : ""),
                            "确认是否为计划内支出；若属于一次性支出，可在备注中说明以便后续分析。",
                            false));
                }
            } else {
                boolean large = amount >= ANOMALY_DEFAULT_LARGE_FEN
                        && (currentCount < 3 || currentAvg <= 0 || amount >= currentAvg * 2);
                if (large) {
                    if (!seen.add("single|" + (r.getId() > 0 ? r.getId() : name + date + amount))) {
                        continue;
                    }
                    list.add(new AnomalyItem(RiskWarning.LEVEL_WARN, "单笔大额消费", amount,
                            "历史「" + name + "」仅 " + n + " 笔记录，数据不足，按默认单笔 ¥200 标准判断",
                            "该笔 ¥" + MoneyUtil.fenToYuan(amount) + " 超过默认大额阈值"
                                    + (currentCount >= 3
                                    ? "，约为本月单笔均值的 " + Math.round((double) amount / currentAvg) + " 倍" : ""),
                            "历史数据较少，建议继续记账以建立个人基线；同时确认该笔支出是否必要。",
                            true));
                }
            }
        }

        // 规则 2：单日集中消费
        double historyDailyAvg = historyDays > 0 ? (double) historyExpense / historyDays : 0;
        boolean dailyBaselineValid = historyCount >= ANOMALY_MIN_HISTORY_RECORDS
                && historyDailyAvg > 0;
        for (Map.Entry<String, Long> e : dailyTotals.entrySet()) {
            String date = e.getKey();
            long amount = e.getValue();
            int count = dailyCounts.get(date) == null ? 0 : dailyCounts.get(date);
            if (dailyBaselineValid && amount >= DAILY_BURST_MIN_FEN
                    && amount >= historyDailyAvg * DAILY_BURST_RATIO) {
                if (!seen.add("day|" + date)) {
                    continue;
                }
                list.add(new AnomalyItem(RiskWarning.LEVEL_WARN, "单日集中消费", amount,
                        "历史日均支出约 ¥" + MoneyUtil.fenToYuan(Math.round(historyDailyAvg)),
                        date + " 当天支出 ¥" + MoneyUtil.fenToYuan(amount) + "，约为历史日均的 "
                                + Math.round(amount / historyDailyAvg) + " 倍，共 " + count + " 笔",
                        "建议回看当日消费明细，判断是否为聚会、采购等计划外集中支出。",
                        false));
            } else if (!dailyBaselineValid && count >= DAILY_MANY_COUNT
                    && amount >= DAILY_BURST_MIN_FEN) {
                if (!seen.add("day|" + date)) {
                    continue;
                }
                list.add(new AnomalyItem(RiskWarning.LEVEL_WARN, "单日集中消费", amount,
                        "历史日均样本不足，改为按单日消费笔数判断",
                        date + " 当天共有 " + count + " 笔支出，合计 ¥" + MoneyUtil.fenToYuan(amount),
                        "同日多笔消费容易累积超支，建议合并必要支出并核对明细。",
                        true));
            }
        }

        // 规则 3：分类支出突增（要求历史覆盖至少 2 个月，避免首次记录误报）
        for (Map.Entry<String, Long> e : currentCategoryTotals.entrySet()) {
            String name = e.getKey();
            Set<String> months = historyCategoryMonths.get(name);
            if (months == null || months.size() < 2) {
                continue;
            }
            Long historyTotal = historyCategoryTotals.get(name);
            if (historyTotal == null || historyTotal <= 0) {
                continue;
            }
            double avgMonthly = (double) historyTotal / months.size();
            long projected = daysElapsed > 0 && daysInMonth > 0
                    ? Math.round((double) e.getValue() * daysInMonth / daysElapsed)
                    : e.getValue();
            double growth = (projected - avgMonthly) / avgMonthly * 100;
            if (growth >= ANOMALY_CATEGORY_GROWTH_PERCENT
                    && projected - avgMonthly >= ANOMALY_CATEGORY_MIN_INCREASE_FEN) {
                if (!seen.add("cat|" + name)) {
                    continue;
                }
                list.add(new AnomalyItem(RiskWarning.LEVEL_WARN, "分类支出突增", e.getValue(),
                        "近 " + months.size() + " 个月「" + name + "」月均 ¥"
                                + MoneyUtil.fenToYuan(Math.round(avgMonthly)),
                        "本月已支出 ¥" + MoneyUtil.fenToYuan(e.getValue())
                                + (daysElapsed < daysInMonth
                                ? "，按当前节奏预计月底约 ¥" + MoneyUtil.fenToYuan(projected) : "")
                                + "，较历史月均增长 " + Math.round(growth) + "%",
                        "建议查看「" + name + "」明细，确认增长是否来自必要支出，必要时为该类设置上限。",
                        false));
            }
        }

        Collections.sort(list, (a, b) -> {
            if (a.level != b.level) {
                return b.level - a.level;
            }
            return Long.compare(b.amountFen, a.amountFen);
        });
        if (list.size() > 10) {
            return new ArrayList<>(list.subList(0, 10));
        }
        return list;
    }

    /**
     * 计算指定月份已过天数内的工作日/周末日均支出，供首页预测复用。
     * 返回 [工作日日均, 周末日均]，分母为对应自然日数（含无消费日）。
     */
    public static long[] dailyAvgByDayType(List<Record> records, String month, int daysElapsed) {
        long weekdayExpense = 0;
        long weekendExpense = 0;
        if (records != null) {
            for (Record r : records) {
                if (r.getType() != Record.TYPE_EXPENSE) {
                    continue;
                }
                String date = r.getRecordDate();
                if (date == null || date.length() < 10) {
                    continue;
                }
                if (isWeekend(date)) {
                    weekendExpense += r.getAmount();
                } else {
                    weekdayExpense += r.getAmount();
                }
            }
        }
        if (daysElapsed <= 0) {
            return new long[]{0, 0};
        }
        int weekendDays = countWeekendDays(month, daysElapsed);
        int weekdayDays = Math.max(0, daysElapsed - weekendDays);
        long weekdayAvg = weekdayDays > 0 ? weekdayExpense / weekdayDays : 0;
        long weekendAvg = weekendDays > 0 ? weekendExpense / weekendDays : 0;
        return new long[]{weekdayAvg, weekendAvg};
    }

    /** 连续记账天数的分页数据源：beforeDate 为 null 时取最新一段，否则取更早（不含 beforeDate）的一段 */
    public interface RecordDateSource {
        List<String> loadPage(String beforeDate, int limit);
    }

    /**
     * 连续记账天数：以今天为起点向前连续有记录的天数；今天还没记账时从昨天算起，避免白天显示为 0。
     * 每次只保留一页窗口，窗口内全部连续且还有更早记录时继续向前翻页，因此不受页大小截断。
     */
    public static int recordStreak(RecordDateSource source, String today, int pageSize) {
        if (source == null || today == null || pageSize <= 0) {
            return 0;
        }
        List<String> window = source.loadPage(null, pageSize);
        if (window == null || window.isEmpty()) {
            return 0;
        }
        Set<String> dates = new HashSet<>(window);
        String cursorDate = dates.contains(today) ? today : previousDay(today);
        int streak = 0;
        while (true) {
            int counted = countConsecutive(dates, cursorDate);
            streak += counted;
            if (counted == 0) {
                return streak;
            }
            Calendar breakCursor = parseDate(cursorDate);
            if (breakCursor == null) {
                return streak;
            }
            breakCursor.add(Calendar.DAY_OF_MONTH, -counted);
            String breakDate = formatDate(breakCursor);
            String oldest = window.get(window.size() - 1);
            // 断档点仍在当前窗口内，或已没有更早记录，说明真实连续天数到此为止
            if (window.size() < pageSize || breakDate.compareTo(oldest) >= 0) {
                return streak;
            }
            List<String> older = source.loadPage(oldest, pageSize);
            if (older == null || older.isEmpty()) {
                return streak;
            }
            window = older;
            dates = new HashSet<>(older);
            cursorDate = breakDate;
        }
    }

    /** 从 fromDate 起向前逐日计数，遇到缺失日期停止 */
    private static int countConsecutive(Set<String> dates, String fromDate) {
        Calendar cursor = parseDate(fromDate);
        if (cursor == null) {
            return 0;
        }
        SimpleDateFormat format = new SimpleDateFormat(DateUtil.DATE_PATTERN, Locale.US);
        int count = 0;
        while (dates.contains(format.format(cursor.getTime()))) {
            count++;
            cursor.add(Calendar.DAY_OF_MONTH, -1);
        }
        return count;
    }

    private static String previousDay(String date) {
        Calendar cal = parseDate(date);
        if (cal == null) {
            return date;
        }
        cal.add(Calendar.DAY_OF_MONTH, -1);
        return formatDate(cal);
    }

    private static String formatDate(Calendar cal) {
        return new SimpleDateFormat(DateUtil.DATE_PATTERN, Locale.US).format(cal.getTime());
    }

    /**
     * 月底消费预测：剩余天数按工作日/周末分别估算速率，再与近三个月历史日均按 70:30 加权。
     * 历史数据不足或当月刚开始时只按本月速率估算并标注低可靠性。纯计算，不写数据库。
     *
     * @param weekdayDailyAvgFen 本月工作日日均支出（含无消费日分摊）
     * @param weekendDailyAvgFen 本月周末日均支出，为 0 时回落为本月日均
     */
    public static ForecastResult forecastMonthEnd(String month, long actualFen, int daysElapsed,
                                                  int daysInMonth, boolean currentMonth,
                                                  long historyExpenseFen, int historyDays,
                                                  int historyCount, long weekdayDailyAvgFen,
                                                  long weekendDailyAvgFen, MonthlyBudget budget) {
        ForecastResult result = new ForecastResult();
        if (month == null || month.isEmpty()) {
            month = DateUtil.currentMonth();
        }
        result.month = month;
        result.actualFen = actualFen;
        result.daysElapsed = daysElapsed;
        result.daysInMonth = daysInMonth;
        result.remainingDays = Math.max(0, daysInMonth - daysElapsed);
        result.dailyAvgFen = daysElapsed > 0 ? actualFen / daysElapsed : 0;
        result.historyDailyAvgFen = historyDays > 0 ? historyExpenseFen / historyDays : 0;
        result.budgetFen = budget != null && budget.getAmount() > 0 ? budget.getAmount() : 0;

        if (!currentMonth || daysElapsed <= 0 || daysInMonth <= 0) {
            result.available = false;
            result.explanation = "月底预测仅支持当前月份，历史月份以实际支出为准。";
            if (result.budgetFen > 0) {
                result.remainingBudgetFen = result.budgetFen - actualFen;
            }
            return result;
        }
        result.available = true;
        // 历史窗口固定约 90 天，天数阈值恒真为死条件；改用样本密度（历史支出笔数）判定
        boolean historyValid = historyExpenseFen > 0 && historyCount >= 3
                && result.historyDailyAvgFen > 0;
        // 剩余天数按工作日/周末拆分，避免月初用统一日均线性外推
        int remainingWeekend = Math.max(0,
                countWeekendDays(month, daysInMonth) - countWeekendDays(month, daysElapsed));
        int remainingWeekday = Math.max(0, result.remainingDays - remainingWeekend);
        long baseRate = result.dailyAvgFen;
        if (result.remainingDays > 0 && (weekdayDailyAvgFen > 0 || weekendDailyAvgFen > 0)) {
            long weekdayRate = weekdayDailyAvgFen > 0 ? weekdayDailyAvgFen : baseRate;
            long weekendRate = weekendDailyAvgFen > 0 ? weekendDailyAvgFen : baseRate;
            baseRate = (weekdayRate * remainingWeekday + weekendRate * remainingWeekend)
                    / result.remainingDays;
        }
        long rate = historyValid
                ? (long) (baseRate * 0.7 + result.historyDailyAvgFen * 0.3)
                : baseRate;
        result.predictedFen = actualFen + rate * result.remainingDays;
        if (result.remainingDays == 0) {
            result.predictedFen = actualFen;
        }

        if (historyValid && daysElapsed >= 10 && historyCount >= 10 && historyDays >= 30) {
            result.reliability = ForecastResult.RELIABILITY_HIGH;
            result.reliabilityText = "可靠性较高";
        } else if (historyValid && daysElapsed >= 5) {
            result.reliability = ForecastResult.RELIABILITY_MEDIUM;
            result.reliabilityText = "可靠性中等";
        } else {
            result.reliability = ForecastResult.RELIABILITY_LOW;
            result.reliabilityText = "可靠性较低";
        }
        String rateText = (remainingWeekday > 0 || remainingWeekend > 0)
                ? "按剩余 " + remainingWeekday + " 个工作日、剩余 " + remainingWeekend
                + " 个周末日分别估算（合计日均 ¥" + MoneyUtil.fenToYuan(baseRate) + "）"
                : "按本月日均 ¥" + MoneyUtil.fenToYuan(baseRate);
        if (result.remainingDays == 0) {
            result.explanation = "本月已结束，预测值等于实际支出。";
        } else if (historyValid) {
            result.explanation = rateText + "，与近三个月日均 ¥"
                    + MoneyUtil.fenToYuan(result.historyDailyAvgFen)
                    + "（权重 30%）加权，预计剩余 " + result.remainingDays + " 天每天约 ¥"
                    + MoneyUtil.fenToYuan(rate) + "。";
        } else {
            result.explanation = "历史消费数据不足，" + rateText
                    + "，估算剩余 " + result.remainingDays + " 天，预测可靠性较低。";
        }
        if (result.budgetFen > 0) {
            result.remainingBudgetFen = result.budgetFen - actualFen;
            result.projectedOverspendFen = result.predictedFen > result.budgetFen
                    ? result.predictedFen - result.budgetFen : 0;
        }
        return result;
    }

    /**
     * 消费周期统计：按周一至周日聚合区间内真实支出，计算日均与高峰日期。
     * 记录少于 5 笔时返回 hasData=false，不生成结论。
     */
    public static CycleStats analyzeCycle(List<Record> records, String startDate,
                                          String endDate, String periodText) {
        CycleStats stats = new CycleStats();
        stats.periodText = periodText;
        Calendar start = parseDate(startDate);
        Calendar end = parseDate(endDate);
        if (start == null || end == null || start.after(end)) {
            stats.insufficientHint = "统计区间无效，暂不生成消费周期结论。";
            return stats;
        }
        Map<String, Long> dailyTotals = new LinkedHashMap<>();
        if (records != null) {
            for (Record r : records) {
                if (r.getType() != Record.TYPE_EXPENSE) {
                    continue;
                }
                String date = r.getRecordDate();
                if (date == null || date.compareTo(startDate) < 0 || date.compareTo(endDate) > 0) {
                    continue;
                }
                Long old = dailyTotals.get(date);
                dailyTotals.put(date, old == null ? r.getAmount() : old + r.getAmount());
                stats.expenseCount++;
            }
        }
        if (stats.expenseCount < 5 || dailyTotals.isEmpty()) {
            stats.insufficientHint = periodText + " 支出记录不足 5 笔，暂不生成消费周期结论。";
            return stats;
        }
        int[] occurrences = new int[7];
        Calendar cursor = (Calendar) start.clone();
        int guard = 0;
        while (!cursor.after(end) && guard++ < 400) {
            occurrences[weekdayIndex(cursor)]++;
            cursor.add(Calendar.DAY_OF_MONTH, 1);
        }
        for (Map.Entry<String, Long> e : dailyTotals.entrySet()) {
            Calendar cal = parseDate(e.getKey());
            if (cal == null) {
                continue;
            }
            stats.weekdayTotal[weekdayIndex(cal)] += e.getValue();
        }
        for (int i = 0; i < 7; i++) {
            stats.weekdayDays[i] = occurrences[i];
            stats.weekdayAvg[i] = occurrences[i] > 0 ? stats.weekdayTotal[i] / occurrences[i] : 0;
            if (i < 5) {
                stats.weekdayTotalFen += stats.weekdayTotal[i];
            } else {
                stats.weekendTotalFen += stats.weekdayTotal[i];
            }
        }
        int weekdayDays = 0;
        int weekendDays = 0;
        for (int i = 0; i < 7; i++) {
            if (i < 5) {
                weekdayDays += occurrences[i];
            } else {
                weekendDays += occurrences[i];
            }
        }
        stats.weekdayDailyAvg = weekdayDays > 0 ? stats.weekdayTotalFen / weekdayDays : 0;
        stats.weekendDailyAvg = weekendDays > 0 ? stats.weekendTotalFen / weekendDays : 0;

        List<Map.Entry<String, Long>> entries = new ArrayList<>(dailyTotals.entrySet());
        Collections.sort(entries, (a, b) -> Long.compare(b.getValue(), a.getValue()));
        String[] labels = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        int peakCount = Math.min(3, entries.size());
        for (int i = 0; i < peakCount; i++) {
            Map.Entry<String, Long> e = entries.get(i);
            Calendar cal = parseDate(e.getKey());
            String label = cal == null ? "" : labels[weekdayIndex(cal)];
            stats.peaks.add(new CycleStats.PeakDay(e.getKey(), label, e.getValue()));
        }
        if (stats.weekdayDailyAvg > 0 && stats.weekendDailyAvg > 0) {
            long diff = (stats.weekendDailyAvg - stats.weekdayDailyAvg) * 100
                    / stats.weekdayDailyAvg;
            stats.summary = diff >= 0
                    ? "周末日均支出比工作日高 " + diff + "%。"
                    : "周末日均支出比工作日低 " + (-diff) + "%。";
        } else if (stats.weekendTotalFen == 0) {
            stats.summary = "统计区间内周末暂无支出记录。";
        } else {
            stats.summary = "统计区间内工作日暂无支出记录。";
        }
        stats.hasData = true;
        return stats;
    }

    /** 把真实预算按本月各分类实际支出占比分配到分类，用于初始化模拟预算 */
    public static Map<String, Long> initialCategoryBudgets(List<String> categoryNames,
                                                           List<RecordDao.CategorySum> sums,
                                                           long totalBudgetFen) {
        Map<String, Long> result = new LinkedHashMap<>();
        if (categoryNames == null || categoryNames.isEmpty()) {
            return result;
        }
        Map<String, Long> spent = new HashMap<>();
        long spentTotal = 0;
        if (sums != null) {
            for (RecordDao.CategorySum sum : sums) {
                spent.put(sum.categoryName, sum.amount);
                spentTotal += sum.amount;
            }
        }
        if (totalBudgetFen > 0) {
            long[] amounts = new long[categoryNames.size()];
            long allocated = 0;
            int remainderIndex = -1;
            long maxSpent = -1;
            for (int i = 0; i < categoryNames.size(); i++) {
                String name = categoryNames.get(i);
                Long value = spent.get(name);
                long valueSpent = value == null ? 0 : value;
                long amount;
                if (spentTotal > 0) {
                    // 先转 double 再乘，避免极大金额相乘溢出 long
                    amount = (long) ((double) totalBudgetFen * valueSpent / spentTotal);
                } else {
                    amount = totalBudgetFen / categoryNames.size();
                }
                amounts[i] = amount;
                allocated += amount;
                if (valueSpent > maxSpent) {
                    maxSpent = valueSpent;
                    remainderIndex = i;
                }
            }
            // 除法余数补给实际支出最高的分类，避免默认落到零消费分类
            long remainder = totalBudgetFen - allocated;
            if (remainder != 0) {
                if (remainderIndex < 0) {
                    remainderIndex = categoryNames.size() - 1;
                }
                amounts[remainderIndex] += remainder;
            }
            for (int i = 0; i < categoryNames.size(); i++) {
                result.put(categoryNames.get(i), amounts[i]);
            }
        } else {
            // 未设置真实预算时按本月实际支出初始化，模拟从当前状态出发
            for (String name : categoryNames) {
                Long value = spent.get(name);
                result.put(name, value == null ? 0 : value);
            }
        }
        return result;
    }

    /** 将按 fromDays 统计的金额折算到 toDays，用于月末天数不足时的同期对比 */
    public static long scaleToDays(long amount, int fromDays, int toDays) {
        if (fromDays <= 0 || toDays <= 0 || fromDays == toDays) {
            return amount;
        }
        return Math.round((double) amount * toDays / fromDays);
    }

    /** 按天数比例折算分类汇总，保持分类与排序不变 */
    public static List<RecordDao.CategorySum> scaleCategorySums(
            List<RecordDao.CategorySum> sums, int fromDays, int toDays) {
        if (sums == null || fromDays <= 0 || toDays <= 0 || fromDays == toDays) {
            return sums;
        }
        List<RecordDao.CategorySum> scaled = new ArrayList<>(sums.size());
        for (RecordDao.CategorySum sum : sums) {
            scaled.add(new RecordDao.CategorySum(sum.categoryId, sum.categoryName,
                    scaleToDays(sum.amount, fromDays, toDays)));
        }
        return scaled;
    }

    /** 预算模拟汇总，只在内存中计算，不写入预算表或记账表 */
    public static BudgetSimulation simulateBudget(Map<String, Long> categoryBudgets,
                                                   long actualExpenseFen,
                                                   ForecastResult forecast,
                                                   String topCategoryName) {
        BudgetSimulation sim = new BudgetSimulation();
        long total = 0;
        if (categoryBudgets != null) {
            for (Long value : categoryBudgets.values()) {
                if (value != null && value > 0) {
                    total += value;
                }
            }
        }
        sim.simulatedBudgetFen = total;
        sim.actualExpenseFen = actualExpenseFen;
        sim.remainingFen = total - actualExpenseFen;
        sim.forecastFen = forecast != null && forecast.available
                ? forecast.predictedFen : actualExpenseFen;
        sim.projectedOverFen = Math.max(0, sim.forecastFen - total);
        if (total <= 0) {
            sim.advice = "请为分类设置模拟预算，系统会实时计算剩余额度与预计超支。";
        } else if (sim.remainingFen < 0) {
            sim.advice = "模拟预算已低于本月已消费 ¥" + MoneyUtil.fenToYuan(-sim.remainingFen)
                    + "，建议上调必要分类预算或压缩非必要支出。";
        } else if (sim.projectedOverFen > 0) {
            sim.advice = "按当前节奏预计月底超出模拟预算 ¥"
                    + MoneyUtil.fenToYuan(sim.projectedOverFen)
                    + (topCategoryName != null ? "，可优先压缩「" + topCategoryName + "」支出。" : "。");
        } else {
            sim.advice = "模拟预算可覆盖预计月底支出，预计结余 ¥"
                    + MoneyUtil.fenToYuan(Math.max(0, total - sim.forecastFen)) + "。";
        }
        return sim;
    }

    private static String categoryName(Record r) {
        return r.getCategoryName() == null || r.getCategoryName().isEmpty()
                ? "未知" : r.getCategoryName();
    }

    private static double mean(List<Long> values) {
        if (values == null || values.isEmpty()) {
            return 0;
        }
        double sum = 0;
        for (long value : values) {
            sum += value;
        }
        return sum / values.size();
    }

    private static double stdDev(List<Long> values, double mean) {
        if (values == null || values.isEmpty()) {
            return 0;
        }
        double sum = 0;
        for (long value : values) {
            double diff = value - mean;
            sum += diff * diff;
        }
        return Math.sqrt(sum / values.size());
    }

    private static double median(List<Long> values) {
        if (values == null || values.isEmpty()) {
            return 0;
        }
        List<Long> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int size = sorted.size();
        if (size % 2 == 1) {
            return sorted.get(size / 2);
        }
        return (sorted.get(size / 2 - 1) + sorted.get(size / 2)) / 2.0;
    }

    private static double mad(List<Long> values, double median) {
        if (values == null || values.isEmpty()) {
            return 0;
        }
        List<Long> deviations = new ArrayList<>(values.size());
        for (long value : values) {
            deviations.add(Math.round(Math.abs(value - median)));
        }
        return median(deviations);
    }

    private static Calendar parseDate(String date) {
        if (date == null) {
            return null;
        }
        try {
            Calendar cal = Calendar.getInstance();
            cal.setTime(new SimpleDateFormat(DateUtil.DATE_PATTERN, Locale.CHINA).parse(date));
            return cal;
        } catch (ParseException e) {
            return null;
        }
    }

    /** Calendar 的星期（周日=1）转为 0=周一 ... 6=周日 */
    private static int weekdayIndex(Calendar cal) {
        return (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7;
    }

    /** long 百分比按 int 范围钳制，避免基数极小时强转溢出为负数导致漏报 */
    private static int clampPercent(long value) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, value));
    }

    private static boolean isWeekend(String date) {
        if (date == null || date.isEmpty()) {
            return false;
        }
        try {
            Calendar cal = Calendar.getInstance();
            cal.setTime(new SimpleDateFormat(DateUtil.DATE_PATTERN, Locale.CHINA).parse(date));
            int dow = cal.get(Calendar.DAY_OF_WEEK);
            return dow == Calendar.SATURDAY || dow == Calendar.SUNDAY;
        } catch (ParseException e) {
            return false;
        }
    }

    private static int countWeekendDays(String month, int days) {
        if (month == null || month.isEmpty() || days <= 0) {
            return 0;
        }
        Calendar cal = Calendar.getInstance();
        try {
            cal.setTime(new SimpleDateFormat(DateUtil.MONTH_PATTERN, Locale.CHINA).parse(month));
        } catch (ParseException e) {
            return 0;
        }
        int count = 0;
        cal.set(Calendar.DAY_OF_MONTH, 1);
        for (int i = 0; i < days; i++) {
            int dow = cal.get(Calendar.DAY_OF_WEEK);
            if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) {
                count++;
            }
            cal.add(Calendar.DAY_OF_MONTH, 1);
        }
        return count;
    }
}
