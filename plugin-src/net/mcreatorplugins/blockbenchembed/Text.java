// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).

package net.mcreatorplugins.blockbenchembed;

import net.mcreator.ui.init.L10N;

/** Localized texts of the plugin (lang/texts*.properties, language of MCreator). */
final class Text {

	private Text() {
	}

	static String t(String key, Object... args) {
		return L10N.t("blockbench_creator." + key, args);
	}

}
