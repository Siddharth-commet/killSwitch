package com.killswitch.process;

import java.util.List;

/**
 * Discovers applications installed on the operating system (e.g. Windows Registry, Start Menu).
 */
public interface InstalledAppDiscovery {
    List<InstalledApp> discoverInstalledApps();
}
