package com.killswitch.process;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Pure-Java process scanner backed by the Java 9 {@link ProcessHandle} API.
 */
public class JavaProcessHandleScanner implements ProcessScanner {

    @Override
    public List<ProcessSnapshot> scanRunningProcesses() {
        long selfPid = ProcessHandle.current().pid();
        List<ProcessSnapshot> snapshots = new ArrayList<>();

        ProcessHandle.allProcesses().forEach(handle -> {
            if (handle.pid() == selfPid || !handle.isAlive()) {
                return;
            }
            ProcessHandle.Info info = handle.info();
            Optional<String> commandOpt = info.command();
            if (commandOpt.isEmpty() || commandOpt.get().isBlank()) {
                return;
            }
            String command = commandOpt.get();
            String executableName = ProcessSnapshot.normalizeExecutableName(command);
            if (executableName.isEmpty()) {
                return;
            }
            Long parentPid = handle.parent().map(ProcessHandle::pid).orElse(null);
            Instant startTime = info.startInstant().orElse(null);
            snapshots.add(new ProcessSnapshot(handle.pid(), executableName, command, parentPid, startTime));
        });

        return snapshots;
    }
}
