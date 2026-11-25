package com.fuwuhyx.campusledger.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.fuwuhyx.campusledger.R;

import java.util.ArrayList;
import java.util.List;

/** 原生 Canvas 环形占比图，中心显示总额，扇区按金额比例绘制。 */
public class PieChartView extends View {

    public interface OnSliceClickListener {
        void onSliceClick(int index);
    }

    /** 单个扇区数据 */
    public static class Slice {
        public final String label;
        public final long amount;
        public final int color;

        public Slice(String label, long amount, int color) {
            this.label = label;
            this.amount = amount;
            this.color = color;
        }
    }

    private final List<Slice> mSlices = new ArrayList<>();
    private final Paint mArcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mValuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mEmptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private String mCenterTitle = "";
    private String mCenterText = "";
    private OnSliceClickListener mListener;
    private final List<float[]> mAngles = new ArrayList<>();
    private float mCx;
    private float mCy;
    private float mRadius;
    private float mInnerRadius;

    public PieChartView(Context context) {
        this(context, null);
    }

    public PieChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mTextPaint.setColor(context.getColor(R.color.cl_text_secondary));
        mTextPaint.setTextSize(dp(12));
        mTextPaint.setTextAlign(Paint.Align.CENTER);
        mValuePaint.setColor(context.getColor(R.color.cl_text_primary));
        mValuePaint.setTextSize(dp(16));
        mValuePaint.setTextAlign(Paint.Align.CENTER);
        mValuePaint.setFakeBoldText(true);
        mEmptyPaint.setColor(context.getColor(R.color.cl_text_secondary));
        mEmptyPaint.setTextSize(dp(14));
        mEmptyPaint.setTextAlign(Paint.Align.CENTER);
    }

    /** slices 为空时自动显示空数据提示 */
    public void setData(List<Slice> slices, String centerTitle, String centerText) {
        mSlices.clear();
        if (slices != null) {
            mSlices.addAll(slices);
        }
        mAngles.clear();
        mCenterTitle = centerTitle == null ? "" : centerTitle;
        mCenterText = centerText == null ? "" : centerText;
        invalidate();
    }

    public void setOnSliceClickListener(OnSliceClickListener listener) {
        mListener = listener;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mListener == null || mSlices.isEmpty()) {
            return super.onTouchEvent(event);
        }
        if (event.getActionMasked() != MotionEvent.ACTION_UP) {
            return true;
        }
        int index = findSliceAt(event.getX(), event.getY());
        if (index < 0) {
            return false;
        }
        performClick();
        mListener.onSliceClick(index);
        return true;
    }

    private int findSliceAt(float x, float y) {
        float dx = x - mCx;
        float dy = y - mCy;
        float distance = (float) Math.sqrt(dx * dx + dy * dy);
        if (distance < mInnerRadius || distance > mRadius) {
            return -1;
        }
        float angle = (float) Math.toDegrees(Math.atan2(dy, dx));
        angle = (angle + 90f + 360f) % 360f;
        for (int i = 0; i < mAngles.size(); i++) {
            float start = mAngles.get(i)[0];
            float end = start + mAngles.get(i)[1];
            if (angle >= start && angle < end) {
                return i;
            }
            if (end > 360f && angle < end - 360f) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        mAngles.clear();

        long total = 0;
        for (Slice slice : mSlices) {
            total += slice.amount;
        }
        if (mSlices.isEmpty() || total <= 0) {
            canvas.drawText("本月暂无支出数据", cx, cy + dp(5), mEmptyPaint);
            return;
        }

        float radius = Math.min(w, h) / 2f - dp(10);
        mCx = cx;
        mCy = cy;
        mRadius = radius;
        mInnerRadius = radius * 0.6f;
        float startAngle = -90f;
        for (int i = 0; i < mSlices.size(); i++) {
            Slice slice = mSlices.get(i);
            // 末扇区用剩余角度补齐，避免浮点累计误差留缝
            float sweep = i == mSlices.size() - 1
                    ? 270f - startAngle
                    : slice.amount * 360f / total;
            mArcPaint.setColor(slice.color);
            canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius,
                    startAngle, sweep, true, mArcPaint);
            mAngles.add(new float[]{(startAngle + 90f + 360f) % 360f, sweep});
            startAngle += sweep;
        }

        float inner = radius * 0.6f;
        mArcPaint.setColor(getContext().getColor(R.color.cl_surface));
        canvas.drawCircle(cx, cy, inner, mArcPaint);

        canvas.drawText(mCenterTitle, cx, cy - dp(4), mTextPaint);
        if (!mCenterText.isEmpty()) {
            canvas.drawText(mCenterText, cx, cy + dp(16), mValuePaint);
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }
}
