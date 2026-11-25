package com.fuwuhyx.campusledger.activity.profile;

import android.database.sqlite.SQLiteConstraintException;
import android.text.TextUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.db.UserDao;
import com.fuwuhyx.campusledger.model.User;
import com.fuwuhyx.campusledger.util.PasswordUtil;
import com.fuwuhyx.campusledger.util.PhoneUtil;

import java.util.concurrent.ExecutorService;

/** 个人中心的资料类弹窗：编辑资料、修改密码、注销账号二次验证。 */
public final class ProfileEditorDialogs {

    /** 资料保存成功，页面据此同步登录态并刷新资料 */
    public interface EditProfileListener {
        void onProfileSaved(String newUsername);
    }

    /** 密码写入成功，页面据此更新内存中的用户对象 */
    public interface PasswordUpdateListener {
        void onPasswordUpdated(String newHash);
    }

    private final AppCompatActivity mActivity;
    private final UserDao mUserDao;
    private final ExecutorService mExecutor;
    private final ActiveDialogSink mDialogSink;

    public ProfileEditorDialogs(AppCompatActivity activity, UserDao userDao,
                                ExecutorService executor, ActiveDialogSink dialogSink) {
        mActivity = activity;
        mUserDao = userDao;
        mExecutor = executor;
        mDialogSink = dialogSink;
    }

    /** 编辑资料弹窗：用户名 + 性别 + 头像配色，保存后写回 SQLite */
    public void showEditDialog(User user, EditProfileListener listener) {
        View content = mActivity.getLayoutInflater().inflate(R.layout.dialog_edit_profile, null);
        EditText etName = content.findViewById(R.id.et_dialog_username);
        EditText etPhone = content.findViewById(R.id.et_dialog_phone);
        Spinner spGender = content.findViewById(R.id.sp_dialog_gender);
        Spinner spColor = content.findViewById(R.id.sp_dialog_color);

        ArrayAdapter<String> genderAdapter = new ArrayAdapter<>(mActivity,
                android.R.layout.simple_spinner_item, ProfileLabels.GENDERS);
        genderAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spGender.setAdapter(genderAdapter);
        spGender.setSelection(user.getGender());

        ArrayAdapter<String> colorAdapter = new ArrayAdapter<>(mActivity,
                android.R.layout.simple_spinner_item, ProfileLabels.AVATAR_COLORS);
        colorAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spColor.setAdapter(colorAdapter);
        spColor.setSelection(Math.max(0,
                Math.min(user.getAvatarColor(), ProfileLabels.AVATAR_COLORS.length - 1)));

        etName.setText(user.getUsername());
        etName.setSelection(etName.getText().length());
        etPhone.setText(user.getPhone() == null ? "" : user.getPhone());

        AlertDialog dialog = new AlertDialog.Builder(mActivity)
                .setTitle("编辑资料")
                .setView(content)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .create();
        // 自己接管保存按钮，校验失败时不关闭弹窗
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(mActivity, "用户名不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!name.matches("[\\u4e00-\\u9fa5a-zA-Z0-9_]{2,20}")) {
                        Toast.makeText(mActivity, "用户名须为 2-20 位中文、字母、数字或下划线",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    final String phone = etPhone.getText().toString().trim();
                    if (!phone.isEmpty() && !PhoneUtil.isValid(phone)) {
                        Toast.makeText(mActivity, "请输入正确的 11 位手机号",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    final int gender = spGender.getSelectedItemPosition();
                    final int color = spColor.getSelectedItemPosition();
                    final long userId = user.getId();
                    final String newName = name;
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                    mExecutor.execute(() -> {
                        boolean duplicated = mUserDao.existsUsernameExcludeId(newName, userId);
                        int rows = 0;
                        if (!duplicated) {
                            try {
                                rows = mUserDao.updateProfile(userId, newName, phone, gender, color);
                            } catch (SQLiteConstraintException e) {
                                // 并发改名撞唯一索引，预检存在性无法完全避免
                                duplicated = true;
                            }
                        }
                        final boolean conflict = duplicated;
                        final int updated = rows;
                        mActivity.runOnUiThread(() -> {
                            if (mActivity.isFinishing() || mActivity.isDestroyed()) {
                                return;
                            }
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                            if (conflict) {
                                Toast.makeText(mActivity, "该用户名已被占用",
                                        Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if (updated > 0) {
                                listener.onProfileSaved(newName);
                                dialog.dismiss();
                                Toast.makeText(mActivity, "资料已更新",
                                        Toast.LENGTH_SHORT).show();
                            } else {
                                Toast.makeText(mActivity, "保存失败，请重试",
                                        Toast.LENGTH_SHORT).show();
                            }
                        });
                    });
                }));
        mDialogSink.setActiveDialog(dialog);
        dialog.show();
    }

    public void showChangePasswordDialog(User user, PasswordUpdateListener listener) {
        View content = mActivity.getLayoutInflater().inflate(R.layout.dialog_change_password, null);
        EditText etOld = content.findViewById(R.id.et_old_password);
        EditText etNew = content.findViewById(R.id.et_new_password);
        EditText etConfirm = content.findViewById(R.id.et_confirm_new_password);

        AlertDialog dialog = new AlertDialog.Builder(mActivity)
                .setTitle("修改密码")
                .setView(content)
                .setPositiveButton("保存", null)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String oldPassword = etOld.getText().toString();
                    String newPassword = etNew.getText().toString();
                    String confirm = etConfirm.getText().toString();
                    if (TextUtils.isEmpty(oldPassword)) {
                        Toast.makeText(mActivity, "请输入旧密码", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!PasswordUtil.meetsComplexity(newPassword)) {
                        Toast.makeText(mActivity, "新密码须为 6-32 位，且包含数字、小写字母、"
                                + "大写字母中的至少 2 种", Toast.LENGTH_LONG).show();
                        return;
                    }
                    if (newPassword.equals(oldPassword)) {
                        Toast.makeText(mActivity, "新密码不能与旧密码相同",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!newPassword.equals(confirm)) {
                        Toast.makeText(mActivity, "两次输入的新密码不一致",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    long userId = user.getId();
                    String oldHash = user.getPassword();
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                    new Thread(() -> {
                        if (!PasswordUtil.verify(oldPassword, oldHash)) {
                            mActivity.runOnUiThread(() -> {
                                if (!mActivity.isFinishing() && !mActivity.isDestroyed()) {
                                    Toast.makeText(mActivity, "旧密码不正确",
                                            Toast.LENGTH_SHORT).show();
                                    dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                                            .setEnabled(true);
                                }
                            });
                            return;
                        }
                        String newHash = PasswordUtil.hash(newPassword);
                        int rows = mUserDao.updatePassword(userId, newHash);
                        mActivity.runOnUiThread(() -> {
                            if (mActivity.isFinishing() || mActivity.isDestroyed()) {
                                return;
                            }
                            if (rows > 0) {
                                listener.onPasswordUpdated(newHash);
                                dialog.dismiss();
                                Toast.makeText(mActivity, "密码已更新",
                                        Toast.LENGTH_SHORT).show();
                            } else {
                                Toast.makeText(mActivity, "修改失败，请重试",
                                        Toast.LENGTH_SHORT).show();
                                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                            }
                        });
                    }).start();
                }));
        mDialogSink.setActiveDialog(dialog);
        dialog.show();
    }

    /** 注销账号：要求输入正确密码二次验证，成功后由页面清理登录态并跳转 */
    public void showDeletePasswordDialog(User user, Runnable onDeleted) {
        View content = mActivity.getLayoutInflater().inflate(R.layout.dialog_confirm_password, null);
        EditText etPassword = content.findViewById(R.id.et_confirm_password);

        AlertDialog dialog = new AlertDialog.Builder(mActivity)
                .setTitle("验证密码")
                .setView(content)
                .setPositiveButton("确认注销", null)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String password = etPassword.getText().toString();
                    if (TextUtils.isEmpty(password)) {
                        Toast.makeText(mActivity, "请输入账号密码", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    long userId = user.getId();
                    String hash = user.getPassword();
                    setDialogBusy(dialog, true);
                    new Thread(() -> {
                        if (!PasswordUtil.verify(password, hash)) {
                            mActivity.runOnUiThread(() -> {
                                if (!mActivity.isFinishing() && !mActivity.isDestroyed()) {
                                    Toast.makeText(mActivity, "密码不正确，无法注销",
                                            Toast.LENGTH_SHORT).show();
                                    setDialogBusy(dialog, false);
                                }
                            });
                            return;
                        }
                        boolean deleted = mUserDao.deleteUser(userId);
                        mActivity.runOnUiThread(() -> {
                            if (mActivity.isFinishing() || mActivity.isDestroyed()) {
                                return;
                            }
                            if (deleted) {
                                dialog.setCancelable(true);
                                dialog.dismiss();
                                Toast.makeText(mActivity, "账号已注销",
                                        Toast.LENGTH_SHORT).show();
                                onDeleted.run();
                            } else {
                                Toast.makeText(mActivity, "注销失败，请重试",
                                        Toast.LENGTH_SHORT).show();
                                setDialogBusy(dialog, false);
                            }
                        });
                    }).start();
                }));
        mDialogSink.setActiveDialog(dialog);
        dialog.show();
    }

    /** 校验/删除期间锁定弹窗，避免用户取消后后台仍完成注销 */
    private void setDialogBusy(AlertDialog dialog, boolean busy) {
        dialog.setCancelable(!busy);
        dialog.setCanceledOnTouchOutside(!busy);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!busy);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(!busy);
    }
}
