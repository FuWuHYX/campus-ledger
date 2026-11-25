package com.fuwuhyx.campusledger.activity;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.analysis.AnalysisEngine;
import com.fuwuhyx.campusledger.analysis.AnomalyItem;
import com.fuwuhyx.campusledger.analysis.BudgetSimulation;
import com.fuwuhyx.campusledger.analysis.ConsumptionInsight;
import com.fuwuhyx.campusledger.analysis.CycleStats;
import com.fuwuhyx.campusledger.analysis.ForecastResult;
import com.fuwuhyx.campusledger.analysis.MonthlyAnalysisService;
import com.fuwuhyx.campusledger.analysis.MonthlyReport;
import com.fuwuhyx.campusledger.analysis.RiskWarning;
import com.fuwuhyx.campusledger.analysis.SavingSuggestion;
import com.fuwuhyx.campusledger.db.BudgetDao;
import com.fuwuhyx.campusledger.db.CategoryDao;
import com.fuwuhyx.campusledger.db.DbHelper;
import com.fuwuhyx.campusledger.db.RecordDao;
import com.fuwuhyx.campusledger.model.Category;
import com.fuwuhyx.campusledger.model.Record;
import com.fuwuhyx.campusledger.util.DateUtil;
import com.fuwuhyx.campusledger.util.MoneyUtil;
import com.fuwuhyx.campusledger.util.SessionManager;
import com.fuwuhyx.campusledger.view.AnalysisCardRenderer;
import com.fuwuhyx.campusledger.view.BarChartView;
import com.fuwuhyx.campusledger.view.BudgetSimulationDialog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 智能消费分析页：调用本地规则引擎展示习惯分析、风险提醒、建议与月度报告。 */
public class AnalysisActivity extends AppCompatActivity {

    private TextView mTvMonth;
    private TextView mBtnMonthNext;
    private TextView mTvHealthStatus;
    private TextView mTvHealthSummary;
    private TextView mTvUpdateTime;
    private TextView mTvReportMonth;
    private TextView mTvReportSummary;
    private LinearLayout mLlHabits;
    private LinearLayout mLlRisks;
    private LinearLayout mLlSuggestions;
    private LinearLayout mLlPositive;
    private BarChartView mTrendChart;
    private TextView mTvTrendHint;
    private LinearLayout mLlReport;

    private LinearLayout mLlAnomalies;
    private TextView mTvAnomalyCount;
    private TextView mTvAnomalyHint;
    private TextView mTvForecastActual;
    private TextView mTvForecastPredicted;
    private TextView mTvForecastRemaining;
    private TextView mTvForecastOver;
    private TextView mTvForecastReliability;
    private TextView mTvForecastExplain;
    private BarChartView mWeekChart;
    private TextView mTvCycleSummary;
    private TextView mTvCycleWeekday;
    private TextView mTvCycleWeekend;
    private LinearLayout mLlCyclePeaks;
    private TextView mTvCycleHint;
    private TextView mTvSimTotal;
    private TextView mTvSimActual;
    private TextView mTvSimRemaining;
    private TextView mTvSimOver;
    private TextView mTvSimAdvice;

    private static final String KEY_MONTH = "month";
    /** 连续记账天数每页扫描的日期数，整页连续时继续向前翻页 */
    private static final int STREAK_PAGE_SIZE = 400;

    private RecordDao mRecordDao;
    private BudgetDao mBudgetDao;
    private CategoryDao mCategoryDao;
    private SessionManager mSession;
    private AnalysisCardRenderer mCardRenderer;

    private String mMonth;

    /** 模拟预算只保存在内存，切换月份或恢复原始时重置，不写数据库 */
    private Map<String, Long> mSimBudgets = new LinkedHashMap<>();
    private Map<String, Long> mSimInitial = new LinkedHashMap<>();
    private String mSimMonth;
    private boolean mSimDirty;
    private ForecastResult mForecast;
    private String mTopCategoryName;

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private int mRefreshToken;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mSession = new SessionManager(this);
        if (!mSession.isLoggedIn()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_analysis);
        mCardRenderer = new AnalysisCardRenderer(this);

        DbHelper helper = DbHelper.getInstance(this);
        mRecordDao = new RecordDao(helper);
        mBudgetDao = new BudgetDao(helper);
        mCategoryDao = new CategoryDao(helper);

        mTvMonth = findViewById(R.id.tv_month);
        mBtnMonthNext = findViewById(R.id.btn_month_next);
        mTvHealthStatus = findViewById(R.id.tv_health_status);
        mTvHealthSummary = findViewById(R.id.tv_health_summary);
        mTvUpdateTime = findViewById(R.id.tv_update_time);
        mTvReportMonth = findViewById(R.id.tv_report_month);
        mTvReportSummary = findViewById(R.id.tv_report_summary);
        mLlHabits = findViewById(R.id.ll_habits);
        mLlRisks = findViewById(R.id.ll_risks);
        mLlSuggestions = findViewById(R.id.ll_suggestions);
        mLlPositive = findViewById(R.id.ll_positive);
        mTrendChart = findViewById(R.id.trend_chart);
        mTvTrendHint = findViewById(R.id.tv_trend_hint);
        mLlReport = findViewById(R.id.ll_report);

        mLlAnomalies = findViewById(R.id.ll_anomalies);
        mTvAnomalyCount = findViewById(R.id.tv_anomaly_count);
        mTvAnomalyHint = findViewById(R.id.tv_anomaly_hint);
        mTvForecastActual = findViewById(R.id.tv_forecast_actual);
        mTvForecastPredicted = findViewById(R.id.tv_forecast_predicted);
        mTvForecastRemaining = findViewById(R.id.tv_forecast_remaining);
        mTvForecastOver = findViewById(R.id.tv_forecast_over);
        mTvForecastReliability = findViewById(R.id.tv_forecast_reliability);
        mTvForecastExplain = findViewById(R.id.tv_forecast_explain);
        mWeekChart = findViewById(R.id.week_chart);
        mTvCycleSummary = findViewById(R.id.tv_cycle_summary);
        mTvCycleWeekday = findViewById(R.id.tv_cycle_weekday);
        mTvCycleWeekend = findViewById(R.id.tv_cycle_weekend);
        mLlCyclePeaks = findViewById(R.id.ll_cycle_peaks);
        mTvCycleHint = findViewById(R.id.tv_cycle_hint);
        mTvSimTotal = findViewById(R.id.tv_sim_total);
        mTvSimActual = findViewById(R.id.tv_sim_actual);
        mTvSimRemaining = findViewById(R.id.tv_sim_remaining);
        mTvSimOver = findViewById(R.id.tv_sim_over);
        mTvSimAdvice = findViewById(R.id.tv_sim_advice);

        findViewById(R.id.btn_sim_edit).setOnClickListener(v ->
                new BudgetSimulationDialog(this, () -> mForecast)
                        .show(mSimBudgets, mSimInitial, values -> {
                            mSimBudgets = values;
                            mSimDirty = true;
                            renderSimulation();
                        }));
        findViewById(R.id.btn_sim_reset).setOnClickListener(v -> {
            mSimBudgets = new LinkedHashMap<>(mSimInitial);
            mSimDirty = false;
            renderSimulation();
            Toast.makeText(this, "已恢复原始模拟预算", Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.tv_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_month_prev).setOnClickListener(v -> {
            mMonth = DateUtil.lastMonth(mMonth);
            refresh();
        });
        findViewById(R.id.btn_month_next).setOnClickListener(v -> {
            // 智能分析不展示未来月份
            if (!DateUtil.currentMonth().equals(mMonth)) {
                mMonth = DateUtil.nextMonth(mMonth);
                refresh();
            }
        });

        String currentMonth = DateUtil.currentMonth();
        mMonth = savedInstanceState == null
                ? currentMonth : savedInstanceState.getString(KEY_MONTH);
        // 系统时间回拨或恢复旧状态时，不允许停留在未来月份
        if (mMonth == null || mMonth.compareTo(currentMonth) > 0) {
            mMonth = currentMonth;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!mSession.isLoggedIn()) {
            finish();
            return;
        }
        // 记账、删除或修改预算后回到本页，自动重新分析
        refresh();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(KEY_MONTH, mMonth);
    }

    @Override
    protected void onDestroy() {
        mRefreshToken++;
        mExecutor.shutdownNow();
        super.onDestroy();
    }

    private void refresh() {
        // 一次刷新只采样一次当前时间，避免跨午夜时月份、周期与连续天数口径错位
        final String today = DateUtil.today();
        final String currentMonth = today.substring(0, 7);
        if (mMonth == null || mMonth.compareTo(currentMonth) > 0) {
            mMonth = currentMonth;
        }
        mTvMonth.setText(mMonth);
        boolean canGoNext = !currentMonth.equals(mMonth);
        mBtnMonthNext.setEnabled(canGoNext);
        mBtnMonthNext.setAlpha(canGoNext ? 1f : 0.4f);
        final long userId = mSession.getUserId();
        final String month = mMonth;
        final int token = ++mRefreshToken;
        mExecutor.execute(() -> {
            try {
            MonthlyAnalysisService.Snapshot snapshot =
                    MonthlyAnalysisService.load(mRecordDao, mBudgetDao, userId, month);
            List<Record> records = snapshot.records;

            // 近三个月（含选中月）用于周期分析
            String cycleStart =
                    DateUtil.firstDayOfMonth(DateUtil.lastMonth(DateUtil.lastMonth(month)));
            String cycleEnd = currentMonth.equals(month)
                    ? today : DateUtil.lastDayOfMonth(month);
            List<Record> cycleRecords = mRecordDao.listByDateRange(userId, cycleStart, cycleEnd);
            String periodText = cycleStart.substring(0, 7) + " ~ " + month;
            CycleStats cycle = AnalysisEngine.analyzeCycle(
                    cycleRecords, cycleStart, cycleEnd, periodText);

            // 本人支出分类只取一次，供模拟预算与建议跳转共用
            List<Category> expenseCategories =
                    mCategoryDao.listByUserAndType(userId, Category.TYPE_EXPENSE);
            List<String> categoryNames = new ArrayList<>();
            Map<String, Long> categoryIds = new LinkedHashMap<>();
            for (Category category : expenseCategories) {
                categoryNames.add(category.getName());
                categoryIds.put(category.getName(), category.getId());
            }
            long budgetFen = snapshot.budget != null && snapshot.budget.getAmount() > 0
                    ? snapshot.budget.getAmount() : 0;
            Map<String, Long> simInitial = AnalysisEngine.initialCategoryBudgets(
                    categoryNames, snapshot.categorySums, budgetFen);
            Map<String, Long> simBudgets = new LinkedHashMap<>(simInitial);
            String topCategoryName = snapshot.insight.topAmountCategory;
            String updateTime =
                    new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date());

            // 正向指标：连续记账天数与本月的记账天数
            int streak = AnalysisEngine.recordStreak(
                    (before, limit) -> before == null
                            ? mRecordDao.listDistinctDates(userId, limit)
                            : mRecordDao.listDistinctDatesBefore(userId, before, limit),
                    today, STREAK_PAGE_SIZE);
            Set<String> activeDates = new HashSet<>();
            for (Record record : records) {
                if (record.getRecordDate() != null) {
                    activeDates.add(record.getRecordDate());
                }
            }
            // 近六个月支出趋势（含当前选中月份），单条分组查询
            List<String> trendMonths = new ArrayList<>();
            String trendCursor = month;
            for (int i = 0; i < 6; i++) {
                trendMonths.add(0, trendCursor);
                trendCursor = DateUtil.lastMonth(trendCursor);
            }
            Map<String, Long> trendSums = mRecordDao.monthlyTypeSumsBetween(
                    userId, Record.TYPE_EXPENSE, trendMonths.get(0),
                    trendMonths.get(trendMonths.size() - 1));
            List<String> trendLabels = new ArrayList<>();
            List<Long> trendValues = new ArrayList<>();
            String previousYear = null;
            boolean crossYear = !trendMonths.get(0).substring(0, 4)
                    .equals(trendMonths.get(trendMonths.size() - 1).substring(0, 4));
            for (String trendMonth : trendMonths) {
                String year = trendMonth.substring(0, 4);
                String label = Integer.parseInt(trendMonth.substring(5, 7)) + "月";
                if (crossYear && (previousYear == null || !year.equals(previousYear))) {
                    label = year.substring(2) + "年" + label;
                }
                trendLabels.add(label);
                previousYear = year;
                Long value = trendSums.get(trendMonth);
                trendValues.add(value == null ? 0L : value);
            }

            AnalysisState state = new AnalysisState(snapshot.insight, snapshot.anomalies,
                    snapshot.historyCount, snapshot.forecast, cycle, snapshot.dedupedRisks,
                    snapshot.suggestions, snapshot.report, simInitial, simBudgets,
                    topCategoryName, updateTime, streak, activeDates.size(),
                    trendLabels, trendValues, categoryIds);
            runOnUiThread(() -> {
                if (token != mRefreshToken || isFinishing() || isDestroyed()) {
                    return;
                }
                applyAnalysisState(state);
            });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (token != mRefreshToken || isFinishing() || isDestroyed()) {
                        return;
                    }
                    Toast.makeText(this, "分析数据加载失败，请稍后重试",
                            Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    /** 后台计算完成后回到主线程，更新内存状态并渲染各个卡片 */
    private void applyAnalysisState(AnalysisState state) {
        mSimInitial = state.simInitial;
        String stateMonth = state.insight == null ? null : state.insight.month;
        // 同月刷新保留用户调整值；切换月份或分类集合变化时才重新初始化
        if (stateMonth == null || !stateMonth.equals(mSimMonth)
                || !mSimDirty
                || mSimBudgets.isEmpty()
                || !mSimBudgets.keySet().equals(state.simBudgets.keySet())) {
            mSimBudgets = new LinkedHashMap<>(state.simBudgets);
            mSimDirty = false;
        }
        mSimMonth = stateMonth;
        mForecast = state.forecast;
        mTopCategoryName = state.topCategoryName;
        mTvUpdateTime.setText("分析更新时间 " + state.updateTime);

        mCardRenderer.renderHealth(mTvHealthStatus, mTvHealthSummary, state.insight,
                state.risks, state.forecast, !state.anomalies.isEmpty());
        mCardRenderer.renderPositive(mLlPositive, state.report, state.streak,
                state.monthActiveDays);
        mCardRenderer.renderAnomalies(mLlAnomalies, mTvAnomalyCount, mTvAnomalyHint,
                state.anomalies, state.historyCount);
        mCardRenderer.renderForecast(mTvForecastActual, mTvForecastPredicted,
                mTvForecastRemaining, mTvForecastOver, mTvForecastReliability,
                mTvForecastExplain, state.forecast);
        mCardRenderer.renderTrend(mTrendChart, mTvTrendHint, state.trendLabels, state.trendValues);
        mCardRenderer.renderCycle(mWeekChart, mLlCyclePeaks, mTvCycleSummary,
                mTvCycleWeekday, mTvCycleWeekend, mTvCycleHint, state.cycle);
        mCardRenderer.renderHabits(mLlHabits, state.insight);
        mCardRenderer.renderRisks(mLlRisks, state.risks);
        mCardRenderer.renderSuggestions(mLlSuggestions, state.suggestions, state.categoryIds,
                this::onSuggestionAction);
        renderSimulation();
        mCardRenderer.renderReport(mLlReport, mTvReportMonth, mTvReportSummary, state.report);
    }

    private void renderSimulation() {
        BudgetSimulation sim = AnalysisEngine.simulateBudget(
                mSimBudgets, mForecast == null ? 0 : mForecast.actualFen,
                mForecast, mTopCategoryName);
        mTvSimTotal.setText("¥" + MoneyUtil.fenToYuan(sim.simulatedBudgetFen));
        mTvSimActual.setText("¥" + MoneyUtil.fenToYuan(sim.actualExpenseFen));
        if (sim.remainingFen >= 0) {
            mTvSimRemaining.setText("¥" + MoneyUtil.fenToYuan(sim.remainingFen));
            mTvSimRemaining.setTextColor(ContextCompat.getColor(this, R.color.cl_text_primary));
        } else {
            mTvSimRemaining.setText("-¥" + MoneyUtil.fenToYuan(-sim.remainingFen));
            mTvSimRemaining.setTextColor(ContextCompat.getColor(this, R.color.cl_error_text));
        }
        if (mForecast == null || !mForecast.available) {
            mTvSimOver.setText("当前月份不可预测，仅展示已消费与模拟剩余。");
            mTvSimOver.setTextColor(ContextCompat.getColor(this, R.color.cl_text_secondary));
        } else if (sim.projectedOverFen > 0) {
            mTvSimOver.setText("按当前节奏预计月底超模拟预算 ¥"
                    + MoneyUtil.fenToYuan(sim.projectedOverFen));
            mTvSimOver.setTextColor(ContextCompat.getColor(this, R.color.cl_error_text));
        } else {
            mTvSimOver.setText("预计月底支出 ¥" + MoneyUtil.fenToYuan(sim.forecastFen)
                    + "，模拟预算可覆盖");
            mTvSimOver.setTextColor(ContextCompat.getColor(this, R.color.cl_income));
        }
        mTvSimAdvice.setText(sim.advice);
    }

    private void onSuggestionAction(SavingSuggestion suggestion, Map<String, Long> categoryIds) {
        if (suggestion.actionType == SavingSuggestion.ACTION_BUDGET) {
            startActivity(new Intent(this, BudgetActivity.class));
            return;
        }
        Intent intent = new Intent(this, RecordListActivity.class);
        intent.putExtra(RecordListActivity.EXTRA_MONTH, mMonth);
        if (suggestion.actionType == SavingSuggestion.ACTION_CATEGORY_RECORDS) {
            intent.putExtra(RecordListActivity.EXTRA_TYPE, Record.TYPE_EXPENSE);
            Long categoryId = categoryIds.get(suggestion.actionCategory);
            if (categoryId != null) {
                intent.putExtra(RecordListActivity.EXTRA_CATEGORY_ID, categoryId);
                intent.putExtra(RecordListActivity.EXTRA_CATEGORY_NAME, suggestion.actionCategory);
            }
        }
        startActivity(intent);
    }

    /** 一次分析的全部结果，后台线程计算后回传主线程渲染 */
    private static class AnalysisState {
        final ConsumptionInsight insight;
        final List<AnomalyItem> anomalies;
        final int historyCount;
        final ForecastResult forecast;
        final CycleStats cycle;
        final List<RiskWarning> risks;
        final List<SavingSuggestion> suggestions;
        final MonthlyReport report;
        final Map<String, Long> simInitial;
        final Map<String, Long> simBudgets;
        final String topCategoryName;
        final String updateTime;
        final int streak;
        final int monthActiveDays;
        final List<String> trendLabels;
        final List<Long> trendValues;
        final Map<String, Long> categoryIds;

        AnalysisState(ConsumptionInsight insight, List<AnomalyItem> anomalies, int historyCount,
                      ForecastResult forecast, CycleStats cycle, List<RiskWarning> risks,
                      List<SavingSuggestion> suggestions, MonthlyReport report,
                      Map<String, Long> simInitial, Map<String, Long> simBudgets,
                      String topCategoryName, String updateTime, int streak, int monthActiveDays,
                      List<String> trendLabels, List<Long> trendValues,
                      Map<String, Long> categoryIds) {
            this.insight = insight;
            this.anomalies = anomalies;
            this.historyCount = historyCount;
            this.forecast = forecast;
            this.cycle = cycle;
            this.risks = risks;
            this.suggestions = suggestions;
            this.report = report;
            this.simInitial = simInitial;
            this.simBudgets = simBudgets;
            this.topCategoryName = topCategoryName;
            this.updateTime = updateTime;
            this.streak = streak;
            this.monthActiveDays = monthActiveDays;
            this.trendLabels = trendLabels;
            this.trendValues = trendValues;
            this.categoryIds = categoryIds;
        }
    }
}
