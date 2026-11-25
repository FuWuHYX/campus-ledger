package com.fuwuhyx.campusledger.activity;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.app.AppCompatActivity;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.activity.profile.ProfileEditorDialogs;
import com.fuwuhyx.campusledger.activity.profile.ProfileLabels;
import com.fuwuhyx.campusledger.activity.profile.ProfileTransferController;
import com.fuwuhyx.campusledger.db.BackupManager;
import com.fuwuhyx.campusledger.db.DbHelper;
import com.fuwuhyx.campusledger.db.DemoDataGenerator;
import com.fuwuhyx.campusledger.db.RecordDao;
import com.fuwuhyx.campusledger.db.UserDao;
import com.fuwuhyx.campusledger.model.User;
import com.fuwuhyx.campusledger.util.BottomNavHelper;
import com.fuwuhyx.campusledger.util.SessionManager;
import com.fuwuhyx.campusledger.util.ThemeHelper;
import com.fuwuhyx.campusledger.view.AvatarView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ProfileActivity extends AppCompatActivity {

    private UserDao mUserDao;
    private RecordDao mRecordDao;
    private BackupManager mBackupManager;
    private SessionManager mSession;
    private AvatarView mAvatarView;
    private TextView mTvUsername;
    private TextView mTvGender;
    private TextView mTvAvatarColor;
    private TextView mTvUserId;
    private TextView mTvPhone;
    private TextView mTvCreatedAt;
    private TextView mTvThemeMode;
    private User mUser;
    private boolean mDemoRunning;
    /** 用户资料加载序号，防止连续 onResume 时旧结果覆盖新结果 */
    private int mUserLoadToken;
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private ProfileEditorDialogs mEditorDialogs;
    private ProfileTransferController mTransfer;
    /** 当前展示中的弹窗，onDestroy 时统一 dismiss，避免旋转屏幕时 WindowLeaked */
    private AlertDialog mDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mUserDao = new UserDao(DbHelper.getInstance(this));
        mRecordDao = new RecordDao(DbHelper.getInstance(this));
        mBackupManager = new BackupManager(DbHelper.getInstance(this));
        mSession = new SessionManager(this);
        if (!mSession.isLoggedIn()) {
            goLogin();
            return;
        }
        setContentView(R.layout.activity_profile);
        BottomNavHelper.bind(this, R.id.nav_profile);

        mEditorDialogs = new ProfileEditorDialogs(this, mUserDao, mExecutor,
                dialog -> mDialog = dialog);
        mTransfer = new ProfileTransferController(this, mRecordDao, mBackupManager, mSession,
                mExecutor, dialog -> mDialog = dialog);

        mAvatarView = findViewById(R.id.avatar_view);
        mTvUsername = findViewById(R.id.tv_username);
        mTvGender = findViewById(R.id.tv_gender);
        mTvAvatarColor = findViewById(R.id.tv_avatar_color);
        mTvUserId = findViewById(R.id.tv_user_id);
        mTvPhone = findViewById(R.id.tv_phone);
        mTvCreatedAt = findViewById(R.id.tv_created_at);
        mTvThemeMode = findViewById(R.id.tv_theme_mode);
        mTvThemeMode.setText(ThemeHelper.label(ThemeHelper.getMode(this)));

        findViewById(R.id.tv_back).setOnClickListener(v -> finish());
        findViewById(R.id.row_budget).setOnClickListener(v ->
                startActivity(new Intent(this, BudgetActivity.class)));
        findViewById(R.id.row_category).setOnClickListener(v ->
                startActivity(new Intent(this, CategoryActivity.class)));
        findViewById(R.id.row_change_password).setOnClickListener(v -> {
            if (mUser == null) {
                Toast.makeText(this, "资料加载中，请稍后重试", Toast.LENGTH_SHORT).show();
                return;
            }
            mEditorDialogs.showChangePasswordDialog(mUser, hash -> mUser.setPassword(hash));
        });
        findViewById(R.id.row_theme).setOnClickListener(v -> showThemeDialog());
        findViewById(R.id.card_user).setOnClickListener(v -> {
            if (mUser == null) {
                Toast.makeText(this, "资料加载中，请稍后重试", Toast.LENGTH_SHORT).show();
                return;
            }
            mEditorDialogs.showEditDialog(mUser, newName -> {
                mSession.updateUsername(newName);
                loadUser();
            });
        });
        findViewById(R.id.btn_logout).setOnClickListener(v -> confirmLogout());
        findViewById(R.id.btn_delete_account).setOnClickListener(v -> confirmDeleteAccount());

        findViewById(R.id.btn_demo_generate).setOnClickListener(v -> showGenerateDemoDialog());
        findViewById(R.id.btn_demo_clear).setOnClickListener(v -> showClearDemoDialog());
        findViewById(R.id.row_export).setOnClickListener(v -> mTransfer.startExport());
        findViewById(R.id.row_import).setOnClickListener(v -> mTransfer.startImport());
    }

    private void showThemeDialog() {
        final int[] modes = {ThemeHelper.MODE_FOLLOW_SYSTEM, ThemeHelper.MODE_LIGHT,
                ThemeHelper.MODE_DARK};
        final String[] items = {"跟随系统", "浅色", "深色"};
        int mode = ThemeHelper.getMode(this);
        int checked = 0;
        for (int i = 0; i < modes.length; i++) {
            if (modes[i] == mode) {
                checked = i;
                break;
            }
        }
        mDialog = new AlertDialog.Builder(this)
                .setTitle("主题外观")
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    dialog.dismiss();
                    applyTheme(modes[which]);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 保存并立即套用；模式变化后 AppCompat 会自动重建当前界面 */
    private void applyTheme(int mode) {
        if (ThemeHelper.getMode(this) == mode) {
            return;
        }
        ThemeHelper.saveMode(this, mode);
        AppCompatDelegate.setDefaultNightMode(mode);
    }

    private void showGenerateDemoDialog() {
        long userId = mSession.getUserId();
        new Thread(() -> {
            boolean hasDemo = DemoDataGenerator.hasDemoData(this, userId);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                String message = hasDemo
                        ? "当前账号已有演示数据。重新生成会先删除旧演示数据，再写入约数百笔"
                        + "最近四个月的模拟账单。真实账单不受影响。"
                        : "将为当前账号生成约数百笔最近四个月的模拟账单，"
                        + "用于测试记账、统计和智能分析。真实账单不受影响。";
                mDialog = new AlertDialog.Builder(this)
                        .setTitle(hasDemo ? "重新生成演示数据" : "生成演示数据")
                        .setMessage(message)
                        .setPositiveButton(hasDemo ? "重新生成" : "生成",
                                (dialog, which) -> generateDemoData())
                        .setNegativeButton("取消", null)
                        .show();
            });
        }).start();
    }

    private void generateDemoData() {
        if (mDemoRunning) {
            return;
        }
        setDemoRunning(true);
        long userId = mSession.getUserId();
        Toast.makeText(this, "正在生成演示数据…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                int count = DemoDataGenerator.generate(this, userId);
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(this, "已生成 " + count + " 笔演示账单",
                                Toast.LENGTH_LONG).show();
                    }
                    setDemoRunning(false);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        String reason = e.getMessage() == null ? "未知错误" : e.getMessage();
                        Toast.makeText(this, "生成失败：" + reason, Toast.LENGTH_LONG).show();
                    }
                    setDemoRunning(false);
                });
            }
        }).start();
    }

    /** 生成/清除期间禁用两个按钮，避免并发执行 */
    private void setDemoRunning(boolean running) {
        mDemoRunning = running;
        View generate = findViewById(R.id.btn_demo_generate);
        View clear = findViewById(R.id.btn_demo_clear);
        generate.setEnabled(!running);
        clear.setEnabled(!running);
        generate.setAlpha(running ? 0.5f : 1f);
        clear.setAlpha(running ? 0.5f : 1f);
    }

    private void showClearDemoDialog() {
        mDialog = new AlertDialog.Builder(this)
                .setTitle("清除演示数据")
                .setMessage("仅删除当前账号的演示账单，真实账单不会受影响。")
                .setPositiveButton("清除", (dialog, which) -> clearDemoData())
                .setNegativeButton("取消", null)
                .show();
    }

    private void clearDemoData() {
        if (mDemoRunning) {
            return;
        }
        setDemoRunning(true);
        long userId = mSession.getUserId();
        Toast.makeText(this, "正在清除演示数据…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                int deleted = DemoDataGenerator.clear(this, userId);
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(this, "已清除 " + deleted + " 笔演示账单",
                                Toast.LENGTH_LONG).show();
                    }
                    setDemoRunning(false);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        String reason = e.getMessage() == null ? "未知错误" : e.getMessage();
                        Toast.makeText(this, "清除失败：" + reason, Toast.LENGTH_LONG).show();
                    }
                    setDemoRunning(false);
                });
            }
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadUser();
    }

    /** 用户资料查询放后台线程，避免个人中心进入或返回时阻塞主线程 */
    private void loadUser() {
        final long userId = mSession.getUserId();
        final int token = ++mUserLoadToken;
        mExecutor.execute(() -> {
            User user = mUserDao.findById(userId);
            runOnUiThread(() -> {
                if (token != mUserLoadToken || isFinishing() || isDestroyed()) {
                    return;
                }
                if (user == null) {
                    mSession.clear();
                    goLogin();
                    return;
                }
                mUser = user;
                renderUser(user);
            });
        });
    }

    /** 把用户资料渲染到个人中心，全部字段已在主线程就绪 */
    private void renderUser(User user) {
        mAvatarView.setUser(user.getUsername(), user.getAvatarColor());
        mTvUsername.setText(user.getUsername());
        int gender = user.getGender();
        mTvGender.setText("性别 · "
                + ProfileLabels.GENDERS[gender >= 0 && gender < ProfileLabels.GENDERS.length
                ? gender : 0]);
        int colorIndex = Math.max(0,
                Math.min(user.getAvatarColor(), ProfileLabels.AVATAR_COLORS.length - 1));
        mTvAvatarColor.setText(ProfileLabels.AVATAR_COLORS[colorIndex] + "头像");
        String accountNo = user.getAccountNo();
        mTvUserId.setText(accountNo == null || accountNo.trim().isEmpty()
                ? UserDao.formatAccountNo(user.getId()) : accountNo);
        String phone = user.getPhone();
        mTvPhone.setText(phone == null || phone.trim().isEmpty() ? "未绑定" : phone);
        String createdAt = user.getCreatedAt();
        if (createdAt == null || createdAt.trim().isEmpty()) {
            mTvCreatedAt.setText("未知");
        } else {
            mTvCreatedAt.setText(createdAt.length() > 10 ? createdAt.substring(0, 10) : createdAt);
        }
    }

    private void confirmLogout() {
        mDialog = new AlertDialog.Builder(this)
                .setTitle("退出登录")
                .setMessage("确定退出当前账号吗？")
                .setPositiveButton("退出", (dialog, which) -> {
                    // 清除 SharedPreferences 登录状态后回到登录页
                    mSession.clear();
                    goLogin();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 注销账号：先提示后果，再要求输入正确密码二次验证 */
    private void confirmDeleteAccount() {
        mDialog = new AlertDialog.Builder(this)
                .setTitle("注销账号")
                .setMessage("注销后将永久删除该账号及其全部账单、分类和预算数据，"
                        + "此操作不可恢复，请谨慎确认。")
                .setPositiveButton("继续", (dialog, which) -> showDeletePasswordDialog())
                .setNegativeButton("取消", null)
                .show();
    }

    private void showDeletePasswordDialog() {
        if (mUser == null) {
            Toast.makeText(this, "账号信息异常，请重新登录", Toast.LENGTH_SHORT).show();
            return;
        }
        mEditorDialogs.showDeletePasswordDialog(mUser, () -> {
            mSession.clear();
            goLogin();
        });
    }

    @Override
    protected void onDestroy() {
        mUserLoadToken++;
        if (mDialog != null && mDialog.isShowing()) {
            mDialog.dismiss();
        }
        mExecutor.shutdownNow();
        super.onDestroy();
    }

    private void goLogin() {
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
