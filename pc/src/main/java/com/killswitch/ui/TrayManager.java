package com.killswitch.ui;

import javax.swing.SwingUtilities;
import java.awt.AWTException;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;

/**
 * Manages the Windows SystemTray icon, quick actions menu, and desktop toast notifications.
 */
public class TrayManager {
    private final Runnable onOpenWindow;
    private final Runnable onTogglePause;
    private final Runnable onExit;

    private TrayIcon trayIcon;
    private MenuItem pauseMenuItem;
    private boolean installed;

    public TrayManager(Runnable onOpenWindow, Runnable onTogglePause, Runnable onExit) {
        this.onOpenWindow = onOpenWindow;
        this.onTogglePause = onTogglePause;
        this.onExit = onExit;
    }

    public boolean install() {
        if (!SystemTray.isSupported()) {
            return false;
        }
        try {
            PopupMenu menu = new PopupMenu();

            MenuItem openItem = new MenuItem("Open KillSwitch");
            openItem.addActionListener(e -> SwingUtilities.invokeLater(onOpenWindow));

            pauseMenuItem = new MenuItem("Pause Monitoring");
            pauseMenuItem.addActionListener(e -> SwingUtilities.invokeLater(onTogglePause));

            MenuItem exitItem = new MenuItem("Exit");
            exitItem.addActionListener(e -> SwingUtilities.invokeLater(onExit));

            menu.add(openItem);
            menu.add(pauseMenuItem);
            menu.addSeparator();
            menu.add(exitItem);

            trayIcon = new TrayIcon(createAppIcon(32), "KillSwitch — App Time Budget Enforcer", menu);
            trayIcon.setImageAutoSize(true);
            trayIcon.addActionListener(e -> SwingUtilities.invokeLater(onOpenWindow));

            SystemTray.getSystemTray().add(trayIcon);
            installed = true;
            return true;
        } catch (AWTException e) {
            return false;
        }
    }

    public boolean isInstalled() {
        return installed;
    }

    public void updatePausedState(boolean paused) {
        if (pauseMenuItem != null) {
            pauseMenuItem.setLabel(paused ? "Resume Monitoring" : "Pause Monitoring");
        }
        if (trayIcon != null) {
            trayIcon.setToolTip(paused
                    ? "KillSwitch (Paused)"
                    : "KillSwitch — Monitoring Active");
        }
    }

    public void displayMessage(String title, String message, TrayIcon.MessageType type) {
        if (installed && trayIcon != null) {
            trayIcon.displayMessage(title, message, type);
        }
    }

    public void uninstall() {
        if (installed && trayIcon != null && SystemTray.isSupported()) {
            SystemTray.getSystemTray().remove(trayIcon);
            installed = false;
        }
    }

    public static Image createAppIcon(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        g.setColor(new Color(22, 34, 56));
        g.fillRoundRect(1, 1, size - 2, size - 2, size / 4, size / 4);

        g.setColor(new Color(220, 53, 69));
        g.setStroke(new BasicStroke(Math.max(2f, size / 10f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        int pad = size / 4;
        g.drawArc(pad, pad + 1, size - 2 * pad, size - 2 * pad, 125, 290);
        g.drawLine(size / 2, pad - 1, size / 2, size / 2);

        g.dispose();
        return img;
    }
}
