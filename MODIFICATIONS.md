# Changes made to Blockbench 5.2.4 (GPL-3.0-or-later, section 5a)

Changed on 2026-12-10 (1.20263.0), 2026-12-12 (port 1.20244.0) by 4_Ilectrone_2 and Claude.
The exact difference to the original source is in `patches/blockbench-5.2.4-to-creator.patch`.

New files
- `js/mcreator_bridge.ts` - replaces file-saver: sends saved files to MCreator (`window.mcbridge`), file picker, project preview pictures, texts (English / Russian)
- `lib/mcreator_runtime.js` - saves settings and plugins between starts, list of saved projects, links in the system browser, reload command
- `lib/mcreator_shim.js` - (2024.4 version only) recreates `window.mcbridge` with requests to the local server of the plugin
- `lib/mcreator_network_guard.js` - blocks the statistics requests of Blockbench

Changed files
- `index.html` - loads the scripts above, removes the "download app" button
- `js/api.ts` - `Blockbench.openLink` opens links through MCreator
- `js/file_system.ts` - opening files through the MCreator file picker
- `js/formats/bbmodel.js` - "Save project" saves without asking
- `js/interface/setup_settings.js` - default language is "default"
- `js/interface/start_screen.ts` - saved projects and previews in the "Recent" list on the start page
- `js/languages.ts` - language option "Default" (= language of MCreator)
- `js/plugin_loader.ts` - copies installed plugins to disk

Java part of the plugin (`plugin-src/`) is new code of this project.
