package info.litedoge.wallet.table;

import java.io.Serializable;

/**
 * A table that can be paused when the activity leaves the foreground and restored after the
 * system recreates it. The snapshot is the pure game engine, so a restored table deals the same
 * hand rather than a new one.
 */
public interface TableSession {

    void pauseTable();

    void resumeTable();

    Serializable tableSnapshot();

    void restoreTable(Serializable state);

    /** One short line for accessibility announcements and the leave summary. */
    String tableStatus();
}
