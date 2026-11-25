package com.fuwuhyx.campusledger.view;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.analysis.AnalysisEngine;
import com.fuwuhyx.campusledger.analysis.AnomalyItem;
import com.fuwuhyx.campusledger.analysis.ConsumptionInsight;
import com.fuwuhyx.campusledger.analysis.CycleStats;
import com.fuwuhyx.campusledger.analysis.ForecastResult;
import com.fuwuhyx.campusledger.analysis.MonthlyReport;
import com.fuwuhyx.campusledger.analysis.RiskWarning;
import com.fuwuhyx.campusledger.analysis.SavingSuggestion;
import com.fuwuhyx.campusledger.util.MoneyUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** 智能分析页的卡片渲染：只负责把分析结果写进指定视图，不持有页面状态。 */
public final class AnalysisCardRenderer {

    /** 异常与风险卡片最多展示条数，其余折叠成一行提示，避免一次堆十几条 */
    private static final int MAX_VISIBLE_ITEMS = 3;

    /** 建议行的跳转交由页面处理，渲染器只负责点击回调 */
    public interface SuggestionActionListener {
        void onSuggestionAction(SavingSuggestion suggestion, Map<String, Long> categoryIds);
    }

    private final Context mContext;

    public AnalysisCardRenderer(Context context) {
        mContext = context;
    }

    public void renderHealth(TextView tvStatus, TextView tvSummary, ConsumptionInsight insight,
                             List<RiskWarning> risks, ForecastResult forecast, boolean hasAnomaly) {
        int maxLevel = RiskWarning.LEVEL_INFO;
        for (RiskWarning risk : risks) {
            maxLevel = Math.max(maxLevel, risk.level);
        }
        int colorRes;
        String status;
        if (!insight.hasData) {
            colorRes = R.color.cl_text_secondary;
            status = "暂无数据";
        } else if (maxLevel >= RiskWarning.LEVEL_DANGER) {
            colorRes = R.color.cl_error_text;
            status = "超预算";
        } else if (maxLevel >= RiskWarning.LEVEL_WARN || hasAnomaly) {
            colorRes = R.color.cl_warning_text;
            status = "有提醒";
        } else {
            colorRes = R.color.cl_primary_text;
            status = "消费健康";
        }
        tvStatus.setText(status);
        tvStatus.setTextColor(ContextCompat.getColor(mContext, colorRes));

        if (insight.hasData) {
            String summary = "本月共 " + insight.expenseCount + " 笔消费，累计支出 ¥"
                    + MoneyUtil.fenToYuan(insight.totalExpense) + "，日均支出约 ¥"
                    + MoneyUtil.fenToYuan(insight.dailyAvg) + "。";
            if (forecast != null && forecast.available) {
                summary += "按当前节奏预计月底支出 ¥"
                        + MoneyUtil.fenToYuan(forecast.predictedFen) + "。";
            }
            tvSummary.setText(summary);
        } else {
            tvSummary.setText("本月暂无消费记录，记一笔后即可生成消费分析。");
        }
    }

    public void renderAnomalies(LinearLayout container, TextView tvCount, TextView tvHint,
                                List<AnomalyItem> anomalies, int historyCount) {
        container.removeAllViews();
        tvCount.setText(anomalies.isEmpty() ? "暂无" : "共 " + anomalies.size() + " 条");
        boolean historyEnough = historyCount >= AnalysisEngine.ANOMALY_MIN_HISTORY_RECORDS;
        boolean anyInsufficient = false;
        for (AnomalyItem item : anomalies) {
            if (item.historyInsufficient) {
                anyInsufficient = true;
                break;
            }
        }
        if (anomalies.isEmpty()) {
            addLine(container, "暂未发现明显异常消费。", R.color.cl_text_primary, true);
            tvHint.setText(historyEnough
                    ? "已按本人近三个月消费基线检测，继续记账可让识别更准确。"
                    : "历史消费记录不足 " + AnalysisEngine.ANOMALY_MIN_HISTORY_RECORDS
                    + " 笔，暂用默认规则判断，结果仅供参考。");
            return;
        }
        List<AnomalyItem> sorted = new ArrayList<>(anomalies);
        sorted.sort((a, b) -> Integer.compare(b.level, a.level));
        int visible = Math.min(MAX_VISIBLE_ITEMS, sorted.size());
        for (int i = 0; i < visible; i++) {
            AnomalyItem item = sorted.get(i);
            int colorRes;
            if (item.level >= RiskWarning.LEVEL_DANGER) {
                colorRes = R.color.cl_error_text;
            } else if (item.level >= RiskWarning.LEVEL_WARN) {
                colorRes = R.color.cl_warning_text;
            } else {
                colorRes = R.color.cl_primary_text;
            }
            LinearLayout row = new LinearLayout(mContext);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(6), 0, dp(6));

            LinearLayout header = new LinearLayout(mContext);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView tvTitle = new TextView(mContext);
            tvTitle.setText(item.title);
            tvTitle.setTextColor(ContextCompat.getColor(mContext, colorRes));
            tvTitle.setTextSize(13);
            tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
            header.addView(tvTitle, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView tvAmount = new TextView(mContext);
            tvAmount.setText("¥" + MoneyUtil.fenToYuan(item.amountFen));
            tvAmount.setTextColor(ContextCompat.getColor(mContext, colorRes));
            tvAmount.setTextSize(14);
            tvAmount.setTypeface(Typeface.DEFAULT_BOLD);
            header.addView(tvAmount, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(header);

            addTextTo(row, "历史参考：" + item.reference, R.color.cl_text_secondary, 12);
            addTextTo(row, "异常原因：" + item.reason, R.color.cl_text_secondary, 12);
            addTextTo(row, "建议：" + item.advice, R.color.cl_text_primary, 12);
            if (item.historyInsufficient) {
                addTextTo(row, "注：历史数据不足，本条按默认规则判断。",
                        R.color.cl_warning_text, 11);
            }
            container.addView(row);
        }
        if (sorted.size() > visible) {
            addLine(container, "另有 " + (sorted.size() - visible)
                    + " 条异常未展开，请优先处理上述问题。", R.color.cl_text_secondary, false);
        }
        tvHint.setText(historyEnough && !anyInsufficient
                ? "基线来自本人近三个月同分类消费记录，同一问题只提醒一次。"
                : anyInsufficient
                ? "部分分类历史样本不足，相关提醒按默认规则判断，结果仅供参考。"
                : "历史消费记录不足 " + AnalysisEngine.ANOMALY_MIN_HISTORY_RECORDS
                + " 笔，部分提醒按默认规则判断，结果仅供参考。");
    }

    public void renderForecast(TextView actual, TextView predicted, TextView remaining,
                               TextView over, TextView reliability, TextView explain,
                               ForecastResult forecast) {
        actual.setText("¥" + MoneyUtil.fenToYuan(forecast.actualFen));
        if (!forecast.available) {
            predicted.setText("--");
            remaining.setText("--");
            over.setText("仅支持当前月份预测");
            over.setTextColor(ContextCompat.getColor(mContext, R.color.cl_text_secondary));
            reliability.setText("");
            explain.setText(forecast.explanation);
            return;
        }
        predicted.setText("¥" + MoneyUtil.fenToYuan(forecast.predictedFen));
        predicted.setTextColor(ContextCompat.getColor(mContext,
                forecast.projectedOverspendFen > 0
                        ? R.color.cl_warning_text : R.color.cl_primary_text));

        if (forecast.budgetFen > 0) {
            if (forecast.remainingBudgetFen >= 0) {
                remaining.setText("¥" + MoneyUtil.fenToYuan(forecast.remainingBudgetFen));
                remaining.setTextColor(ContextCompat.getColor(mContext, R.color.cl_text_primary));
            } else {
                remaining.setText("-¥"
                        + MoneyUtil.fenToYuan(-forecast.remainingBudgetFen));
                remaining.setTextColor(ContextCompat.getColor(mContext, R.color.cl_error_text));
            }
            if (forecast.projectedOverspendFen > 0) {
                over.setText("预计超支 ¥"
                        + MoneyUtil.fenToYuan(forecast.projectedOverspendFen) + "，建议控制后续支出。");
                over.setTextColor(ContextCompat.getColor(mContext, R.color.cl_error_text));
            } else {
                over.setText("预计不超预算，月底可结余 ¥"
                        + MoneyUtil.fenToYuan(forecast.budgetFen - forecast.predictedFen) + "。");
                over.setTextColor(ContextCompat.getColor(mContext, R.color.cl_income));
            }
        } else {
            remaining.setText("未设置");
            remaining.setTextColor(ContextCompat.getColor(mContext, R.color.cl_text_secondary));
            over.setText("本月未设置预算，无法对比超支情况。");
            over.setTextColor(ContextCompat.getColor(mContext, R.color.cl_text_secondary));
        }
        reliability.setText("预测可靠性：" + forecast.reliabilityText
                + " · 已过 " + forecast.daysElapsed + " 天，剩余 " + forecast.remainingDays + " 天");
        reliability.setTextColor(ContextCompat.getColor(mContext,
                forecast.reliability == ForecastResult.RELIABILITY_LOW
                        ? R.color.cl_warning_text : R.color.cl_text_secondary));
        explain.setText(forecast.explanation);
    }

    public void renderCycle(BarChartView chart, LinearLayout peaks, TextView summary,
                            TextView weekday, TextView weekend, TextView hint, CycleStats cycle) {
        peaks.removeAllViews();
        if (!cycle.hasData) {
            chart.setSingleSeries(null, null, "日均消费", "暂无周期数据");
            summary.setText("数据不足，暂不生成周期结论。");
            weekday.setText("工作日日均 --");
            weekend.setText("周末日均 --");
            hint.setText(cycle.insufficientHint);
            return;
        }
        String[] labels = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        List<Long> values = new ArrayList<>();
        for (long value : cycle.weekdayAvg) {
            values.add(value);
        }
        chart.setSingleSeries(Arrays.asList(labels), values, "日均消费", "暂无周期数据");
        summary.setText(cycle.summary);
        weekday.setText("工作日日均 ¥" + MoneyUtil.fenToYuan(cycle.weekdayDailyAvg));
        weekend.setText("周末日均 ¥" + MoneyUtil.fenToYuan(cycle.weekendDailyAvg));

        if (cycle.peaks.isEmpty()) {
            addLine(peaks, "暂无明显消费高峰日期。", R.color.cl_text_secondary, false);
        } else {
            StringBuilder sb = new StringBuilder("消费高峰：");
            for (int i = 0; i < cycle.peaks.size(); i++) {
                CycleStats.PeakDay peak = cycle.peaks.get(i);
                if (i > 0) {
                    sb.append("、");
                }
                sb.append(peak.date).append("（").append(peak.weekdayLabel).append("）¥")
                        .append(MoneyUtil.fenToYuan(peak.amountFen));
            }
            addLine(peaks, sb.toString(), R.color.cl_text_primary, false);
        }
        hint.setText("统计区间：" + cycle.periodText + "，共 "
                + cycle.expenseCount + " 笔支出记录。");
    }

    public void renderHabits(LinearLayout container, ConsumptionInsight insight) {
        container.removeAllViews();
        if (!insight.hasData) {
            addLine(container, "本月暂无消费记录，无法进行习惯分析。",
                    R.color.cl_text_secondary, false);
            return;
        }
        addLine(container, "收入 ¥" + MoneyUtil.fenToYuan(insight.totalIncome)
                + "（" + insight.incomeCount + " 笔）。", R.color.cl_income, false);
        addLine(container, "单笔平均消费 ¥" + MoneyUtil.fenToYuan(insight.avgPerExpense)
                + "，最大单笔 ¥" + MoneyUtil.fenToYuan(insight.maxExpense)
                + "（" + (insight.maxExpenseCategory == null ? "未知"
                : insight.maxExpenseCategory) + "，"
                + (insight.maxExpenseDate == null ? "日期未知"
                : insight.maxExpenseDate) + "）。",
                R.color.cl_text_primary, false);
        if (insight.topAmountCategory != null) {
            addLine(container, "消费金额最高的分类：「" + insight.topAmountCategory + "」，¥"
                    + MoneyUtil.fenToYuan(insight.topAmount) + "，占总支出 "
                    + insight.topAmountPercent + "%。", R.color.cl_text_primary, false);
        }
        if (insight.topCountCategory != null) {
            addLine(container, "消费次数最多的分类：「" + insight.topCountCategory + "」，共 "
                    + insight.topCount + " 笔。", R.color.cl_text_primary, false);
        }
        if (insight.expenseChangePercent == null) {
            addLine(container, "与上月对比：上月无消费数据，暂无法计算变化（首次记录）。",
                    R.color.cl_text_secondary, false);
        } else if (insight.expenseChangePercent >= 0) {
            addLine(container, "与上月对比：支出增加 " + insight.expenseChangePercent + "%。",
                    insight.expenseChangePercent > 0
                            ? R.color.cl_warning_text : R.color.cl_text_primary,
                    false);
        } else {
            addLine(container, "与上月对比：支出减少 " + (-insight.expenseChangePercent) + "%。",
                    R.color.cl_income, false);
        }
        addLine(container, "工作日消费 ¥" + MoneyUtil.fenToYuan(insight.weekdayExpense)
                + "（" + insight.weekdayCount + " 笔，日均 ¥"
                + MoneyUtil.fenToYuan(insight.weekdayDailyAvg) + "）；周末消费 ¥"
                + MoneyUtil.fenToYuan(insight.weekendExpense) + "（" + insight.weekendCount
                + " 笔，日均 ¥" + MoneyUtil.fenToYuan(insight.weekendDailyAvg) + "）。",
                R.color.cl_text_primary, false);
    }

    public void renderRisks(LinearLayout container, List<RiskWarning> risks) {
        container.removeAllViews();
        List<RiskWarning> sorted = new ArrayList<>(risks);
        sorted.sort((a, b) -> Integer.compare(b.level, a.level));
        int visible = Math.min(MAX_VISIBLE_ITEMS, sorted.size());
        for (int i = 0; i < visible; i++) {
            RiskWarning risk = sorted.get(i);
            LinearLayout row = new LinearLayout(mContext);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));

            int colorRes;
            if (risk.level == RiskWarning.LEVEL_DANGER) {
                colorRes = R.color.cl_error_text;
            } else if (risk.level == RiskWarning.LEVEL_WARN) {
                colorRes = R.color.cl_warning_text;
            } else {
                colorRes = R.color.cl_primary_text;
            }
            TextView tvTitle = new TextView(mContext);
            tvTitle.setText(risk.title);
            tvTitle.setTextColor(ContextCompat.getColor(mContext, colorRes));
            tvTitle.setTextSize(13);
            tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(tvTitle, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView tvMessage = new TextView(mContext);
            tvMessage.setText(risk.message);
            tvMessage.setTextColor(ContextCompat.getColor(mContext, R.color.cl_text_secondary));
            tvMessage.setTextSize(12);
            row.addView(tvMessage, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            container.addView(row);
        }
        if (sorted.size() > visible) {
            addLine(container, "另有 " + (sorted.size() - visible) + " 条提示未展开。",
                    R.color.cl_text_secondary, false);
        }
    }

    /** 正向指标：连续记账天数、本月打卡天数、结余率 */
    public void renderPositive(LinearLayout container, MonthlyReport report, int streak,
                               int monthActiveDays) {
        container.removeAllViews();
        long income = report.income;
        long expense = report.expense;
        String rateText = "—";
        int rateColor = R.color.cl_text_secondary;
        if (income > 0) {
            long rate = Math.round((income - expense) * 100.0 / income);
            rateText = rate + "%";
            rateColor = rate >= 0 ? R.color.cl_income : R.color.cl_error_text;
        }
        addReportRow(container, "连续记账", streak + " 天", R.color.cl_income);
        addReportRow(container, "本月记账天数", monthActiveDays + " 天", R.color.cl_text_primary);
        addReportRow(container, "本月结余率", rateText, rateColor);
    }

    /** 近六个月支出趋势与环比说明 */
    public void renderTrend(BarChartView chart, TextView hint, List<String> labels,
                            List<Long> values) {
        chart.setSingleSeries(labels, values, "月支出", "还没有足够的数据绘制趋势");
        int size = values.size();
        if (size < 2) {
            hint.setText("积累两个月以上数据后可以看到环比变化。");
            return;
        }
        long current = values.get(size - 1);
        long previous = values.get(size - 2);
        if (previous <= 0) {
            hint.setText(current > 0
                    ? "上一周期没有支出记录，本月为新的起点。" : "近周期均无支出记录。");
            return;
        }
        long delta = Math.round((current - previous) * 100.0 / previous);
        String trendWord = delta > 0 ? "上升 " + delta + "%"
                : (delta < 0 ? "下降 " + (-delta) + "%" : "基本持平");
        hint.setText("较上月" + trendWord + "，上月支出 ¥"
                + MoneyUtil.fenToYuan(previous) + "。");
    }

    /** 建议行支持跳转：分类记录 / 本月记录 / 预算管理 */
    public void renderSuggestions(LinearLayout container, List<SavingSuggestion> suggestions,
                                  Map<String, Long> categoryIds,
                                  SuggestionActionListener listener) {
        container.removeAllViews();
        int pad = dp(8);
        for (SavingSuggestion suggestion : suggestions) {
            LinearLayout row = new LinearLayout(mContext);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            TextView text = new TextView(mContext);
            text.setText("· " + suggestion.text);
            text.setTextColor(ContextCompat.getColor(mContext, R.color.cl_text_primary));
            text.setTextSize(13);
            row.addView(text, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (suggestion.actionType != SavingSuggestion.ACTION_NONE) {
                TextView action = new TextView(mContext);
                action.setText(suggestion.actionText);
                action.setTextColor(ContextCompat.getColor(mContext, R.color.cl_income));
                action.setTextSize(13);
                action.setPadding(pad, 0, 0, 0);
                action.setOnClickListener(v -> listener.onSuggestionAction(suggestion, categoryIds));
                row.addView(action);
            }
            container.addView(row);
        }
    }

    public void renderReport(LinearLayout container, TextView tvMonth, TextView tvSummary,
                             MonthlyReport report) {
        tvMonth.setText(report.month + " 月度消费报告");
        container.removeAllViews();
        addReportRow(container, "本月总收入", "¥" + MoneyUtil.fenToYuan(report.income),
                R.color.cl_income);
        addReportRow(container, "本月总支出", "¥" + MoneyUtil.fenToYuan(report.expense),
                R.color.cl_error_text);
        String sign = report.balance < 0 ? "-¥" : "¥";
        addReportRow(container, "本月收支结余",
                sign + MoneyUtil.fenToYuan(Math.abs(report.balance)), R.color.cl_primary_text);
        addReportRow(container, "本月消费次数", report.count + " 笔", R.color.cl_text_primary);
        addReportRow(container, "消费最高分类", report.topCategoryText, R.color.cl_text_primary);
        addReportRow(container, "与上月对比", report.compareText, R.color.cl_text_primary);
        addReportRow(container, "预算执行情况", report.budgetText, R.color.cl_text_primary);
        addReportRow(container, "日均支出", report.dailyAvgText, R.color.cl_text_primary);
        addLine(container, "分类消费结构：" + report.categoryStructure,
                R.color.cl_text_primary, false);
        tvSummary.setText("总结：" + report.summary);
    }

    private void addReportRow(LinearLayout container, String label, String value, int colorRes) {
        LinearLayout row = new LinearLayout(mContext);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(6));

        TextView tvLabel = new TextView(mContext);
        tvLabel.setText(label);
        tvLabel.setTextColor(ContextCompat.getColor(mContext, R.color.cl_text_secondary));
        tvLabel.setTextSize(13);
        row.addView(tvLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvValue = new TextView(mContext);
        tvValue.setText(value);
        tvValue.setTextColor(ContextCompat.getColor(mContext, colorRes));
        tvValue.setTextSize(13);
        tvValue.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(tvValue, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        container.addView(row);
    }

    private void addTextTo(LinearLayout container, String text, int colorRes, int sizeSp) {
        TextView tv = new TextView(mContext);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(mContext, colorRes));
        tv.setTextSize(sizeSp);
        tv.setPadding(0, dp(2), 0, 0);
        container.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addLine(LinearLayout container, String text, int colorRes, boolean bold) {
        TextView tv = new TextView(mContext);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(mContext, colorRes));
        tv.setTextSize(13);
        if (bold) {
            tv.setTypeface(Typeface.DEFAULT_BOLD);
        }
        tv.setPadding(0, dp(4), 0, dp(4));
        container.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private int dp(int v) {
        return (int) (v * mContext.getResources().getDisplayMetrics().density);
    }
}
