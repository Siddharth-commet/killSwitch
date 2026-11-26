package com.killswitch.process;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Pure-Java process terminator using Java 9 {@link ProcessHandle#destroy()} and
 * {@link ProcessHandle#destroyForcibly()} with an {@link ProcessHandle#onExit()} grace period.
 */
public class JavaProcessTerminator implements ProcessTerminator {
    private static final Logger log = LoggerFactory.getLogger(JavaProcessTerminator.class);
    private static final int FORCE_WAIT_SECONDS = 2;

    @Override
    public TerminationResult terminate(long pid, int gracePeriodSeconds, boolean killDescendants) {
        if (pid == ProcessHandle.current().pid()) {
            return new TerminationResult(pid, TerminationResult.Outcome.FAILED, 0,
                    "Refusing to terminate KillSwitch itself");
        }

        Optional<ProcessHandle> handleOpt = ProcessHandle.of(pid);
        if (handleOpt.isEmpty() || !handleOpt.get().isAlive()) {
            return new TerminationResult(pid, TerminationResult.Outcome.ALREADY_EXITED, 0,
                    "Process already exited");
        }

        ProcessHandle target = handleOpt.get();
        List<ProcessHandle> descendants = killDescendants ? target.descendants().toList() : List.of();
        int signaled = 0;

        if (killDescendants) {
            for (ProcessHandle child : descendants) {
                if (child.isAlive() && child.destroy()) {
                    signaled++;
                }
            }
        }

        boolean destroyRequested = target.destroy();
        if (!target.isAlive()) {
            return new TerminationResult(pid, TerminationResult.Outcome.GRACEFUL_TERMINATED, signaled,
                    "Closed gracefully");
        }

        if (gracePeriodSeconds > 0 && destroyRequested) {
            try {
                target.onExit().get(gracePeriodSeconds, TimeUnit.SECONDS);
                return new TerminationResult(pid, TerminationResult.Outcome.GRACEFUL_TERMINATED, signaled,
                        "Closed gracefully within " + gracePeriodSeconds + "s grace period");
            } catch (TimeoutException ignored) {
                log.debug("PID {} did not exit within {}s grace period; escalating to destroyForcibly()",
                        pid, gracePeriodSeconds);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new TerminationResult(pid, TerminationResult.Outcome.FAILED, signaled,
                        "Interrupted while waiting for graceful exit");
            } catch (ExecutionException e) {
                log.warn("Error awaiting onExit() for PID {}", pid, e);
            }
        }

        if (killDescendants) {
            for (ProcessHandle child : descendants) {
                if (child.isAlive()) {
                    child.destroyForcibly();
                }
            }
        }

        boolean forceRequested = target.destroyForcibly();
        if (!target.isAlive()) {
            return new TerminationResult(pid, TerminationResult.Outcome.FORCE_TERMINATED, signaled,
                    "Force-closed after grace period");
        }

        try {
            target.onExit().get(FORCE_WAIT_SECONDS, TimeUnit.SECONDS);
            return new TerminationResult(pid, TerminationResult.Outcome.FORCE_TERMINATED, signaled,
                    "Force-closed after grace period");
        } catch (TimeoutException e) {
            return new TerminationResult(pid, TerminationResult.Outcome.FAILED, signaled,
                    forceRequested ? "Process remained alive after destroyForcibly()"
                            : "OS denied permission to terminate process");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new TerminationResult(pid, TerminationResult.Outcome.FAILED, signaled,
                    "Interrupted during force termination");
        } catch (ExecutionException e) {
            return new TerminationResult(pid, TerminationResult.Outcome.FAILED, signaled,
                    "Failed awaiting process termination: " + e.getMessage());
        }
    }
}
