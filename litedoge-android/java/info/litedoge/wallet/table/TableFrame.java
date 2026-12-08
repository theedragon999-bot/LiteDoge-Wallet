package info.litedoge.wallet.table;

import android.content.Context;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;

/**
 * Keeps a table from stretching across a tablet. On a phone the maximum is wider than the screen,
 * so the layout is untouched; on a tablet the table is centred with dark gutters and a comfortable
 * measure instead of poster-sized cards.
 */
public final class TableFrame extends FrameLayout {

    private final int maxWidth;

    public TableFrame(Context context, View child) {
        super(context);
        maxWidth = TableStyle.dp(context, 560);
        setBackgroundColor(0xFF07060A);
        addView(child, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setOnApplyWindowInsetsListener(new OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(insets.getSystemWindowInsetLeft(), 0,
                        insets.getSystemWindowInsetRight(), 0);
                return insets;
            }
        });
        requestApplyInsets();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getSize(heightSpec);
        int available = Math.max(0, width - getPaddingLeft() - getPaddingRight());
        int content = Math.min(maxWidth, available);
        int exactW = MeasureSpec.makeMeasureSpec(content, MeasureSpec.EXACTLY);
        int exactH = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(exactW, exactH);
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int content = Math.min(maxWidth, Math.max(0, width - getPaddingLeft() - getPaddingRight()));
        int left = getPaddingLeft() + (width - getPaddingLeft() - getPaddingRight() - content) / 2;
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).layout(left, 0, left + content, b - t);
        }
    }
}
