// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).

package net.mcreatorplugins.blockbenchembed;

import java.io.File;
import java.util.Locale;
import java.util.Set;

/**
 * Decides where in the MCreator workspace a file exported from Blockbench is placed.
 * Contains no MCreator dependencies so that it can be tested on its own.
 */
public final class FileRouter {

	public static final String PROJECTS_DIR = "blockbench_projects";

	/** Folders created inside blockbench_projects. */
	public static final String[] STRUCTURE = { "projects", "thumbnails", "textures", "animations", "exports", "generic_model",
			"image", "minecraft_java_model", "minecraft_bedrock_model", "minecraft_bedrock_block", "modded_entity",
			"optifine_entity", "skin" };

	public enum Kind {
		/** Blockbench project (.bbmodel) */
		PROJECT,
		/** 3D model that MCreator can use (.java, .json, .obj, .mtl) */
		MODEL,
		/** Animation file for models (*.animation.json) */
		ANIMATION,
		/** Texture exported from Blockbench */
		TEXTURE,
		/** Everything else */
		OTHER
	}

	private static final Set<String> MODEL_EXTENSIONS = Set.of("java", "json", "obj", "mtl");
	private static final Set<String> TEXTURE_EXTENSIONS = Set.of("png", "jpg", "jpeg", "tga");

	private FileRouter() {
	}

	/**
	 * Keeps only the file name (no folders) and replaces unsafe characters.
	 */
	public static String sanitizeName(String raw) {
		String name = raw == null ? "" : raw.replace('\\', '/');
		int slash = name.lastIndexOf('/');
		if (slash >= 0)
			name = name.substring(slash + 1);

		StringBuilder out = new StringBuilder();
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			if (Character.isLetterOrDigit(c) || c == '.' || c == '_' || c == '-' || c == ' ')
				out.append(c);
			else
				out.append('_');
		}

		String result = out.toString().trim();
		while (result.startsWith("."))
			result = result.substring(1);
		if (result.length() > 120) {
			// keep the extension when shortening
			int dot = result.lastIndexOf('.');
			String ext = dot >= 0 && result.length() - dot <= 12 ? result.substring(dot) : "";
			result = result.substring(0, 120 - ext.length()) + ext;
		}
		return result.isEmpty() ? "file" : result;
	}

	public static String extensionOf(String fileName) {
		int dot = fileName.lastIndexOf('.');
		return dot >= 0 ? fileName.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
	}

	public static Kind classify(String fileName) {
		String lower = fileName.toLowerCase(Locale.ROOT);
		String ext = extensionOf(lower);
		if (ext.equals("bbmodel"))
			return Kind.PROJECT;
		if (lower.endsWith(".animation.json"))
			return Kind.ANIMATION;
		if (MODEL_EXTENSIONS.contains(ext))
			return Kind.MODEL;
		if (TEXTURE_EXTENSIONS.contains(ext))
			return Kind.TEXTURE;
		return Kind.OTHER;
	}

	/**
	 * Minecraft resource names must be lowercase and contain only a-z 0-9 _ - . so model / animation / texture
	 * files that MCreator and the game load by name are converted. Java model classes (.java) keep their case.
	 */
	public static String normalizeForMinecraft(String fileName, Kind kind) {
		String ext = extensionOf(fileName);
		if (ext.equals("java") || kind == Kind.PROJECT || kind == Kind.OTHER)
			return fileName;
		// "BlockTest" and "Block Test" both become "block_test"
		String split = fileName.replaceAll("([a-z0-9])([A-Z])", "$1_$2").replaceAll("([A-Z]+)([A-Z][a-z])", "$1_$2");
		StringBuilder out = new StringBuilder();
		for (char c : split.toLowerCase(Locale.ROOT).toCharArray()) {
			if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.')
				out.append(c);
			else
				out.append('_');
		}
		String result = out.toString().replaceAll("_+", "_").replaceAll("^_+", "").replace("_.", ".");
		return result.isEmpty() ? "file" : result;
	}

	/**
	 * Folder name for a Blockbench format id (Format.id in Blockbench).
	 */
	public static String formatFolder(String formatId) {
		if (formatId == null)
			return "exports";
		return switch (formatId) {
			case "free" -> "generic_model";
			case "image" -> "image";
			case "java_block" -> "minecraft_java_model";
			case "bedrock", "bedrock_old" -> "minecraft_bedrock_model";
			case "bedrock_block" -> "minecraft_bedrock_block";
			case "modded_entity" -> "modded_entity";
			case "optifine_entity" -> "optifine_entity";
			case "skin" -> "skin";
			default -> "exports";
		};
	}

	/**
	 * Everything is stored only inside blockbench_projects; the user imports files into MCreator by hand.
	 */
	public static File targetFolder(Kind kind, File workspaceFolder, String formatId) {
		File root = new File(workspaceFolder, PROJECTS_DIR);
		return switch (kind) {
			case PROJECT -> new File(root, "projects");
			case MODEL -> new File(root, formatFolder(formatId));
			case ANIMATION -> new File(root, "animations");
			case TEXTURE -> new File(root, "textures");
			case OTHER -> new File(root, "exports");
		};
	}

	/**
	 * Short description of the target folder for the user, relative to the workspace.
	 */
	public static String relativePath(File workspaceFolder, File file) {
		try {
			return workspaceFolder.toPath().toAbsolutePath().normalize()
					.relativize(file.toPath().toAbsolutePath().normalize()).toString().replace('\\', '/');
		} catch (IllegalArgumentException e) {
			return file.getAbsolutePath();
		}
	}

	/** Reads "model_format" from the start of a .bbmodel file ("" if unknown). */
	public static String readModelFormat(File file) {
		try (java.io.InputStream in = new java.io.FileInputStream(file)) {
			byte[] head = in.readNBytes(65536);
			java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"model_format\"\\s*:\\s*\"([^\"]*)\"")
					.matcher(new String(head, java.nio.charset.StandardCharsets.UTF_8));
			return m.find() ? m.group(1) : "";
		} catch (Exception e) {
			return "";
		}
	}

	/**
	 * Converts a Java locale into the language code used by Blockbench ("en" if there is no translation).
	 */
	public static String blockbenchLanguage(Locale locale) {
		if (locale == null)
			return "en";
		String language = locale.getLanguage().toLowerCase(Locale.ROOT);
		String country = locale.getCountry().toUpperCase(Locale.ROOT);
		switch (language) {
		case "cs":
			return "cz";
		case "pt":
			return country.equals("BR") ? "pt_br" : "pt";
		case "zh":
			return (country.equals("TW") || country.equals("HK") || country.equals("MO")) ? "zh_tw" : "zh";
		case "ar", "de", "es", "fr", "it", "ja", "ko", "nl", "pl", "ru", "sv", "th", "tr", "uk", "vi", "en":
			return language;
		default:
			return "en";
		}
	}

	/** File name of the preview picture belonging to a project file ("my_model.bbmodel" -> "my_model.png"). */
	public static String thumbnailName(String projectFileName) {
		String safe = sanitizeName(projectFileName);
		int dot = safe.lastIndexOf('.');
		return (dot > 0 ? safe.substring(0, dot) : safe) + ".png";
	}

}
