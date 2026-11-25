package com.fuwuhyx.campusledger.activity;

import android.content.DialogInterface;
import android.database.sqlite.SQLiteConstraintException;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.adapter.CategoryAdapter;
import com.fuwuhyx.campusledger.db.CategoryDao;
import com.fuwuhyx.campusledger.db.DbHelper;
import com.fuwuhyx.campusledger.db.RecordDao;
import com.fuwuhyx.campusledger.model.Category;
import com.fuwuhyx.campusledger.util.SessionManager;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 分类管理：收支切换、新增/修改/删除自定义分类，默认分类受保护。 */
public class CategoryActivity extends AppCompatActivity implements CategoryAdapter.Listener {

    private static final String KEY_TYPE = "category_type";

    private TextView mBtnTypeExpense;
    private TextView mBtnTypeIncome;
    private ListView mListCategories;
    private View mTvEmpty;
    private CategoryAdapter mAdapter;

    private CategoryDao mCategoryDao;
    private RecordDao mRecordDao;
    private SessionManager mSession;

    private int mType = Category.TYPE_EXPENSE;
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    /** 分类增删改进行中标记，避免重复提交 */
    private boolean mBusy;
    /** 分类列表加载序号，防止切换收支类型后旧结果回写 */
    private int mLoadToken;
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
        setContentView(R.layout.activity_category);
        if (savedInstanceState != null) {
            mType = savedInstanceState.getInt(KEY_TYPE, Category.TYPE_EXPENSE);
        }

        DbHelper helper = DbHelper.getInstance(this);
        mCategoryDao = new CategoryDao(helper);
        mRecordDao = new RecordDao(helper);

        mBtnTypeExpense = findViewById(R.id.btn_type_expense);
        mBtnTypeIncome = findViewById(R.id.btn_type_income);
        mListCategories = findViewById(R.id.list_categories);
        mTvEmpty = findViewById(R.id.tv_empty);

        mAdapter = new CategoryAdapter(this, this);
        mListCategories.setAdapter(mAdapter);
        mListCategories.setEmptyView(mTvEmpty);

        findViewById(R.id.tv_back).setOnClickListener(v -> finish());
        mBtnTypeExpense.setOnClickListener(v -> setType(Category.TYPE_EXPENSE));
        mBtnTypeIncome.setOnClickListener(v -> setType(Category.TYPE_INCOME));
        findViewById(R.id.btn_add_category).setOnClickListener(v -> showAddDialog());

        refreshTypeButtons();
        loadData();
    }

    private void setType(int type) {
        mType = type;
        refreshTypeButtons();
        loadData();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_TYPE, mType);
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

    private void refreshTypeButtons() {
        boolean expense = mType == Category.TYPE_EXPENSE;
        mBtnTypeExpense.setBackgroundResource(expense
                ? R.drawable.bg_chip_selected : R.drawable.bg_chip);
        mBtnTypeExpense.setTextColor(ContextCompat.getColor(this,
                expense ? R.color.white : R.color.cl_text_secondary));
        mBtnTypeIncome.setBackgroundResource(expense
                ? R.drawable.bg_chip : R.drawable.bg_chip_selected);
        mBtnTypeIncome.setTextColor(ContextCompat.getColor(this,
                expense ? R.color.cl_text_secondary : R.color.white));
    }

    /** 分类列表查询放后台线程，避免进入页面或切换收支类型时阻塞 */
    private void loadData() {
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
                mAdapter.setData(data);
            });
        });
    }

    @Override
    public void onEdit(Category category) {
        final EditText input = new EditText(this);
        input.setText(category.getName());
        input.setSelection(category.getName().length());
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("修改分类名称")
                .setView(input)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .create();
        // 校验通过才关闭对话框，避免输入无效时需要重新打开
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "分类名称不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (name.length() > 10) {
                        Toast.makeText(this, "分类名称不超过 10 个字符", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (name.equals(category.getName())) {
                        dialog.dismiss();
                        return;
                    }
                    updateCategoryName(category, name, dialog);
                }));
        mDialog = dialog;
        dialog.show();
    }

    @Override
    public void onDelete(Category category) {
        final long userId = mSession.getUserId();
        final long categoryId = category.getId();
        mExecutor.execute(() -> {
            int count;
            try {
                count = mRecordDao.countByCategoryId(categoryId, userId);
            } catch (Exception e) {
                count = 0;
            }
            final int used = count;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                showDeleteDialog(category, used);
            });
        });
    }

    private void showDeleteDialog(Category category, int count) {
        if (count > 0) {
            mDialog = new AlertDialog.Builder(this)
                    .setTitle("无法删除")
                    .setMessage("分类「" + category.getName() + "」已被 " + count
                            + " 条记账记录使用，请先处理关联记录。")
                    .setPositiveButton("知道了", null)
                    .show();
            return;
        }
        mDialog = new AlertDialog.Builder(this)
                .setTitle("删除分类")
                .setMessage("确定删除分类「" + category.getName() + "」吗？")
                .setPositiveButton("删除", (dialog, which) -> deleteCategory(category, dialog))
                .setNegativeButton("取消", null)
                .show();
    }

    /** 改名走后台线程，id 不变，已有记账记录通过 category_id 继续正确关联 */
    private void updateCategoryName(Category category, String name, AlertDialog dialog) {
        if (mBusy) {
            return;
        }
        mBusy = true;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        final long userId = mSession.getUserId();
        final long categoryId = category.getId();
        mExecutor.execute(() -> {
            int updated;
            boolean duplicated = false;
            try {
                updated = mCategoryDao.updateName(categoryId, userId, name);
            } catch (SQLiteConstraintException e) {
                updated = 0;
                duplicated = true;
            }
            final int rows = updated;
            final boolean conflict = duplicated;
            runOnUiThread(() -> {
                mBusy = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                if (conflict) {
                    Toast.makeText(this, "名称已存在", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (rows > 0) {
                    Toast.makeText(this, "修改成功", Toast.LENGTH_SHORT).show();
                    loadData();
                    dialog.dismiss();
                } else {
                    Toast.makeText(this, "修改失败，请重试", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    /** 删除走后台线程，外键 RESTRICT 冲突在子线程捕获后回主线程提示 */
    private void deleteCategory(Category category, DialogInterface dialog) {
        if (mBusy) {
            return;
        }
        mBusy = true;
        final long userId = mSession.getUserId();
        final long categoryId = category.getId();
        mExecutor.execute(() -> {
            int deleted;
            boolean inUse = false;
            try {
                deleted = mCategoryDao.delete(categoryId, userId);
            } catch (SQLiteConstraintException e) {
                deleted = 0;
                inUse = true;
            }
            final int rows = deleted;
            final boolean conflict = inUse;
            runOnUiThread(() -> {
                mBusy = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                dialog.dismiss();
                if (conflict) {
                    Toast.makeText(this, "分类正被使用", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (rows > 0) {
                    Toast.makeText(this, "已删除", Toast.LENGTH_SHORT).show();
                    loadData();
                } else {
                    Toast.makeText(this, "删除失败，请重试", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void showAddDialog() {
        final EditText input = new EditText(this);
        input.setHint("请输入分类名称");
        String typeLabel = mType == Category.TYPE_EXPENSE ? "支出" : "收入";
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("新增" + typeLabel + "分类")
                .setView(input)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .create();
        // 校验通过才关闭对话框
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "分类名称不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (name.length() > 10) {
                        Toast.makeText(this, "分类名称不超过 10 个字符", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    addCategory(name, dialog);
                }));
        mDialog = dialog;
        dialog.show();
    }

    /** 新增走后台线程，唯一索引冲突在子线程捕获后回主线程提示 */
    private void addCategory(String name, AlertDialog dialog) {
        if (mBusy) {
            return;
        }
        mBusy = true;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        final Category category = new Category(0, mSession.getUserId(), name, mType);
        category.setDefault(false);
        mExecutor.execute(() -> {
            long newId;
            boolean duplicated = false;
            try {
                newId = mCategoryDao.insert(category);
            } catch (SQLiteConstraintException e) {
                newId = -1;
                duplicated = true;
            }
            final long id = newId;
            final boolean conflict = duplicated;
            runOnUiThread(() -> {
                mBusy = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                if (conflict) {
                    Toast.makeText(this, "该类型下已存在同名分类", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (id == -1) {
                    Toast.makeText(this, "新增失败，请重试", Toast.LENGTH_SHORT).show();
                    return;
                }
                Toast.makeText(this, "新增成功", Toast.LENGTH_SHORT).show();
                loadData();
                dialog.dismiss();
            });
        });
    }
}
