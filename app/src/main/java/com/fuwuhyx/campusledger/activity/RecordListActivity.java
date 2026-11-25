package com.fuwuhyx.campusledger.activity;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.adapter.RecordListAdapter;
import com.fuwuhyx.campusledger.db.CategoryDao;
import com.fuwuhyx.campusledger.db.DbHelper;
import com.fuwuhyx.campusledger.db.RecordDao;
import com.fuwuhyx.campusledger.model.Category;
import com.fuwuhyx.campusledger.model.Record;
import com.fuwuhyx.campusledger.util.BottomNavHelper;
import com.fuwuhyx.campusledger.util.DateUtil;
import com.fuwuhyx.campusledger.util.MoneyUtil;
import com.fuwuhyx.campusledger.util.SessionManager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 记账记录：月份、收支类型、分类三重筛选，支持点击编辑与长按删除。 */
public class RecordListActivity extends AppCompatActivity {

    /** 全部类型 */
    private static final int TYPE_ALL = -1;
    /** 单页条数，滚动到底部附近时自动加载下一页 */
    private static final int PAGE_SIZE = 100;
    private static final long INVALID_AMOUNT = -2;

    private TextView mTvMonth;
    private EditText mEtSearch;
    private TextView mTvAmountFilter;
    private TextView mBtnFilterAll;
    private TextView mBtnFilterExpense;
    private TextView mBtnFilterIncome;
    private TextView mTvCategoryFilter;
    private TextView mTvRecordSummary;
    private TextView mTvEmptyTitle;
    private TextView mTvEmptyHint;
    private View mTvEmpty;
    private ListView mListRecords;
    private RecordListAdapter mAdapter;

    private RecordDao mRecordDao;
    private CategoryDao mCategoryDao;
    private SessionManager mSession;

    private static final String KEY_MONTH = "month";
    private static final String KEY_TYPE = "type";
    private static final String KEY_CATEGORY_ID = "category_id";
    private static final String KEY_CATEGORY_NAME = "category_name";
    private static final String KEY_KEYWORD = "keyword";
    private static final String KEY_MIN_AMOUNT = "min_amount";
    private static final String KEY_MAX_AMOUNT = "max_amount";

    /** 供其它页面带筛选条件进入：月份、收支类型、分类 */
    public static final String EXTRA_MONTH = "extra_month";
    public static final String EXTRA_TYPE = "extra_type";
    public static final String EXTRA_CATEGORY_ID = "extra_category_id";
    public static final String EXTRA_CATEGORY_NAME = "extra_category_name";

    /** null 表示全部月份 */
    private String mMonth;
    private int mType = TYPE_ALL;
    /** -1 表示全部分类 */
    private long mCategoryId = -1;
    private String mCategoryName;
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private boolean mMonthLoading;
    /** 分类筛选弹窗加载中标记，避免重复点击触发多次查询 */
    private boolean mCategoryLoading;
    /** 删除进行中标记，避免重复点击造成多次删除 */
    private boolean mDeleting;
    /** 列表查询序号，防止切换筛选后旧查询结果回写 */
    private int mLoadToken;
    private int mOffset;
    private boolean mHasMore = true;
    private boolean mLoadingPage;
    private String mKeyword;
    private long mMinAmount;
    private long mMaxAmount;
    private final Handler mSearchHandler = new Handler(Looper.getMainLooper());
    private Runnable mSearchTask;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mSession = new SessionManager(this);
        if (!mSession.isLoggedIn()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_record_list);
        BottomNavHelper.bind(this, R.id.nav_records);
        DbHelper helper = DbHelper.getInstance(this);
        mRecordDao = new RecordDao(helper);
        mCategoryDao = new CategoryDao(helper);

        mTvMonth = findViewById(R.id.tv_month);
        mEtSearch = findViewById(R.id.et_search);
        mTvAmountFilter = findViewById(R.id.tv_amount_filter);
        mBtnFilterAll = findViewById(R.id.btn_filter_all);
        mBtnFilterExpense = findViewById(R.id.btn_filter_expense);
        mBtnFilterIncome = findViewById(R.id.btn_filter_income);
        mTvCategoryFilter = findViewById(R.id.tv_category_filter);
        mTvRecordSummary = findViewById(R.id.tv_record_summary);
        mTvEmpty = findViewById(R.id.tv_empty);
        mTvEmptyTitle = findViewById(R.id.tv_empty_title);
        mTvEmptyHint = findViewById(R.id.tv_empty_hint);
        mListRecords = findViewById(R.id.list_records);

        mAdapter = new RecordListAdapter(this, new ArrayList<>());
        mListRecords.setAdapter(mAdapter);
        mListRecords.setEmptyView(mTvEmpty);
        mListRecords.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem,
                                 int visibleItemCount, int totalItemCount) {
                if (totalItemCount > 0
                        && firstVisibleItem + visibleItemCount >= totalItemCount - 3) {
                    loadMore();
                }
            }
        });

        if (savedInstanceState == null) {
            Intent intent = getIntent();
            mMonth = intent.hasExtra(EXTRA_MONTH)
                    ? intent.getStringExtra(EXTRA_MONTH) : DateUtil.currentMonth();
            mType = intent.getIntExtra(EXTRA_TYPE, TYPE_ALL);
            mCategoryId = intent.getLongExtra(EXTRA_CATEGORY_ID, -1);
            mCategoryName = intent.getStringExtra(EXTRA_CATEGORY_NAME);
        } else {
            // 恢复旋转前的筛选条件，月份 null 表示全部月份
            mMonth = savedInstanceState.getString(KEY_MONTH);
            mType = savedInstanceState.getInt(KEY_TYPE, TYPE_ALL);
            mCategoryId = savedInstanceState.getLong(KEY_CATEGORY_ID, -1);
            mCategoryName = savedInstanceState.getString(KEY_CATEGORY_NAME);
            mKeyword = savedInstanceState.getString(KEY_KEYWORD);
            mMinAmount = savedInstanceState.getLong(KEY_MIN_AMOUNT, -1);
            mMaxAmount = savedInstanceState.getLong(KEY_MAX_AMOUNT, -1);
        }
        mTvMonth.setText(mMonth == null ? "全部月份" : mMonth);
        refreshFilterButtons();
        updateCategoryText();
        if (mKeyword != null) {
            mEtSearch.setText(mKeyword);
            mEtSearch.setSelection(mEtSearch.getText().length());
        }
        updateAmountFilterText();
        mEtSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                scheduleSearch(s.toString());
            }
        });
        mTvAmountFilter.setOnClickListener(v -> showAmountFilterDialog());

        findViewById(R.id.tv_back).setOnClickListener(v -> finish());
        mTvMonth.setOnClickListener(v -> showMonthPicker());
        mTvCategoryFilter.setOnClickListener(v -> showCategoryPicker());
        mBtnFilterAll.setOnClickListener(v -> setTypeFilter(TYPE_ALL));
        mBtnFilterExpense.setOnClickListener(v -> setTypeFilter(Record.TYPE_EXPENSE));
        mBtnFilterIncome.setOnClickListener(v -> setTypeFilter(Record.TYPE_INCOME));

        mListRecords.setOnItemClickListener((parent, view, position, id) -> {
            Record record = mAdapter.getItem(position);
            Intent intent = new Intent(this, AddRecordActivity.class);
            intent.putExtra(AddRecordActivity.EXTRA_RECORD_ID, record.getId());
            startActivity(intent);
        });
        mListRecords.setOnItemLongClickListener((parent, view, position, id) -> {
            confirmDelete(mAdapter.getItem(position));
            return true;
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(KEY_MONTH, mMonth);
        outState.putInt(KEY_TYPE, mType);
        outState.putLong(KEY_CATEGORY_ID, mCategoryId);
        outState.putString(KEY_CATEGORY_NAME, mCategoryName);
        outState.putString(KEY_KEYWORD, mKeyword);
        outState.putLong(KEY_MIN_AMOUNT, mMinAmount);
        outState.putLong(KEY_MAX_AMOUNT, mMaxAmount);
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadData();
    }

    @Override
    protected void onDestroy() {
        mSearchHandler.removeCallbacksAndMessages(null);
        mExecutor.shutdownNow();
        super.onDestroy();
    }

    private RecordDao.Filter buildFilter() {
        RecordDao.Filter filter = new RecordDao.Filter();
        filter.month = mMonth;
        filter.type = mType == TYPE_ALL ? null : mType;
        filter.categoryId = mCategoryId > 0 ? mCategoryId : null;
        filter.keyword = mKeyword;
        filter.minAmount = mMinAmount > 0 ? mMinAmount : null;
        filter.maxAmount = mMaxAmount > 0 ? mMaxAmount : null;
        return filter;
    }

    private boolean hasFilter() {
        return mMonth != null || mType != TYPE_ALL || mCategoryId > 0
                || mKeyword != null || mMinAmount > 0 || mMaxAmount > 0;
    }

    /** 首屏查询放后台线程：汇总走聚合 SQL，明细分页加载 */
    private void loadData() {
        final int token = ++mLoadToken;
        final long userId = mSession.getUserId();
        final RecordDao.Filter filter = buildFilter();
        final boolean filtered = hasFilter();
        mOffset = 0;
        mHasMore = true;
        mLoadingPage = true;
        mExecutor.execute(() -> {
            List<Record> records = new ArrayList<>();
            long[] totals = new long[]{0, 0, 0};
            try {
                totals = mRecordDao.sumFiltered(userId, filter);
                records = mRecordDao.listRecordsPage(userId, filter, PAGE_SIZE, 0);
            } catch (Exception e) {
                records = new ArrayList<>();
            }
            final List<Record> data = records;
            final long[] summary = totals;
            runOnUiThread(() -> {
                if (token != mLoadToken) {
                    return;
                }
                mLoadingPage = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                mAdapter.setData(data);
                mOffset = data.size();
                mHasMore = data.size() == PAGE_SIZE;
                mTvRecordSummary.setText("共 " + summary[0] + " 笔 · 支出 ¥"
                        + MoneyUtil.fenToYuan(summary[1]) + " · 收入 ¥"
                        + MoneyUtil.fenToYuan(summary[2]));
                if (summary[0] == 0) {
                    mTvEmptyTitle.setText(filtered
                            ? "没有符合条件的记录" : "暂无记账记录，快去记一笔吧");
                    mTvEmptyHint.setText(filtered
                            ? "试试调整月份、类型、分类、关键词或金额区间"
                            : "点击底部 + 记一笔，开始记录");
                }
            });
        });
    }

    /** 滚动到底部附近时追加下一页，不清空已加载内容 */
    private void loadMore() {
        if (!mHasMore || mLoadingPage) {
            return;
        }
        final int token = mLoadToken;
        final long userId = mSession.getUserId();
        final RecordDao.Filter filter = buildFilter();
        final int offset = mOffset;
        mLoadingPage = true;
        mExecutor.execute(() -> {
            List<Record> page;
            try {
                page = mRecordDao.listRecordsPage(userId, filter, PAGE_SIZE, offset);
            } catch (Exception e) {
                page = new ArrayList<>();
            }
            final List<Record> data = page;
            runOnUiThread(() -> {
                if (token != mLoadToken) {
                    return;
                }
                mLoadingPage = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (data.isEmpty()) {
                    mHasMore = false;
                    return;
                }
                mAdapter.appendData(data);
                mOffset += data.size();
                mHasMore = data.size() == PAGE_SIZE;
            });
        });
    }

    private void setTypeFilter(int type) {
        if (mType != type) {
            // 分类归属特定收支类型，切换类型时重置分类筛选
            mCategoryId = -1;
            mCategoryName = null;
        }
        mType = type;
        refreshFilterButtons();
        updateCategoryText();
        loadData();
    }

    private void refreshFilterButtons() {
        applyChipStyle(mBtnFilterAll, mType == TYPE_ALL);
        applyChipStyle(mBtnFilterExpense, mType == Record.TYPE_EXPENSE);
        applyChipStyle(mBtnFilterIncome, mType == Record.TYPE_INCOME);
    }

    private void applyChipStyle(TextView chip, boolean selected) {
        chip.setBackgroundResource(selected
                ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
        chip.setTextColor(ContextCompat.getColor(this,
                selected ? R.color.white : R.color.cl_text_secondary));
    }

    private void updateCategoryText() {
        boolean active = mCategoryId > 0 && mCategoryName != null;
        mTvCategoryFilter.setText(active ? mCategoryName : "全部分类");
        mTvCategoryFilter.setBackgroundResource(active
                ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
        mTvCategoryFilter.setTextColor(ContextCompat.getColor(this,
                active ? R.color.white : R.color.cl_primary));
    }

    private void scheduleSearch(String input) {
        if (mSearchTask != null) {
            mSearchHandler.removeCallbacks(mSearchTask);
        }
        final String trimmed = input.trim();
        mSearchTask = () -> {
            String target = trimmed.isEmpty() ? null : trimmed;
            boolean same = target == null ? mKeyword == null : target.equals(mKeyword);
            if (same) {
                return;
            }
            mKeyword = target;
            loadData();
        };
        mSearchHandler.postDelayed(mSearchTask, 300);
    }

    private void showAmountFilterDialog() {
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad / 2, pad, 0);

        EditText minInput = buildAmountInput("最低金额（元），可留空");
        EditText maxInput = buildAmountInput("最高金额（元），可留空");
        if (mMinAmount > 0) {
            minInput.setText(MoneyUtil.fenToYuan(mMinAmount));
        }
        if (mMaxAmount > 0) {
            maxInput.setText(MoneyUtil.fenToYuan(mMaxAmount));
        }
        box.addView(minInput);
        box.addView(maxInput);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("金额区间")
                .setView(box)
                .setPositiveButton("确定", null)
                .setNegativeButton("取消", null)
                .setNeutralButton("清除", null)
                .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                long min = parseFilterAmount(minInput.getText().toString());
                long max = parseFilterAmount(maxInput.getText().toString());
                if (min == INVALID_AMOUNT || max == INVALID_AMOUNT) {
                    Toast.makeText(this, "请输入正确的金额（最多两位小数）",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (min > 0 && max > 0 && min > max) {
                    Toast.makeText(this, "最低金额不能大于最高金额",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                mMinAmount = min;
                mMaxAmount = max;
                dialog.dismiss();
                updateAmountFilterText();
                loadData();
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                mMinAmount = -1;
                mMaxAmount = -1;
                dialog.dismiss();
                updateAmountFilterText();
                loadData();
            });
        });
        dialog.show();
    }

    private EditText buildAmountInput(String hint) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setSingleLine(true);
        return input;
    }

    private static long parseFilterAmount(String input) {
        String s = input == null ? "" : input.trim();
        if (s.isEmpty()) {
            return -1;
        }
        long fen = MoneyUtil.yuanToFen(s);
        return fen < 0 ? INVALID_AMOUNT : fen;
    }

    private void updateAmountFilterText() {
        boolean active = mMinAmount > 0 || mMaxAmount > 0;
        if (!active) {
            mTvAmountFilter.setText("金额");
        } else if (mMinAmount > 0 && mMaxAmount > 0) {
            mTvAmountFilter.setText("¥" + amountLabel(mMinAmount)
                    + "-" + amountLabel(mMaxAmount));
        } else if (mMinAmount > 0) {
            mTvAmountFilter.setText("≥¥" + amountLabel(mMinAmount));
        } else {
            mTvAmountFilter.setText("≤¥" + amountLabel(mMaxAmount));
        }
        mTvAmountFilter.setBackgroundResource(active
                ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
        mTvAmountFilter.setTextColor(ContextCompat.getColor(this,
                active ? R.color.white : R.color.cl_primary));
    }

    private static String amountLabel(long fen) {
        return fen % 100 == 0 ? String.valueOf(fen / 100) : MoneyUtil.fenToYuan(fen);
    }

    /** 月份列表查询放后台线程，避免点击时主线程做 DISTINCT 扫描 */
    private void showMonthPicker() {
        if (mMonthLoading) {
            return;
        }
        mMonthLoading = true;
        mTvMonth.setEnabled(false);
        long userId = mSession.getUserId();
        mExecutor.execute(() -> {
            List<String> existing = mRecordDao.listMonths(userId);
            runOnUiThread(() -> {
                mMonthLoading = false;
                mTvMonth.setEnabled(true);
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                showMonthDialog(existing);
            });
        });
    }

    private void showMonthDialog(List<String> existing) {
        List<String> months = new ArrayList<>();
        months.add("全部月份");
        // 以数据库中实际存在的月份为准，更早的账单也能按月筛选
        if (!existing.contains(DateUtil.currentMonth())) {
            existing.add(0, DateUtil.currentMonth());
        }
        months.addAll(existing);
        int checked = mMonth == null ? 0 : months.indexOf(mMonth);
        if (checked < 0) {
            // 当前筛选月份已无记录、不在列表中：同步重置为“全部月份”，保持高亮与实际筛选一致
            mMonth = null;
            mTvMonth.setText("全部月份");
            loadData();
            checked = 0;
        }
        new AlertDialog.Builder(this)
                .setTitle("选择月份")
                .setSingleChoiceItems(months.toArray(new String[0]), checked,
                        (dialog, which) -> {
                            mMonth = which == 0 ? null : months.get(which);
                            mTvMonth.setText(mMonth == null ? "全部月份" : mMonth);
                            dialog.dismiss();
                            loadData();
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 分类查询放后台线程，查询完成回主线程弹出筛选框 */
    private void showCategoryPicker() {
        if (mCategoryLoading) {
            return;
        }
        mCategoryLoading = true;
        final long userId = mSession.getUserId();
        final int type = mType;
        mExecutor.execute(() -> {
            List<Category> expense = new ArrayList<>();
            List<Category> income = new ArrayList<>();
            try {
                if (type == TYPE_ALL || type == Record.TYPE_EXPENSE) {
                    expense = mCategoryDao.listByUserAndType(userId, Category.TYPE_EXPENSE);
                }
                if (type == TYPE_ALL || type == Record.TYPE_INCOME) {
                    income = mCategoryDao.listByUserAndType(userId, Category.TYPE_INCOME);
                }
            } catch (Exception e) {
                // 查询失败时展示空分类，至少保留“全部分类”
            }
            final List<Category> expenseList = expense;
            final List<Category> incomeList = income;
            runOnUiThread(() -> {
                mCategoryLoading = false;
                if (isFinishing() || isDestroyed() || type != mType) {
                    return;
                }
                showCategoryDialog(expenseList, incomeList);
            });
        });
    }

    private void showCategoryDialog(List<Category> expense, List<Category> income) {
        final List<Long> ids = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        ids.add(-1L);
        labels.add("全部分类");
        for (Category category : expense) {
            ids.add(category.getId());
            labels.add(mType == TYPE_ALL
                    ? "支出 · " + category.getName() : category.getName());
        }
        for (Category category : income) {
            ids.add(category.getId());
            labels.add(mType == TYPE_ALL
                    ? "收入 · " + category.getName() : category.getName());
        }
        int checked = 0;
        for (int i = 0; i < ids.size(); i++) {
            if (ids.get(i) == mCategoryId) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle("选择分类")
                .setSingleChoiceItems(labels.toArray(new String[0]), checked,
                        (dialog, which) -> {
                            mCategoryId = ids.get(which);
                            mCategoryName = which == 0 ? null : labels.get(which);
                            updateCategoryText();
                            dialog.dismiss();
                            loadData();
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    private void confirmDelete(Record record) {
        String category = record.getCategoryName() == null ? "未知" : record.getCategoryName();
        new AlertDialog.Builder(this)
                .setTitle("删除记录")
                .setMessage("确定删除「" + category + "」¥"
                        + MoneyUtil.fenToYuan(record.getAmount()) + " 这条记录吗？删除后不可恢复。")
                .setPositiveButton("删除", (dialog, which) -> deleteRecord(record))
                .setNegativeButton("取消", null)
                .show();
    }

    /** 删除走后台线程，避免主线程执行数据库写操作 */
    private void deleteRecord(Record record) {
        if (mDeleting) {
            return;
        }
        mDeleting = true;
        final long recordId = record.getId();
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
                mDeleting = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (deleted > 0) {
                    Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
                    loadData();
                } else {
                    Toast.makeText(this, "删除失败，请重试", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }
}
