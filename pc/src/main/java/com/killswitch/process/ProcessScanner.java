package com.killswitch.process;

import java.util.List;

/**
 * Discovers currently running desktop processes.
 */
public interface ProcessScanner {
    List<ProcessSnapshot> scanRunningProcesses();
}
