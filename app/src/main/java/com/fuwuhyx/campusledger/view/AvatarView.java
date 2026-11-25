package com.fuwuhyx.campusledger.view;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import java.util.Locale;

/**
 * 纯 Canvas + Paint + Bitmap 绘制的圆形首字母头像。
 * 背景取自 5 套预设配色（avatar_color 0-4），圆内绘制用户名首字符。
 */
public class AvatarView extends View {

    private static final int[] PALETTE = {
            0xFF2AA98F, 0xFF4C8DFF, 0xFF8B5CF6, 0xFFF59E0B, 0xFFEC6A9C
    };

    private final Paint mCirclePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap mBitmap;
    private String mText = "?";
    private int mColorIndex = 0;

    public AvatarView(Context context) {
        super(context);
        init();
    }

    public AvatarView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public AvatarView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        mTextPaint.setColor(0xFFFFFFFF);
        mTextPaint.setTypeface(Typeface.DEFAULT_BOLD);
        mTextPaint.setTextAlign(Paint.Align.CENTER);
    }

    /** 设置用户名与配色编号，首字符作为头像文字 */
    public void setUser(String username, int colorIndex) {
        if (username != null && !username.isEmpty()) {
            // 按码点取首字符，避免截断代理对；Locale.ROOT 保证大小写转换不随系统语言变化
            int cp = username.codePointAt(0);
            mText = new String(Character.toChars(cp)).toUpperCase(Locale.ROOT);
        } else {
            mText = "?";
        }
        mColorIndex = Math.max(0, Math.min(colorIndex, PALETTE.length - 1));
        rebuildBitmap();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        rebuildBitmap();
    }

    private void rebuildBitmap() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        if (mBitmap != null && !mBitmap.isRecycled()) {
            mBitmap.recycle();
        }
        mBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(mBitmap);
        float radius = Math.min(w, h) / 2f;
        mCirclePaint.setColor(PALETTE[mColorIndex]);
        canvas.drawCircle(w / 2f, h / 2f, radius, mCirclePaint);

        mTextPaint.setTextSize(radius * 0.9f);
        Paint.FontMetrics fm = mTextPaint.getFontMetrics();
        float baseline = h / 2f - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(mText, w / 2f, baseline, mTextPaint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (mBitmap != null && !mBitmap.isRecycled()) {
            canvas.drawBitmap(mBitmap, 0, 0, null);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // 位图在 detach 时已回收，重新 attach 需重建
        rebuildBitmap();
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mBitmap != null && !mBitmap.isRecycled()) {
            mBitmap.recycle();
            mBitmap = null;
        }
        super.onDetachedFromWindow();
    }
}
