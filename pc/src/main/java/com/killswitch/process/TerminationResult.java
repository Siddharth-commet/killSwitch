package com.killswitch.process;

/**
 * Result of attempting to close a running process.
 */
public record TerminationResult(
        long pid,
        Outcome outcome,
        int descendantsSignaled,
        String message
) {
    public enum Outcome {
        GRACEFUL_TERMINATED,
        FORCE_TERMINATED,
        ALREADY_EXITED,
        FAILED
    }

    public boolean isTerminated() {
        return outcome == Outcome.GRACEFUL_TERMINATED
                || outcome == Outcome.FORCE_TERMINATED
                || outcome == Outcome.ALREADY_EXITED;
    }
}
