package com.killswitch.process;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JavaProcessHandleTest {

    @Test
    void scannerListsProcessesAndExcludesSelf() {
        long selfPid = ProcessHandle.current().pid();
        JavaProcessHandleScanner scanner = new JavaProcessHandleScanner();

        List<ProcessSnapshot> snapshots = scanner.scanRunningProcesses();
        assertThat(snapshots).isNotEmpty();
        assertThat(snapshots).noneMatch(snap -> snap.pid() == selfPid);
    }

    @Test
    void terminatorClosesLiveSubprocessViaProcessHandle() throws Exception {
        boolean isWindows = System.getProperty("os.name").toLowerCase().contains("win");
        ProcessBuilder pb = isWindows
                ? new ProcessBuilder("ping", "-n", "30", "127.0.0.1")
                : new ProcessBuilder("sleep", "30");
        Process child = pb.start();
        try {
            assertThat(child.isAlive()).isTrue();
            JavaProcessTerminator terminator = new JavaProcessTerminator();
            TerminationResult result = terminator.terminate(child.pid(), 1, true);
            assertThat(result.isTerminated()).isTrue();
            assertThat(result.outcome()).isIn(
                    TerminationResult.Outcome.GRACEFUL_TERMINATED,
                    TerminationResult.Outcome.FORCE_TERMINATED
            );
            assertThat(child.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThat(child.isAlive()).isFalse();
        } finally {
            if (child.isAlive()) {
                child.destroyForcibly();
            }
        }
    }
}
