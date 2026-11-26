package com.killswitch.model;

/**
 * Current runtime status of a tracked application.
 */
public enum AppState {
    IDLE,
    RUNNING,
    WARNING,
    EXHAUSTED,
    DISABLED
}
