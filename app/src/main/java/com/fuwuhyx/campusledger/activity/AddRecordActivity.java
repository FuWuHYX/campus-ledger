package com.fuwuhyx.campusledger.activity;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.db.CategoryDao;
import com.fuwuhyx.campusledger.db.DbHelper;
import com.fuwuhyx.campusledger.db.RecordDao;
import com.fuwuhyx.campusledger.model.Category;
import com.fuwuhyx.campusledger.model.Record;
import com.fuwuhyx.campusledger.util.CategoryIconHelper;
import com.fuwuhyx.campusledger.util.DateUtil;
import com.fuwuhyx.campusledger.util.MoneyUtil;
import com.fuwuhyx.campusledger.util.SessionManager;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 新增与编辑共用页面，Intent 传 record_id，-1 表示新增。 */
public class AddRecordActivity extends AppCompatActivity {

    public static final String EXTRA_RECORD_ID = "record_id";

    private static final String KEY_TYPE = "type";
    private static final String KEY_DATE = "date";
    private static final String KEY_TIME = "time";
    private static final String KEY_PAYMENT = "payment";
    private static final String KEY_CATEGORY_ID = "category_id";
    private static final String KEY_SAVING = "saving";

    private EditText mEtAmount;
    private EditText mEtRemark;
    private TextView mTvDate;
    private TextView mTvTime;
    private TextView mTvTitle;
    private TextView mTvDelete;
    private LinearLayout mLlCategories;
    private LinearLayout mLlPaymentMethods;
    private TextView mTvPaymentLabel;
    private RadioGroup mRgType;
    private Button mBtnSave;

    private RecordDao mRecordDao;
    private CategoryDao mCategoryDao;
    private SessionManager mSession;

    private final List<Category> mCategories = new java.util.ArrayList<>();
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private int mType = Record.TYPE_EXPENSE;
    private long mRecordId = -1;
    private long mSelectedCategoryId = -1;
    /** yyyy-MM-dd */
    private String mDate;
    /** HH:mm */
    private String mTime;
    private String mPaymentMethod;
    /** 保存进行中标记，防止快速重复点击造成重复记账 */
    private boolean mSaving;
    /** 分类加载序号，防止切换类型后旧查询结果覆盖新分类 */
    private int mLoadToken;
    /** 编辑记录待选中的分类，分类异步加载完成后应用 */
    private long mPendingCategoryId = -1;
    /** 当前展示中的弹窗，onDestroy 时统一 dismiss，避免旋转屏幕时 WindowLeaked */
    private AlertDialog mDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mSession = new SessionManager(this);
        if (!mSession.isLoggedIn()) {
            finish();
            return;
        }
        // 保存/删除进行中发生重建（如旋转）：旧实例的写库任务结果无法可靠回传，
        // 直接关闭新实例，避免用户误以为未保存而再次提交同一笔
        if (savedInstanceState != null && savedInstanceState.getBoolean(KEY_SAVING, false)) {
            finish();
            return;
        }
        setContentView(R.layout.activity_add_record);

        DbHelper helper = DbHelper.getInstance(this);
        mRecordDao = new RecordDao(helper);
        mCategoryDao = new CategoryDao(helper);

        mRecordId = getIntent().getLongExtra(EXTRA_RECORD_ID, -1L);
        mTime = savedInstanceState == null
                ? DateUtil.currentTime() : savedInstanceState.getString(KEY_TIME, DateUtil.currentTime());
        mPaymentMethod = savedInstanceState == null
                ? "微信" : savedInstanceState.getString(KEY_PAYMENT, "微信");

        bindViews();
        mTvTime.setText(mTime);
        setupPaymentMethods();
        setupActions();

        if (savedInstanceState != null) {
            mType = savedInstanceState.getInt(KEY_TYPE, mType);
            mDate = savedInstanceState.getString(KEY_DATE, DateUtil.today());
            mSelectedCategoryId = savedInstanceState.getLong(KEY_CATEGORY_ID, -1);
            mTvDate.setText(mDate);
            normalizePaymentMethod();
            setupPaymentMethods();
            updateTypeButtons();
            mTvDate.post(this::loadCategories);
        } else if (mRecordId == -1) {
            mDate = DateUtil.today();
            mTvDate.setText(mDate);
            mTvDate.post(this::loadCategories);
        } else {
            mTvDate.post(this::loadRecord);
        }
        if (savedInstanceState == null && mRecordId == -1) {
            mEtAmount.requestFocus();
            mEtAmount.post(this::showKeyboard);
        }
    }

    private void showKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.showSoftInput(mEtAmount, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_TYPE, mType);
        outState.putString(KEY_DATE, mDate);
        outState.putString(KEY_TIME, mTime);
        outState.putString(KEY_PAYMENT, mPaymentMethod);
        outState.putLong(KEY_CATEGORY_ID, mSelectedCategoryId);
        outState.putBoolean(KEY_SAVING, mSaving);
    }

    private void bindViews() {
        mEtAmount = findViewById(R.id.et_amount);
        mEtRemark = findViewById(R.id.et_remark);
        mTvDate = findViewById(R.id.tv_date);
        mTvTime = findViewById(R.id.tv_time);
        mTvTitle = findViewById(R.id.tv_title);
        mTvDelete = findViewById(R.id.tv_delete);
        mLlCategories = findViewById(R.id.ll_categories);
        mLlPaymentMethods = findViewById(R.id.ll_payment_methods);
        mTvPaymentLabel = findViewById(R.id.tv_payment_label);
        mRgType = findViewById(R.id.rg_type);
        mBtnSave = findViewById(R.id.btn_save);
    }

    private void setupActions() {
        findViewById(R.id.tv_back).setOnClickListener(v -> finish());
        mRgType.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.btn_type_expense) {
                setType(Record.TYPE_EXPENSE);
            } else if (checkedId == R.id.btn_type_income) {
                setType(Record.TYPE_INCOME);
            }
        });
        mTvDate.setOnClickListener(v -> showDatePicker());
        mTvTime.setOnClickListener(v -> showTimePicker());
        mBtnSave.setOnClickListener(v -> saveRecord());
        mEtAmount.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateSaveState();
            }
        });
        updateSaveState();

        boolean isEdit = mRecordId != -1;
        mTvTitle.setText(isEdit ? "编辑记录" : "记一笔");
        if (isEdit) {
            mTvDelete.setVisibility(View.VISIBLE);
            mTvDelete.setOnClickListener(v -> confirmDelete());
        }
    }

    /** 金额、分类、日期、时间、支付方式均有效且未在保存中时才可点击保存 */
    private void updateSaveState() {
        boolean valid = !mSaving
                && MoneyUtil.isValidAmount(mEtAmount.getText().toString())
                && mSelectedCategoryId != -1
                && DateUtil.isValidDate(mDate)
                && DateUtil.isValidTime(mTime)
                && Record.isValidPaymentMethod(mPaymentMethod, mType);
        mBtnSave.setEnabled(valid);
        mBtnSave.setAlpha(valid ? 1f : 0.45f);
    }

    private void setType(int type) {
        if (mType == type) {
            return;
        }
        mType = type;
        mSelectedCategoryId = -1;
        mPendingCategoryId = -1;
        normalizePaymentMethod();
        setupPaymentMethods();
        updateTypeButtons();
        loadCategories();
    }

    /** 切换收支类型后，原方式若不属于当前类型则回到默认“微信” */
    private void normalizePaymentMethod() {
        if (!Record.isValidPaymentMethod(mPaymentMethod, mType)) {
            mPaymentMethod = "微信";
        }
    }

    private String[] currentPaymentMethods() {
        return mType == Record.TYPE_INCOME
                ? Record.INCOME_METHODS : Record.PAYMENT_METHODS;
    }

    private void updateTypeButtons() {
        int targetId = mType == Record.TYPE_EXPENSE
                ? R.id.btn_type_expense
                : R.id.btn_type_income;
        if (mRgType.getCheckedRadioButtonId() != targetId) {
            mRgType.check(targetId);
        }
    }

    /** 分类查询放后台线程，只加载当前用户、当前收支类型的分类 */
    private void loadCategories() {
        final long userId = mSession.getUserId();
        final int type = mType;
        final int token = ++mLoadToken;
        mExecutor.execute(() -> {
            List<Category> categories;
            try {
                categories = mCategoryDao.listByUserAndType(userId, type);
            } catch (Exception e) {
                categories = new java.util.ArrayList<>();
            }
            final List<Category> data = categories;
            runOnUiThread(() -> {
                if (token != mLoadToken || isFinishing() || isDestroyed()) {
                    return;
                }
                mCategories.clear();
                mCategories.addAll(data);
                if (mPendingCategoryId != -1) {
                    mSelectedCategoryId = mPendingCategoryId;
                    mPendingCategoryId = -1;
                }
                renderCategories();
            });
        });
    }

    /** 在主线程渲染分类芯片，分类数据已由 loadCategories 准备好 */
    private void renderCategories() {
        mLlCategories.removeAllViews();
        if (mCategories.isEmpty()) {
            TextView hint = new TextView(this);
            hint.setText("暂无可用分类，请先在分类管理中新增");
            hint.setTextColor(ContextCompat.getColor(this, R.color.cl_text_secondary));
            mLlCategories.addView(hint);
            updateSaveState();
            return;
        }
        int iconSize = getResources().getDimensionPixelSize(R.dimen.icon_chip);
        for (Category category : mCategories) {
            TextView chip = new TextView(this);
            chip.setText(category.getName());
            chip.setTextSize(14);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            Drawable icon = ContextCompat.getDrawable(this,
                    CategoryIconHelper.iconFor(category.getName()));
            if (icon != null) {
                icon = icon.mutate();
                icon.setBounds(0, 0, iconSize, iconSize);
            }
            chip.setCompoundDrawablesRelative(icon, null, null, null);
            chip.setCompoundDrawablePadding(
                    getResources().getDimensionPixelSize(R.dimen.spacing_xs));
            int padH = (int) (getResources().getDimension(R.dimen.spacing_md));
            int padV = (int) (getResources().getDimension(R.dimen.spacing_sm));
            chip.setPadding(padH, padV, padH, padV);
            chip.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
            chip.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (int) getResources().getDimension(R.dimen.spacing_sm);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                mSelectedCategoryId = category.getId();
                refreshChips();
            });
            mLlCategories.addView(chip);
        }
        // 未选择分类时默认选中第一个，减少一次点击
        if (mSelectedCategoryId == -1) {
            mSelectedCategoryId = mCategories.get(0).getId();
        }
        refreshChips();
    }

    private void refreshChips() {
        for (int i = 0; i < mLlCategories.getChildCount(); i++) {
            View child = mLlCategories.getChildAt(i);
            if (!(child instanceof TextView) || i >= mCategories.size()) {
                continue;
            }
            boolean selected = mCategories.get(i).getId() == mSelectedCategoryId;
            child.setBackgroundResource(selected
                    ? R.drawable.bg_chip_selected
                    : R.drawable.bg_chip);
            TextView chip = (TextView) child;
            chip.setTextColor(ContextCompat.getColor(this,
                    selected ? R.color.white : R.color.cl_text_primary));
            Drawable[] icons = chip.getCompoundDrawablesRelative();
            if (icons[0] != null) {
                icons[0].setTint(ContextCompat.getColor(this,
                        selected ? R.color.white : R.color.cl_primary));
            }
        }
        updateSaveState();
    }

    private void setupPaymentMethods() {
        mLlPaymentMethods.removeAllViews();
        mTvPaymentLabel.setText(mType == Record.TYPE_INCOME ? "收入方式" : "支付方式");
        int padH = getResources().getDimensionPixelSize(R.dimen.spacing_md);
        int padV = getResources().getDimensionPixelSize(R.dimen.spacing_sm);
        for (String method : currentPaymentMethods()) {
            TextView chip = new TextView(this);
            chip.setText(method);
            chip.setTextSize(14);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(padH, padV, padH, padV);
            chip.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = getResources().getDimensionPixelSize(R.dimen.spacing_sm);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                mPaymentMethod = method;
                refreshPaymentMethods();
                updateSaveState();
            });
            mLlPaymentMethods.addView(chip);
        }
        refreshPaymentMethods();
    }

    private void refreshPaymentMethods() {
        for (int i = 0; i < mLlPaymentMethods.getChildCount(); i++) {
            TextView chip = (TextView) mLlPaymentMethods.getChildAt(i);
            boolean selected = currentPaymentMethods()[i].equals(mPaymentMethod);
            chip.setBackgroundResource(selected
                    ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
            chip.setTextColor(ContextCompat.getColor(this,
                    selected ? R.color.white : R.color.cl_text_primary));
        }
    }

    private void showTimePicker() {
        int hour;
        int minute;
        if (DateUtil.isValidTime(mTime)) {
            String[] parts = mTime.split(":");
            hour = Integer.parseInt(parts[0]);
            minute = Integer.parseInt(parts[1]);
        } else {
            Calendar cal = Calendar.getInstance();
            hour = cal.get(Calendar.HOUR_OF_DAY);
            minute = cal.get(Calendar.MINUTE);
        }
        TimePickerDialog picker = new TimePickerDialog(this, (view, h, m) -> {
            String picked = String.format(Locale.US, "%02d:%02d", h, m);
            if (DateUtil.today().equals(mDate) && picked.compareTo(DateUtil.currentTime()) > 0) {
                Toast.makeText(this, "不能选择晚于当前的时间", Toast.LENGTH_SHORT).show();
                return;
            }
            mTime = picked;
            mTvTime.setText(mTime);
            updateSaveState();
        }, hour, minute, true);
        picker.show();
    }

    private void showDatePicker() {
        int year;
        int month;
        int day;
        try {
            String[] parts = mDate.split("-");
            year = Integer.parseInt(parts[0]);
            month = Integer.parseInt(parts[1]) - 1;
            day = Integer.parseInt(parts[2]);
        } catch (Exception e) {
            Calendar cal = Calendar.getInstance();
            year = cal.get(Calendar.YEAR);
            month = cal.get(Calendar.MONTH);
            day = cal.get(Calendar.DAY_OF_MONTH);
        }
        DatePickerDialog picker = new DatePickerDialog(this, (view, y, m, d) -> {
            mDate = String.format(java.util.Locale.US, "%04d-%02d-%02d", y, m + 1, d);
            mTvDate.setText(mDate);
            updateSaveState();
        }, year, month, day);
        // 记账日期不可晚于今天
        picker.getDatePicker().setMaxDate(System.currentTimeMillis());
        picker.show();
    }

    /** 编辑模式加载本人记录，查询放后台线程，避免进入页面时阻塞 */
    private void loadRecord() {
        final long userId = mSession.getUserId();
        final long recordId = mRecordId;
        mExecutor.execute(() -> {
            Record record;
            try {
                record = mRecordDao.getById(recordId, userId);
            } catch (Exception e) {
                record = null;
            }
            final Record data = record;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (data == null) {
                    Toast.makeText(this, "记录不存在", Toast.LENGTH_SHORT).show();
                    finish();
                    return;
                }
                applyRecord(data);
            });
        });
    }

    /** 把已加载的记录填充到编辑表单，随后异步加载对应分类 */
    private void applyRecord(Record record) {
        mType = record.getType();
        mDate = record.getRecordDate();
        mTime = DateUtil.isValidTime(record.getRecordTime())
                ? record.getRecordTime() : DateUtil.currentTime();
        mPaymentMethod = Record.isValidPaymentMethod(record.getPaymentMethod(), mType)
                ? record.getPaymentMethod() : "微信";
        mEtAmount.setText(MoneyUtil.fenToYuan(record.getAmount()));
        mEtRemark.setText(record.getRemark());
        mTvDate.setText(mDate);
        mTvTime.setText(mTime);
        mPendingCategoryId = record.getCategoryId();
        setupPaymentMethods();
        updateTypeButtons();
        loadCategories();
    }

    private void saveRecord() {
        if (mSaving) {
            return;
        }
        long amount = MoneyUtil.yuanToFen(mEtAmount.getText().toString());
        if (amount == -1) {
            Toast.makeText(this, "请输入有效金额：大于 0，最多两位小数", Toast.LENGTH_SHORT).show();
            return;
        }
        // 分类归属、收支类型与用户归属由 RecordDao.validateRecord 在写入前统一校验
        if (mSelectedCategoryId == -1) {
            Toast.makeText(this, "请选择有效分类", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!DateUtil.isValidDate(mDate)) {
            Toast.makeText(this, "请选择有效日期", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!DateUtil.isValidTime(mTime)) {
            Toast.makeText(this, "请选择有效时间", Toast.LENGTH_SHORT).show();
            return;
        }
        // 先选时间后改日期时，可能落在“今天但晚于当前”的组合上
        if (DateUtil.today().equals(mDate) && mTime.compareTo(DateUtil.currentTime()) > 0) {
            Toast.makeText(this, "记账时间不能晚于当前时间", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!Record.isValidPaymentMethod(mPaymentMethod, mType)) {
            Toast.makeText(this, mType == Record.TYPE_INCOME ? "请选择收入方式" : "请选择支付方式",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String remark = mEtRemark.getText().toString().trim();

        // 进入写入阶段后立即锁定按钮，数据库成功返回前不会再次响应点击
        mSaving = true;
        mBtnSave.setEnabled(false);

        // 当前输入在主线程取好，数据库读写放后台线程，避免阻塞 UI
        final long userId = mSession.getUserId();
        final long recordId = mRecordId;
        final int type = mType;
        final long amountFen = amount;
        final long categoryId = mSelectedCategoryId;
        final String date = mDate;
        final String time = mTime;
        final String paymentMethod = mPaymentMethod;
        final String remarkText = remark;

        mExecutor.execute(() -> {
            boolean success = false;
            boolean notFound = false;
            String error = null;
            try {
                if (recordId == -1) {
                    Record record = buildRecord(userId, type, amountFen, categoryId,
                            date, time, paymentMethod, remarkText);
                    success = mRecordDao.insert(record) != -1;
                } else {
                    Record record = mRecordDao.getById(recordId, userId);
                    if (record == null) {
                        notFound = true;
                    } else {
                        record.setType(type);
                        record.setAmount(amountFen);
                        record.setCategoryId(categoryId);
                        record.setRecordDate(date);
                        record.setRecordTime(time);
                        record.setPaymentMethod(paymentMethod);
                        record.setRemark(remarkText);
                        success = mRecordDao.update(record) > 0;
                    }
                }
            } catch (IllegalArgumentException e) {
                error = e.getMessage();
            } catch (Exception e) {
                success = false;
            }
            final boolean saved = success;
            final boolean missing = notFound;
            final String message = error;
            runOnUiThread(() -> onSaveFinished(recordId == -1, saved, message, missing));
        });
    }

    private Record buildRecord(long userId, int type, long amountFen, long categoryId,
                               String date, String time, String paymentMethod, String remark) {
        Record record = new Record();
        record.setUserId(userId);
        record.setType(type);
        record.setAmount(amountFen);
        record.setCategoryId(categoryId);
        record.setRecordDate(date);
        record.setRecordTime(time);
        record.setPaymentMethod(paymentMethod);
        record.setRemark(remark);
        return record;
    }

    /** 写库结果回到主线程处理：先复位保存状态，再决定提示或关闭页面 */
    private void onSaveFinished(boolean isNew, boolean success, String errorMessage,
                                boolean notFound) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        mSaving = false;
        updateSaveState();
        if (notFound) {
            Toast.makeText(this, "记录不存在", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (!success) {
            Toast.makeText(this, errorMessage == null ? "保存失败，请重试" : errorMessage,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "保存成功", Toast.LENGTH_SHORT).show();
        if (isNew) {
            // 新增完成后回到记账记录列表：CLEAR_TOP 复用栈中已有列表，避免重复实例
            Intent intent = new Intent(this, RecordListActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(intent);
        }
        finish();
    }

    private void confirmDelete() {
        mDialog = new AlertDialog.Builder(this)
                .setTitle("删除记录")
                .setMessage("确定删除这条记录吗？删除后不可恢复。")
                .setPositiveButton("删除", (dialog, which) -> deleteRecord())
                .setNegativeButton("取消", null)
                .show();
    }

    /** 删除同样走后台线程，避免在主线程执行数据库写操作 */
    private void deleteRecord() {
        mSaving = true;
        mBtnSave.setEnabled(false);
        final long recordId = mRecordId;
        final long userId = mSession.getUserId();
        mExecutor.execute(() -> {
            int rows;
            try {
                rows = mRecordDao.delete(recordId, userId);
            } catch (Exception e) {
                rows = 0;
            }
            final int deleted = rows;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (deleted > 0) {
                    Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
                    finish();
                } else {
                    mSaving = false;
                    updateSaveState();
                    Toast.makeText(this, "删除失败，请重试", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    @Override
    protected void onDestroy() {
        mLoadToken++;
        if (mDialog != null && mDialog.isShowing()) {
            mDialog.dismiss();
        }
        mExecutor.shutdownNow();
        super.onDestroy();
    }
}
