// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).

package net.mcreatorplugins.blockbenchembed;

import net.mcreator.ui.MCreator;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

/**
 * Object exposed to the Blockbench page as <code>window.mcbridge</code> (in the 2024.4 version through
 * {@link BenchServer} and lib/mcreator_shim.js).
 * Every method that takes a {@link Consumer} is asynchronous: the result is passed to the callback.
 * Results are returned as objects (never arrays) because the MCreator bridge spreads arrays into separate arguments.
 */
public class BlockbenchBridge {

	private static final Logger LOG = LogManager.getLogger("BlockbenchEmbed");

	private static final long MAX_READ_BYTES = 128L * 1024 * 1024;

	private final MCreator mcreator;
	private final Component dialogParent;

	public BlockbenchBridge(MCreator mcreator, Component dialogParent) {
		this.mcreator = mcreator;
		this.dialogParent = dialogParent;
		createFolderStructure();
	}

	/** The browser window covers MCreator, so dialogs of the plugin are brought to the front first. */
	private void bringToFront() {
		try {
			Window w = SwingUtilities.getWindowAncestor(dialogParent);
			if (w != null) {
				w.toFront();
				w.requestFocus();
			}
		} catch (Throwable ignored) {
		}
	}

	private void createFolderStructure() {
		try {
			File root = new File(mcreator.getFolderManager().getWorkspaceFolder(), FileRouter.PROJECTS_DIR);
			for (String sub : FileRouter.STRUCTURE)
				Files.createDirectories(new File(root, sub).toPath());
		} catch (Throwable e) {
			LOG.warn("Could not create the blockbench_projects folders", e);
		}
	}

	/**
	 * Called from JavaScript: mcbridge.saveFile(name, base64, formatId, silent, {callback})
	 * silent = plain "Save project": written straight into the projects folder.
	 * Otherwise a "Save as" dialog is shown that starts in the folder prepared for this kind of file.
	 */
	public void saveFile(String name, String base64, String formatId, Object silent, Consumer<Object> callback) {
		SwingUtilities.invokeLater(() -> {
			try {
				byte[] content = Base64.getDecoder().decode(base64);
				String safeName = FileRouter.sanitizeName(name);
				FileRouter.Kind kind = FileRouter.classify(safeName);
				safeName = FileRouter.normalizeForMinecraft(safeName, kind);
				File workspaceFolder = mcreator.getFolderManager().getWorkspaceFolder();
				File folder = FileRouter.targetFolder(kind, workspaceFolder, formatId);
				Files.createDirectories(folder.toPath());
				File target = new File(folder, safeName);

				if (!Boolean.TRUE.equals(silent)) {
					bringToFront();
					JFileChooser chooser = new JFileChooser(folder);
					chooser.setDialogTitle(Text.t("save.title", safeName));
					chooser.setSelectedFile(target);
					String ext = FileRouter.extensionOf(safeName);
					if (!ext.isEmpty())
						chooser.setFileFilter(new FileNameExtensionFilter("*." + ext, ext));
					if (chooser.showSaveDialog(dialogParent) != JFileChooser.APPROVE_OPTION) {
						callback.accept(Map.of("ok", false, "cancelled", true));
						return;
					}
					File chosen = chooser.getSelectedFile();
					String chosenName = FileRouter.sanitizeName(chosen.getName());
					if (FileRouter.extensionOf(chosenName).isEmpty() && !ext.isEmpty())
						chosenName += "." + ext;
					chosenName = FileRouter.normalizeForMinecraft(chosenName, kind);
					File parent = chosen.getParentFile() == null ? folder : chosen.getParentFile();
					Files.createDirectories(parent.toPath());
					target = new File(parent, chosenName);

					if (target.exists()) {
						int answer = JOptionPane.showConfirmDialog(dialogParent,
								Text.t("save.overwrite.message", target.getAbsolutePath()),
								Version.NAME, JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
						if (answer != JOptionPane.YES_OPTION) {
							callback.accept(Map.of("ok", false, "cancelled", true));
							return;
						}
					}
				}

				if (content.length == 0)
					throw new IOException(Text.t("error.empty"));

				Files.write(target.toPath(), content);
				LOG.info("Blockbench saved {} ({} bytes)", target.getAbsolutePath(), content.length);

				callback.accept(Map.of("ok", true, "path", FileRouter.relativePath(workspaceFolder, target), "name",
						target.getName(), "size", content.length, "kind", kind.name()));
			} catch (Throwable e) {
				LOG.error("Failed to save file from Blockbench: {}", name, e);
				callback.accept(Map.of("ok", false, "error", String.valueOf(e.getMessage())));
			}
		});
	}

	/** mcbridge.log(message, {callback}): JavaScript messages are written to the MCreator log. */
	public void log(String message, Consumer<Object> callback) {
		LOG.info("[page] {}", message);
		callback.accept(Map.of("ok", true));
	}

	private volatile String pendingCommand;

	/** Asks the page to reload itself (used by the "Reload Blockbench" button). */
	public void requestReload() {
		pendingCommand = "reload";
	}

	/** mcbridge.pollCommand({callback}) -> {command: "reload" | "" } (the page asks every half second) */
	public void pollCommand(Consumer<Object> callback) {
		String command = pendingCommand;
		pendingCommand = null;
		callback.accept(Map.of("command", command == null ? "" : command));
	}

	/** mcbridge.openLink(url, {callback}): opens http(s) links in the system browser. */
	public void openLink(String url, Consumer<Object> callback) {
		try {
			if (url == null || !url.matches("(?i)^https?://[^\\s]+$"))
				throw new IllegalArgumentException("Unsupported link");
			if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE))
				Desktop.getDesktop().browse(new java.net.URI(url));
			callback.accept(Map.of("ok", true));
		} catch (Throwable e) {
			LOG.warn("Could not open link {}", url, e);
			callback.accept(Map.of("ok", false, "error", String.valueOf(e.getMessage())));
		}
	}

	// ------------------------------------------------------------------ persistent state

	/** Folder in the MCreator user folder where Blockbench settings and plugins are kept. */
	static File stateDir() {
		return new File(new File(System.getProperty("user.home"), ".mcreator"), "blockbench_creator");
	}

	/** mcbridge.loadState({callback}) -> {state: "<json of localStorage>", plugins: [{id, content}]} */
	public void loadState(Consumer<Object> callback) {
		Map<String, Object> result = new LinkedHashMap<>();
		try {
			File stateFile = new File(stateDir(), "settings.json");
			result.put("state", stateFile.isFile() ? Files.readString(stateFile.toPath()) : "{}");
			List<Map<String, Object>> plugins = new ArrayList<>();
			File[] files = new File(stateDir(), "plugins").listFiles((d, n) -> n.endsWith(".js"));
			if (files != null) {
				for (File f : files) {
					Map<String, Object> entry = new LinkedHashMap<>();
					entry.put("id", f.getName().substring(0, f.getName().length() - 3));
					entry.put("content", Files.readString(f.toPath()));
					plugins.add(entry);
				}
			}
			result.put("plugins", plugins);
			result.put("lang", FileRouter.blockbenchLanguage(mcreatorLocale()));
		} catch (Throwable e) {
			LOG.warn("Could not read Blockbench state", e);
			result.put("state", "{}");
			result.put("plugins", List.of());
		}
		callback.accept(result);
	}

	/** The interface language of MCreator (falls back to the system language). */
	static Locale mcreatorLocale() {
		try {
			Object locale = Class.forName("net.mcreator.ui.init.L10N").getMethod("getLocale").invoke(null);
			if (locale instanceof Locale l)
				return l;
		} catch (Throwable ignored) {
		}
		return Locale.getDefault();
	}

	/** mcbridge.saveThumbnail(projectFileName, pngBase64, {callback}): preview picture of a saved project */
	public void saveThumbnail(String projectFileName, String pngBase64, Consumer<Object> callback) {
		try {
			File dir = new File(new File(mcreator.getFolderManager().getWorkspaceFolder(), FileRouter.PROJECTS_DIR),
					"thumbnails");
			Files.createDirectories(dir.toPath());
			byte[] png = Base64.getDecoder().decode(pngBase64);
			if (png.length == 0 || png.length > MAX_READ_BYTES)
				throw new IOException("bad thumbnail");
			Files.write(new File(dir, FileRouter.thumbnailName(projectFileName)).toPath(), png);
			callback.accept(Map.of("ok", true));
		} catch (Throwable e) {
			LOG.warn("Could not save thumbnail", e);
			callback.accept(Map.of("ok", false));
		}
	}

	/** mcbridge.saveState(json, {callback}) */
	public void saveState(String json, Consumer<Object> callback) {
		try {
			Files.createDirectories(stateDir().toPath());
			File tmp = new File(stateDir(), "settings.json.tmp");
			Files.writeString(tmp.toPath(), json == null ? "{}" : json);
			Files.move(tmp.toPath(), new File(stateDir(), "settings.json").toPath(),
					java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			callback.accept(Map.of("ok", true));
		} catch (Throwable e) {
			LOG.warn("Could not save Blockbench state", e);
			callback.accept(Map.of("ok", false));
		}
	}

	/** mcbridge.savePlugin(id, content, {callback}): empty content removes the plugin copy. */
	public void savePlugin(String id, String content, Consumer<Object> callback) {
		try {
			String safeId = id == null ? "" : id.replaceAll("[^A-Za-z0-9_.-]", "_");
			if (safeId.isEmpty() || safeId.startsWith("."))
				throw new IllegalArgumentException("bad plugin id");
			File dir = new File(stateDir(), "plugins");
			Files.createDirectories(dir.toPath());
			File file = new File(dir, safeId + ".js");
			if (content == null || content.isEmpty())
				Files.deleteIfExists(file.toPath());
			else
				Files.writeString(file.toPath(), content);
			callback.accept(Map.of("ok", true));
		} catch (Throwable e) {
			LOG.warn("Could not save Blockbench plugin", e);
			callback.accept(Map.of("ok", false));
		}
	}

	// ------------------------------------------------------------------ saved projects

	private File projectsFolder() {
		return new File(new File(mcreator.getFolderManager().getWorkspaceFolder(), FileRouter.PROJECTS_DIR),
				"projects");
	}

	/** mcbridge.listProjects({callback}) -> {projects: [{name, path, mtime, format}]}, newest first */
	public void listProjects(Consumer<Object> callback) {
		List<Map<String, Object>> list = new ArrayList<>();
		try {
			File[] files = projectsFolder().listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".bbmodel"));
			if (files != null) {
				Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
				for (File f : files) {
					Map<String, Object> entry = new LinkedHashMap<>();
					entry.put("name", f.getName().substring(0, f.getName().length() - ".bbmodel".length()));
					entry.put("path", f.getName());
					entry.put("mtime", f.lastModified());
					entry.put("format", FileRouter.readModelFormat(f));
					File thumb = new File(new File(new File(mcreator.getFolderManager().getWorkspaceFolder(),
							FileRouter.PROJECTS_DIR), "thumbnails"), FileRouter.thumbnailName(f.getName()));
					if (thumb.isFile() && thumb.length() < 512 * 1024)
						entry.put("thumbnail",
								"data:image/png;base64," + Base64.getEncoder().encodeToString(Files.readAllBytes(thumb.toPath())));
					list.add(entry);
				}
			}
		} catch (Throwable e) {
			LOG.warn("Could not list Blockbench projects", e);
		}
		callback.accept(Map.of("projects", list));
	}

	/** mcbridge.readProject(fileName, {callback}) -> {name, base64} */
	public void readProject(String fileName, Consumer<Object> callback) {
		try {
			String safe = FileRouter.sanitizeName(fileName);
			File file = new File(projectsFolder(), safe);
			if (!file.isFile() || file.length() > MAX_READ_BYTES)
				throw new IOException(Text.t("error.not_found", safe));
			callback.accept(Map.of("name", safe, "base64", Base64.getEncoder().encodeToString(Files.readAllBytes(file.toPath()))));
		} catch (Throwable e) {
			callback.accept(Map.of("error", String.valueOf(e.getMessage())));
		}
	}

	/**
	 * Called from JavaScript: mcbridge.pickFile(extensionsCsv, title, multiple, {callback})
	 */
	public void pickFile(String extensions, String title, Object multiple, Consumer<Object> callback) {
		SwingUtilities.invokeLater(() -> {
			try {
				File workspaceFolder = mcreator.getFolderManager().getWorkspaceFolder();
				List<String> exts = new ArrayList<>();
				if (extensions != null) {
					for (String ext : extensions.split(",")) {
						if (!ext.isBlank())
							exts.add(ext.trim().toLowerCase(Locale.ROOT));
					}
				}

				File startFolder = chooseStartFolder(exts, workspaceFolder);

				bringToFront();
				JFileChooser chooser = new JFileChooser(startFolder);
				chooser.setDialogTitle(title == null || title.isBlank() ? Text.t("open.title") : title);
				chooser.setMultiSelectionEnabled(Boolean.TRUE.equals(multiple));
				if (!exts.isEmpty()) {
					chooser.setFileFilter(new FileNameExtensionFilter(Text.t("open.filter", String.join(", ", exts)),
							exts.toArray(new String[0])));
				}

				if (chooser.showOpenDialog(dialogParent) != JFileChooser.APPROVE_OPTION) {
					callback.accept(Map.of("cancelled", true));
					return;
				}

				File[] selected = chooser.isMultiSelectionEnabled() ?
						chooser.getSelectedFiles() :
						new File[] { chooser.getSelectedFile() };

				List<Map<String, Object>> files = new ArrayList<>();
				for (File file : selected) {
					if (file == null || !file.isFile())
						continue;
					if (file.length() > MAX_READ_BYTES)
						throw new IOException(Text.t("error.too_large", file.getName()));
					Map<String, Object> entry = new LinkedHashMap<>();
					entry.put("name", file.getName());
					entry.put("base64", Base64.getEncoder().encodeToString(Files.readAllBytes(file.toPath())));
					files.add(entry);
				}

				callback.accept(Map.of("files", files));
			} catch (Throwable e) {
				LOG.error("Failed to open file for Blockbench", e);
				callback.accept(Map.of("error", String.valueOf(e.getMessage()), "files", List.of()));
			}
		});
	}

	private File chooseStartFolder(List<String> exts, File workspaceFolder) {
		File projects = new File(workspaceFolder, FileRouter.PROJECTS_DIR);
		File candidate = exts.contains("bbmodel") ? projectsFolder() : projects;
		return candidate.isDirectory() ? candidate : workspaceFolder;
	}

}
