// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).

package net.mcreatorplugins.blockbenchembed;

import net.mcreator.ui.MCreator;
import net.mcreator.ui.chromium.WebView;

import javax.swing.*;
import java.awt.*;
import java.awt.event.HierarchyEvent;

/**
 * The "Blockbench" tab: shows the embedded Blockbench editor.
 * The browser is created only when the tab is shown for the first time, so projects in which
 * the editor is never opened do not pay for it.
 */
public class BlockbenchPanel extends JPanel {

	/** Blockbench files are packed inside the plugin and served by MCreator at this address. */
	static final String START_URL = "http://mcreator/blockbench/index.html";

	private final MCreator mcreator;
	private WebView webView;
	private BlockbenchBridge bridge;

	public BlockbenchPanel(MCreator mcreator) {
		super(new BorderLayout());
		this.mcreator = mcreator;
		setOpaque(false);

		add(createToolbar(), BorderLayout.NORTH);

		addHierarchyListener(e -> {
			if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing())
				ensureWebView();
		});
	}

	private JComponent createToolbar() {
		JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 3));
		bar.setOpaque(false);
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

	private void showAbout() {
		StringBuilder text = new StringBuilder(
				Text.t("about.text", Version.NAME, Version.TEXT, Version.AUTHORS));
		// the address of the source code is set in lang/texts.properties (key blockbench_creator.about.url)
		String url = Text.t("about.url").trim();
		if (!url.isEmpty() && !url.equals("-") && !url.startsWith("blockbench_creator."))
			text.append("\n").append(Text.t("about.source", url));
		JOptionPane.showMessageDialog(this, text.toString(), Text.t("about.title", Version.NAME),
				JOptionPane.INFORMATION_MESSAGE);
	}

	private void reloadBlockbench() {
		if (webView == null)
			return;
		int answer = JOptionPane.showConfirmDialog(this,
				Text.t("reload.confirm.message"),
				Version.NAME, JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
		if (answer != JOptionPane.OK_OPTION)
			return;
		// the page polls the bridge, saves its settings and reloads itself
		if (bridge != null)
			bridge.requestReload();
	}

	private void ensureWebView() {
		if (webView != null)
			return;

		bridge = new BlockbenchBridge(mcreator, this);
		webView = new WebView(START_URL);
		// The bridge has to be (re)installed every time the page is loaded
		webView.addLoadListener(() -> {
			webView.addJavaScriptBridge("mcbridge", bridge);
		});
		add(webView, BorderLayout.CENTER);
		revalidate();
		repaint();
	}

	/** Releases the browser. Called when the workspace is closed. */
	public void dispose() {
		if (webView != null) {
			webView.close();
			webView = null;
		}
	}

}
