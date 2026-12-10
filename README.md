# BenchCreator for MCreator 2026.3

Version **1.20263.0** - authors: **4_Ilectrone_2 and Claude** - license: **GPL-3.0-or-later**

Adds a **BenchCreator** tab to the *Resources* section of MCreator (Java mod projects). Inside is the real
[Blockbench](https://www.blockbench.net) 3D editor (version 5.2.4). It works **without internet**; Blockbench plugins may use the
internet when the computer is online. Russian version of this file: [README_RU.md](README_RU.md).

> Independent project. Not affiliated with or endorsed by the Blockbench project or Pylo (MCreator).

## Install

1. Download `bcreator_v1-20263-0.zip` from the **Releases** page.
2. MCreator -> *Preferences* -> *Plugins* -> *Load plugin from file* -> choose the zip. (Java plugins must be allowed in the MCreator preferences.)
3. Restart MCreator. Open a Java mod project -> **Resources** -> **BenchCreator**.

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

Needs Node.js 20+ and internet (once). Run `build.bat` (Windows) or `build.sh` (Linux/macOS). The result is `bcreator_v1-20263-0.zip`.
The source of the Java part is in `plugin-src/`, the (modified) Blockbench is in `blockbench-src/`, the changes are listed in `MODIFICATIONS.md`.
To show the address of your repository in the "About" dialog, put it into `plugin/lang/texts.properties` (key `blockbench_creator.about.url`) before building.

## License

GPL-3.0-or-later, see [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md). Blockbench (c) JannisX11 and contributors.
