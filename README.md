# BenchCreator for MCreator 2024.4

Version **1.20244.0** - authors: **4_Ilectrone_2 and Claude** - license: **GPL-3.0-or-later**

Adds a **BenchCreator** tab to the *Resources* section of MCreator (Java mod projects). The tab shows the real
[Blockbench](https://www.blockbench.net) 3D editor (version 5.2.4) inside MCreator with Chromium (JCEF, downloaded on first use), because the browser inside MCreator 2024.4 (JavaFX WebView) has no WebGL. If Chromium cannot start, the tab offers to open the editor in your web browser. A small local server (127.0.0.1 only, random per-session key) serves the page. It works **without internet**; Blockbench plugins may use the
internet when the computer is online. Russian version of this file: [README_RU.md](README_RU.md).

> Independent project. Not affiliated with or endorsed by the Blockbench project or Pylo (MCreator).

## Install

1. Download `bcreator_v1-20244-0.zip` from the **Releases** page.
2. MCreator -> *Preferences* -> *Plugins* -> *Load plugin from file* -> choose the zip. (Java plugins must be allowed in the MCreator preferences.)
3. In MCreator 2024.4 Java plugins are OFF by default: tick the "Java plugins" checkbox in Preferences -> Plugins, then restart MCreator. Open a Java mod project -> **Resources** -> **BenchCreator** . The first start downloads Chromium once (internet needed, about 100 MB) and unpacks it.

## How files are stored

Everything is saved inside the folder `blockbench_projects` of your workspace; the plugin never writes to other folders. Import models and textures into MCreator yourself.

| File | Folder |
|---|---|
| `.bbmodel` projects | `projects/` |
| exported models (`.json`, `.java`, `.obj`, `.mtl`) | folder of the project type: `generic_model`, `image`, `minecraft_java_model`, `minecraft_bedrock_model`, `minecraft_bedrock_block`, `modded_entity`, `optifine_entity`, `skin` |
| animations `*.animation.json` | `animations/` |
| textures | `textures/` |
| preview pictures of projects | `thumbnails/` |
| other files | `exports/` |

- *Save project* writes to `projects/` without questions; *Save project as* and exports show a file dialog.
- File names of models, animations and textures are converted: `BlockTest.json` becomes `block_test.json` (Minecraft needs lower case).
- Settings and installed Blockbench plugins are stored in `.mcreator/blockbench_creator/` in your user folder.
- Blockbench language **Default** = language of MCreator.

## Build from source

Needs Node.js 20+ and internet (once; small JCEF libraries come from Maven Central. Chromium itself is downloaded by the plugin when it is first used). Run `build.bat` (Windows) or `build.sh` (Linux/macOS). The result is `bcreator_v1-20244-0.zip`.
The source of the Java part is in `plugin-src/`, the (modified) Blockbench is in `blockbench-src/`, the changes are listed in `MODIFICATIONS.md`.
To show the address of your repository in the "About" dialog, put it into `plugin/lang/texts.properties` (key `blockbench_creator.about.url`) before building.

## License

GPL-3.0-or-later, see [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md). Blockbench (c) JannisX11 and contributors.
