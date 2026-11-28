package pl.mibox.kottv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.TypedValue;
import android.view.View;

import java.util.Random;

/**
 * Lekka nakładka świąteczna (girlanda świerkowa, łańcuchy migających lampek,
 * bombki i delikatnie padający śnieg).
 * Statyczna girlanda jest rasteryzowana raz do Bitmapy, a klatki animacji
 * rysują jedynie ~30 lampek i ~24 płatki śniegu bez żadnych alokacji w onDraw().
 */
public class ChristmasDecorView extends View {
    private static final int SWAG_COUNT = 5;
    private static final int BULBS_PER_SWAG = 5;
    private static final int CORNER_BULBS = 6; // 3 left + 3 right
    private static final int TOTAL_BULBS = SWAG_COUNT * BULBS_PER_SWAG + CORNER_BULBS;
    private static final int SNOW_COUNT = 36;

    private static final int[] BULB_COLORS = new int[]{
            Color.parseColor("#FF4D4D"), // świąteczna czerwień
            Color.parseColor("#FDE047"), // ciepłe złoto
            Color.parseColor("#22C55E"), // szmaragd
            Color.parseColor("#38BDF8"), // lodowy błękit
            Color.parseColor("#FB923C"), // ciepły bursztyn
            Color.parseColor("#F472B6")  // różowy neon
    };

    private Bitmap mStaticGarlandBmp;
    private int mWidth = 0;
    private int mHeight = 0;

    // Pre-allocated bulb data
    private final float[] mBulbX = new float[TOTAL_BULBS];
    private final float[] mBulbY = new float[TOTAL_BULBS];
    private final int[] mBulbColor = new int[TOTAL_BULBS];
    private final float[] mBulbPhase = new float[TOTAL_BULBS];
    private final float[] mBulbSpeed = new float[TOTAL_BULBS];

    // Pre-allocated snowflake data
    private final float[] mSnowX = new float[SNOW_COUNT];
    private final float[] mSnowY = new float[SNOW_COUNT];
    private final float[] mSnowRadius = new float[SNOW_COUNT];
    private final float[] mSnowSpeedY = new float[SNOW_COUNT];
    private final float[] mSnowDriftPhase = new float[SNOW_COUNT];
    private final float[] mSnowDriftAmp = new float[SNOW_COUNT];
    private final int[] mSnowAlpha = new int[SNOW_COUNT];

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSocketPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSpecPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mSnowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float mTimeSec = 0f;
    private long mLastFrameNanos = 0L;
    private long mLastInvalidateNanos = 0L;

    public ChristmasDecorView(Context context) {
        super(context);
        setClickable(false);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        mSocketPaint.setColor(Color.parseColor("#1E293B"));
        mSocketPaint.setStyle(Paint.Style.FILL);
        mSpecPaint.setColor(Color.argb(215, 255, 255, 255));
        mSpecPaint.setStyle(Paint.Style.FILL);
        mSnowPaint.setColor(Color.WHITE);
        mSnowPaint.setStyle(Paint.Style.FILL);
    }

    public void resetClock() {
        mLastFrameNanos = 0L;
        mLastInvalidateNanos = 0L;
    }

    /**
     * Wywoływane z istniejącej pętli Choreographer w HomeActivity.
     * Odświeża widok maksymalnie ~24 razy na sekundę (co ~42 ms) dla minimalnego narzutu.
     */
    public void onAnimationFrame(long frameTimeNanos) {
        if (mWidth <= 0 || mHeight <= 0) return;
        if (mLastFrameNanos == 0L) {
            mLastFrameNanos = frameTimeNanos;
            mLastInvalidateNanos = frameTimeNanos;
            return;
        }
        long sinceDraw = frameTimeNanos - mLastInvalidateNanos;
        if (sinceDraw < 42_000_000L) {
            return; // ~24 fps throttle
        }
        float dt = (frameTimeNanos - mLastFrameNanos) / 1_000_000_000f;
        if (dt > 0.15f) dt = 0.042f;
        mLastFrameNanos = frameTimeNanos;
        mLastInvalidateNanos = frameTimeNanos;
        mTimeSec += dt;

        // Update gentle falling snow
        for (int i = 0; i < SNOW_COUNT; i++) {
            mSnowY[i] += mSnowSpeedY[i] * dt;
            if (mSnowY[i] > mHeight + dp(6)) {
                mSnowY[i] = -dp(6);
            }
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w <= 0 || h <= 0) return;
        mWidth = w;
        mHeight = h;
        initPositions();
        rebuildStaticGarlandCache();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mStaticGarlandBmp != null && !mStaticGarlandBmp.isRecycled()) {
            mStaticGarlandBmp.recycle();
            mStaticGarlandBmp = null;
        }
    }

    private void initPositions() {
        Random rnd = new Random(20261225L);
        float swagW = mWidth / (float) SWAG_COUNT;
        float topY = dp(3);
        float sagY = dp(20);

        int idx = 0;
        for (int s = 0; s < SWAG_COUNT; s++) {
            float x0 = s * swagW;
            for (int b = 0; b < BULBS_PER_SWAG; b++) {
                float t = (b + 0.5f) / (float) BULBS_PER_SWAG;
                float x = x0 + t * swagW;
                // Parabolic swag wire curve + slight drop for bulb
                float y = topY + 4f * sagY * t * (1f - t) + dp(4);
                mBulbX[idx] = x;
                mBulbY[idx] = y;
                mBulbColor[idx] = BULB_COLORS[(s * BULBS_PER_SWAG + b) % BULB_COLORS.length];
                mBulbPhase[idx] = rnd.nextFloat() * 6.283f;
                mBulbSpeed[idx] = 1.6f + rnd.nextFloat() * 1.9f;
                idx++;
            }
        }

        // Left & right upper corner hanging fairy lights (3 each in safe margin)
        float[] cornerYs = new float[]{dp(26), dp(46), dp(66)};
        for (int i = 0; i < 3; i++) {
            // Left corner strand
            mBulbX[idx] = dp(9) + (i % 2 == 0 ? 0 : dp(4));
            mBulbY[idx] = cornerYs[i];
            mBulbColor[idx] = BULB_COLORS[(i * 2) % BULB_COLORS.length];
            mBulbPhase[idx] = rnd.nextFloat() * 6.283f;
            mBulbSpeed[idx] = 1.7f + rnd.nextFloat() * 1.5f;
            idx++;

            // Right corner strand
            mBulbX[idx] = mWidth - dp(9) - (i % 2 == 0 ? 0 : dp(4));
            mBulbY[idx] = cornerYs[i];
            mBulbColor[idx] = BULB_COLORS[(i * 2 + 1) % BULB_COLORS.length];
            mBulbPhase[idx] = rnd.nextFloat() * 6.283f;
            mBulbSpeed[idx] = 1.7f + rnd.nextFloat() * 1.5f;
            idx++;
        }

        // Gentle background/foreground snowflakes
        for (int i = 0; i < SNOW_COUNT; i++) {
            mSnowX[i] = rnd.nextFloat() * mWidth;
            mSnowY[i] = rnd.nextFloat() * mHeight;
            mSnowRadius[i] = dpF(1.1f + rnd.nextFloat() * 1.8f);
            mSnowSpeedY[i] = dpF(11f + rnd.nextFloat() * 18f);
            mSnowDriftPhase[i] = rnd.nextFloat() * 6.283f;
            mSnowDriftAmp[i] = dpF(6f + rnd.nextFloat() * 12f);
            mSnowAlpha[i] = 38 + rnd.nextInt(68);
        }
    }

    private void rebuildStaticGarlandCache() {
        if (mStaticGarlandBmp != null && !mStaticGarlandBmp.isRecycled()) {
            mStaticGarlandBmp.recycle();
        }
        int cacheH = Math.min(mHeight, dp(88));
        mStaticGarlandBmp = Bitmap.createBitmap(mWidth, cacheH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(mStaticGarlandBmp);

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Random rnd = new Random(1224L);

        float swagW = mWidth / (float) SWAG_COUNT;
        float topY = dp(3);
        float sagY = dp(20);

        // 1. Subtle left & right corner vertical evergreen tails (within 24dp margin)
        drawCornerPineTail(c, p, rnd, dp(8), dp(6), dp(72), 1);
        drawCornerPineTail(c, p, rnd, mWidth - dp(8), dp(6), dp(72), -1);

        // 2. Main evergreen pine garland swags across the top edge
        int[] pineColors = new int[]{
                Color.parseColor("#064E3B"),
                Color.parseColor("#0F5132"),
                Color.parseColor("#166534"),
                Color.parseColor("#15803D"),
                Color.parseColor("#22C55E")
        };

        for (int s = 0; s < SWAG_COUNT; s++) {
            float x0 = s * swagW;
            // Thick core vine
            Path vine = new Path();
            vine.moveTo(x0, topY);
            vine.quadTo(x0 + swagW * 0.5f, topY + sagY * 2f, x0 + swagW, topY);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(dpF(5.5f));
            p.setColor(Color.parseColor("#052E16"));
            c.drawPath(vine, p);

            // Layered pine needles along the swag curve
            int steps = 38;
            for (int i = 0; i <= steps; i++) {
                float t = i / (float) steps;
                float cx = x0 + t * swagW;
                float cy = topY + 4f * sagY * t * (1f - t);

                for (int n = 0; n < 3; n++) {
                    p.setColor(pineColors[rnd.nextInt(pineColors.length)]);
                    p.setStrokeWidth(dpF(1.4f + rnd.nextFloat() * 1.1f));
                    float angle = (float) ((rnd.nextBoolean() ? 1 : -1) * (0.4 + rnd.nextFloat() * 1.0) + (rnd.nextFloat() - 0.5f));
                    float len = dpF(5.5f + rnd.nextFloat() * 5.0f);
                    float dx = (float) Math.cos(angle) * len;
                    float dy = (float) Math.sin(angle) * len * 0.85f;
                    c.drawLine(cx, cy, cx + dx, cy + dy, p);
                }

                // Golden tinsel shimmer flecks woven through garland
                if (i % 3 == 1) {
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(i % 2 == 0 ? Color.argb(190, 253, 224, 71) : Color.argb(165, 245, 158, 11));
                    c.drawCircle(cx + (rnd.nextFloat() - 0.5f) * dp(6),
                            cy + (rnd.nextFloat() - 0.5f) * dp(5),
                            dpF(1.1f + rnd.nextFloat() * 0.7f), p);
                    p.setStyle(Paint.Style.STROKE);
                }
            }

            // Hanging lamp cord slightly below pine garland
            Path cord = new Path();
            cord.moveTo(x0, topY + dp(2));
            cord.quadTo(x0 + swagW * 0.5f, topY + sagY * 2f + dp(7), x0 + swagW, topY + dp(2));
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dpF(1.3f));
            p.setColor(Color.argb(190, 20, 45, 35));
            c.drawPath(cord, p);
        }

        // 3. Festive red ribbon bows & glossy mini baubles at the 4 interior swag peaks
        int[] baubleColors = new int[]{
                Color.parseColor("#DC2626"),
                Color.parseColor("#EAB308"),
                Color.parseColor("#DC2626"),
                Color.parseColor("#0EA5E9")
        };
        for (int s = 1; s < SWAG_COUNT; s++) {
            float px = s * swagW;
            float py = topY + dp(5);
            drawRibbonBow(c, p, px, py);
            drawMiniBauble(c, p, px, py + dp(14), dpF(5.5f), baubleColors[(s - 1) % baubleColors.length]);
        }

        // Corner holly berries & bows
        drawRibbonBow(c, p, dp(10), dp(8));
        drawRibbonBow(c, p, mWidth - dp(10), dp(8));
    }

    private void drawCornerPineTail(Canvas c, Paint p, Random rnd, float x, float yStart, float yEnd, int dir) {
        // Wire
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dpF(1.3f));
        p.setColor(Color.argb(175, 20, 45, 35));
        c.drawLine(x, yStart, x + dir * dp(2), yEnd, p);

        // Short pine sprigs near top corner
        int[] greens = new int[]{Color.parseColor("#0F5132"), Color.parseColor("#166534"), Color.parseColor("#22C55E")};
        for (float y = yStart; y < yStart + dp(34); y += dpF(3.5f)) {
            p.setColor(greens[rnd.nextInt(greens.length)]);
            p.setStrokeWidth(dpF(1.6f));
            float spread = dpF(6f) * (1f - (y - yStart) / dp(40));
            c.drawLine(x, y, x + dir * spread, y + dpF(4f), p);
            c.drawLine(x, y, x - dir * spread * 0.5f, y + dpF(3.5f), p);
        }
    }

    private void drawRibbonBow(Canvas c, Paint p, float cx, float cy) {
        p.setStyle(Paint.Style.FILL);
        // Left & right ribbon loops
        p.setColor(Color.parseColor("#DC2626"));
        Path leftLoop = new Path();
        leftLoop.moveTo(cx, cy);
        leftLoop.cubicTo(cx - dp(9), cy - dp(5), cx - dp(10), cy + dp(4), cx, cy + dp(1));
        leftLoop.close();
        c.drawPath(leftLoop, p);

        Path rightLoop = new Path();
        rightLoop.moveTo(cx, cy);
        rightLoop.cubicTo(cx + dp(9), cy - dp(5), cx + dp(10), cy + dp(4), cx, cy + dp(1));
        rightLoop.close();
        c.drawPath(rightLoop, p);

        // Short ribbon tails
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dpF(1.8f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(Color.parseColor("#B91C1C"));
        c.drawLine(cx - dp(1), cy + dp(1), cx - dp(5), cy + dp(8), p);
        c.drawLine(cx + dp(1), cy + dp(1), cx + dp(5), cy + dp(8), p);

        // Gold center knot
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.parseColor("#FACC15"));
        c.drawCircle(cx, cy + dpF(0.5f), dpF(2.2f), p);
    }

    private void drawMiniBauble(Canvas c, Paint p, float cx, float cy, float r, int color) {
        // Thin gold string
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dpF(1f));
        p.setColor(Color.argb(180, 250, 204, 21));
        c.drawLine(cx, cy - r - dp(7), cx, cy - r, p);

        // Gold cap
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.parseColor("#EAB308"));
        c.drawRect(cx - dpF(1.8f), cy - r - dpF(2.2f), cx + dpF(1.8f), cy - r + dpF(0.6f), p);

        // Glossy bauble sphere
        int darkColor = Color.rgb(
                (int) (Color.red(color) * 0.45f),
                (int) (Color.green(color) * 0.45f),
                (int) (Color.blue(color) * 0.45f)
        );
        p.setShader(new RadialGradient(
                cx - r * 0.35f, cy - r * 0.35f, r * 1.35f,
                new int[]{Color.WHITE, color, darkColor},
                new float[]{0f, 0.35f, 1f},
                Shader.TileMode.CLAMP
        ));
        c.drawCircle(cx, cy, r, p);
        p.setShader(null);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (mWidth <= 0 || mHeight <= 0) return;

        // 1. Subtle falling snowflakes
        for (int i = 0; i < SNOW_COUNT; i++) {
            float sway = (float) Math.sin(mTimeSec * 0.9f + mSnowDriftPhase[i]) * mSnowDriftAmp[i];
            float sx = mSnowX[i] + sway;
            if (sx < 0) sx += mWidth;
            else if (sx > mWidth) sx -= mWidth;
            mSnowPaint.setAlpha(mSnowAlpha[i]);
            canvas.drawCircle(sx, mSnowY[i], mSnowRadius[i], mSnowPaint);
        }

        // 2. Cached evergreen pine garland, ribbons & baubles (1 fast GPU bitmap blit)
        if (mStaticGarlandBmp != null && !mStaticGarlandBmp.isRecycled()) {
            canvas.drawBitmap(mStaticGarlandBmp, 0f, 0f, null);
        }

        // 3. Twinkling colorful fairy light bulbs
        float outerR = dpF(11.5f);
        float innerR = dpF(6.2f);
        float bulbRx = dpF(2.7f);
        float bulbRy = dpF(3.6f);
        float sockW = dpF(1.6f);
        float sockH = dpF(2.2f);

        for (int i = 0; i < TOTAL_BULBS; i++) {
            float bx = mBulbX[i];
            float by = mBulbY[i];
            int col = mBulbColor[i];

            // Smooth twinkle pulse 0.42 .. 1.0
            float pulse = 0.71f + 0.29f * (float) Math.sin(mTimeSec * mBulbSpeed[i] + mBulbPhase[i]);

            int r = Color.red(col);
            int g = Color.green(col);
            int b = Color.blue(col);

            // Outer soft halo
            mPaint.setColor(Color.argb((int) (46 * pulse), r, g, b));
            canvas.drawCircle(bx, by + dpF(2f), outerR * (0.88f + 0.18f * pulse), mPaint);

            // Inner bright halo
            mPaint.setColor(Color.argb((int) (110 * pulse), r, g, b));
            canvas.drawCircle(bx, by + dpF(2f), innerR * (0.9f + 0.12f * pulse), mPaint);

            // Tiny socket cap
            canvas.drawRect(bx - sockW, by - dpF(2.5f), bx + sockW, by - dpF(2.5f) + sockH, mSocketPaint);

            // Glowing bulb body
            mPaint.setColor(Color.argb((int) (190 + 65 * pulse), r, g, b));
            canvas.drawOval(bx - bulbRx, by - dpF(0.6f), bx + bulbRx, by - dpF(0.6f) + bulbRy * 2f, mPaint);

            // Crisp specular sparkle
            mSpecPaint.setAlpha((int) (150 + 105 * pulse));
            canvas.drawCircle(bx - dpF(0.8f), by + dpF(1.4f), dpF(1.0f), mSpecPaint);
        }
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    private float dpF(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }

    /**
     * Kompaktowy świąteczny łańcuch lampek na górze menu bocznego (APPS / BT).
     */
    public static class MiniLightsStrip extends View {
        private static final int COUNT = 9;
        private final Paint mWirePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mBulbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mSpecPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int mTick = 0;

        public MiniLightsStrip(Context context) {
            super(context);
            setClickable(false);
            setFocusable(false);
            mWirePaint.setStyle(Paint.Style.STROKE);
            mWirePaint.setStrokeCap(Paint.Cap.ROUND);
            mSpecPaint.setColor(Color.argb(210, 255, 255, 255));
            mSpecPaint.setStyle(Paint.Style.FILL);
        }

        public void stepTwinkle() {
            mTick++;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            float d = getResources().getDisplayMetrics().density;
            float topY = 2.5f * d;
            float sagY = 7.5f * d;

            // Pine-tinted wire swag
            Path wire = new Path();
            wire.moveTo(4f * d, topY);
            wire.quadTo(w * 0.5f, topY + sagY * 2f, w - 4f * d, topY);
            mWirePaint.setStrokeWidth(2.6f * d);
            mWirePaint.setColor(Color.parseColor("#14532D"));
            c.drawPath(wire, mWirePaint);

            mWirePaint.setStrokeWidth(1.2f * d);
            mWirePaint.setColor(Color.parseColor("#22C55E"));
            c.drawPath(wire, mWirePaint);

            // 9 colorful twinkling bulbs along the swag
            for (int i = 0; i < COUNT; i++) {
                float t = (i + 0.5f) / (float) COUNT;
                float bx = 4f * d + t * (w - 8f * d);
                float by = topY + 4f * sagY * t * (1f - t) + 2.5f * d;
                int col = BULB_COLORS[i % BULB_COLORS.length];
                float pulse = 0.65f + 0.35f * (float) Math.sin((mTick * 0.45f) + i * 1.15f);

                int r = Color.red(col), g = Color.green(col), b = Color.blue(col);
                mBulbPaint.setColor(Color.argb((int) (60 * pulse), r, g, b));
                c.drawCircle(bx, by + 1.5f * d, 7.5f * d, mBulbPaint);

                mBulbPaint.setColor(Color.argb((int) (185 + 70 * pulse), r, g, b));
                c.drawOval(bx - 2.2f * d, by - 0.5f * d, bx + 2.2f * d, by + 4.8f * d, mBulbPaint);

                c.drawCircle(bx - 0.6f * d, by + 1.0f * d, 0.8f * d, mSpecPaint);
            }
        }
    }
}
