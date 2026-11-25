package com.fuwuhyx.campusledger.activity;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.fuwuhyx.campusledger.R;

/**
 * 用户协议 / 隐私政策展示页，通过 {@link #EXTRA_TYPE} 区分内容。
 */
public class AgreementActivity extends AppCompatActivity {

    public static final String EXTRA_TYPE = "extra_type";
    public static final String TYPE_AGREEMENT = "agreement";
    public static final String TYPE_PRIVACY = "privacy";

    public static Intent createIntent(Context context, String type) {
        return new Intent(context, AgreementActivity.class).putExtra(EXTRA_TYPE, type);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_agreement);

        boolean isPrivacy = TYPE_PRIVACY.equals(getIntent().getStringExtra(EXTRA_TYPE));

        TextView title = findViewById(R.id.tv_page_title);
        TextView content = findViewById(R.id.tv_content);
        title.setText(isPrivacy ? R.string.privacy_policy_title : R.string.user_agreement_title);

        String[] paragraphs = getResources().getStringArray(
                isPrivacy ? R.array.privacy_policy_paragraphs : R.array.user_agreement_paragraphs);
        content.setText(TextUtils.join("\n\n", paragraphs));

        findViewById(R.id.tv_back).setOnClickListener(v -> finish());
    }
}
