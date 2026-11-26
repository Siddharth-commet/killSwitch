package com.killswitch.process;

/**
 * Terminates a process by PID when its daily time budget is exhausted.
 */
public interface ProcessTerminator {
    TerminationResult terminate(long pid, int gracePeriodSeconds, boolean killDescendants);
}
