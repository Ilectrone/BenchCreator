# Notice / Credits

**BenchCreator** 1.20244.0, Copyright (C) 2026 4_Ilectrone_2.
Developed together with Claude (AI assistant by Anthropic). Licensed under **GPL-3.0-or-later** (see `LICENSE`).

## Blockbench

This plugin contains a modified copy of **Blockbench** 5.2.4.

- Blockbench is Copyright (C) JannisX11 and contributors, licensed under **GPL-3.0-or-later**.
- Website: https://www.blockbench.net
- Source code: https://github.com/JannisX11/blockbench (the modified version is in `blockbench-src/`)
- The changes made to Blockbench are listed in `MODIFICATIONS.md`; the full difference to the original version 5.2.4 is in `patches/blockbench-5.2.4-to-creator.patch`.

BenchCreator is an independent project. It is **not affiliated with, endorsed by or sponsored by** the Blockbench project or its author.
"Blockbench" is the name of the project of JannisX11. The Blockbench logo is only used to credit and link to Blockbench.

## MCreator

This plugin is made for MCreator (Copyright Pylo and contributors, GPL-3.0 with exceptions, https://mcreator.net).
It is not affiliated with or endorsed by Pylo. "MCreator" is a trademark of Pylo.

## Third-party components inside Blockbench

The compiled Blockbench contains open source libraries (for example three.js, Vue, jQuery, JSZip, tinycolor2, Prism, marked, DOMPurify,
peerjs, wintersky, molangjs, gifenc and others, see `blockbench-src/package.json`). Their licenses are kept by the build tool as
comments inside the compiled `blockbench/dist/bundle.js` and in the Blockbench repository.

## Images and fonts

`blockbench-src/assets/`, `blockbench-src/font/` and `blockbench-src/css/` are the unchanged files of Blockbench 5.2.4. They include
Minecraft textures used for previews (property of Mojang / Microsoft) and splash art pictures made by members of the Blockbench
community (property of their authors, shown on the start page of Blockbench). These files are **not** covered by the GPL
authorship of this project. Remove them or ask the authors if you want to distribute the plugin in a different way.

## JCEF / Chromium (2024.4 version only)

The plugin downloads (on first use) and the build downloads JCEF (java-cef, BSD-3-Clause), JOGL and Gluegen (BSD-2-Clause) and the Chromium Embedded Framework natives (BSD-3-Clause, with the licenses of the Chromium components inside) from Maven Central (me.friwi artifacts by the jcefmaven project, Apache-2.0) and adds them to the plugin file.
