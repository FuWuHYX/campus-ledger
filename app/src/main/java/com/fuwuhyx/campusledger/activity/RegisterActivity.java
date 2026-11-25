package com.fuwuhyx.campusledger.activity;

import android.database.sqlite.SQLiteConstraintException;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.db.DbHelper;
import com.fuwuhyx.campusledger.db.UserDao;
import com.fuwuhyx.campusledger.util.PasswordUtil;
import com.fuwuhyx.campusledger.util.PhoneUtil;

public class RegisterActivity extends AppCompatActivity {

    private EditText mEtUsername;
    private EditText mEtPhone;
    private EditText mEtPassword;
    private EditText mEtConfirm;
    private TextView mTvUsernameError;
    private TextView mTvPhoneError;
    private TextView mTvPasswordError;
    private TextView mTvConfirmError;
    private Button mBtnRegister;
    private Spinner mSpGender;
    private UserDao mUserDao;
    /** 注册写入进行中标记，防止输入变化重新启用按钮导致重复提交 */
    private boolean mRegistering;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        mUserDao = new UserDao(DbHelper.getInstance(this));

        mEtUsername = findViewById(R.id.et_username);
        mEtPhone = findViewById(R.id.et_phone);
        mEtPassword = findViewById(R.id.et_password);
        mEtConfirm = findViewById(R.id.et_confirm);
        mTvUsernameError = findViewById(R.id.tv_username_error);
        mTvPhoneError = findViewById(R.id.tv_phone_error);
        mTvPasswordError = findViewById(R.id.tv_password_error);
        mTvConfirmError = findViewById(R.id.tv_confirm_error);
        mBtnRegister = findViewById(R.id.btn_register);
        mSpGender = findViewById(R.id.sp_gender);
        // 性别下拉：保密/男/女，索引即数据库中的 gender 值 0/1/2
        ArrayAdapter<String> genderAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, new String[]{"保密", "男", "女"});
        genderAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        mSpGender.setAdapter(genderAdapter);

        ImageView eyePassword = findViewById(R.id.iv_eye_password);
        ImageView eyeConfirm = findViewById(R.id.iv_eye_confirm);
        eyePassword.setOnClickListener(v -> togglePassword(mEtPassword, eyePassword));
        eyeConfirm.setOnClickListener(v -> togglePassword(mEtConfirm, eyeConfirm));

        setupWatchers();
        updateRegisterState();
        findViewById(R.id.btn_register).setOnClickListener(v -> doRegister());
        findViewById(R.id.tv_back_login).setOnClickListener(v -> finish());
        setupConsentLinks();
    }

    /** 协议名使用可点击文本，点击后打开对应全文页 */
    private void setupConsentLinks() {
        TextView tvConsent = findViewById(R.id.tv_consent);
        String prefix = "注册即表示同意";
        String agreement = "《用户协议》";
        String middle = "与";
        String privacy = "《隐私政策》";
        SpannableStringBuilder text = new SpannableStringBuilder(prefix + agreement + middle + privacy);

        int agreementStart = prefix.length();
        int privacyStart = agreementStart + agreement.length() + middle.length();
        text.setSpan(policySpan(AgreementActivity.TYPE_AGREEMENT), agreementStart,
                agreementStart + agreement.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(policySpan(AgreementActivity.TYPE_PRIVACY), privacyStart,
                privacyStart + privacy.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        tvConsent.setText(text);
        tvConsent.setMovementMethod(LinkMovementMethod.getInstance());
        tvConsent.setHighlightColor(Color.TRANSPARENT);
    }

    private ClickableSpan policySpan(String type) {
        return new ClickableSpan() {
            @Override
            public void onClick(@NonNull View widget) {
                startActivity(AgreementActivity.createIntent(RegisterActivity.this, type));
            }

            @Override
            public void updateDrawState(@NonNull TextPaint ds) {
                ds.setColor(getColor(R.color.cl_primary_text));
                ds.setUnderlineText(false);
            }
        };
    }

    private void setupWatchers() {
        mEtUsername.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                clearError(mEtUsername, mTvUsernameError);
                updateRegisterState();
            }
        });
        mEtPhone.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                clearError(mEtPhone, mTvPhoneError);
                updateRegisterState();
            }
        });
        mEtPassword.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                clearError(mEtPassword, mTvPasswordError);
                updateRegisterState();
            }
        });
        mEtConfirm.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                clearError(mEtConfirm, mTvConfirmError);
                updateRegisterState();
            }
        });
    }

    /** 用户名格式、密码规则、两次密码一致，且手机号为空或合法时允许注册 */
    private void updateRegisterState() {
        String username = mEtUsername.getText().toString().trim();
        String phone = mEtPhone.getText().toString().trim();
        String password = mEtPassword.getText().toString();
        boolean valid = username.matches("[\\u4e00-\\u9fa5a-zA-Z0-9_]{2,20}")
                && PhoneUtil.isValidOptional(phone)
                && PasswordUtil.meetsComplexity(password)
                && password.equals(mEtConfirm.getText().toString());
        mBtnRegister.setEnabled(valid && !mRegistering);
    }

    private void togglePassword(EditText et, ImageView eye) {
        boolean visible = Boolean.TRUE.equals(et.getTag());
        int selection = et.getSelectionEnd();
        et.setInputType(visible
                ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        et.setSelection(Math.max(selection, 0));
        et.setTag(!visible);
        eye.setImageResource(visible ? R.drawable.ic_eye : R.drawable.ic_eye_off);
    }

    private void doRegister() {
        String username = mEtUsername.getText().toString().trim();
        String phone = mEtPhone.getText().toString().trim();
        String password = mEtPassword.getText().toString();
        String confirm = mEtConfirm.getText().toString();

        if (TextUtils.isEmpty(username)) {
            showError(mEtUsername, mTvUsernameError, "请输入账号");
            return;
        }
        if (!username.matches("[\\u4e00-\\u9fa5a-zA-Z0-9_]{2,20}")) {
            showError(mEtUsername, mTvUsernameError, "账号须为 2-20 位中文、字母、数字或下划线");
            return;
        }
        if (!TextUtils.isEmpty(phone) && !PhoneUtil.isValid(phone)) {
            showError(mEtPhone, mTvPhoneError, "请输入正确的 11 位手机号，或留空");
            return;
        }
        if (!PasswordUtil.meetsComplexity(password)) {
            showError(mEtPassword, mTvPasswordError,
                    "密码须为 6-32 位，且包含数字、小写字母、大写字母中的至少 2 种");
            return;
        }
        if (!password.equals(confirm)) {
            showError(mEtConfirm, mTvConfirmError, "两次输入的密码不一致");
            return;
        }
        if (mRegistering) {
            return;
        }
        // 查重、PBKDF2 哈希与写库耗时较长，放子线程执行；结果回主线程更新 UI
        mRegistering = true;
        mBtnRegister.setEnabled(false);
        new Thread(() -> {
            try {
                // SQLite 查重 + 唯一索引兜底
                if (mUserDao.existsUsername(username)) {
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            showError(mEtUsername, mTvUsernameError, "该账号已被注册");
                        }
                        resetRegistering();
                    });
                    return;
                }
                // 写入用户表：含性别与默认头像配色编号 0；手机号选填，未填时存 null
                mUserDao.registerWithDefaultCategories(username,
                        TextUtils.isEmpty(phone) ? null : phone,
                        PasswordUtil.hash(password),
                        mSpGender.getSelectedItemPosition(), 0);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    Toast.makeText(this, "注册成功，请登录", Toast.LENGTH_SHORT).show();
                    finish();
                });
            } catch (SQLiteConstraintException e) {
                // 并发注册触发唯一索引，按重名提示
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        showError(mEtUsername, mTvUsernameError, "该账号已被注册");
                    }
                    resetRegistering();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(this, "注册失败，请重试", Toast.LENGTH_SHORT).show();
                    }
                    resetRegistering();
                });
            }
        }).start();
    }

    /** 写库失败恢复注册按钮，写库成功则直接关闭页面无需恢复 */
    private void resetRegistering() {
        mRegistering = false;
        updateRegisterState();
    }

    private void showError(EditText et, TextView tvError, String message) {
        et.setBackgroundResource(R.drawable.bg_input_error);
        tvError.setText(message);
        tvError.setVisibility(View.VISIBLE);
    }

    private void clearError(EditText et, TextView tvError) {
        if (tvError.getVisibility() != View.VISIBLE) {
            return;
        }
        et.setBackgroundResource(R.drawable.bg_input_field);
        tvError.setVisibility(View.GONE);
    }

    private abstract static class SimpleWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }
    }
}
