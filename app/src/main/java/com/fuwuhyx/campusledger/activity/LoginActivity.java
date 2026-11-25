package com.fuwuhyx.campusledger.activity;

import android.content.Intent;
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
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.db.DbHelper;
import com.fuwuhyx.campusledger.db.UserDao;
import com.fuwuhyx.campusledger.model.User;
import com.fuwuhyx.campusledger.util.PasswordUtil;
import com.fuwuhyx.campusledger.util.SessionManager;

public class LoginActivity extends AppCompatActivity {

    private EditText mEtUsername;
    private EditText mEtPassword;
    private TextView mTvUsernameError;
    private TextView mTvPasswordError;
    private CheckBox mCbRemember;
    private Button mBtnLogin;

    private UserDao mUserDao;
    private SessionManager mSession;
    /** 登录验证进行中标记，防止验证期间输入变化重新启用按钮导致重复提交 */
    private boolean mLoggingIn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mUserDao = new UserDao(DbHelper.getInstance(this));
        mSession = new SessionManager(this);

        // 记住登录：勾选过直接进入首页；用户是否仍有效由首页在后台校验
        if (mSession.isLoggedIn()) {
            if (mSession.isRemember()) {
                goMain();
                return;
            }
            mSession.clear();
        }

        setContentView(R.layout.activity_login);
        bindViews();
        setupPasswordToggle();
        setupWatchers();
        mCbRemember.setChecked(mSession.isRemember());
        updateLoginState();

        mBtnLogin.setOnClickListener(v -> doLogin());
        findViewById(R.id.tv_go_register).setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));
        setupConsentLinks();
    }

    /** 协议名使用可点击文本，点击后打开对应全文页 */
    private void setupConsentLinks() {
        TextView tvConsent = findViewById(R.id.tv_consent);
        String prefix = "登录即表示同意";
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
                startActivity(AgreementActivity.createIntent(LoginActivity.this, type));
            }

            @Override
            public void updateDrawState(@NonNull TextPaint ds) {
                ds.setColor(getColor(R.color.cl_primary_text));
                ds.setUnderlineText(false);
            }
        };
    }

    private void bindViews() {
        mEtUsername = findViewById(R.id.et_username);
        mEtPassword = findViewById(R.id.et_password);
        mTvUsernameError = findViewById(R.id.tv_username_error);
        mTvPasswordError = findViewById(R.id.tv_password_error);
        mCbRemember = findViewById(R.id.cb_remember);
        mBtnLogin = findViewById(R.id.btn_login);
    }

    private void setupPasswordToggle() {
        ImageView eye = findViewById(R.id.iv_eye_password);
        eye.setOnClickListener(v -> togglePassword(mEtPassword, eye));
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

    private void setupWatchers() {
        mEtUsername.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                clearError(mEtUsername, mTvUsernameError);
                updateLoginState();
            }
        });
        mEtPassword.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void afterTextChanged(Editable s) {
                clearError(mEtPassword, mTvPasswordError);
                updateLoginState();
            }
        });
    }

    /** 账号和密码都有内容且未在验证中时才允许点击登录 */
    private void updateLoginState() {
        boolean filled = !TextUtils.isEmpty(mEtUsername.getText().toString().trim())
                && !TextUtils.isEmpty(mEtPassword.getText().toString());
        mBtnLogin.setEnabled(filled && !mLoggingIn);
    }

    private void doLogin() {
        String username = mEtUsername.getText().toString().trim();
        String password = mEtPassword.getText().toString();
        if (TextUtils.isEmpty(username)) {
            showError(mEtUsername, mTvUsernameError, "请输入账号");
            return;
        }
        if (TextUtils.isEmpty(password)) {
            showError(mEtPassword, mTvPasswordError, "请输入密码");
            return;
        }
        if (mLoggingIn) {
            return;
        }
        // PBKDF2 校验耗时较长，放子线程执行，避免阻塞主线程；结果回主线程更新 UI
        mLoggingIn = true;
        mBtnLogin.setEnabled(false);
        new Thread(() -> {
            // 统一提示“账号或密码错误”，避免暴露账号是否存在
            User user = mUserDao.findByUsername(username);
            boolean success = user != null && PasswordUtil.verify(password, user.getPassword());
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                mLoggingIn = false;
                mBtnLogin.setEnabled(true);
                if (!success) {
                    showError(mEtPassword, mTvPasswordError, "账号或密码错误");
                    return;
                }
                mSession.saveLogin(user.getId(), user.getUsername());
                mSession.setRemember(mCbRemember.isChecked());
                goMain();
            });
        }).start();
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

    private void goMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    /** 只关心输入后的统一回调 */
    private abstract static class SimpleWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }
    }
}
