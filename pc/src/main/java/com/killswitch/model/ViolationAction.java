package com.killswitch.model;

/**
 * Outcome of a warning or termination enforcement action.
 */
public enum ViolationAction {
    WARNED,
    GRACEFUL_TERMINATED,
    FORCE_TERMINATED,
    TERMINATION_FAILED
}
