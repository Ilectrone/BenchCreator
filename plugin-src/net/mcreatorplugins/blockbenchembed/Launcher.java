// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).

package net.mcreatorplugins.blockbenchembed;

import net.mcreator.plugin.JavaPlugin;
import net.mcreator.plugin.Plugin;
import net.mcreator.plugin.events.workspace.MCreatorClosedEvent;
import net.mcreator.plugin.events.workspace.MCreatorLoadedEvent;
import net.mcreator.ui.MCreator;
import net.mcreator.ui.init.L10N;
import net.mcreator.ui.variants.modmaker.ModMaker;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.swing.*;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class Launcher extends JavaPlugin {

	private static final Logger LOG = LogManager.getLogger("BlockbenchEmbed");

	private final Map<MCreator, BlockbenchPanel> panels = new ConcurrentHashMap<>();

	public Launcher(Plugin plugin) {
		super(plugin);

		addListener(MCreatorLoadedEvent.class, event -> SwingUtilities.invokeLater(() -> {
			MCreator mcreator = event.getMCreator();
			// Blockbench is only useful for Java mod projects
			if (mcreator instanceof ModMaker modMaker) {
				BlockbenchPanel panel = new BlockbenchPanel(mcreator);
				panels.put(mcreator, panel);
				modMaker.getWorkspacePanel().resourcesPan.addResourcesTab(
						L10N.t("workspace.resources.tab.blockbench"), panel);
			}
		}));

		addListener(MCreatorClosedEvent.class, event -> SwingUtilities.invokeLater(() -> {
			BlockbenchPanel panel = panels.remove(event.getMCreator());
			if (panel != null)
				panel.dispose();
		}));

		LOG.info("{} {} plugin was loaded", Version.NAME, Version.TEXT);
	}

}
