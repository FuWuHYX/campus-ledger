package com.fuwuhyx.campusledger.activity;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatButton;
import androidx.core.content.ContextCompat;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.db.BudgetDao;
import com.fuwuhyx.campusledger.db.DbHelper;
import com.fuwuhyx.campusledger.db.RecordDao;
import com.fuwuhyx.campusledger.model.MonthlyBudget;
import com.fuwuhyx.campusledger.model.Record;
import com.fuwuhyx.campusledger.util.DateUtil;
import com.fuwuhyx.campusledger.util.MoneyUtil;
import com.fuwuhyx.campusledger.util.SessionManager;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 月度预算：按用户和月份独立保存，使用情况由真实支出记录计算。 */
public class BudgetActivity extends AppCompatActivity {

    private TextView mTvMonth;
    private TextView mTvPercent;
    private TextView mTvBudgetExpense;
    private TextView mTvBudgetRemain;
    private TextView mTvBudgetStatus;
    private TextView mTvBudgetError;
    private EditText mEtBudgetAmount;
    private ProgressBar mProgress;
    private AppCompatButton mBtnSaveBudget;
    private TextView mBtnMonthNext;
    private TextView mBtnClearBudget;

    private static final String KEY_MONTH = "month";

    private BudgetDao mBudgetDao;
    private RecordDao mRecordDao;
    private SessionManager mSession;

    private String mMonth;
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    /** 预算写入进行中标记，避免重复提交 */
    private boolean mSaving;
    /** 刷新序号，防止切换月份后旧查询结果回写 */
    private int mRefreshToken;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mSession = new SessionManager(this);
        if (!mSession.isLoggedIn()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_budget);

        DbHelper helper = DbHelper.getInstance(this);
        mBudgetDao = new BudgetDao(helper);
        mRecordDao = new RecordDao(helper);

        mTvMonth = findViewById(R.id.tv_month);
        mTvPercent = findViewById(R.id.tv_budget_percent);
        mTvBudgetExpense = findViewById(R.id.tv_budget_expense);
        mTvBudgetRemain = findViewById(R.id.tv_budget_remain);
        mTvBudgetStatus = findViewById(R.id.tv_budget_status);
        mTvBudgetError = findViewById(R.id.tv_budget_error);
        mEtBudgetAmount = findViewById(R.id.et_budget_amount);
        mProgress = findViewById(R.id.progress_budget);
        mBtnSaveBudget = findViewById(R.id.btn_save_budget);
        mBtnMonthNext = findViewById(R.id.btn_month_next);
        mBtnClearBudget = findViewById(R.id.btn_clear_budget);

        findViewById(R.id.tv_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_month_prev).setOnClickListener(
                v -> switchMonth(DateUtil.lastMonth(mMonth)));
        mBtnMonthNext.setOnClickListener(v -> switchMonth(DateUtil.nextMonth(mMonth)));
        mBtnSaveBudget.setOnClickListener(v -> saveBudget());
        mBtnClearBudget.setOnClickListener(v -> confirmClearBudget());
        mEtBudgetAmount.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                onBudgetInputChanged();
            }
        });

        mMonth = savedInstanceState == null
                ? DateUtil.currentMonth() : savedInstanceState.getString(KEY_MONTH);
        if (mMonth == null) {
            mMonth = DateUtil.currentMonth();
        }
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

    /** 切换月份后立即按新月份刷新预算与支出，不允许超过当前月 */
    private void switchMonth(String month) {
        if (month.compareTo(DateUtil.currentMonth()) > 0) {
            return;
        }
        mMonth = month;
        refresh();
    }

    /** 预算与支出查询放后台线程，查询完成回主线程渲染，避免阻塞页面 */
    private void refresh() {
        mTvMonth.setText(formatMonth(mMonth));
        boolean canGoNext = !DateUtil.currentMonth().equals(mMonth);
        mBtnMonthNext.setEnabled(canGoNext);
        mBtnMonthNext.setAlpha(canGoNext ? 1f : 0.4f);
        final long userId = mSession.getUserId();
        final String month = mMonth;
        final int token = ++mRefreshToken;
        mExecutor.execute(() -> {
            MonthlyBudget budget = mBudgetDao.getBudget(userId, month);
            long expense = mRecordDao.sumByTypeAndMonth(userId, Record.TYPE_EXPENSE, month);
            runOnUiThread(() -> {
                if (token != mRefreshToken || isFinishing() || isDestroyed()) {
                    return;
                }
                renderBudget(budget, expense);
            });
        });
    }

    private void renderBudget(MonthlyBudget budget, long expense) {
        mTvBudgetExpense.setText("¥" + MoneyUtil.fenToYuan(expense));

        if (budget == null || budget.getAmount() <= 0) {
            mEtBudgetAmount.setText("");
            mProgress.setProgress(0);
            mProgress.setProgressTintList(ColorStateList.valueOf(
                    ContextCompat.getColor(this, R.color.cl_primary)));
            mTvPercent.setText("--");
            mTvPercent.setTextColor(ContextCompat.getColor(this, R.color.cl_text_secondary));
            mTvBudgetRemain.setText("--");
            mTvBudgetRemain.setTextColor(ContextCompat.getColor(this, R.color.cl_text_secondary));
            mTvBudgetStatus.setText("本月未设置预算");
            mTvBudgetStatus.setTextColor(ContextCompat.getColor(this, R.color.cl_text_secondary));
            mBtnClearBudget.setVisibility(View.GONE);
            clearError();
            updateSaveState();
            return;
        }

        long budgetFen = budget.getAmount();
        mBtnClearBudget.setVisibility(View.VISIBLE);
        long percent = MoneyUtil.usagePercent(expense, budgetFen);
        mProgress.setProgress((int) Math.min(percent, 100));
        mEtBudgetAmount.setText(MoneyUtil.fenToYuan(budgetFen));
        mEtBudgetAmount.setSelection(mEtBudgetAmount.getText().length());

        int colorRes;
        int textColorRes;
        String status;
        String remain;
        if (percent >= 100) {
            colorRes = R.color.cl_expense;
            textColorRes = R.color.cl_error_text;
            status = "超预算提醒：本月支出已超出预算 ¥" + MoneyUtil.fenToYuan(expense - budgetFen);
            remain = "-¥" + MoneyUtil.fenToYuan(expense - budgetFen);
        } else if (percent >= 80) {
            colorRes = R.color.cl_warning;
            textColorRes = R.color.cl_warning_text;
            status = "预算预警：已使用 " + percent + "%，请控制消费";
            remain = "¥" + MoneyUtil.fenToYuan(budgetFen - expense);
        } else {
            colorRes = R.color.cl_primary;
            textColorRes = R.color.cl_primary_text;
            status = "预算使用正常，剩余 ¥" + MoneyUtil.fenToYuan(budgetFen - expense);
            remain = "¥" + MoneyUtil.fenToYuan(budgetFen - expense);
        }
        mProgress.setProgressTintList(ColorStateList.valueOf(
                ContextCompat.getColor(this, colorRes)));
        int textColor = ContextCompat.getColor(this, textColorRes);
        mTvPercent.setText(percent + "%");
        mTvPercent.setTextColor(textColor);
        mTvBudgetRemain.setText(remain);
        mTvBudgetRemain.setTextColor(textColor);
        mTvBudgetStatus.setText(status);
        mTvBudgetStatus.setTextColor(textColor);
        clearError();
        updateSaveState();
    }

    /** yyyy-MM -> yyyy年M月 */
    private String formatMonth(String month) {
        if (month == null) {
            return "";
        }
        String[] parts = month.split("-");
        if (parts.length < 2) {
            return month;
        }
        try {
            return parts[0] + "年" + Integer.parseInt(parts[1]) + "月";
        } catch (NumberFormatException e) {
            return month;
        }
    }

    /** 输入变化：先清除错误态，再按当前内容即时校验并刷新按钮状态 */
    private void onBudgetInputChanged() {
        clearError();
        updateSaveState();
        String input = mEtBudgetAmount.getText().toString().trim();
        if (!input.isEmpty() && !MoneyUtil.isValidAmount(input)) {
            showError("请输入有效金额：大于 0，最多两位小数");
        }
    }

    /** 为空、非数字或 <= 0 时保存按钮置灰不可点击 */
    private void updateSaveState() {
        boolean valid = MoneyUtil.isValidAmount(mEtBudgetAmount.getText().toString());
        mBtnSaveBudget.setEnabled(valid);
        mBtnSaveBudget.setAlpha(valid ? 1f : 0.5f);
    }

    private void showError(String message) {
        mEtBudgetAmount.setBackgroundResource(R.drawable.bg_input_error);
        mTvBudgetError.setText(message);
        mTvBudgetError.setVisibility(View.VISIBLE);
    }

    private void clearError() {
        if (mTvBudgetError.getVisibility() == View.VISIBLE) {
            mEtBudgetAmount.setBackgroundResource(R.drawable.bg_input_field);
            mTvBudgetError.setText("");
            mTvBudgetError.setVisibility(View.GONE);
        }
    }

    /** 预算写入走后台线程，避免主线程执行数据库写操作 */
    private void saveBudget() {
        String input = mEtBudgetAmount.getText().toString().trim();
        long amount = MoneyUtil.yuanToFen(input);
        if (amount == -1) {
            showError("请输入有效金额：大于 0，最多两位小数");
            updateSaveState();
            return;
        }
        if (mSaving) {
            return;
        }
        mSaving = true;
        mBtnSaveBudget.setEnabled(false);
        final long userId = mSession.getUserId();
        final String month = mMonth;
        mExecutor.execute(() -> {
            boolean saved;
            try {
                saved = mBudgetDao.setBudget(userId, month, amount);
            } catch (Exception e) {
                saved = false;
            }
            final boolean success = saved;
            runOnUiThread(() -> {
                mSaving = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                Toast.makeText(this, success ? "预算已保存" : "保存失败",
                        Toast.LENGTH_SHORT).show();
                refresh();
            });
        });
    }

    private void confirmClearBudget() {
        new AlertDialog.Builder(this)
                .setTitle("清除预算")
                .setMessage("确定清除 " + formatMonth(mMonth) + " 的预算吗？")
                .setNegativeButton("取消", null)
                .setPositiveButton("清除", (dialog, which) -> clearBudget())
                .show();
    }

    private void clearBudget() {
        if (mSaving) {
            return;
        }
        mSaving = true;
        mBtnSaveBudget.setEnabled(false);
        final long userId = mSession.getUserId();
        final String month = mMonth;
        mExecutor.execute(() -> {
            boolean cleared;
            try {
                cleared = mBudgetDao.clearBudget(userId, month);
            } catch (Exception e) {
                cleared = false;
            }
            final boolean success = cleared;
            runOnUiThread(() -> {
                mSaving = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (success) {
                    Toast.makeText(this, "预算已清除", Toast.LENGTH_SHORT).show();
                }
                refresh();
            });
        });
    }
}
