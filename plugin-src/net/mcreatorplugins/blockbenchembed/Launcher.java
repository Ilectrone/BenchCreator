// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).

package net.mcreatorplugins.blockbenchembed;

import net.mcreator.plugin.JavaPlugin;
import net.mcreator.plugin.Plugin;
import net.mcreator.plugin.events.workspace.MCreatorLoadedEvent;
import net.mcreator.ui.MCreator;
import net.mcreator.ui.init.L10N;
import net.mcreator.ui.variants.modmaker.ModMaker;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.swing.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

public class Launcher extends JavaPlugin {

	private static final Logger LOG = LogManager.getLogger("BlockbenchEmbed");

	public Launcher(Plugin plugin) {
		super(plugin);

		addListener(MCreatorLoadedEvent.class, event -> SwingUtilities.invokeLater(() -> {
			MCreator mcreator = event.getMCreator();
			// Blockbench is only useful for Java mod projects
			if (mcreator instanceof ModMaker modMaker) {
				BlockbenchPanel panel = new BlockbenchPanel(mcreator);
				modMaker.getWorkspacePanel().resourcesPan.addResourcesTab("benchcreator",
						L10N.t("workspace.resources.tab.blockbench"), panel);
				// MCreator 2024.4 has no "workspace closed" event: the window itself is watched
				mcreator.addWindowListener(new WindowAdapter() {
					@Override public void windowClosed(WindowEvent e) {
						panel.dispose();
					}

					@Override public void windowClosing(WindowEvent e) {
						panel.dispose();
					}
				});
			}
		}));

		LOG.info("{} {} plugin was loaded", Version.NAME, Version.TEXT);
	}

}
