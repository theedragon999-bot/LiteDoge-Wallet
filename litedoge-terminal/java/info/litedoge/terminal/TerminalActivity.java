package info.litedoge.terminal;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;

/**
 * Standalone terminal host. This app has its own Android UID and private workspace, so the shell
 * cannot open the LiteDoge wallet's shared_prefs, databases, node credentials or key files.
 */
public final class TerminalActivity extends Activity {

    private TerminalView terminal;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundResource(R.drawable.bg_gradient);
        terminal = new TerminalView(this);
        root.addView(terminal, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                terminal.setPadding(dp(16), insets.getSystemWindowInsetTop() + dp(4),
                        dp(16), insets.getSystemWindowInsetBottom() + dp(8));
                return insets;
            }
        });
        root.requestApplyInsets();
        setContentView(root);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (terminal != null) {
            terminal.onActivityResult(requestCode, resultCode, data);
        }
    }

    @Override
    protected void onDestroy() {
        if (terminal != null) {
            terminal.close();
        }
        super.onDestroy();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
