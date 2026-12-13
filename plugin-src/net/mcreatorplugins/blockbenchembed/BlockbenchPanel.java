// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).

package net.mcreatorplugins.blockbenchembed;

import net.mcreator.ui.MCreator;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;

/**
 * The "BenchCreator" tab (MCreator 2024.4 version). The built-in browser of MCreator 2024.4 has no WebGL,
 * so Blockbench is shown with JCEF (Chromium), which this plugin brings along. The page comes from a local
 * server ({@link BenchServer}). When JCEF cannot start, the tab offers to open Blockbench in the system browser.
 * Models are saved into the blockbench_projects folder of the workspace.
 */
public class BlockbenchPanel extends JPanel {

	private final BlockbenchBridge bridge;
	private final JLabel status = new JLabel();
	private final CardLayout cards = new CardLayout();
	private final JPanel cardPanel = new JPanel(cards);
	private final JLabel loading = new JLabel();
	private final JLabel failure = new JLabel();
	private String url;
	private boolean disposed;
	private boolean started;
	private org.cef.CefClient cefClient;
	private org.cef.browser.CefBrowser cefBrowser;

	public BlockbenchPanel(MCreator mcreator) {
		super(new BorderLayout());
		setOpaque(false);
		bridge = new BlockbenchBridge(mcreator, this);

		add(createToolbar(), BorderLayout.NORTH);

		JPanel loadingCard = new JPanel(new BorderLayout());
		loadingCard.setOpaque(false);
		loading.setHorizontalAlignment(SwingConstants.CENTER);
		loading.setText(Text.t("engine.starting"));
		loadingCard.add(loading, BorderLayout.CENTER);
		cardPanel.setOpaque(false);
		cardPanel.add(loadingCard, "loading");

		JPanel center = new JPanel();
		center.setOpaque(false);
		center.setLayout(new BoxLayout(center, BoxLayout.Y_AXIS));
		center.setBorder(BorderFactory.createEmptyBorder(40, 40, 40, 40));

		JLabel title = new JLabel(Version.NAME);
		title.setFont(title.getFont().deriveFont(Font.BOLD, 28f));
		title.setAlignmentX(Component.LEFT_ALIGNMENT);
		center.add(title);
		center.add(Box.createVerticalStrut(12));

		failure.setAlignmentX(Component.LEFT_ALIGNMENT);
		center.add(failure);
		center.add(Box.createVerticalStrut(10));

		JButton retry = new JButton(Text.t("engine.retry"));
		retry.setAlignmentX(Component.LEFT_ALIGNMENT);
		retry.addActionListener(e -> {
			synchronized (this) {
				started = false;
			}
			cards.show(cardPanel, "loading");
			startEmbedded();
		});
		center.add(retry);
		center.add(Box.createVerticalStrut(18));

		JButton open = new JButton(Text.t("panel.open"));
		open.setFont(open.getFont().deriveFont(Font.BOLD, 15f));
		open.setAlignmentX(Component.LEFT_ALIGNMENT);
		open.addActionListener(e -> openInBrowser());
		center.add(open);
		center.add(Box.createVerticalStrut(10));

		status.setAlignmentX(Component.LEFT_ALIGNMENT);
		status.setEnabled(false);
		center.add(status);

		JPanel wrapper = new JPanel(new BorderLayout());
		wrapper.setOpaque(false);
		wrapper.add(center, BorderLayout.NORTH);
		cardPanel.add(wrapper, "fallback");
		add(cardPanel, BorderLayout.CENTER);
		cards.show(cardPanel, "loading");

		// the engine is started when the tab is shown for the first time
		addHierarchyListener(e -> {
			if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing())
				startEmbedded();
		});
	}

	/** Starts Chromium (JCEF) in the background and puts its view into the tab. */
	private void startEmbedded() {
		synchronized (this) {
			if (started || disposed)
				return;
			started = true;
		}
		Thread thread = new Thread(() -> {
			try {
				String address = ensureServer();
				org.cef.CefApp app = JcefHost.start(
						message -> SwingUtilities.invokeLater(() -> loading.setText(message)));
				SwingUtilities.invokeLater(() -> {
					try {
						if (disposed)
							return;
						cefClient = app.createClient();
						cefBrowser = cefClient.createBrowser(address, false, false);
						cardPanel.add(cefBrowser.getUIComponent(), "browser");
						cards.show(cardPanel, "browser");
						cardPanel.revalidate();
					} catch (Throwable e) {
						showFallback(e);
					}
				});
			} catch (Throwable e) {
				SwingUtilities.invokeLater(() -> showFallback(e));
			}
		}, "BenchCreator-start");
		thread.setDaemon(true);
		thread.start();
	}

	private void showFallback(Throwable e) {
		String reason = String.valueOf(e.getMessage());
		failure.setText("<html><body style='width:560px'>" + Text.t("engine.failed", escape(reason)).replace("\n", "<br>")
				+ "</body></html>");
		cards.show(cardPanel, "fallback");
	}

	private static String escape(String s) {
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	private JComponent createToolbar() {
		JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 3));
		bar.setOpaque(false);
		JButton open = new JButton(Text.t("panel.open"));
		open.addActionListener(e -> openInBrowser());
		bar.add(open);
		JButton copy = new JButton(Text.t("panel.copy"));
		copy.setToolTipText(Text.t("panel.copy.tooltip"));
		copy.addActionListener(e -> copyLink());
		bar.add(copy);
		JButton reload = new JButton(Text.t("reload.button"));
		reload.setToolTipText(Text.t("reload.tooltip"));
		reload.addActionListener(e -> reloadBlockbench());
		bar.add(reload);
		JButton about = new JButton(Text.t("about.button"));
		about.addActionListener(e -> showAbout());
		bar.add(about);
		JLabel version = new JLabel(Version.NAME + "  " + Version.TEXT);
		version.setEnabled(false);
		bar.add(version);
		return bar;
	}

	/** Starts the server (if needed) and returns the address of the editor. */
	private synchronized String ensureServer() throws java.io.IOException {
		if (disposed)
			throw new java.io.IOException("closed");
		BenchServer server = BenchServer.instance();
		if (url == null || !server.hasSession(bridge))
			url = server.register(bridge);
		return url;
	}

	private void openInBrowser() {
		try {
			String address = ensureServer();
			status.setText(Text.t("panel.status.running", address));
			boolean opened = false;
			try {
				if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
					Desktop.getDesktop().browse(new java.net.URI(address));
					opened = true;
				}
			} catch (Throwable ignored) {
			}
			if (!opened) {
				copyLink();
				JOptionPane.showMessageDialog(this, Text.t("panel.manual", address), Version.NAME,
						JOptionPane.INFORMATION_MESSAGE);
			}
		} catch (Throwable e) {
			status.setText(Text.t("panel.status.error", String.valueOf(e.getMessage())));
		}
	}

	private void copyLink() {
		try {
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(ensureServer()), null);
		} catch (Throwable e) {
			status.setText(Text.t("panel.status.error", String.valueOf(e.getMessage())));
		}
	}

	private void showAbout() {
		StringBuilder text = new StringBuilder(
				Text.t("about.text", Version.NAME, Version.TEXT, Version.AUTHORS));
		// the address of the source code is set in lang/texts.properties (key blockbench_creator.about.url)
		String address = Text.t("about.url").trim();
		if (!address.isEmpty() && !address.equals("-") && !address.startsWith("blockbench_creator."))
			text.append("\n").append(Text.t("about.source", address));
		JOptionPane.showMessageDialog(this, text.toString(), Text.t("about.title", Version.NAME),
				JOptionPane.INFORMATION_MESSAGE);
	}

	private void reloadBlockbench() {
		int answer = JOptionPane.showConfirmDialog(this, Text.t("reload.confirm.message"), Version.NAME,
				JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
		if (answer != JOptionPane.OK_OPTION)
			return;
		// the open page polls the bridge, saves its settings and reloads itself
		bridge.requestReload();
	}

	/** Stops serving this workspace. Called when the workspace window is closed. */
	public synchronized void dispose() {
		if (disposed)
			return;
		disposed = true;
		try {
			if (cefBrowser != null)
				cefBrowser.close(true);
			if (cefClient != null)
				cefClient.dispose();
		} catch (Throwable ignored) {
		}
		BenchServer.unregister(bridge);
	}

}
