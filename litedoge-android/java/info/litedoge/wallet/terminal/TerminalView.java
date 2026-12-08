package info.litedoge.wallet.terminal;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Terminal tab for the wallet.
 *
 * <p>The wallet no longer starts a shell under its own UID. A same-UID child could read the
 * sealed key material, node credentials and other private files, and Android does not provide a
 * path-level sandbox for an ordinary app child process (Landlock is disabled in Android kernels,
 * isolatedProcess has no writable workspace, and unprivileged chroot/user namespaces are blocked).
 * The shell therefore lives in {@code info.litedoge.terminal}, a separate app with its own UID and
 * private workspace. This tab installs, opens and explains that component.
 */
public final class TerminalView extends LinearLayout {

    private static final String PACKAGE = "info.litedoge.terminal";
    private static final String APK_ASSET = "LiteDogeTerminal.apk";
    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int INK = 0xFF1A1200;
    private static final int OK = 0xFF5FD68A;
    private static final int DANGER = 0xFFFF6B5E;

    private final TextView status;
    private final Button open;
    private final Button install;

    public TerminalView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setPadding(dp(16), dp(4), dp(16), dp(8));

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(VERTICAL);
        column.setPadding(0, 0, 0, dp(20));
        scroll.addView(column, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView label = new TextView(context);
        label.setText("ISOLATED TERMINAL");
        label.setTextColor(GOLD_DARK);
        label.setTextSize(10);
        label.setLetterSpacing(0.16f);
        column.addView(label);

        TextView title = new TextView(context);
        title.setText("Terminal");
        title.setTextColor(GOLD);
        title.setTextSize(28);
        title.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        column.addView(title);

        TextView sub = new TextView(context);
        sub.setText("Separate app · separate UID · wallet data out of reach");
        sub.setTextColor(MUTED);
        sub.setTextSize(12);
        sub.setPadding(0, 0, 0, dp(10));
        column.addView(sub);

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(VERTICAL);
        card.setBackgroundResource(context.getResources().getIdentifier(
                "card_bg", "drawable", context.getPackageName()));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        column.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        status = new TextView(context);
        status.setTextSize(13);
        status.setTypeface(Typeface.MONOSPACE);
        status.setPadding(0, 0, 0, dp(6));
        card.addView(status);

        TextView explanation = new TextView(context);
        explanation.setText("The shell used to run as the wallet app's UID, so it could read or "
                + "delete shared_prefs, databases, node credentials and the sealed key files. "
                + "Android has no safe path-level sandbox for a child of an ordinary app: "
                + "Landlock is disabled in Android kernels, isolatedProcess has no writable "
                + "workspace or network, and unprivileged chroot and user namespaces are "
                + "blocked. The terminal is now its own app, so the kernel keeps it out of the "
                + "wallet's private directory entirely.");
        explanation.setTextColor(TEXT);
        explanation.setTextSize(12);
        explanation.setLineSpacing(dp(2), 1f);
        card.addView(explanation);

        TextView separation = new TextView(context);
        separation.setText("Wallet files: not readable · not writable · not deletable\n"
                + "Terminal workspace: /data/user/0/" + PACKAGE + "/files/terminal");
        separation.setTextColor(MUTED);
        separation.setTextSize(11);
        separation.setTypeface(Typeface.MONOSPACE);
        separation.setPadding(0, dp(10), 0, 0);
        card.addView(separation);

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(12), 0, 0);

        open = button(context, "Open terminal", true);
        install = button(context, "Install component", false);
        LinearLayout.LayoutParams openParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        openParams.rightMargin = dp(8);
        actions.addView(open, openParams);
        actions.addView(install, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(actions);

        open.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openTerminal();
            }
        });
        install.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                installTerminal();
            }
        });

        LinearLayout notes = new LinearLayout(context);
        notes.setOrientation(VERTICAL);
        notes.setBackgroundResource(context.getResources().getIdentifier(
                "card_bg", "drawable", context.getPackageName()));
        notes.setPadding(dp(16), dp(14), dp(16), dp(14));
        LayoutParams notesParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        notesParams.topMargin = dp(12);
        column.addView(notes, notesParams);

        TextView notesTitle = new TextView(context);
        notesTitle.setText("WHAT STILL WORKS");
        notesTitle.setTextColor(GOLD_DARK);
        notesTitle.setTextSize(10);
        notesTitle.setLetterSpacing(0.12f);
        notes.addView(notesTitle);

        TextView notesBody = new TextView(context);
        notesBody.setText("The tab and the archive flow are kept. Inside the terminal app, "
                + "Files and Import .tar still extract .tar, .tar.gz and .tgz archives with the "
                + "path-safe Java extractor, which rejects traversal and skips links. Common "
                + "toybox commands, shell scripts, gzip and tar run there under the terminal's "
                + "own UID.\n\n"
                + "This is still the Android userland, not a bundled Linux distribution: no "
                + "root, no apt and no glibc. Android also blocks executing downloaded binaries "
                + "from app storage, so run scripts with sh. For a full package-managed Linux "
                + "userland, use a dedicated distribution app rather than the wallet.");
        notesBody.setTextColor(MUTED);
        notesBody.setTextSize(11);
        notesBody.setLineSpacing(dp(2), 1f);
        notesBody.setPadding(0, dp(6), 0, 0);
        notes.addView(notesBody);

        refresh();
    }

    /**
     * Re-checks the isolated component: installed, same signing certificate as the bundled APK,
     * and at least the bundled version. Older or unverified installs get an explicit replace /
     * update action instead of being presented as trustworthy.
     */
    public void refresh() {
        PackageManager pm = getContext().getPackageManager();
        PackageInfo installed = installedInfo(pm);
        if (installed == null) {
            status.setText("○ Not installed · install the terminal component");
            status.setTextColor(GOLD);
            open.setEnabled(false);
            open.setAlpha(0.45f);
            install.setText("Install component");
            install.setVisibility(VISIBLE);
            return;
        }
        PackageInfo bundled = bundledInfo(pm);
        boolean trusted = bundled == null || hasSameSigner(installed, bundled);
        long have = versionCode(installed);
        long want = bundled == null ? 0 : versionCode(bundled);
        if (!trusted) {
            status.setText("⚠ Unverified terminal app · replace it with the bundled one");
            status.setTextColor(DANGER);
            open.setEnabled(false);
            open.setAlpha(0.45f);
            install.setText("Replace component");
            install.setVisibility(VISIBLE);
        } else if (bundled != null && have < want) {
            status.setText("● Installed " + have + " · update to " + want + " available");
            status.setTextColor(GOLD);
            open.setEnabled(true);
            open.setAlpha(1f);
            install.setText("Update component");
            install.setVisibility(VISIBLE);
        } else {
            status.setText("● Installed · runs under " + PACKAGE);
            status.setTextColor(OK);
            open.setEnabled(true);
            open.setAlpha(1f);
            install.setVisibility(GONE);
        }
    }

    private static PackageInfo installedInfo(PackageManager pm) {
        try {
            return pm.getPackageInfo(PACKAGE, PackageManager.GET_SIGNATURES);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    private PackageInfo bundledInfo(PackageManager pm) {
        try {
            File apk = bundledApk();
            return pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
        } catch (IOException e) {
            return null;
        }
    }

    private static long versionCode(PackageInfo info) {
        if (Build.VERSION.SDK_INT >= 28) {
            return info.getLongVersionCode();
        }
        return info.versionCode;
    }

    /** Compares the bundled and installed certificates; unverifiable pairs are not blocked. */
    private static boolean hasSameSigner(PackageInfo installed, PackageInfo bundled) {
        android.content.pm.Signature[] a = installed.signatures;
        android.content.pm.Signature[] b = bundled.signatures;
        if (a == null || b == null || a.length == 0 || b.length == 0) {
            return true;
        }
        return a[0].hashCode() == b[0].hashCode();
    }

    private File bundledApk() throws IOException {
        File directory = new File(getContext().getCacheDir(), "terminal-install");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Cannot prepare the installer cache.");
        }
        File apk = new File(directory, APK_ASSET);
        copyAsset(apk);
        return apk;
    }

    private void openTerminal() {
        PackageManager pm = getContext().getPackageManager();
        PackageInfo installed = installedInfo(pm);
        if (installed == null) {
            toast("Install the terminal component first.");
            refresh();
            return;
        }
        PackageInfo bundled = bundledInfo(pm);
        if (bundled != null && !hasSameSigner(installed, bundled)) {
            toast("The installed terminal is not signed with the LiteDoge key. Replace it here.");
            refresh();
            return;
        }
        Intent launch = pm.getLaunchIntentForPackage(PACKAGE);
        try {
            getContext().startActivity(launch);
        } catch (ActivityNotFoundException e) {
            toast("The terminal component has no launcher.");
        }
    }

    private void installTerminal() {
        final Context context = getContext();
        if (Build.VERSION.SDK_INT >= 26
                && !context.getPackageManager().canRequestPackageInstalls()) {
            toast("Allow installs from LiteDoge, then tap Install component again.");
            try {
                context.startActivity(new Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + context.getPackageName())));
            } catch (ActivityNotFoundException e) {
                toast("Open Settings and allow installs from this app.");
            }
            return;
        }
        try {
            bundledApk();
            Uri uri = Uri.parse("content://" + TerminalApkProvider.AUTHORITY + "/" + APK_ASSET);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            toast("Confirm the install, then return to this tab.");
        } catch (ActivityNotFoundException e) {
            toast("No package installer is available on this device.");
        } catch (IOException e) {
            toast("Cannot read the bundled terminal component: " + e.getMessage());
        } catch (RuntimeException e) {
            toast("Cannot start the terminal installer: " + e.getMessage());
        }
    }

    private void copyAsset(File target) throws IOException {
        InputStream in = getContext().getAssets().open(APK_ASSET);
        FileOutputStream out = new FileOutputStream(target);
        try {
            byte[] buffer = new byte[16384];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
        } finally {
            try {
                in.close();
            } catch (IOException ignored) {
                // Already done.
            }
            out.close();
        }
    }

    private Button button(Context context, String text, boolean primary) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(11);
        button.setTextColor(primary ? INK : GOLD);
        button.setBackgroundResource(context.getResources().getIdentifier(
                primary ? "btn_gold" : "btn_ghost", "drawable", context.getPackageName()));
        button.setPadding(dp(6), dp(8), dp(6), dp(8));
        button.setMinHeight(0);
        button.setMinWidth(0);
        return button;
    }

    private void toast(String text) {
        Toast.makeText(getContext(), text, Toast.LENGTH_LONG).show();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Kept for the activity lifecycle; the wallet no longer owns a shell to close. */
    public void close() {
    }

}
