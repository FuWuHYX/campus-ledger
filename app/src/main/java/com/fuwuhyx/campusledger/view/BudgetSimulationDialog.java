package com.fuwuhyx.campusledger.view;

import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.analysis.ForecastResult;
import com.fuwuhyx.campusledger.util.MoneyUtil;

import java.util.LinkedHashMap;
import java.util.Map;

/** 预算模拟对话框：修改只作用于传入的预算快照，确认后由回调写回页面内存。 */
public final class BudgetSimulationDialog {

    public interface OnApplyListener {
        void onApply(Map<String, Long> budgets);
    }

    /** 预测结果可能随后台刷新更新，预览每次取值，避免对话框停留在旧快照 */
    public interface ForecastProvider {
        ForecastResult forecast();
    }

    private final Context mContext;
    private final ForecastProvider mForecastProvider;

    public BudgetSimulationDialog(Context context, ForecastProvider forecastProvider) {
        mContext = context;
        mForecastProvider = forecastProvider;
    }

    public void show(Map<String, Long> current, Map<String, Long> initial,
                     OnApplyListener listener) {
        if (current.isEmpty()) {
            Toast.makeText(mContext, "暂无可模拟的支出分类", Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout container = new LinearLayout(mContext);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(12), dp(20), dp(4));

        final Map<String, EditText> inputs = new LinkedHashMap<>();
        for (Map.Entry<String, Long> entry : current.entrySet()) {
            LinearLayout row = new LinearLayout(mContext);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(6), 0, dp(6));

            TextView name = new TextView(mContext);
            name.setText(entry.getKey());
            name.setTextColor(ContextCompat.getColor(mContext, R.color.cl_text_primary));
            name.setTextSize(14);
            row.addView(name, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            EditText input = new EditText(mContext);
            input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            input.setSingleLine(true);
            input.setText(MoneyUtil.fenToYuan(entry.getValue()));
            input.setSelection(input.getText().length());
            input.setTextSize(14);
            input.setGravity(Gravity.END);
            row.addView(input, new LinearLayout.LayoutParams(dp(120),
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            inputs.put(entry.getKey(), input);
            container.addView(row);
        }

        final TextView preview = new TextView(mContext);
        preview.setTextSize(13);
        preview.setTextColor(ContextCompat.getColor(mContext, R.color.cl_text_secondary));
        preview.setPadding(0, dp(12), 0, dp(4));
        container.addView(preview);

        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updatePreview(inputs, preview);
            }
        };
        for (EditText input : inputs.values()) {
            input.addTextChangedListener(watcher);
        }

        ScrollView scroll = new ScrollView(mContext);
        scroll.addView(container);

        AlertDialog dialog = new AlertDialog.Builder(mContext)
                .setTitle("调整模拟预算（元）")
                .setView(scroll)
                .setPositiveButton("应用", null)
                .setNeutralButton("恢复原始", null)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(d -> {
            updatePreview(inputs, preview);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                Map<String, Long> values = new LinkedHashMap<>();
                for (Map.Entry<String, EditText> entry : inputs.entrySet()) {
                    String text = entry.getValue().getText().toString().trim();
                    long fen;
                    if (text.isEmpty() || isZero(text)) {
                        fen = 0;
                    } else {
                        fen = MoneyUtil.yuanToFen(text);
                        if (fen < 0) {
                            Toast.makeText(mContext, "「" + entry.getKey()
                                    + "」金额格式不正确", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    values.put(entry.getKey(), fen);
                }
                listener.onApply(values);
                dialog.dismiss();
            });
            // 恢复原始预算：仅重置输入框，不关闭对话框，便于继续调整
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                for (Map.Entry<String, EditText> entry : inputs.entrySet()) {
                    Long original = initial.get(entry.getKey());
                    entry.getValue().setText(
                            MoneyUtil.fenToYuan(original == null ? 0 : original));
                }
                updatePreview(inputs, preview);
            });
        });
        dialog.show();
    }

    private void updatePreview(Map<String, EditText> inputs, TextView preview) {
        long total = 0;
        for (EditText input : inputs.values()) {
            String text = input.getText().toString().trim();
            long fen = text.isEmpty() || isZero(text) ? 0 : MoneyUtil.yuanToFen(text);
            if (fen > 0) {
                total += fen;
            }
        }
        ForecastResult forecast = mForecastProvider.forecast();
        long actual = forecast == null ? 0 : forecast.actualFen;
        long forecastFen = forecast != null && forecast.available
                ? forecast.predictedFen : actual;
        String extra;
        if (forecast == null || !forecast.available) {
            extra = "当前月份不可预测";
        } else if (total <= 0) {
            extra = "请设置模拟预算";
        } else if (forecastFen > total) {
            extra = "预计超支 ¥" + MoneyUtil.fenToYuan(forecastFen - total);
        } else {
            extra = "预计结余 ¥" + MoneyUtil.fenToYuan(total - forecastFen);
        }
        preview.setText("模拟总预算 ¥" + MoneyUtil.fenToYuan(total)
                + " · 本月已消费 ¥" + MoneyUtil.fenToYuan(actual) + "\n" + extra);
    }

    private static boolean isZero(String text) {
        try {
            return Double.parseDouble(text) == 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private int dp(int v) {
        return (int) (v * mContext.getResources().getDisplayMetrics().density);
    }
}
