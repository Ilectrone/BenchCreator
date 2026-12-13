# Changelog

## 1.20244.0 (port for MCreator 2024.4)
- Same features as 1.20263.0, but with Chromium (JCEF) brought by the plugin, because MCreator 2024.4 has no WebGL in its built-in browser
- The plugin zip stays small (under 50 MB, the limit of the MCreator website): Chromium (about 100 MB) is downloaded once, with a SHA-1 check, when the tab is first opened; then it works offline
- If Chromium cannot start, the tab offers to open Blockbench in the system browser
- Local HTTP server on 127.0.0.1 (port 38241, random one if busy) with a random session key, Host/Origin checks; stops when all workspaces are closed
- New file `lib/mcreator_shim.js` replaces the Java bridge with requests to that server
- Buttons "Open Blockbench in browser" / "Copy link" as an alternative

## 1.20263.0 (first release, for MCreator 2026.3)
- Blockbench 5.2.4 as a tab in the Resources section, works offline
- Save / Save as / export into the folder `blockbench_projects` of the workspace, with a file dialog for "Save as" and exports
- File names are converted to lower case with `_` between words
- Saved projects with preview pictures in the "Recent" list
- Settings and Blockbench plugins are kept between MCreator starts
- Language "Default" = language of MCreator; interface texts of the plugin in English and Russian
- "Reload Blockbench" and "About" buttons
