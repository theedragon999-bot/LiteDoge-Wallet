package info.litedoge.wallet.multicoin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** A small line-and-fill sparkline; no bitmap, no chart library. */
public final class SparklineView extends View {

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float[] values = new float[0];
    private int color = 0xFF5FD68A;

    public SparklineView(Context context) {
        super(context);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(1.5f));
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
    }

    public void setSeries(float[] series, boolean up) {
        values = series == null ? new float[0] : series;
        color = up ? 0xFF5FD68A : 0xFFFF6B5E;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = resolveSize(Math.round(dp(82)), widthMeasureSpec);
        int height = resolveSize(Math.round(dp(30)), heightMeasureSpec);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        if (values.length < 2) {
            line.setColor(0x55A99C84);
            line.setStrokeWidth(dp(1));
            canvas.drawLine(0, height / 2f, width, height / 2f, line);
            return;
        }
        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        for (float value : values) {
            min = Math.min(min, value);
            max = Math.max(max, value);
        }
        float span = max - min;
        if (span <= 0f) {
            span = 1f;
        }
        float pad = dp(2);
        float usable = Math.max(1f, height - pad * 2f);
        path.reset();
        for (int i = 0; i < values.length; i++) {
            float x = width * i / (float) (values.length - 1);
            float y = pad + usable - ((values[i] - min) / span) * usable;
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        line.setColor(color);
        canvas.drawPath(path, line);

        path.lineTo(width, height);
        path.lineTo(0, height);
        path.close();
        fill.setColor((color & 0x00FFFFFF) | 0x24000000);
        canvas.drawPath(path, fill);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
