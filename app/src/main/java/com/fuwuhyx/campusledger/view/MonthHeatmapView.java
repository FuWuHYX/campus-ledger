package com.fuwuhyx.campusledger.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.fuwuhyx.campusledger.R;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Locale;

public class MonthHeatmapView extends View {

    public interface OnDayClickListener {
        void onDayClick(String date);
    }

    private static final String[] WEEK_LABELS = {"一", "二", "三", "四", "五", "六", "日"};
    private static final int[] LEVEL_ALPHA = {0, 45, 90, 150, 215};

    private final Paint mCellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mCell = new RectF();

    private final int mBaseColor;
    private final int mEmptyColor;
    private final int mTextColor;
    private final int mSecondaryColor;

    private String mMonth = "";
    private final long[] mDaily = new long[32];
    private long mMax;
    private int mDays;
    private int mFirstOffset;
    private OnDayClickListener mListener;

    public MonthHeatmapView(Context context) {
        this(context, null);
    }

    public MonthHeatmapView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mBaseColor = context.getColor(R.color.cl_primary);
        mEmptyColor = context.getColor(R.color.cl_bg);
        mTextColor = context.getColor(R.color.cl_text_primary);
        mSecondaryColor = context.getColor(R.color.cl_text_secondary);

        mTextPaint.setTextAlign(Paint.Align.CENTER);
        mTextPaint.setTextSize(dp(12));
        mLabelPaint.setTextAlign(Paint.Align.CENTER);
        mLabelPaint.setTextSize(dp(11));
        mLabelPaint.setColor(mSecondaryColor);
    }

    public void setOnDayClickListener(OnDayClickListener listener) {
        mListener = listener;
    }

    public void setData(String month, long[] daily, long max) {
        mMonth = month == null ? "" : month;
        Arrays.fill(mDaily, 0);
        if (daily != null) {
            System.arraycopy(daily, 0, mDaily, 0, Math.min(daily.length, mDaily.length));
        }
        mMax = Math.max(0, max);
        resolveMonthBounds();
        requestLayout();
        invalidate();
    }

    private void resolveMonthBounds() {
        mDays = 0;
        mFirstOffset = 0;
        if (mMonth.length() != 7) {
            return;
        }
        try {
            int year = Integer.parseInt(mMonth.substring(0, 4));
            int month = Integer.parseInt(mMonth.substring(5, 7));
            Calendar calendar = Calendar.getInstance();
            calendar.clear();
            calendar.set(year, month - 1, 1);
            mDays = calendar.getActualMaximum(Calendar.DAY_OF_MONTH);
            mFirstOffset = (calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7;
        } catch (NumberFormatException e) {
            mDays = 0;
        }
    }

    private int rowCount() {
        return mDays <= 0 ? 0 : (mFirstOffset + mDays + 6) / 7;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        if (width <= 0) {
            width = dp(280);
        }
        float cellSize = width / 7f;
        int rows = Math.max(1, rowCount());
        int height = (int) Math.ceil(dp(22) + rows * cellSize + dp(30));
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (mDays <= 0) {
            mLabelPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("暂无日历数据", getWidth() / 2f, getHeight() / 2f, mLabelPaint);
            return;
        }
        float cellSize = getWidth() / 7f;
        float headerHeight = dp(22);

        mLabelPaint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < WEEK_LABELS.length; i++) {
            canvas.drawText(WEEK_LABELS[i], (i + 0.5f) * cellSize,
                    headerHeight * 0.72f, mLabelPaint);
        }

        int rows = rowCount();
        for (int day = 1; day <= mDays; day++) {
            int index = mFirstOffset + day - 1;
            int row = index / 7;
            int col = index % 7;
            mCell.set(col * cellSize + dp(2),
                    headerHeight + row * cellSize + dp(2),
                    (col + 1) * cellSize - dp(2),
                    headerHeight + (row + 1) * cellSize - dp(2));

            int level = levelOf(mDaily[day]);
            if (level == 0) {
                mCellPaint.setColor(mEmptyColor);
                mCellPaint.setAlpha(255);
            } else {
                mCellPaint.setColor(mBaseColor);
                mCellPaint.setAlpha(LEVEL_ALPHA[level]);
            }
            canvas.drawRoundRect(mCell, dp(6), dp(6), mCellPaint);

            mTextPaint.setColor(level >= 3 ? getContext().getColor(R.color.white)
                    : level > 0 ? mTextColor : mSecondaryColor);
            canvas.drawText(String.valueOf(day), mCell.centerX(),
                    mCell.centerY() + mTextPaint.getTextSize() / 3f, mTextPaint);
        }

        drawLegend(canvas, headerHeight + rows * cellSize + dp(10));
    }

    private void drawLegend(Canvas canvas, float top) {
        mLabelPaint.setTextAlign(Paint.Align.LEFT);
        String label = "颜色越深支出越多";
        canvas.drawText(label, 0, top + dp(9), mLabelPaint);
        float x = mLabelPaint.measureText(label) + dp(8);
        float size = dp(10);
        for (int level = 1; level <= 4; level++) {
            mCellPaint.setColor(mBaseColor);
            mCellPaint.setAlpha(LEVEL_ALPHA[level]);
            mCell.set(x, top, x + size, top + size);
            canvas.drawRoundRect(mCell, dp(2), dp(2), mCellPaint);
            x += size + dp(3);
        }
    }

    private int levelOf(long amount) {
        if (amount <= 0 || mMax <= 0) {
            return 0;
        }
        float ratio = amount / (float) mMax;
        if (ratio > 0.75f) {
            return 4;
        }
        if (ratio > 0.5f) {
            return 3;
        }
        if (ratio > 0.25f) {
            return 2;
        }
        return 1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (mListener == null || mDays <= 0) {
            return super.onTouchEvent(event);
        }
        if (event.getActionMasked() != MotionEvent.ACTION_UP) {
            return true;
        }
        float cellSize = getWidth() / 7f;
        float headerHeight = dp(22);
        if (event.getY() < headerHeight) {
            return false;
        }
        int col = (int) (event.getX() / cellSize);
        int row = (int) ((event.getY() - headerHeight) / cellSize);
        if (col < 0 || col > 6 || row < 0) {
            return false;
        }
        int day = row * 7 + col - mFirstOffset + 1;
        if (day < 1 || day > mDays) {
            return false;
        }
        performClick();
        mListener.onDayClick(String.format(Locale.US, "%s-%02d", mMonth, day));
        return true;
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
