package info.litedoge.terminal;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Terminal tab: a small, native front end for the phone's AOSP shell.
 *
 * <p>There is no WebView and no bundled distribution. The shell is /system/bin/sh (mksh) with
 * toybox, running in this standalone app's own UID and private workspace. Archives use
 * {@link TarExtractor}, which refuses traversal, instead of shelling out to an untrusted tar.
 * Because this is a different package from the wallet, the shell cannot open the wallet's
 * shared_prefs, databases, node credentials or key files.
 */
public final class TerminalView extends LinearLayout {

    public static final int REQ_IMPORT = 7002;

    private static final int GOLD = 0xFFF7C948;
    private static final int GOLD_DARK = 0xFFC08A17;
    private static final int TEXT = 0xFFFFF7E6;
    private static final int MUTED = 0xFFA99C84;
    private static final int INK = 0xFF1A1200;
    private static final int OK = 0xFF5FD68A;
    private static final int MAX_TEXT = 140000;
    private static final long MAX_IMPORT = 128L * 1024L * 1024L;

    private final ShellSession session;
    private final ExecutorService files = Executors.newSingleThreadExecutor();
    private final ScrollView scroll;
    private final TextView output;
    private final TextView status;
    private final EditText input;
    private final Button run;
    private final Button stop;

    public TerminalView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setPadding(dp(16), dp(4), dp(16), dp(8));

        File home = new File(context.getFilesDir(), "terminal");
        session = new ShellSession(home);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(VERTICAL);
        TextView title = new TextView(context);
        title.setText("LINUX SHELL");
        title.setTextColor(GOLD_DARK);
        title.setTextSize(10);
        title.setLetterSpacing(0.16f);
        header.addView(title);
        status = new TextView(context);
        status.setTextColor(TEXT);
        status.setTextSize(12);
        status.setTypeface(Typeface.MONOSPACE);
        status.setPadding(0, dp(2), 0, dp(2));
        header.addView(status);
        TextView note = new TextView(context);
        note.setText("Open-source AOSP mksh + toybox in this app's own UID. It cannot read the "
                + "LiteDoge wallet's private files. No root, no apt, no bundled distro. Android "
                + "blocks exec of binaries from app storage; run scripts with sh. Imported "
                + "archives use the path-safe Java extractor.");
        note.setTextColor(MUTED);
        note.setTextSize(10);
        note.setLineSpacing(dp(1), 1f);
        header.addView(note);
        addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(VERTICAL);
        panel.setBackgroundResource(context.getResources().getIdentifier(
                "card_bg", "drawable", context.getPackageName()));
        panel.setPadding(dp(12), dp(10), dp(12), dp(10));
        addView(panel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        output = new TextView(context);
        output.setTextColor(0xFFD9CDB4);
        output.setTextSize(11);
        output.setTypeface(Typeface.MONOSPACE);
        output.setTextIsSelectable(true);
        output.setLineSpacing(dp(1), 1f);
        output.setPadding(0, 0, 0, dp(6));
        scroll.addView(output, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout first = new LinearLayout(context);
        first.setOrientation(HORIZONTAL);
        run = button(context, "Run", true);
        stop = button(context, "Stop", false);
        Button clear = button(context, "Clear", false);
        Button homeButton = button(context, "Home", false);
        addWeighted(first, run);
        addWeighted(first, stop);
        addWeighted(first, clear);
        addWeighted(first, homeButton);
        panel.addView(first);

        LinearLayout second = new LinearLayout(context);
        second.setOrientation(HORIZONTAL);
        Button browse = button(context, "Files", false);
        Button importTar = button(context, "Import .tar", false);
        Button help = button(context, "Help", false);
        addWeighted(second, browse);
        addWeighted(second, importTar);
        addWeighted(second, help);
        panel.addView(second);

        LinearLayout commandRow = new LinearLayout(context);
        commandRow.setOrientation(HORIZONTAL);
        commandRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView prompt = new TextView(context);
        prompt.setText("$");
        prompt.setTextColor(GOLD);
        prompt.setTextSize(14);
        prompt.setTypeface(Typeface.MONOSPACE);
        prompt.setPadding(0, 0, dp(6), 0);
        commandRow.addView(prompt);
        input = new EditText(context);
        input.setSingleLine(true);
        input.setTextSize(12);
        input.setTextColor(TEXT);
        input.setHintTextColor(0x66A99C84);
        input.setHint("ls -la  ·  tar -tf archive.tar  ·  help");
        input.setTypeface(Typeface.MONOSPACE);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setPadding(0, dp(6), 0, dp(6));
        commandRow.addView(input, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        panel.addView(commandRow);

        run.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                submit();
            }
        });
        stop.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                session.cancel();
                append("\n[stopping…]\n");
            }
        });
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                output.setText("");
                banner();
            }
        });
        homeButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                runCommand("cd ~");
            }
        });
        browse.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                showFiles();
            }
        });
        importTar.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                pickArchive();
            }
        });
        help.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                runCommand("help");
            }
        });
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_GO
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    submit();
                    return true;
                }
                return false;
            }
        });
        input.setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN) {
                    submit();
                    return true;
                }
                return false;
            }
        });

        setBusy(false);
        updateStatus();
        banner();
    }

    private void banner() {
        append("LiteDoge terminal\n");
        append("AOSP mksh + toybox · isolated app UID · no root\n");
        append("This shell cannot open the LiteDoge wallet's private data.\n");
        append("Workspace: " + displayPath(session.cwd()) + "\n");
        append("Type help. Files browses the workspace; Import .tar extracts a picked archive.\n");
        append("Shell scripts run with sh; arbitrary Linux binaries are not executable here.\n\n$ ");
        scrollDown();
    }

    private void submit() {
        String command = input.getText().toString().trim();
        if (command.length() == 0) {
            return;
        }
        input.setText("");
        append("\n$ " + command + "\n");
        session.run(command, listener);
    }

    private void runCommand(String command) {
        append("\n$ " + command + "\n");
        session.run(command, listener);
    }

    private final ShellSession.Listener listener = new ShellSession.Listener() {
        public void onOutput(final String text) {
            main(new Runnable() {
                public void run() {
                    append(text);
                }
            });
        }

        public void onCommandDone(final String command, final int exitCode) {
            main(new Runnable() {
                public void run() {
                    if (exitCode != 0) {
                        append("\n[exit " + exitCode + "]\n");
                    }
                    updateStatus();
                    append("\n$ ");
                    scrollDown();
                }
            });
        }

        public void onBusy(final boolean busy) {
            main(new Runnable() {
                public void run() {
                    setBusy(busy);
                }
            });
        }

        public void onClear() {
            main(new Runnable() {
                public void run() {
                    output.setText("");
                }
            });
        }

        public void onDirectoryChanged(final File directory) {
            main(new Runnable() {
                public void run() {
                    updateStatus();
                }
            });
        }
    };

    private void setBusy(boolean busy) {
        run.setEnabled(!busy);
        stop.setEnabled(busy);
        run.setAlpha(busy ? 0.45f : 1f);
        stop.setAlpha(busy ? 1f : 0.45f);
        status.setTextColor(busy ? GOLD : TEXT);
    }

    private void updateStatus() {
        status.setText(displayPath(session.cwd()) + (session.isBusy() ? "  · running" : ""));
    }

    private String displayPath(File file) {
        String home = session.home().getAbsolutePath();
        String path = file.getAbsolutePath();
        if (path.equals(home)) {
            return "~";
        }
        if (path.startsWith(home + File.separator)) {
            return "~/" + path.substring(home.length() + 1);
        }
        return path;
    }

    private void append(String text) {
        if (text == null || text.length() == 0) {
            return;
        }
        output.append(text);
        if (output.length() > MAX_TEXT) {
            CharSequence current = output.getText();
            output.setText(current.subSequence(current.length() - MAX_TEXT / 2, current.length()));
        }
    }

    private void scrollDown() {
        scroll.post(new Runnable() {
            public void run() {
                scroll.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    private void showFiles() {
        final File directory = session.cwd();
        File[] raw = directory.listFiles();
        if (raw == null) {
            toast("Cannot list " + displayPath(directory));
            return;
        }
        final File[] filesInDir = raw.clone();
        Arrays.sort(filesInDir, new Comparator<File>() {
            public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1;
                }
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        if (filesInDir.length == 0) {
            new AlertDialog.Builder(getContext())
                    .setTitle("Files · " + displayPath(directory))
                    .setMessage("Empty directory.")
                    .setPositiveButton("Close", null)
                    .show();
            return;
        }
        String[] labels = new String[filesInDir.length];
        for (int i = 0; i < filesInDir.length; i++) {
            File file = filesInDir[i];
            labels[i] = (file.isDirectory() ? "[DIR]  " : "       ")
                    + file.getName()
                    + (file.isDirectory() ? "" : "   (" + size(file.length()) + ")");
        }
        new AlertDialog.Builder(getContext())
                .setTitle("Files · " + displayPath(directory))
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        File file = filesInDir[which];
                        if (file.isDirectory()) {
                            runCommand("cd " + ShellSession.quote(file.getName()));
                        } else {
                            showFileActions(file);
                        }
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showFileActions(final File file) {
        final boolean archive = TarExtractor.isArchive(file);
        final String[] actions = archive
                ? new String[]{"View", "Run with sh", "Extract archive"}
                : new String[]{"View", "Run with sh"};
        new AlertDialog.Builder(getContext())
                .setTitle(file.getName())
                .setItems(actions, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            runCommand("cat -- " + ShellSession.quote(file.getName()));
                        } else if (which == 1) {
                            runCommand("sh -- " + ShellSession.quote(file.getName()));
                        } else {
                            extractLocal(file);
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void pickArchive() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        ((Activity) getContext()).startActivityForResult(intent, REQ_IMPORT);
    }

    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_IMPORT && resultCode == Activity.RESULT_OK
                && data != null && data.getData() != null) {
            importArchive(data.getData());
        }
    }

    private void importArchive(final Uri uri) {
        append("\n[import] reading archive…\n");
        files.execute(new Runnable() {
            public void run() {
                try {
                    String name = displayName(uri);
                    File imports = new File(session.home(), "imports");
                    File target = uniqueFile(imports, safeArchiveName(name));
                    copy(uri, target);
                    final File destination = extract(target);
                    main(new Runnable() {
                        public void run() {
                            append("\n[archive] " + target.getName() + "\n");
                            session.setDirectory(destination);
                            updateStatus();
                            append("Extracted into " + displayPath(destination) + "\n");
                            runCommand("ls -la");
                        }
                    });
                } catch (Exception e) {
                    final String message = message(e);
                    main(new Runnable() {
                        public void run() {
                            append("\n[archive error] " + message + "\n");
                        }
                    });
                }
            }
        });
    }

    private void extractLocal(final File archive) {
        append("\n[extract] " + archive.getName() + "…\n");
        files.execute(new Runnable() {
            public void run() {
                try {
                    final File destination = extract(archive);
                    // extract() already printed the summary; show the destination in the terminal.
                    main(new Runnable() {
                        public void run() {
                            session.setDirectory(destination);
                            updateStatus();
                            append("Extracted into " + displayPath(destination) + "\n");
                            runCommand("ls -la");
                        }
                    });
                } catch (Exception e) {
                    final String message = message(e);
                    main(new Runnable() {
                        public void run() {
                            append("\n[extract error] " + message + "\n");
                        }
                    });
                }
            }
        });
    }

    private File extract(File archive) throws IOException {
        String base = archive.getName();
        String lower = base.toLowerCase(Locale.US);
        if (lower.endsWith(".tar.gz")) {
            base = base.substring(0, base.length() - 7);
        } else if (lower.endsWith(".tgz")) {
            base = base.substring(0, base.length() - 4);
        } else if (lower.endsWith(".tar")) {
            base = base.substring(0, base.length() - 4);
        }
        base = base.replaceAll("[^A-Za-z0-9._-]", "_");
        if (base.length() == 0) {
            base = "archive";
        }
        File root = new File(session.home(), "extracted");
        File destination = uniqueDir(root, base);
        TarExtractor.Result result = TarExtractor.extract(archive, destination);
        final String summary = result.summary();
        main(new Runnable() {
            public void run() {
                append("[extract] " + summary + "\n");
            }
        });
        return destination;
    }

    private void copy(Uri uri, File target) throws IOException {
        ContentResolver resolver = getContext().getContentResolver();
        InputStream in = resolver.openInputStream(uri);
        if (in == null) {
            throw new IOException("Cannot open the picked file.");
        }
        FileOutputStream out = new FileOutputStream(target);
        try {
            byte[] buffer = new byte[8192];
            long total = 0;
            int n;
            while ((n = in.read(buffer)) > 0) {
                total += n;
                if (total > MAX_IMPORT) {
                    throw new IOException("Archive is larger than 128 MB.");
                }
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

    private String displayName(Uri uri) {
        Cursor cursor = null;
        try {
            cursor = getContext().getContentResolver().query(uri, null, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    String name = cursor.getString(index);
                    if (name != null && name.length() > 0) {
                        return name;
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Some providers refuse a null projection; fall back to the URI segment.
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        String fallback = uri.getLastPathSegment();
        return fallback == null ? "archive.tar" : fallback;
    }

    private String safeArchiveName(String name) {
        String clean = name == null ? "" : name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (clean.length() == 0) {
            clean = "archive.tar";
        }
        String lower = clean.toLowerCase(Locale.US);
        if (!(lower.endsWith(".tar") || lower.endsWith(".tar.gz") || lower.endsWith(".tgz"))) {
            clean = clean + ".tar";
        }
        return clean;
    }

    private File uniqueFile(File directory, String name) {
        File candidate = new File(directory, name);
        if (!candidate.exists()) {
            return candidate;
        }
        String base = name;
        String extension = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            extension = name.substring(dot);
        }
        for (int i = 1; i < 1000; i++) {
            candidate = new File(directory, base + "-" + i + extension);
            if (!candidate.exists()) {
                return candidate;
            }
        }
        return new File(directory, System.currentTimeMillis() + "-" + name);
    }

    private File uniqueDir(File directory, String name) {
        File candidate = new File(directory, name);
        if (!candidate.exists()) {
            return candidate;
        }
        for (int i = 2; i < 1000; i++) {
            candidate = new File(directory, name + "-" + i);
            if (!candidate.exists()) {
                return candidate;
            }
        }
        return new File(directory, name + "-" + System.currentTimeMillis());
    }

    private static String message(Exception e) {
        String text = e == null ? "" : e.getMessage();
        if (text == null || text.length() == 0) {
            return e == null ? "unknown error" : e.getClass().getSimpleName();
        }
        return text;
    }

    private static String size(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        }
        if (bytes >= 1024L) {
            return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        }
        return bytes + " B";
    }

    private void toast(String text) {
        android.widget.Toast.makeText(getContext(), text, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void main(Runnable runnable) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            post(runnable);
        }
    }

    private void addWeighted(LinearLayout row, View child) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(4);
        row.addView(child, lp);
    }

    private Button button(Context context, String text, boolean primary) {
        Button button = new Button(context);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(11);
        button.setTextColor(primary ? INK : GOLD);
        button.setBackgroundResource(context.getResources().getIdentifier(
                primary ? "btn_gold" : "btn_ghost", "drawable", context.getPackageName()));
        button.setPadding(dp(6), dp(6), dp(6), dp(6));
        button.setMinHeight(0);
        button.setMinWidth(0);
        return button;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    public void close() {
        session.close();
        files.shutdownNow();
    }
}
