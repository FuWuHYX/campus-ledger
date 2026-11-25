package com.fuwuhyx.campusledger.activity;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.analysis.AnalysisEngine;
import com.fuwuhyx.campusledger.analysis.ForecastResult;
import com.fuwuhyx.campusledger.db.BudgetDao;
import com.fuwuhyx.campusledger.db.DbHelper;
import com.fuwuhyx.campusledger.db.RecordDao;
import com.fuwuhyx.campusledger.db.UserDao;
import com.fuwuhyx.campusledger.model.MonthlyBudget;
import com.fuwuhyx.campusledger.model.Record;
import com.fuwuhyx.campusledger.model.User;
import com.fuwuhyx.campusledger.util.BottomNavHelper;
import com.fuwuhyx.campusledger.util.DateUtil;
import com.fuwuhyx.campusledger.util.MoneyUtil;
import com.fuwuhyx.campusledger.util.SessionManager;
import com.fuwuhyx.campusledger.view.AvatarView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 首页：本月收支、预算进度、月底预测、异常摘要与最近记录。 */
public class MainActivity extends AppCompatActivity {

    private TextView mTvGreeting;
    private TextView mTvUsername;
    private TextView mTvHomeSubtitle;
    private AvatarView mAvatarHome;
    private TextView mTvExpense;
    private TextView mTvIncome;
    private TextView mTvBalance;
    private TextView mTvBudgetPercent;
    private TextView mTvBudgetInfo;
    private TextView mTvBudgetRemain;
    private TextView mTvBudgetForecast;
    private TextView mTvAnalysisBadge;
    private TextView mTvAnalysisSummary;
    private LinearLayout mLlRecentRecords;
    private LinearLayout mLlRecentEmpty;
    private ProgressBar mBudgetProgress;

    private UserDao mUserDao;
    private RecordDao mRecordDao;
    private BudgetDao mBudgetDao;
    private SessionManager mSession;

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private int mRefreshToken;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mSession = new SessionManager(this);
        if (!mSession.isLoggedIn()) {
            goLogin();
            return;
        }
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        View root = findViewById(R.id.main);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        DbHelper helper = DbHelper.getInstance(this);
        mUserDao = new UserDao(helper);
        mRecordDao = new RecordDao(helper);
        mBudgetDao = new BudgetDao(helper);

        bindViews();
        setupBottomNav();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshData();
    }

    @Override
    protected void onDestroy() {
        mRefreshToken++;
        mExecutor.shutdownNow();
        super.onDestroy();
    }

    private void bindViews() {
        mTvGreeting = findViewById(R.id.tv_greeting);
        mTvUsername = findViewById(R.id.tv_username);
        mTvHomeSubtitle = findViewById(R.id.tv_home_subtitle);
        mAvatarHome = findViewById(R.id.avatar_home);
        mTvExpense = findViewById(R.id.tv_expense);
        mTvIncome = findViewById(R.id.tv_income);
        mTvBalance = findViewById(R.id.tv_balance);
        mTvBudgetPercent = findViewById(R.id.tv_budget_percent);
        mTvBudgetInfo = findViewById(R.id.tv_budget_info);
        mTvBudgetRemain = findViewById(R.id.tv_budget_remain);
        mTvBudgetForecast = findViewById(R.id.tv_budget_forecast);
        mTvAnalysisBadge = findViewById(R.id.tv_analysis_badge);
        mTvAnalysisSummary = findViewById(R.id.tv_analysis_summary);
        mLlRecentRecords = findViewById(R.id.ll_recent_records);
        mLlRecentEmpty = findViewById(R.id.ll_recent_empty);
        mBudgetProgress = findViewById(R.id.progress_budget);
    }

    private void setupBottomNav() {
        BottomNavHelper.bind(this, R.id.nav_home);
        findViewById(R.id.btn_quick_add).setOnClickListener(v ->
                startActivity(new Intent(this, AddRecordActivity.class)));
        findViewById(R.id.btn_quick_analysis).setOnClickListener(v -> openAnalysis());
        findViewById(R.id.card_analysis).setOnClickListener(v -> openAnalysis());
        findViewById(R.id.btn_all_records).setOnClickListener(v ->
                startActivity(new Intent(this, RecordListActivity.class)));
    }

    private String greetingText() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hour >= 5 && hour < 12) {
            return "早上好！";
        }
        if (hour >= 12 && hour < 18) {
            return "中午好！";
        }
        return "晚上好！";
    }

    private String homeSubtitle() {
        String date = new SimpleDateFormat("M月d日 · EEEE", Locale.CHINA).format(new Date());
        return date + " · 今天也要好好记账";
    }

    private void openAnalysis() {
        startActivity(new Intent(this, AnalysisActivity.class));
    }

    /** 查询与规则计算在后台线程完成，结果回主线程渲染，避免首页卡顿 */
    private void refreshData() {
        if (!mSession.isLoggedIn()) {
            return;
        }
        final long userId = mSession.getUserId();
        final int token = ++mRefreshToken;
        mExecutor.execute(() -> {
            User user = mUserDao.findById(userId);
            if (user == null) {
                runOnUiThread(() -> {
                    if (token != mRefreshToken) {
                        return;
                    }
                    // 用户数据失效（如被清除），强制重新登录
                    mSession.clear();
                    goLogin();
                });
                return;
            }
            String today = DateUtil.today();
            String month = today.substring(0, 7);
            int daysElapsed = Integer.parseInt(today.substring(8, 10));
            int daysInMonth = DateUtil.daysInMonth(month);
            List<Record> records = mRecordDao.listByMonth(userId, month);
            long expense = 0;
            long income = 0;
            for (Record record : records) {
                if (record.getType() == Record.TYPE_INCOME) {
                    income += record.getAmount();
                } else {
                    expense += record.getAmount();
                }
            }
            MonthlyBudget budget = mBudgetDao.getBudget(userId, month);

            String historyEnd = DateUtil.lastDayOfMonth(DateUtil.lastMonth(month));
            String historyStartMonth =
                    DateUtil.lastMonth(DateUtil.lastMonth(DateUtil.lastMonth(month)));
            List<Record> history = mRecordDao.listByDateRange(
                    userId, DateUtil.firstDayOfMonth(historyStartMonth), historyEnd);
            int historyDays = 0;
            String firstHistoryDate = null;
            long historyExpense = 0;
            int historyCount = 0;
            for (Record record : history) {
                if (record.getType() == Record.TYPE_EXPENSE) {
                    historyExpense += record.getAmount();
                    historyCount++;
                    String date = record.getRecordDate();
                    if (date != null
                            && (firstHistoryDate == null || date.compareTo(firstHistoryDate) < 0)) {
                        firstHistoryDate = date;
                    }
                }
            }
            if (firstHistoryDate != null) {
                historyDays = DateUtil.daysBetweenInclusive(firstHistoryDate, historyEnd);
            }
            // 与智能分析页口径一致：按工作日/周末分别估算剩余天数
            long[] dayTypeAvg = AnalysisEngine.dailyAvgByDayType(records, month, daysElapsed);
            ForecastResult forecast = AnalysisEngine.forecastMonthEnd(month, expense,
                    daysElapsed, daysInMonth, true, historyExpense, historyDays,
                    historyCount, dayTypeAvg[0], dayTypeAvg[1], budget);
            int anomalyCount = AnalysisEngine.detectAnomalies(
                    history, records, historyDays, daysElapsed, daysInMonth).size();

            List<Record> recent = mRecordDao.listRecent(userId, 5);
            HomeState state = new HomeState(user, expense, income, budget, forecast,
                    recent, anomalyCount);
            runOnUiThread(() -> {
                if (token != mRefreshToken || isFinishing() || isDestroyed()) {
                    return;
                }
                renderHome(state);
            });
        });
    }

    private void renderHome(HomeState state) {
        mTvGreeting.setText(greetingText());
        mTvUsername.setText(state.user.getUsername());
        mAvatarHome.setUser(state.user.getUsername(), state.user.getAvatarColor());
        mTvHomeSubtitle.setText(homeSubtitle());
        mTvExpense.setText("¥" + MoneyUtil.fenToYuan(state.expense));
        mTvIncome.setText("¥" + MoneyUtil.fenToYuan(state.income));
        long balance = state.income - state.expense;
        String sign = balance < 0 ? "-¥" : "¥";
        mTvBalance.setText(sign + MoneyUtil.fenToYuan(Math.abs(balance)));
        mTvBalance.setTextColor(ContextCompat.getColor(this,
                balance < 0 ? R.color.cl_error_text : R.color.cl_income));

        renderBudget(state.budget, state.expense, state.forecast);
        renderAnalysis(state);
        renderRecent(state.recent);
    }

    private void renderBudget(MonthlyBudget budget, long expense, ForecastResult forecast) {
        if (budget == null || budget.getAmount() <= 0) {
            mBudgetProgress.setProgress(0);
            mBudgetProgress.setProgressTintList(
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.cl_primary)));
            mTvBudgetPercent.setText("--");
            mTvBudgetPercent.setTextColor(
                    ContextCompat.getColor(this, R.color.cl_text_secondary));
            mTvBudgetInfo.setText("本月未设置预算");
            mTvBudgetRemain.setText("可在个人中心设置每月预算");
            mTvBudgetRemain.setTextColor(
                    ContextCompat.getColor(this, R.color.cl_text_secondary));
            mTvBudgetForecast.setTextColor(
                    ContextCompat.getColor(this, R.color.cl_text_secondary));
            if (forecast != null && forecast.available) {
                mTvBudgetForecast.setText("预计月底支出 ¥"
                        + MoneyUtil.fenToYuan(forecast.predictedFen) + "，设置预算后可评估超支风险。");
            } else {
                mTvBudgetForecast.setText("");
            }
            return;
        }
        long budgetFen = budget.getAmount();
        long percent = MoneyUtil.usagePercent(expense, budgetFen);
        mBudgetProgress.setProgress((int) Math.min(percent, 100));
        mTvBudgetPercent.setText(percent + "%");
        mTvBudgetInfo.setText("已用 ¥" + MoneyUtil.fenToYuan(expense)
                + " / 预算 ¥" + MoneyUtil.fenToYuan(budgetFen));

        // 80% 预警、100% 超支，进度条与文字同步变色
        int colorRes;
        int textColorRes;
        String remainText;
        if (percent >= 100) {
            colorRes = R.color.cl_expense;
            textColorRes = R.color.cl_error_text;
            remainText = "已超支 ¥" + MoneyUtil.fenToYuan(expense - budgetFen);
        } else if (percent >= 80) {
            colorRes = R.color.cl_warning;
            textColorRes = R.color.cl_warning_text;
            remainText = "剩余预算 ¥" + MoneyUtil.fenToYuan(budgetFen - expense) + "，请控制消费";
        } else {
            colorRes = R.color.cl_primary;
            textColorRes = R.color.cl_primary_text;
            remainText = "剩余预算 ¥" + MoneyUtil.fenToYuan(budgetFen - expense);
        }
        mBudgetProgress.setProgressTintList(ColorStateList.valueOf(
                ContextCompat.getColor(this, colorRes)));
        int textColor = ContextCompat.getColor(this, textColorRes);
        mTvBudgetPercent.setTextColor(textColor);
        mTvBudgetRemain.setTextColor(textColor);
        mTvBudgetRemain.setText(remainText);

        if (forecast == null || !forecast.available) {
            mTvBudgetForecast.setText("");
        } else if (forecast.projectedOverspendFen > 0) {
            mTvBudgetForecast.setText("预计月底 ¥" + MoneyUtil.fenToYuan(forecast.predictedFen)
                    + "，可能超支 ¥" + MoneyUtil.fenToYuan(forecast.projectedOverspendFen));
            mTvBudgetForecast.setTextColor(ContextCompat.getColor(this, R.color.cl_error_text));
        } else {
            mTvBudgetForecast.setText("预计月底 ¥" + MoneyUtil.fenToYuan(forecast.predictedFen)
                    + "，预算内结余 ¥"
                    + MoneyUtil.fenToYuan(budgetFen - forecast.predictedFen));
            mTvBudgetForecast.setTextColor(ContextCompat.getColor(this, R.color.cl_primary_text));
        }
    }

    private void renderAnalysis(HomeState state) {
        if (state.expense <= 0) {
            mTvAnalysisBadge.setText("暂无支出");
            mTvAnalysisBadge.setTextColor(
                    ContextCompat.getColor(this, R.color.cl_text_secondary));
            mTvAnalysisSummary.setText("本月暂无支出记录，记一笔后即可生成异常提醒与月底预测。");
            return;
        }
        if (state.anomalyCount > 0) {
            mTvAnalysisBadge.setText("异常 " + state.anomalyCount + " 条");
            mTvAnalysisBadge.setTextColor(ContextCompat.getColor(this, R.color.cl_warning_text));
        } else {
            mTvAnalysisBadge.setText("暂无异常");
            mTvAnalysisBadge.setTextColor(ContextCompat.getColor(this, R.color.cl_primary_text));
        }
        StringBuilder sb = new StringBuilder();
        sb.append("本月已支出 ¥").append(MoneyUtil.fenToYuan(state.expense));
        if (state.forecast != null && state.forecast.available) {
            sb.append("，预计月底 ¥").append(MoneyUtil.fenToYuan(state.forecast.predictedFen));
            if (state.forecast.budgetFen > 0 && state.forecast.projectedOverspendFen > 0) {
                sb.append("，可能超支 ¥")
                        .append(MoneyUtil.fenToYuan(state.forecast.projectedOverspendFen));
            }
        }
        sb.append("。");
        mTvAnalysisSummary.setText(sb.toString());
    }

    private void renderRecent(List<Record> recent) {
        mLlRecentRecords.removeAllViews();
        boolean empty = recent.isEmpty();
        mLlRecentEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        mLlRecentRecords.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) {
            return;
        }
        for (int i = 0; i < recent.size(); i++) {
            Record record = recent.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));
            row.setMinimumHeight(dp(56));
            android.util.TypedValue ripple = new android.util.TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground,
                    ripple, true)) {
                row.setBackgroundResource(ripple.resourceId);
            }
            row.setOnClickListener(v -> {
                Intent intent = new Intent(this, AddRecordActivity.class);
                intent.putExtra(AddRecordActivity.EXTRA_RECORD_ID, record.getId());
                startActivity(intent);
            });

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            TextView tvCategory = new TextView(this);
            tvCategory.setText(record.getCategoryName() == null
                    ? "未知" : record.getCategoryName());
            tvCategory.setTextColor(ContextCompat.getColor(this, R.color.cl_text_primary));
            tvCategory.setTextSize(14);
            tvCategory.setTypeface(Typeface.DEFAULT_BOLD);
            info.addView(tvCategory, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView tvMeta = new TextView(this);
            String remark = record.getRemark() == null ? "" : record.getRemark();
            tvMeta.setText(record.getRecordDate() + (remark.isEmpty() ? "" : " · " + remark));
            tvMeta.setTextColor(ContextCompat.getColor(this, R.color.cl_text_secondary));
            tvMeta.setTextSize(12);
            tvMeta.setSingleLine(true);
            tvMeta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            info.addView(tvMeta, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(info, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            boolean income = record.getType() == Record.TYPE_INCOME;
            TextView tvAmount = new TextView(this);
            tvAmount.setText((income ? "+" : "-") + "¥"
                    + MoneyUtil.fenToYuan(record.getAmount()));
            tvAmount.setTextColor(ContextCompat.getColor(this,
                    income ? R.color.cl_income : R.color.cl_error_text));
            tvAmount.setTextSize(15);
            tvAmount.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(tvAmount, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            mLlRecentRecords.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (i < recent.size() - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(ContextCompat.getColor(this, R.color.cl_divider));
                mLlRecentRecords.addView(divider, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
            }
        }
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    /** CLEAR_TASK 清空任务栈，退出登录后返回键无法回到首页 */
    private void goLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    private static class HomeState {
        final User user;
        final long expense;
        final long income;
        final MonthlyBudget budget;
        final ForecastResult forecast;
        final List<Record> recent;
        final int anomalyCount;

        HomeState(User user, long expense, long income, MonthlyBudget budget,
                  ForecastResult forecast, List<Record> recent, int anomalyCount) {
            this.user = user;
            this.expense = expense;
            this.income = income;
            this.budget = budget;
            this.forecast = forecast;
            this.recent = recent;
            this.anomalyCount = anomalyCount;
        }
    }
}
