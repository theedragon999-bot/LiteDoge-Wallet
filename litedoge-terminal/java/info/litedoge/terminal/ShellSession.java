package info.litedoge.terminal;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs one command at a time through the device's AOSP shell.
 *
 * <p>This is a real Linux process boundary, but not a bundled distribution: commands see this
 * standalone terminal app's UID and the tools in /system/bin. There is no root, no apt, and no
 * glibc. A script can be run as {@code sh file}; Android 10+ blocks exec of arbitrary binaries
 * from app storage, which is why the UI does not pretend that downloaded ELF files will run.
 *
 * <p>This class lives only in the separate terminal package. The wallet does not start a shell
 * under its own UID.
 */
public final class ShellSession {

    public interface Listener {
        void onOutput(String text);

        void onCommandDone(String command, int exitCode);

        void onBusy(boolean busy);

        void onClear();

        void onDirectoryChanged(File directory);
    }

    private static final int MAX_OUTPUT = 200000;

    private final File home;
    private final String shell;
    private final ExecutorService worker;
    private final AtomicBoolean busy = new AtomicBoolean(false);
    private final List<String> history = new ArrayList<String>();
    private volatile File cwd;
    private volatile Process process;
    private volatile boolean closed;
    private volatile boolean stopped;

    public ShellSession(File home) {
        this(home, chooseShell());
    }

    ShellSession(File home, String shell) {
        this.home = home;
        this.cwd = home;
        this.shell = shell;
        this.worker = Executors.newSingleThreadExecutor(new ThreadFactory() {
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "litedoge-terminal");
                thread.setDaemon(true);
                return thread;
            }
        });
        if (!home.exists()) {
            home.mkdirs();
        }
        new File(home, "imports").mkdirs();
        new File(home, "extracted").mkdirs();
        new File(home, "tmp").mkdirs();
    }

    public File home() {
        return home;
    }

    public File cwd() {
        return cwd;
    }

    public List<String> history() {
        synchronized (history) {
            return new ArrayList<String>(history);
        }
    }

    public boolean isBusy() {
        return busy.get();
    }

    public void setDirectory(File directory) {
        if (directory != null && directory.isDirectory()) {
            cwd = directory;
        }
    }

    public void run(final String raw, final Listener listener) {
        final String command = raw == null ? "" : raw.trim();
        if (command.length() == 0) {
            return;
        }
        if (closed) {
            listener.onOutput("\nThe terminal is closed.\n");
            return;
        }
        if (!busy.compareAndSet(false, true)) {
            listener.onOutput("\nA command is already running. Stop it first.\n");
            return;
        }
        stopped = false;
        synchronized (history) {
            history.add(command);
            if (history.size() > 200) {
                history.remove(0);
            }
        }
        listener.onBusy(true);
        worker.execute(new Runnable() {
            public void run() {
                try {
                    execute(command, listener);
                } finally {
                    busy.set(false);
                    listener.onBusy(false);
                }
            }
        });
    }

    public void cancel() {
        stopped = true;
        Process running = process;
        if (running != null) {
            running.destroy();
        }
    }

    public void close() {
        closed = true;
        cancel();
        worker.shutdownNow();
    }

    private void execute(String command, Listener listener) {
        if ("clear".equals(command)) {
            listener.onClear();
            listener.onCommandDone(command, 0);
            return;
        }
        if ("pwd".equals(command)) {
            listener.onOutput(cwd.getAbsolutePath() + "\n");
            listener.onCommandDone(command, 0);
            return;
        }
        if ("help".equals(command)) {
            listener.onOutput(helpText());
            listener.onCommandDone(command, 0);
            return;
        }
        if ("history".equals(command)) {
            StringBuilder out = new StringBuilder();
            List<String> entries = history();
            for (int i = 0; i < entries.size(); i++) {
                out.append(String.format(Locale.US, "%4d  %s%n", i + 1, entries.get(i)));
            }
            listener.onOutput(out.toString());
            listener.onCommandDone(command, 0);
            return;
        }
        if (command.equals("cd") || command.startsWith("cd ")) {
            String argument = command.length() == 2 ? "" : unquote(command.substring(3).trim());
            File target = resolve(argument);
            if (target == null || !target.isDirectory()) {
                listener.onOutput("cd: no such directory: " + argument + "\n");
                listener.onCommandDone(command, 1);
                return;
            }
            cwd = target;
            listener.onDirectoryChanged(target);
            listener.onCommandDone(command, 0);
            return;
        }
        if ("exit".equals(command)) {
            listener.onOutput("This tab stays open. Use Stop to cancel a running command.\n");
            listener.onCommandDone(command, 0);
            return;
        }

        ProcessBuilder builder = new ProcessBuilder(shell, "-c", command);
        builder.directory(cwd);
        builder.redirectErrorStream(true);
        Map<String, String> env = builder.environment();
        env.put("HOME", home.getAbsolutePath());
        env.put("PWD", cwd.getAbsolutePath());
        env.put("TMPDIR", new File(home, "tmp").getAbsolutePath());
        env.put("PATH", "/system/bin:/system/xbin:/vendor/bin:/product/bin:/sbin:/bin");
        env.put("TERM", "dumb");
        env.put("NO_COLOR", "1");
        env.put("LANG", "C");
        env.put("LC_ALL", "C");

        int exit = -1;
        try {
            Process started = builder.start();
            process = started;
            started.getOutputStream().close();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(started.getInputStream(),
                            java.nio.charset.Charset.forName("UTF-8")));
            StringBuilder chunk = new StringBuilder();
            int chars = 0;
            int total = 0;
            int c;
            while ((c = reader.read()) >= 0) {
                if (closed) {
                    started.destroy();
                    break;
                }
                if (c == '\r') {
                    continue;
                }
                chunk.append((char) c);
                chars++;
                total++;
                if (chars >= 4096) {
                    listener.onOutput(stripAnsi(chunk.toString()));
                    chunk.setLength(0);
                    chars = 0;
                }
                if (total > MAX_OUTPUT) {
                    listener.onOutput("\n[output truncated; command stopped]\n");
                    started.destroy();
                    break;
                }
            }
            if (chunk.length() > 0) {
                listener.onOutput(stripAnsi(chunk.toString()));
            }
            exit = started.waitFor();
            if (stopped) {
                exit = 0;
            }
        } catch (IOException e) {
            if (stopped) {
                listener.onOutput("\n[stopped]\n");
                exit = 0;
            } else {
                listener.onOutput("Cannot run the shell: " + e.getMessage() + "\n");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            listener.onOutput("\nCommand interrupted.\n");
        } finally {
            process = null;
        }
        listener.onCommandDone(command, exit);
    }

    private File resolve(String argument) {
        String value = argument == null ? "" : argument.trim();
        if (value.length() == 0 || "~".equals(value)) {
            value = home.getAbsolutePath();
        } else if (value.startsWith("~/")) {
            value = new File(home, value.substring(2)).getAbsolutePath();
        }
        File target = new File(value);
        if (!target.isAbsolute()) {
            target = new File(cwd, value);
        }
        try {
            return target.getCanonicalFile();
        } catch (IOException e) {
            return null;
        }
    }

    public static String quote(String value) {
        if (value == null || value.length() == 0) {
            return "''";
        }
        if (value.matches("[A-Za-z0-9_./:@%+=,-]+")) {
            return value;
        }
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private static String unquote(String value) {
        if (value.length() >= 2
                && ((value.startsWith("\"") && value.endsWith("\""))
                || (value.startsWith("'") && value.endsWith("'")))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static String stripAnsi(String text) {
        return text.replaceAll("\u001B\\][^\u0007]*(?:\u0007|\u001B\\\\)", "")
                .replaceAll("\u001B\\[[0-9;?]*[ -/]*[@-~]", "")
                .replace("\u0007", "");
    }

    private static String chooseShell() {
        File system = new File("/system/bin/sh");
        return system.isFile() ? system.getAbsolutePath() : "/bin/sh";
    }

    private static String helpText() {
        return "LiteDoge terminal commands\n"
                + "  help                 this text\n"
                + "  pwd                  current directory\n"
                + "  cd [dir]             change directory (~ is the workspace)\n"
                + "  clear                clear the screen\n"
                + "  history              command history\n"
                + "  exit                 leave the shell (the tab stays open)\n"
                + "\n"
                + "Everything else goes to /system/bin/sh. Android toybox supplies ls, cat, cp, mv,\n"
                + "rm, mkdir, tar, gzip, sed, awk, grep, find and whatever else this device has.\n"
                + "This is the device's Linux userland, not a bundled distribution: no apt, no root, no\n"
                + "glibc. Shell scripts run with 'sh file'. Use Files or Import .tar for archives.\n";
    }
}
