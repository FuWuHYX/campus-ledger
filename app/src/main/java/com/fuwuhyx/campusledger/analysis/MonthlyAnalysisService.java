package com.fuwuhyx.campusledger.analysis;

import com.fuwuhyx.campusledger.db.BudgetDao;
import com.fuwuhyx.campusledger.db.RecordDao;
import com.fuwuhyx.campusledger.model.MonthlyBudget;
import com.fuwuhyx.campusledger.model.Record;
import com.fuwuhyx.campusledger.util.DateUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 月度分析编排：统一统计页与分析页的取数口径和规则调用顺序。
 *
 * <p>只负责查询与规则计算，不接触 UI；同一份数据得到的结果完全一致，
 * 避免两个页面各自拼装分析流程导致口径漂移。</p>
 */
public final class MonthlyAnalysisService {

    private MonthlyAnalysisService() {
    }

    /**
     * 一次月度分析所需的全部结果。页面按需取用，不再重复查询与计算。
     */
    public static final class Snapshot {
        public final String month;
        public final int daysElapsed;
        public final int daysInMonth;
        public final List<Record> records;
        public final List<RecordDao.CategorySum> categorySums;
        public final List<RecordDao.CategorySum> compareCategorySums;
        public final long compareExpense;
        public final List<Record> historyRecords;
        public final List<RecordDao.CategorySum> historyCategorySums;
        public final int historyDays;
        public final int historyCount;
        public final long historyExpense;
        public final MonthlyBudget budget;
        public final ConsumptionInsight insight;
        public final List<AnomalyItem> anomalies;
        /** 原始风险列表，统计页没有异常卡片，直接展示完整提醒 */
        public final List<RiskWarning> risks;
        /** 已去掉异常卡片覆盖项的风险列表，分析页使用 */
        public final List<RiskWarning> dedupedRisks;
        public final List<SavingSuggestion> suggestions;
        public final MonthlyReport report;
        public final ForecastResult forecast;

        private Snapshot(String month, int daysElapsed, int daysInMonth, List<Record> records,
                         List<RecordDao.CategorySum> categorySums,
                         List<RecordDao.CategorySum> compareCategorySums, long compareExpense,
                         List<Record> historyRecords,
                         List<RecordDao.CategorySum> historyCategorySums,
                         int historyDays, int historyCount, long historyExpense,
                         MonthlyBudget budget, ConsumptionInsight insight,
                         List<AnomalyItem> anomalies, List<RiskWarning> risks,
                         List<RiskWarning> dedupedRisks, List<SavingSuggestion> suggestions,
                         MonthlyReport report, ForecastResult forecast) {
            this.month = month;
            this.daysElapsed = daysElapsed;
            this.daysInMonth = daysInMonth;
            this.records = records;
            this.categorySums = categorySums;
            this.compareCategorySums = compareCategorySums;
            this.compareExpense = compareExpense;
            this.historyRecords = historyRecords;
            this.historyCategorySums = historyCategorySums;
            this.historyDays = historyDays;
            this.historyCount = historyCount;
            this.historyExpense = historyExpense;
            this.budget = budget;
            this.insight = insight;
            this.anomalies = anomalies;
            this.risks = risks;
            this.dedupedRisks = dedupedRisks;
            this.suggestions = suggestions;
            this.report = report;
            this.forecast = forecast;
        }
    }

    /**
     * 查询数据库并生成月度分析快照。耗时操作，调用方应放在后台线程。
     */
    public static Snapshot load(RecordDao recordDao, BudgetDao budgetDao,
                                long userId, String month) {
        List<Record> records = recordDao.listByMonth(userId, month);

        String prevMonth = DateUtil.lastMonth(month);
        int prevDays = Math.min(DateUtil.daysElapsed(month), DateUtil.daysInMonth(prevMonth));
        String prevStart = DateUtil.firstDayOfMonth(prevMonth);
        String prevEnd = prevMonth + String.format(Locale.US, "-%02d", prevDays);
        List<Record> prevRecords = recordDao.listByDateRange(userId, prevStart, prevEnd);

        String historyStartMonth = DateUtil.lastMonth(
                DateUtil.lastMonth(DateUtil.lastMonth(month)));
        String historyStart = DateUtil.firstDayOfMonth(historyStartMonth);
        String historyEnd = DateUtil.lastDayOfMonth(prevMonth);
        List<Record> history = recordDao.listByDateRange(userId, historyStart, historyEnd);

        MonthlyBudget budget = budgetDao.getBudget(userId, month);
        return build(month, records, prevRecords, history, budget,
                DateUtil.currentMonth().equals(month));
    }

    /**
     * 纯计算入口：不访问数据库，便于单元测试与复用。
     */
    public static Snapshot build(String month, List<Record> records,
                                 List<Record> prevRecords, List<Record> history,
                                 MonthlyBudget budget, boolean currentMonth) {
        int daysInMonth = DateUtil.daysInMonth(month);
        int daysElapsed = DateUtil.daysElapsed(month);

        List<RecordDao.CategorySum> sums =
                RecordDao.sumByCategory(records, Record.TYPE_EXPENSE);
        List<RecordDao.CategorySum> prevSums =
                RecordDao.sumByCategory(prevRecords, Record.TYPE_EXPENSE);
        long prevExpense = RecordDao.sumByType(prevRecords, Record.TYPE_EXPENSE);
        int prevMonthDays = DateUtil.daysInMonth(DateUtil.lastMonth(month));

        // 仅当前月未结束时做天数折算；历史月按完整月份自然对比
        List<RecordDao.CategorySum> compareSums = prevSums;
        long compareExpense = prevExpense;
        if (daysElapsed < daysInMonth && daysElapsed > prevMonthDays) {
            compareSums = AnalysisEngine.scaleCategorySums(prevSums, prevMonthDays, daysElapsed);
            compareExpense = AnalysisEngine.scaleToDays(prevExpense, prevMonthDays, daysElapsed);
        }

        List<RecordDao.CategorySum> historySums =
                RecordDao.sumByCategory(history, Record.TYPE_EXPENSE);
        String historyEnd = DateUtil.lastDayOfMonth(DateUtil.lastMonth(month));
        int historyDays = 0;
        int historyCount = 0;
        long historyExpense = 0;
        String firstHistoryDate = null;
        for (Record record : history) {
            if (record.getType() != Record.TYPE_EXPENSE) {
                continue;
            }
            historyExpense += record.getAmount();
            historyCount++;
            String date = record.getRecordDate();
            if (date != null && (firstHistoryDate == null || date.compareTo(firstHistoryDate) < 0)) {
                firstHistoryDate = date;
            }
        }
        if (firstHistoryDate != null) {
            historyDays = DateUtil.daysBetweenInclusive(firstHistoryDate, historyEnd);
        }

        Long prev = compareExpense > 0 ? compareExpense : null;
        ConsumptionInsight insight = AnalysisEngine.analyze(
                records, sums, compareSums, historySums, month, daysElapsed, prev);
        List<AnomalyItem> anomalies = AnalysisEngine.detectAnomalies(
                history, records, historyDays, daysElapsed, daysInMonth);
        List<RiskWarning> risks = AnalysisEngine.detectRisks(insight, budget);
        List<RiskWarning> dedupedRisks = removeDuplicateRisks(risks, anomalies);
        List<SavingSuggestion> suggestions = AnalysisEngine.buildSuggestions(insight, budget);
        MonthlyReport report =
                AnalysisEngine.buildReport(insight, budget, dedupedRisks, suggestions);
        ForecastResult forecast = AnalysisEngine.forecastMonthEnd(month, insight.totalExpense,
                daysElapsed, daysInMonth, currentMonth,
                historyExpense, historyDays, historyCount,
                insight.weekdayDailyAvg, insight.weekendDailyAvg, budget);

        return new Snapshot(month, daysElapsed, daysInMonth, records, sums,
                compareSums, compareExpense, history, historySums,
                historyDays, historyCount, historyExpense,
                budget, insight, anomalies, risks, dedupedRisks, suggestions, report, forecast);
    }

    /** 异常卡片已覆盖的单笔大额、单日集中与分类突增，不再在风险列表重复展示 */
    public static List<RiskWarning> removeDuplicateRisks(List<RiskWarning> risks,
                                                         List<AnomalyItem> anomalies) {
        boolean hasSingle = false;
        boolean hasDaily = false;
        Set<String> categoryAnomalies = new HashSet<>();
        for (AnomalyItem item : anomalies) {
            if ("单笔大额消费".equals(item.title)) {
                hasSingle = true;
            } else if ("单日集中消费".equals(item.title)) {
                hasDaily = true;
            } else if ("分类支出突增".equals(item.title)) {
                String name = quotedName(item.reference);
                if (name != null) {
                    categoryAnomalies.add(name);
                }
            }
        }
        List<RiskWarning> result = new ArrayList<>();
        for (RiskWarning risk : risks) {
            if (hasSingle && "单笔消费提醒".equals(risk.title)) {
                continue;
            }
            if (hasDaily && "单日集中消费提醒".equals(risk.title)) {
                continue;
            }
            if ("分类增长提醒".equals(risk.title)
                    && containsAnyQuoted(risk.message, categoryAnomalies)) {
                continue;
            }
            result.add(risk);
        }
        return result;
    }

    /** 提取「分类名」，用于按分类精确去重 */
    private static String quotedName(String text) {
        if (text == null) {
            return null;
        }
        int start = text.indexOf('「');
        int end = text.indexOf('」', start + 1);
        if (start < 0 || end <= start) {
            return null;
        }
        return text.substring(start + 1, end);
    }

    private static boolean containsAnyQuoted(String text, Set<String> names) {
        if (text == null || names.isEmpty()) {
            return false;
        }
        for (String name : names) {
            if (text.contains("「" + name + "」")) {
                return true;
            }
        }
        return false;
    }
}
