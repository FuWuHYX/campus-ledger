package com.fuwuhyx.campusledger.activity;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.analysis.AnalysisEngine;
import com.fuwuhyx.campusledger.analysis.ConsumptionInsight;
import com.fuwuhyx.campusledger.analysis.CycleStats;
import com.fuwuhyx.campusledger.analysis.MonthlyAnalysisService;
import com.fuwuhyx.campusledger.analysis.RiskWarning;
import com.fuwuhyx.campusledger.analysis.SavingSuggestion;
import com.fuwuhyx.campusledger.db.BudgetDao;
import com.fuwuhyx.campusledger.db.DbHelper;
import com.fuwuhyx.campusledger.db.RecordDao;
import com.fuwuhyx.campusledger.model.Record;
import com.fuwuhyx.campusledger.util.BottomNavHelper;
import com.fuwuhyx.campusledger.util.DateUtil;
import com.fuwuhyx.campusledger.util.MoneyUtil;
import com.fuwuhyx.campusledger.util.SessionManager;
import com.fuwuhyx.campusledger.view.BarChartView;
import com.fuwuhyx.campusledger.view.MonthHeatmapView;
import com.fuwuhyx.campusledger.view.PieChartView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class StatisticsActivity extends AppCompatActivity {

    private static final int[] PALETTE = {
            R.color.cl_chart_1, R.color.cl_chart_2, R.color.cl_chart_3, R.color.cl_chart_4,
            R.color.cl_chart_5, R.color.cl_chart_6, R.color.cl_chart_7, R.color.cl_chart_8
    };

    private TextView mTvMonth;
    private TextView mTvExpense;
    private TextView mTvIncome;
    private TextView mTvBalance;
    private TextView mTvExtra;
    private LinearLayout mLlLegend;
    private LinearLayout mLlRank;
    private LinearLayout mLlPaymentStats;
    private TextView mTvPaymentSummary;
    private PieChartView mPieChart;
    private BarChartView mBarChart;
    private BarChartView mDailyChart;
    private MonthHeatmapView mHeatmap;
    private TextView mTvHeatmapSummary;
    private TextView mTvDailyPeak;
    private TextView mTvDailyTotal;
    private TextView mTvWeekdayWeekend;
    private TextView mTvDailyHint;
    private LinearLayout mLlInsightContent;
    private LinearLayout mLlInsightEmpty;
    private LinearLayout mLlInsightHabits;
    private LinearLayout mLlInsightRisks;
    private LinearLayout mLlInsightSuggestions;
    private TextView mTvInsightHealth;
    private TextView mBtnMonthNext;

    private static final String KEY_MONTH = "month";
    private static final int MAX_INSIGHT_ITEMS = 4;

    private RecordDao mRecordDao;
    private BudgetDao mBudgetDao;
    private SessionManager mSession;
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private int mRefreshToken;
    private final List<RecordDao.CategorySum> mPieSums = new ArrayList<>();
    private List<Record> mMonthRecords = new ArrayList<>();

    private String mMonth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mSession = new SessionManager(this);
        if (!mSession.isLoggedIn()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_statistics);
        BottomNavHelper.bind(this, R.id.nav_statistics);

        DbHelper helper = DbHelper.getInstance(this);
        mRecordDao = new RecordDao(helper);
        mBudgetDao = new BudgetDao(helper);

        mTvMonth = findViewById(R.id.tv_month);
        mTvExpense = findViewById(R.id.tv_stat_expense);
        mTvIncome = findViewById(R.id.tv_stat_income);
        mTvBalance = findViewById(R.id.tv_stat_balance);
        mTvExtra = findViewById(R.id.tv_stat_extra);
        mLlLegend = findViewById(R.id.ll_pie_legend);
        mLlRank = findViewById(R.id.ll_rank);
        mLlPaymentStats = findViewById(R.id.ll_payment_stats);
        mTvPaymentSummary = findViewById(R.id.tv_payment_summary);
        mPieChart = findViewById(R.id.pie_chart);
        mPieChart.setOnSliceClickListener(index -> {
            if (index >= 0 && index < mPieSums.size()) {
                openCategoryRecords(mPieSums.get(index));
            }
        });
        mBarChart = findViewById(R.id.bar_chart);
        mDailyChart = findViewById(R.id.daily_chart);
        mHeatmap = findViewById(R.id.heatmap_chart);
        mTvHeatmapSummary = findViewById(R.id.tv_heatmap_summary);
        mHeatmap.setOnDayClickListener(this::showDayDetail);
        mTvDailyPeak = findViewById(R.id.tv_daily_peak);
        mTvDailyTotal = findViewById(R.id.tv_daily_total);
        mTvWeekdayWeekend = findViewById(R.id.tv_weekday_weekend);
        mTvDailyHint = findViewById(R.id.tv_daily_hint);
        mLlInsightContent = findViewById(R.id.ll_insight_content);
        mLlInsightEmpty = findViewById(R.id.ll_insight_empty);
        mLlInsightHabits = findViewById(R.id.ll_insight_habits);
        mLlInsightRisks = findViewById(R.id.ll_insight_risks);
        mLlInsightSuggestions = findViewById(R.id.ll_insight_suggestions);
        mTvInsightHealth = findViewById(R.id.tv_insight_health);
        mBtnMonthNext = findViewById(R.id.btn_month_next);

        findViewById(R.id.tv_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_analysis_link).setOnClickListener(v ->
                startActivity(new Intent(this, AnalysisActivity.class)));
        findViewById(R.id.btn_month_prev).setOnClickListener(v -> {
            mMonth = DateUtil.lastMonth(mMonth);
            refresh();
        });
        mBtnMonthNext.setOnClickListener(v -> {
            // 消费统计不展示未来月份
            if (!DateUtil.currentMonth().equals(mMonth)) {
                mMonth = DateUtil.nextMonth(mMonth);
                refresh();
            }
        });

        mMonth = savedInstanceState == null
                ? DateUtil.currentMonth() : savedInstanceState.getString(KEY_MONTH);
        if (mMonth == null) {
            mMonth = DateUtil.currentMonth();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(KEY_MONTH, mMonth);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mSession.isLoggedIn()) {
            finish();
            return;
        }
        // 从记账页返回或切换月份后重新统计，保证图表与预算进度同步
        refresh();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        mRefreshToken++;
        mExecutor.shutdownNow();
    }

    /** 全部数据来自当前用户 SQLite 真实记录；查询在后台线程，结果按 token 回主线程渲染 */
    private void refresh() {
        mTvMonth.setText(mMonth);
        final long userId = mSession.getUserId();
        final String month = mMonth;
        final int token = ++mRefreshToken;
        mExecutor.execute(() -> {
            MonthlyAnalysisService.Snapshot snapshot =
                    MonthlyAnalysisService.load(mRecordDao, mBudgetDao, userId, month);

            // 以选中月份为终点的近六个月，升序
            List<String> months = new ArrayList<>();
            months.add(month);
            for (int i = 1; i < 6; i++) {
                months.add(DateUtil.lastMonth(months.get(months.size() - 1)));
            }
            Collections.reverse(months);
            Map<String, Long> incomeMap = mRecordDao.monthlyTypeSumsBetween(
                    userId, Record.TYPE_INCOME, months.get(0), months.get(months.size() - 1));
            Map<String, Long> expenseMap = mRecordDao.monthlyTypeSumsBetween(
                    userId, Record.TYPE_EXPENSE, months.get(0), months.get(months.size() - 1));

            runOnUiThread(() -> {
                if (token != mRefreshToken || isFinishing() || isDestroyed()) {
                    return;
                }
                render(snapshot, months, incomeMap, expenseMap);
            });
        });
    }

    private void render(MonthlyAnalysisService.Snapshot snapshot, List<String> months,
                        Map<String, Long> incomeMap, Map<String, Long> expenseMap) {
        boolean canGoNext = !DateUtil.currentMonth().equals(mMonth);
        mBtnMonthNext.setEnabled(canGoNext);
        mBtnMonthNext.setAlpha(canGoNext ? 1f : 0.4f);

        List<Record> records = snapshot.records;
        mMonthRecords = records;
        long expense = 0;
        long income = 0;
        for (Record record : records) {
            if (record.getType() == Record.TYPE_INCOME) {
                income += record.getAmount();
            } else {
                expense += record.getAmount();
            }
        }
        int count = records.size();
        long balance = income - expense;
        int days = DateUtil.daysElapsed(mMonth);
        long dailyAvg = days > 0 ? expense / days : 0;

        mTvExpense.setText("¥" + MoneyUtil.fenToYuan(expense));
        mTvIncome.setText("¥" + MoneyUtil.fenToYuan(income));
        String sign = balance < 0 ? "-¥" : "¥";
        mTvBalance.setText(sign + MoneyUtil.fenToYuan(Math.abs(balance)));
        mTvExtra.setText("共 " + count + " 笔记录 · 日均支出 ¥" + MoneyUtil.fenToYuan(dailyAvg));

        refreshPieAndRank(snapshot.categorySums, expense);
        refreshPaymentMethods(records, expense);
        refreshTrend(months, incomeMap, expenseMap);
        refreshInsight(snapshot, expense);
        refreshDaily(records);
        refreshHeatmap(records);
    }

    private void refreshHeatmap(List<Record> records) {
        long[] daily = new long[32];
        long max = 0;
        int daysWithExpense = 0;
        for (Record record : records) {
            if (record.getType() != Record.TYPE_EXPENSE) {
                continue;
            }
            String date = record.getRecordDate();
            if (date == null || date.length() < 10) {
                continue;
            }
            int day;
            try {
                day = Integer.parseInt(date.substring(8, 10));
            } catch (NumberFormatException e) {
                continue;
            }
            if (day < 1 || day > 31) {
                continue;
            }
            daily[day] += record.getAmount();
        }
        for (int day = 1; day <= 31; day++) {
            if (daily[day] > 0) {
                daysWithExpense++;
            }
            max = Math.max(max, daily[day]);
        }
        mHeatmap.setData(mMonth, daily, max);
        mTvHeatmapSummary.setText(max <= 0
                ? "本月暂无支出，记一笔后生成热力图"
                : "本月 " + daysWithExpense + " 天有支出 · 点击日期查看当日明细");
    }

    private void showDayDetail(String date) {
        StringBuilder lines = new StringBuilder();
        long expense = 0;
        long income = 0;
        int count = 0;
        for (Record record : mMonthRecords) {
            if (!date.equals(record.getRecordDate())) {
                continue;
            }
            count++;
            boolean isExpense = record.getType() == Record.TYPE_EXPENSE;
            if (isExpense) {
                expense += record.getAmount();
            } else {
                income += record.getAmount();
            }
            lines.append(isExpense ? "支出" : "收入").append(" · ")
                    .append(record.getCategoryName() == null ? "未知" : record.getCategoryName())
                    .append(" ¥").append(MoneyUtil.fenToYuan(record.getAmount()));
            String remark = record.getRemark();
            if (remark != null && !remark.trim().isEmpty()) {
                lines.append("\n").append(remark.trim());
            }
            lines.append("\n\n");
        }
        String message = count == 0
                ? "当日没有记账记录"
                : "支出 ¥" + MoneyUtil.fenToYuan(expense) + " · 收入 ¥"
                        + MoneyUtil.fenToYuan(income) + "\n\n" + lines.toString().trim();
        new AlertDialog.Builder(this)
                .setTitle(date)
                .setMessage(message)
                .setPositiveButton("知道了", null)
                .show();
    }

    /** 每日支出柱状图 + 工作日/周末日均对比，空数据与记录不足时分别提示 */
    private void refreshDaily(List<Record> records) {
        int days = DateUtil.daysElapsed(mMonth);
        long[] daily = new long[days + 1];
        long expense = 0;
        String peakDate = null;
        long peakAmount = 0;
        for (Record record : records) {
            if (record.getType() != Record.TYPE_EXPENSE) {
                continue;
            }
            String date = record.getRecordDate();
            if (date == null || date.length() < 10) {
                continue;
            }
            int day;
            try {
                day = Integer.parseInt(date.substring(8, 10));
            } catch (NumberFormatException e) {
                continue;
            }
            if (day < 1 || day > days) {
                continue;
            }
            daily[day] += record.getAmount();
            expense += record.getAmount();
            if (daily[day] > peakAmount) {
                peakAmount = daily[day];
                peakDate = date;
            }
        }
        if (expense <= 0) {
            mDailyChart.setSingleSeries(null, null, "每日支出", "暂无每日消费数据");
            mTvDailyPeak.setText("消费高峰：--");
            mTvDailyTotal.setText("本月支出：--");
            mTvWeekdayWeekend.setText("工作日/周末对比：数据不足");
            mTvDailyHint.setText("本月暂无支出记录，记一笔后可查看每日消费强度。");
            return;
        }
        List<String> labels = new ArrayList<>();
        List<Long> values = new ArrayList<>();
        for (int day = 1; day <= days; day++) {
            labels.add(String.valueOf(day));
            values.add(daily[day]);
        }
        mDailyChart.setSingleSeries(labels, values, "每日支出", "暂无每日消费数据");
        mTvDailyPeak.setText("消费高峰：" + (peakDate == null ? "--" : peakDate)
                + " ¥" + MoneyUtil.fenToYuan(peakAmount));
        mTvDailyTotal.setText("本月支出：¥" + MoneyUtil.fenToYuan(expense));

        String end = mMonth.equals(DateUtil.currentMonth())
                ? DateUtil.today() : DateUtil.lastDayOfMonth(mMonth);
        CycleStats cycle = AnalysisEngine.analyzeCycle(records,
                DateUtil.firstDayOfMonth(mMonth), end, mMonth);
        if (cycle.hasData) {
            mTvWeekdayWeekend.setText("工作日日均 ¥"
                    + MoneyUtil.fenToYuan(cycle.weekdayDailyAvg) + " · 周末日均 ¥"
                    + MoneyUtil.fenToYuan(cycle.weekendDailyAvg));
            mTvDailyHint.setText(cycle.summary);
        } else {
            mTvWeekdayWeekend.setText("工作日/周末对比：记录不足");
            mTvDailyHint.setText(cycle.insufficientHint);
        }
    }

    private void refreshPieAndRank(List<RecordDao.CategorySum> sums, long expense) {
        mLlLegend.removeAllViews();
        mLlRank.removeAllViews();
        mPieSums.clear();
        mPieSums.addAll(sums);

        if (sums.isEmpty() || expense <= 0) {
            mPieChart.setData(null, "总支出", "¥" + MoneyUtil.fenToYuan(expense));
            mLlLegend.addView(buildHintView("本月暂无支出数据"));
            mLlRank.addView(buildEmptyStateView());
            return;
        }

        List<PieChartView.Slice> slices = new ArrayList<>();
        for (int i = 0; i < sums.size(); i++) {
            RecordDao.CategorySum sum = sums.get(i);
            int color = ContextCompat.getColor(this, PALETTE[i % PALETTE.length]);
            // 总支出已确认大于 0，占比不会出现除零
            int percent = (int) (sum.amount * 100 / expense);
            slices.add(new PieChartView.Slice(sum.categoryName, sum.amount, color));
            LinearLayout legendRow = buildLegendRow(color, sum.categoryName, sum.amount, percent);
            legendRow.setOnClickListener(v -> openCategoryRecords(sum));
            mLlLegend.addView(legendRow);
            LinearLayout rankRow = buildRankRow(i + 1, color, sum.categoryName, sum.amount, percent);
            rankRow.setOnClickListener(v -> openCategoryRecords(sum));
            mLlRank.addView(rankRow);
        }
        mPieChart.setData(slices, "总支出", "¥" + MoneyUtil.fenToYuan(expense));
    }

    private void openCategoryRecords(RecordDao.CategorySum sum) {
        Intent intent = new Intent(this, RecordListActivity.class);
        intent.putExtra(RecordListActivity.EXTRA_MONTH, mMonth);
        intent.putExtra(RecordListActivity.EXTRA_TYPE, Record.TYPE_EXPENSE);
        intent.putExtra(RecordListActivity.EXTRA_CATEGORY_ID, sum.categoryId);
        intent.putExtra(RecordListActivity.EXTRA_CATEGORY_NAME, sum.categoryName);
        startActivity(intent);
    }

    /** 只统计支出记录的支付方式，复用本月已查询的记录，不额外查 SQL */
    private void refreshPaymentMethods(List<Record> records, long expense) {
        mLlPaymentStats.removeAllViews();
        if (expense <= 0) {
            mTvPaymentSummary.setText("本月暂无支出数据");
            mLlPaymentStats.addView(buildHintView("记一笔后可查看支付方式分布"));
            return;
        }
        Map<String, Long> sums = new LinkedHashMap<>();
        for (String method : Record.PAYMENT_METHODS) {
            sums.put(method, 0L);
        }
        sums.put("未记录", 0L);
        for (Record record : records) {
            if (record.getType() != Record.TYPE_EXPENSE) {
                continue;
            }
            String method = record.getPaymentMethod();
            if (method == null || method.trim().isEmpty()) {
                method = "未记录";
            }
            Long old = sums.get(method);
            sums.put(method, (old == null ? 0 : old) + record.getAmount());
        }
        List<Map.Entry<String, Long>> entries = new ArrayList<>(sums.entrySet());
        Collections.sort(entries, (a, b) -> Long.compare(b.getValue(), a.getValue()));

        Map.Entry<String, Long> top = null;
        for (Map.Entry<String, Long> entry : entries) {
            if (entry.getValue() <= 0) {
                continue;
            }
            if (top == null) {
                top = entry;
            }
            int percent = (int) (entry.getValue() * 100 / expense);
            mLlPaymentStats.addView(buildPaymentRow(entry.getKey(), entry.getValue(), percent));
        }
        if (top == null) {
            mTvPaymentSummary.setText("本月暂无支出数据");
            mLlPaymentStats.addView(buildHintView("记一笔后可查看支付方式分布"));
            return;
        }
        int topPercent = (int) (top.getValue() * 100 / expense);
        mTvPaymentSummary.setText("本月支出 ¥" + MoneyUtil.fenToYuan(expense)
                + " · " + top.getKey() + "占比 " + topPercent + "%");
    }

    private View buildPaymentRow(String method, long amount, int percent) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, dp(5), 0, dp(5));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView name = new TextView(this);
        name.setText(method);
        name.setTextColor(ContextCompat.getColor(this, R.color.cl_text_primary));
        name.setTextSize(14);
        header.addView(name, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView value = new TextView(this);
        value.setText("¥" + MoneyUtil.fenToYuan(amount) + " · " + percent + "%");
        value.setTextColor(ContextCompat.getColor(this, R.color.cl_text_secondary));
        value.setTextSize(12);
        header.addView(value);
        block.addView(header);

        ProgressBar bar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(Math.min(100, percent));
        bar.setProgressTintList(ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.cl_primary)));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.cl_bg)));
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        barParams.topMargin = dp(4);
        bar.setLayoutParams(barParams);
        block.addView(bar);
        return block;
    }

    private void refreshTrend(List<String> months, Map<String, Long> incomeMap,
                              Map<String, Long> expenseMap) {
        List<Long> incomeValues = new ArrayList<>();
        List<Long> expenseValues = new ArrayList<>();
        for (String month : months) {
            incomeValues.add(incomeMap.containsKey(month) ? incomeMap.get(month) : 0L);
            expenseValues.add(expenseMap.containsKey(month) ? expenseMap.get(month) : 0L);
        }
        mBarChart.setData(months, incomeValues, expenseValues);
    }

    /** 智能消费分析：全部输入来自当前月份的真实 DAO 统计，规则由 AnalysisEngine 计算 */
    private void refreshInsight(MonthlyAnalysisService.Snapshot snapshot, long expense) {
        mLlInsightHabits.removeAllViews();
        mLlInsightRisks.removeAllViews();
        mLlInsightSuggestions.removeAllViews();

        ConsumptionInsight insight = snapshot.insight;
        if (!insight.hasData || expense <= 0) {
            mLlInsightContent.setVisibility(View.GONE);
            mLlInsightEmpty.setVisibility(View.VISIBLE);
            return;
        }
        mLlInsightContent.setVisibility(View.VISIBLE);
        mLlInsightEmpty.setVisibility(View.GONE);

        List<RiskWarning> risks = snapshot.risks;
        List<SavingSuggestion> suggestions = snapshot.suggestions;

        renderInsightHealth(risks);
        renderInsightHabits(insight);
        renderInsightRisks(risks);
        renderInsightSuggestions(suggestions);
    }

    private void renderInsightHealth(List<RiskWarning> risks) {
        int maxLevel = RiskWarning.LEVEL_INFO;
        for (RiskWarning risk : risks) {
            maxLevel = Math.max(maxLevel, risk.level);
        }
        int colorRes;
        String status;
        if (maxLevel >= RiskWarning.LEVEL_DANGER) {
            colorRes = R.color.cl_error_text;
            status = "超预算";
        } else if (maxLevel >= RiskWarning.LEVEL_WARN) {
            colorRes = R.color.cl_warning_text;
            status = "需关注";
        } else {
            colorRes = R.color.cl_primary_text;
            status = "正常";
        }
        mTvInsightHealth.setText(status);
        mTvInsightHealth.setTextColor(ContextCompat.getColor(this, colorRes));
    }

    private void renderInsightHabits(ConsumptionInsight insight) {
        addInsightLine(mLlInsightHabits, "本月共 " + insight.expenseCount + " 笔消费，日均支出 ¥"
                + MoneyUtil.fenToYuan(insight.dailyAvg) + "。", R.color.cl_text_primary);
        addInsightLine(mLlInsightHabits, "单笔平均 ¥" + MoneyUtil.fenToYuan(insight.avgPerExpense)
                + "，最高单笔 ¥" + MoneyUtil.fenToYuan(insight.maxExpense)
                + "（" + insight.maxExpenseCategory + "）。", R.color.cl_text_primary);
        if (insight.topAmountCategory != null) {
            addInsightLine(mLlInsightHabits, "支出最多：「" + insight.topAmountCategory + "」¥"
                    + MoneyUtil.fenToYuan(insight.topAmount) + "，占 "
                    + insight.topAmountPercent + "%。", R.color.cl_text_primary);
        }
    }

    private void renderInsightRisks(List<RiskWarning> risks) {
        if (risks.isEmpty()) {
            addInsightLine(mLlInsightRisks, "暂未发现明显风险", R.color.cl_text_secondary);
            return;
        }
        int shown = Math.min(risks.size(), MAX_INSIGHT_ITEMS);
        for (int i = 0; i < shown; i++) {
            RiskWarning risk = risks.get(i);
            int colorRes;
            if (risk.level >= RiskWarning.LEVEL_DANGER) {
                colorRes = R.color.cl_error_text;
            } else if (risk.level >= RiskWarning.LEVEL_WARN) {
                colorRes = R.color.cl_warning_text;
            } else {
                colorRes = R.color.cl_primary_text;
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));

            TextView tvTitle = new TextView(this);
            tvTitle.setText(risk.title);
            tvTitle.setTextColor(ContextCompat.getColor(this, colorRes));
            tvTitle.setTextSize(14);
            tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(tvTitle, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView tvMessage = new TextView(this);
            tvMessage.setText(risk.message);
            tvMessage.setTextColor(ContextCompat.getColor(this, R.color.cl_text_secondary));
            tvMessage.setTextSize(12);
            row.addView(tvMessage, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            mLlInsightRisks.addView(row);
        }
    }

    private void renderInsightSuggestions(List<SavingSuggestion> suggestions) {
        if (suggestions.isEmpty()) {
            addInsightLine(mLlInsightSuggestions, "继续保持当前消费节奏", R.color.cl_text_secondary);
            return;
        }
        int shown = Math.min(suggestions.size(), MAX_INSIGHT_ITEMS);
        for (int i = 0; i < shown; i++) {
            addInsightLine(mLlInsightSuggestions, "· " + suggestions.get(i).text,
                    R.color.cl_text_primary);
        }
    }

    private void addInsightLine(LinearLayout container, String text, int colorRes) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, colorRes));
        tv.setTextSize(14);
        tv.setPadding(0, dp(2), 0, dp(2));
        container.addView(tv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** 统一空状态：线条插画 + 主提示 + 辅助引导 */
    private LinearLayout buildEmptyStateView() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, dp(16), 0, dp(8));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_receipt);
        icon.setAlpha(0.65f);
        icon.setContentDescription(null);
        box.addView(icon, new LinearLayout.LayoutParams(dp(64), dp(64)));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("本月暂无消费数据");
        tvTitle.setTextColor(ContextCompat.getColor(this, R.color.cl_text_primary));
        tvTitle.setTextSize(14);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.topMargin = dp(8);
        box.addView(tvTitle, titleLp);

        TextView tvHint = new TextView(this);
        tvHint.setText("记一笔后即可生成消费分析");
        tvHint.setTextColor(ContextCompat.getColor(this, R.color.cl_text_secondary));
        tvHint.setTextSize(12);
        LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hintLp.topMargin = dp(4);
        box.addView(tvHint, hintLp);
        return box;
    }

    private TextView buildHintView(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, R.color.cl_text_secondary));
        tv.setTextSize(13);
        tv.setPadding(0, dp(8), 0, dp(8));
        return tv;
    }

    private LinearLayout buildLegendRow(int color, String name, long amount, int percent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));

        View dot = new View(this);
        dot.setBackgroundResource(R.drawable.bg_dot);
        dot.getBackground().mutate().setTint(color);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotLp.rightMargin = dp(8);
        row.addView(dot, dotLp);

        TextView tvName = new TextView(this);
        tvName.setText(name);
        tvName.setTextColor(ContextCompat.getColor(this, R.color.cl_text_primary));
        tvName.setTextSize(13);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(tvName, nameLp);

        TextView tvValue = new TextView(this);
        tvValue.setText("¥" + MoneyUtil.fenToYuan(amount) + " · " + percent + "%");
        tvValue.setTextColor(ContextCompat.getColor(this, R.color.cl_text_secondary));
        tvValue.setTextSize(13);
        row.addView(tvValue, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private LinearLayout buildRankRow(int rank, int color, String name, long amount, int percent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));

        TextView tvRank = new TextView(this);
        tvRank.setText(String.valueOf(rank));
        tvRank.setTextColor(color);
        tvRank.setTextSize(13);
        tvRank.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams rankLp = new LinearLayout.LayoutParams(dp(24),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        row.addView(tvRank, rankLp);

        TextView tvName = new TextView(this);
        tvName.setText(name);
        tvName.setTextColor(ContextCompat.getColor(this, R.color.cl_text_primary));
        tvName.setTextSize(13);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(tvName, nameLp);

        TextView tvValue = new TextView(this);
        tvValue.setText("¥" + MoneyUtil.fenToYuan(amount) + " · " + percent + "%");
        tvValue.setTextColor(ContextCompat.getColor(this, R.color.cl_text_secondary));
        tvValue.setTextSize(13);
        row.addView(tvValue, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
