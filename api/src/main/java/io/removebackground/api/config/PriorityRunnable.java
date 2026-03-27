package io.removebackground.api.config;

/**
 * A Runnable that carries a priority value so it can be ordered inside a
 * {@link java.util.concurrent.PriorityBlockingQueue}.
 *
 * <p>Lower {@code priority} value = executed first.
 * Mapping: PRO → 0, STARTER → 1, FREE → 2, ANONYMOUS → 3.
 */
public class PriorityRunnable implements Runnable, Comparable<PriorityRunnable> {

    private final int      priority;
    private final Runnable delegate;

    public PriorityRunnable(int priority, Runnable delegate) {
        this.priority = priority;
        this.delegate = delegate;
    }

    // ── Static factory helpers ────────────────────────────────────────────────

    /** Maps a quality string ("pro" / "starter" / "free") to a numeric priority. */
    public static int priorityFor(String quality) {
        if (quality == null) return 3; // anonymous
        return switch (quality.toLowerCase()) {
            case "pro"     -> 0;
            case "starter" -> 1;
            case "free"    -> 2;
            default        -> 3;
        };
    }

    // ── Runnable ──────────────────────────────────────────────────────────────

    @Override
    public void run() {
        delegate.run();
    }

    // ── Comparable — lower = higher priority ─────────────────────────────────

    @Override
    public int compareTo(PriorityRunnable other) {
        return Integer.compare(this.priority, other.priority);
    }

    public int getPriority() {
        return priority;
    }
}
