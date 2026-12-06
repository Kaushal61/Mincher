package m.l;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

public final class Icons {
    public static final int PENCIL = 1;
    public static final int MINUS = 2;
    public static final int DOTS = 3;
    public static final int BIN = 4;
    public static final int BACK = 5;
    public static final int PLUS = 6;
    public static final int RAM = 7;

    public static View make(Context ctx, int type, int boxDp, int glyphDp, int color) {
        float d = ctx.getResources().getDisplayMetrics().density;
        GlyphView v = new GlyphView(ctx, type, glyphDp * d, color);
        int px = Math.round(boxDp * d);
        v.setMinimumWidth(px);
        v.setMinimumHeight(px);
        return v;
    }

    public static void setColor(View v, int color) {
        if (v instanceof GlyphView) {
            ((GlyphView) v).setGlyphColor(color);
        }
    }

    private static final class GlyphView extends View {
        private final int type;
        private final float glyphPx;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        GlyphView(Context c, int type, float glyphPx, int color) {
            super(c);
            this.type = type;
            this.glyphPx = glyphPx;
            stroke.setColor(color);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            fill.setColor(color);
            fill.setStyle(Paint.Style.FILL);
        }

        void setGlyphColor(int color) {
            stroke.setColor(color);
            fill.setColor(color);
            invalidate();
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = getSuggestedMinimumWidth();
            int h = getSuggestedMinimumHeight();
            setMeasuredDimension(resolveSize(w, wSpec), resolveSize(h, hSpec));
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() * 0.5f;
            float cy = getHeight() * 0.5f;
            float s = glyphPx;
            float r = s * 0.5f;
            stroke.setStrokeWidth(Math.max(2f, s * 0.105f));

            if (type == PENCIL) {
                path.reset();
                c.save();
                c.translate(cx, cy);
                c.rotate(-45f);
                float hw = s * 0.14f;
                float hl = r * 0.72f;
                path.moveTo(-hl, -hw);
                path.lineTo(hl * 0.75f, -hw);
                path.lineTo(hl * 0.75f, hw);
                path.lineTo(-hl, hw);
                path.close();
                path.moveTo(-hl, -hw);
                path.lineTo(-hl - s * 0.24f, 0f);
                path.lineTo(-hl, hw);
                c.drawPath(path, stroke);
                c.drawLine(hl * 0.35f, -hw, hl * 0.35f, hw, stroke);
                c.restore();
            } else if (type == MINUS) {
                c.drawLine(cx - r * 0.72f, cy, cx + r * 0.72f, cy, stroke);
            } else if (type == PLUS) {
                c.drawLine(cx - r * 0.72f, cy, cx + r * 0.72f, cy, stroke);
                c.drawLine(cx, cy - r * 0.72f, cx, cy + r * 0.72f, stroke);
            } else if (type == DOTS) {
                float dotR = Math.max(2f, s * 0.095f);
                float gap = s * 0.30f;
                c.drawCircle(cx, cy - gap, dotR, fill);
                c.drawCircle(cx, cy, dotR, fill);
                c.drawCircle(cx, cy + gap, dotR, fill);
            } else if (type == BIN) {
                float top = cy - r * 0.52f;
                float bot = cy + r * 0.75f;
                float bw = r * 0.56f;
                c.drawLine(cx - r * 0.75f, top, cx + r * 0.75f, top, stroke);
                c.drawLine(cx - r * 0.28f, top - s * 0.14f, cx + r * 0.28f, top - s * 0.14f, stroke);
                path.reset();
                path.moveTo(cx - bw, top);
                path.lineTo(cx - bw * 0.85f, bot);
                path.lineTo(cx + bw * 0.85f, bot);
                path.lineTo(cx + bw, top);
                c.drawPath(path, stroke);
                c.drawLine(cx - bw * 0.28f, top + s * 0.22f, cx - bw * 0.22f, bot - s * 0.16f, stroke);
                c.drawLine(cx + bw * 0.28f, top + s * 0.22f, cx + bw * 0.22f, bot - s * 0.16f, stroke);
            } else if (type == BACK) {
                float len = r * 0.75f;
                c.drawLine(cx - len, cy, cx + len, cy, stroke);
                path.reset();
                path.moveTo(cx - len * 0.1f, cy - len * 0.75f);
                path.lineTo(cx - len, cy);
                path.lineTo(cx - len * 0.1f, cy + len * 0.75f);
                c.drawPath(path, stroke);
            } else if (type == RAM) {
                // Clean minimalist chip glyph
                float b = r * 0.54f;
                c.drawRect(cx - b, cy - b, cx + b, cy + b, stroke);
                float pinOut = r * 0.88f;
                float p1 = b * 0.45f;
                // Top & bottom pins
                c.drawLine(cx - p1, cy - b, cx - p1, cy - pinOut, stroke);
                c.drawLine(cx + p1, cy - b, cx + p1, cy - pinOut, stroke);
                c.drawLine(cx - p1, cy + b, cx - p1, cy + pinOut, stroke);
                c.drawLine(cx + p1, cy + b, cx + p1, cy + pinOut, stroke);
                // Left & right pins
                c.drawLine(cx - b, cy - p1, cx - pinOut, cy - p1, stroke);
                c.drawLine(cx - b, cy + p1, cx - pinOut, cy + p1, stroke);
                c.drawLine(cx + b, cy - p1, cx + pinOut, cy - p1, stroke);
                c.drawLine(cx + b, cy + p1, cx + pinOut, cy + p1, stroke);
            }
        }
    }
}
