package com.total.ai;

import java.util.concurrent.TimeUnit;

/** Saved generation outlives the browser, within one inherited thirty-minute acceptance deadline. */
public final class AiGenerationScope implements AutoCloseable {
    private static final long MAX_DURATION_MS = TimeUnit.MINUTES.toMillis(30);
    private static final ThreadLocal<Long> DEADLINE = new ThreadLocal<>();
    private final Long previous;

    private AiGenerationScope(long deadlineEpochMillis) {
        previous = DEADLINE.get();
        long bounded = Math.min(deadlineEpochMillis, System.currentTimeMillis() + MAX_DURATION_MS);
        DEADLINE.set(previous == null ? bounded : Math.min(previous, bounded));
    }

    public static AiGenerationScope open() { return openUntil(System.currentTimeMillis() + MAX_DURATION_MS); }
    public static AiGenerationScope openUntil(long deadlineEpochMillis) { return new AiGenerationScope(deadlineEpochMillis); }
    public static boolean isActive() { return DEADLINE.get() != null; }
    public static long deadlineEpochMillis() { Long value = DEADLINE.get(); return value == null ? 0L : value; }

    public static long remainingMillis() {
        Long deadline = DEADLINE.get();
        if (deadline == null) throw new IllegalStateException("No saved AI generation scope is active");
        long remaining = deadline - System.currentTimeMillis();
        if (remaining <= 0L) throw new DeadlineExceededException();
        return remaining;
    }

    /** Socket reads must be bounded too; zero would mean an unlimited wait. */
    public static int readTimeout(int configured) {
        return isActive() ? (int) Math.min(Integer.MAX_VALUE, remainingMillis()) : configured;
    }

    @Override public void close() {
        if (previous == null) DEADLINE.remove();
        else DEADLINE.set(previous);
    }

    public static final class DeadlineExceededException extends IllegalStateException {
        public DeadlineExceededException() { super("Saved AI generation acceptance deadline exceeded"); }
    }
}
