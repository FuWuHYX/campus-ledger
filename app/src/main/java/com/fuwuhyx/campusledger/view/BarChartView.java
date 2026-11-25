package com.fuwuhyx.campusledger.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import com.fuwuhyx.campusledger.R;
import com.fuwuhyx.campusledger.util.MoneyUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * 原生 Canvas 双系列柱状图（收入/支出近六月趋势）。
 * 纵轴刻度按数据自动取 1/2/5 整数步长，金额大小不影响显示。
 */
public class BarChartView extends View {

    private final List<String> mMonths = new ArrayList<>();
    private final List<Long> mIncome = new ArrayList<>();
    private final List<Long> mExpense = new ArrayList<>();

    /** true 时只绘制单系列（如周一至周日日均消费），不显示收支双柱 */
    private boolean mSingleSeries;
    private String mSeriesName = "支出";
    private String mEmptyText = "暂无趋势数据";

    private final Paint mGridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mAxisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLegendPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mIncomePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mExpensePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public BarChartView(Context context) {
        this(context, null);
    }

    public BarChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mGridPaint.setColor(context.getColor(R.color.cl_divider));
        mGridPaint.setStrokeWidth(dp(1));
        mAxisPaint.setColor(context.getColor(R.color.cl_text_secondary));
        mAxisPaint.setTextSize(dp(10));
        mLegendPaint.setColor(context.getColor(R.color.cl_text_primary));
        mLegendPaint.setTextSize(dp(11));
        mHintPaint.setColor(context.getColor(R.color.cl_text_secondary));
        mHintPaint.setTextSize(dp(14));
        mHintPaint.setTextAlign(Paint.Align.CENTER);
        mIncomePaint.setColor(context.getColor(R.color.cl_income));
        mExpensePaint.setColor(context.getColor(R.color.cl_expense));
    }

    public void setData(List<String> months, List<Long> income, List<Long> expense) {
        mSingleSeries = false;
        mEmptyText = "暂无趋势数据";
        mMonths.clear();
        mIncome.clear();
        mExpense.clear();
        if (months != null) {
            mMonths.addAll(months);
        }
        if (income != null) {
            mIncome.addAll(income);
        }
        if (expense != null) {
            mExpense.addAll(expense);
        }
        invalidate();
    }

    /** 单系列柱状图，用于消费周期等场景；values 为空时显示 emptyText */
    public void setSingleSeries(List<String> labels, List<Long> values,
                                String seriesName, String emptyText) {
        mSingleSeries = true;
        mSeriesName = seriesName == null ? "支出" : seriesName;
        mEmptyText = emptyText == null ? "暂无数据" : emptyText;
        mMonths.clear();
        mIncome.clear();
        mExpense.clear();
        if (labels != null) {
            mMonths.addAll(labels);
        }
        if (values != null) {
            mExpense.addAll(values);
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (mMonths.isEmpty()) {
            canvas.drawText(mEmptyText, w / 2f, h / 2f + dp(5), mHintPaint);
            return;
        }
        long max = 0;
        for (long v : mIncome) {
            max = Math.max(max, v);
        }
        for (long v : mExpense) {
            max = Math.max(max, v);
        }
        if (max <= 0) {
            canvas.drawText(mSingleSeries ? mEmptyText : "暂无收支数据",
                    w / 2f, h / 2f + dp(5), mHintPaint);
            return;
        }

        float plotL = dp(44);
        float plotR = w - dp(10);
        float plotT = dp(30);
        float plotB = h - dp(22);
        float plotW = plotR - plotL;
        float plotH = plotB - plotT;

        // 步长至少 1 分，避免极小金额（如单笔 0.01 元）算出 0 导致除零
        long step = Math.max(1L, niceStep(max / 4.0));
        long yMax = step * 4;

        for (int i = 0; i <= 4; i++) {
            float y = plotB - plotH * i / 4f;
            canvas.drawLine(plotL, y, plotR, y, mGridPaint);
            mAxisPaint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(formatYAxis(step * i), plotL - dp(6), y + dp(4), mAxisPaint);
        }

        // 柱体：单系列时每格一根柱，双系列时收入/支出并排
        int n = mMonths.size();
        float groupW = plotW / n;
        // 标签过密时每隔若干天绘制一次，避免每日柱状图文字重叠
        int labelStep = Math.max(1, (int) Math.ceil(n / 8.0));
        for (int i = 0; i < n; i++) {
            float groupL = plotL + groupW * i;
            if (mSingleSeries) {
                long value = i < mExpense.size() ? mExpense.get(i) : 0;
                float barW = groupW * 0.5f;
                float hgt = (float) ((double) value / yMax * plotH);
                canvas.drawRect(groupL + (groupW - barW) / 2f, plotB - hgt,
                        groupL + (groupW + barW) / 2f, plotB, mExpensePaint);
            } else {
                long income = i < mIncome.size() ? mIncome.get(i) : 0;
                long expense = i < mExpense.size() ? mExpense.get(i) : 0;
                float barW = groupW / 4f;
                float incomeH = (float) ((double) income / yMax * plotH);
                float expenseH = (float) ((double) expense / yMax * plotH);
                canvas.drawRect(groupL + groupW * 0.12f, plotB - incomeH,
                        groupL + groupW * 0.12f + barW, plotB, mIncomePaint);
                canvas.drawRect(groupL + groupW * 0.55f, plotB - expenseH,
                        groupL + groupW * 0.55f + barW, plotB, mExpensePaint);
            }
            if (i % labelStep == 0 || i == n - 1) {
                mAxisPaint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(axisLabel(mMonths.get(i)), groupL + groupW / 2f,
                        plotB + dp(16), mAxisPaint);
            }
        }

        float legendY = dp(18);
        mLegendPaint.setTextAlign(Paint.Align.LEFT);
        if (mSingleSeries) {
            canvas.drawRect(plotL, legendY - dp(10), plotL + dp(10), legendY, mExpensePaint);
            canvas.drawText(mSeriesName, plotL + dp(14), legendY, mLegendPaint);
        } else {
            canvas.drawRect(plotL, legendY - dp(10), plotL + dp(10), legendY, mIncomePaint);
            canvas.drawText("收入", plotL + dp(14), legendY, mLegendPaint);
            float x2 = plotL + dp(52);
            canvas.drawRect(x2, legendY - dp(10), x2 + dp(10), legendY, mExpensePaint);
            canvas.drawText("支出", x2 + dp(14), legendY, mLegendPaint);
        }
    }

    /** 取 1/2/5×10^n 的整数步长 */
    private long niceStep(double raw) {
        if (raw <= 0) {
            return 1;
        }
        int pow = (int) Math.floor(Math.log10(raw));
        double base = Math.pow(10, pow);
        double frac = raw / base;
        double nice = frac <= 1 ? 1 : frac <= 2 ? 2 : frac <= 5 ? 5 : 10;
        return (long) (nice * base);
    }

    /** 刻度值整元时省略小数，避免标签过长 */
    private String formatYAxis(long fen) {
        return fen % 100 == 0 ? String.valueOf(fen / 100) : MoneyUtil.fenToYuan(fen);
    }

    /** yyyy-MM 显示为“6月”，其他标签（如“周一”）原样显示 */
    private String axisLabel(String label) {
        if (label != null && label.length() >= 7 && label.charAt(4) == '-') {
            return shortMonth(label);
        }
        return label == null ? "" : label;
    }

    /** 2026-06 -> 6月 */
    private String shortMonth(String month) {
        try {
            return Integer.parseInt(month.substring(5)) + "月";
        } catch (Exception e) {
            return month;
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
