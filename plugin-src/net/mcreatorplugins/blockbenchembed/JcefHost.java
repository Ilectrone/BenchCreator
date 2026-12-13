// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).

package net.mcreatorplugins.blockbenchembed;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.cef.CefApp;
import org.cef.CefSettings;
import org.cef.SystemBootstrap;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.security.MessageDigest;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Starts JCEF (Chromium Embedded Framework), which MCreator 2024.4 does not contain. The classes of JCEF and the
 * packed natives (jcef-natives.tar.gz) are added to this plugin by build.bat. The natives are unpacked once into
 * the user folder (.mcreator/blockbench_creator/jcef). One CefApp is shared by all workspaces.
 */
final class JcefHost {

	private static final Logger LOG = LogManager.getLogger("BlockbenchEmbed");

	private static CefApp app;
	private static Throwable failure;
	private static boolean installed;

	private JcefHost() {
	}

	/** True when the JCEF classes are part of this plugin. */
	static boolean available() {
		return JcefHost.class.getResource("/org/cef/CefApp.class") != null;
	}

	private static final String[] MAVEN_MIRRORS = { "https://repo1.maven.org/maven2/",
			"https://repo.maven.apache.org/maven2/" };

	/** Address (below the Maven repository) of the jar with the Chromium natives for the platform. */
	static String nativesPath(String platform, String tag) {
		return "me/friwi/jcef-natives-" + platform + "/" + tag + "/jcef-natives-" + platform + "-" + tag + ".jar";
	}

	static File installDir() {
		return new File(new File(System.getProperty("user.home"), ".mcreator/blockbench_creator"), "jcef");
	}

	/** Installs (once) and starts JCEF. Blocking, call it from a background thread. */
	static synchronized CefApp start(Consumer<String> progress) throws Exception {
		if (app != null)
			return app;
		if (failure != null)
			throw new IOException("JCEF failed earlier in this session: " + failure.getMessage(), failure);
		try {
			if (!available())
				throw new IOException(Text.t("engine.missing"));
			String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
			boolean windows = os.contains("win");
			boolean linux = os.contains("linux");
			if (!windows && !linux)
				throw new IOException(Text.t("engine.platform"));

			File dir = installDir();
			String platform = (windows ? "windows" : "linux") + "-amd64";
			String tag = readResource("/jcef-natives.tag").trim();
			String id = tag + " " + platform;
			File lock = new File(dir, "install.lock");
			if (!(lock.isFile() && id.equals(readFile(lock).trim()))) {
				deleteTree(dir.toPath());
				Files.createDirectories(dir.toPath());
				if (JcefHost.class.getResource("/jcef-natives.tar.gz") != null) { // engine bundled into the plugin
					progress.accept(Text.t("engine.extracting"));
					try (InputStream in = JcefHost.class.getResourceAsStream("/jcef-natives.tar.gz")) {
						extractTarGz(in, dir);
					}
				} else {
					List<String> urls = new ArrayList<>();
					for (String mirror : MAVEN_MIRRORS)
						urls.add(mirror + nativesPath(platform, tag));
					downloadAndExtract(urls, dir, progress);
				}
				Files.writeString(lock.toPath(), id, StandardCharsets.UTF_8);
			}

			installed = true;
			progress.accept(Text.t("engine.starting"));
			// the same steps as the "jcefmaven" helper library performs
			String path = System.getProperty("java.library.path", "");
			if (!path.endsWith(File.pathSeparator))
				path += File.pathSeparator;
			System.setProperty("java.library.path", path + dir.getAbsolutePath());
			SystemBootstrap.setLoader(lib -> {
			});
			try {
				System.loadLibrary("jawt");
			} catch (UnsatisfiedLinkError e) {
				LOG.warn("jawt: {}", e.getMessage());
			}

			List<String> args = new ArrayList<>();
			args.add("--ignore-gpu-blocklist");
			args.add("--enable-unsafe-swiftshader");
			CefSettings settings = new CefSettings();
			settings.windowless_rendering_enabled = false;
			File cache = new File(dir.getParentFile(), "jcef-cache");
			cache.mkdirs();
			settings.cache_path = cache.getAbsolutePath();
			settings.log_file = new File(dir.getParentFile(), "jcef.log").getAbsolutePath();

			if (windows) {
				System.load(new File(dir, "chrome_elf.dll").getAbsolutePath());
				System.load(new File(dir, "libcef.dll").getAbsolutePath());
				System.load(new File(dir, "jcef.dll").getAbsolutePath());
			} else {
				System.load(new File(dir, "libjcef.so").getAbsolutePath());
				if (!CefApp.startup(args.toArray(new String[0])))
					throw new IOException("JCEF did not initialize correctly");
				System.load(new File(dir, "libcef.so").getAbsolutePath());
			}
			app = CefApp.getInstance(args.toArray(new String[0]), settings);
			Runtime.getRuntime().addShutdownHook(new Thread(() -> {
				try {
					app.dispose();
				} catch (Throwable ignored) {
				}
			}));
			LOG.info("JCEF started");
			return app;
		} catch (Throwable e) {
			if (installed)
				failure = e; // a failure after the engine was installed cannot be repaired in this session
			LOG.error("JCEF could not be started", e);
			if (e instanceof Exception ex)
				throw ex;
			throw new IOException(String.valueOf(e), e);
		}
	}

	/**
	 * Downloads the jar with the Chromium natives (the first address that works), checks its SHA-1 sum and unpacks
	 * the .tar.gz inside it into the target folder.
	 */
	static void downloadAndExtract(List<String> urls, File target, Consumer<String> progress) throws IOException {
		Path tmp = Files.createTempFile("benchcreator-jcef", ".jar");
		try {
			IOException last = null;
			boolean ok = false;
			for (String url : urls) {
				try {
					download(url, tmp, progress);
					String expected = new String(fetch(url + ".sha1"), StandardCharsets.US_ASCII).trim();
					expected = expected.length() >= 40 ? expected.substring(0, 40).toLowerCase(java.util.Locale.ROOT) : "";
					String actual = sha1(tmp);
					if (!actual.equals(expected))
						throw new IOException("Checksum mismatch for " + url);
					ok = true;
					break;
				} catch (IOException e) {
					LOG.warn("Download failed: {}", url, e);
					last = e;
				}
			}
			if (!ok)
				throw new IOException(Text.t("engine.download.failed", last == null ? "" : String.valueOf(last.getMessage())),
						last);
			progress.accept(Text.t("engine.extracting"));
			try (ZipFile zip = new ZipFile(tmp.toFile())) {
				ZipEntry entry = null;
				for (var en = zip.entries(); en.hasMoreElements(); ) {
					ZipEntry e = en.nextElement();
					if (e.getName().endsWith(".tar.gz")) {
						entry = e;
						break;
					}
				}
				if (entry == null)
					throw new IOException("No .tar.gz inside the downloaded file");
				try (InputStream in = zip.getInputStream(entry)) {
					extractTarGz(in, target);
				}
			}
		} finally {
			Files.deleteIfExists(tmp);
		}
	}

	private static HttpURLConnection open(String address) throws IOException {
		String current = address;
		for (int i = 0; i < 6; i++) {
			HttpURLConnection c = (HttpURLConnection) new URL(current).openConnection();
			c.setConnectTimeout(15000);
			c.setReadTimeout(60000);
			c.setInstanceFollowRedirects(false);
			c.setRequestProperty("User-Agent", "BenchCreator");
			int code = c.getResponseCode();
			if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
				current = new URL(new URL(current), c.getHeaderField("Location")).toString();
				c.disconnect();
				continue;
			}
			if (code != 200)
				throw new IOException("HTTP " + code + " for " + address);
			return c;
		}
		throw new IOException("Too many redirects for " + address);
	}

	private static byte[] fetch(String address) throws IOException {
		HttpURLConnection c = open(address);
		try (InputStream in = c.getInputStream()) {
			return in.readNBytes(4096);
		}
	}

	private static void download(String address, Path file, Consumer<String> progress) throws IOException {
		HttpURLConnection c = open(address);
		long total = c.getContentLengthLong();
		try (InputStream in = c.getInputStream(); OutputStream out = Files.newOutputStream(file)) {
			byte[] buf = new byte[65536];
			long got = 0, lastReport = 0;
			int n;
			while ((n = in.read(buf)) > 0) {
				out.write(buf, 0, n);
				got += n;
				if (got - lastReport > 1_000_000) {
					lastReport = got;
					progress.accept(Text.t("engine.downloading", String.valueOf(got / 1_000_000),
							total > 0 ? String.valueOf(total / 1_000_000) : "?"));
				}
			}
			if (total > 0 && got != total)
				throw new IOException("Download incomplete: " + got + " of " + total + " bytes");
		}
	}

	static String sha1(Path file) throws IOException {
		try (InputStream in = Files.newInputStream(file)) {
			MessageDigest md = MessageDigest.getInstance("SHA-1");
			byte[] buf = new byte[65536];
			int n;
			while ((n = in.read(buf)) > 0)
				md.update(buf, 0, n);
			StringBuilder sb = new StringBuilder();
			for (byte b : md.digest())
				sb.append(String.format("%02x", b));
			return sb.toString();
		} catch (java.security.NoSuchAlgorithmException e) {
			throw new IOException(e);
		}
	}

	private static String readResource(String name) throws IOException {
		try (InputStream in = JcefHost.class.getResourceAsStream(name)) {
			if (in == null)
				throw new FileNotFoundException(name);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private static String readFile(File f) throws IOException {
		return Files.readString(f.toPath(), StandardCharsets.UTF_8);
	}

	static void deleteTree(Path root) throws IOException {
		if (!Files.exists(root))
			return;
		try (var walk = Files.walk(root)) {
			for (Path p : (Iterable<Path>) walk.sorted(java.util.Comparator.reverseOrder())::iterator)
				Files.deleteIfExists(p);
		}
	}

	// ------------------------------------------------------------------ tar.gz

	/** Unpacks a .tar.gz archive (ustar, GNU long names and pax headers are understood). */
	static void extractTarGz(InputStream raw, File target) throws IOException {
		Path root = target.toPath().toAbsolutePath().normalize();
		try (InputStream in = new BufferedInputStream(new GZIPInputStream(new BufferedInputStream(raw, 65536), 65536),
				65536)) {
			byte[] header = new byte[512];
			String longName = null;
			String paxPath = null;
			while (readFully(in, header, 512) == 512) {
				boolean empty = true;
				for (byte b : header)
					if (b != 0) {
						empty = false;
						break;
					}
				if (empty)
					break;
				String name = cString(header, 0, 100);
				String prefix = cString(header, 345, 155);
				if (!prefix.isEmpty() && new String(header, 257, 5, StandardCharsets.US_ASCII).equals("ustar"))
					name = prefix + "/" + name;
				long size = octal(header, 124, 12);
				char type = (char) (header[156] == 0 ? '0' : header[156]);
				long mode = octal(header, 100, 8);
				if (type == 'L' || type == 'x' || type == 'g') {
					byte[] data = in.readNBytes((int) size);
					skip(in, padding(size));
					String text = new String(data, StandardCharsets.UTF_8);
					if (type == 'L')
						longName = text.replace("\0", "");
					else if (type == 'x') {
						for (String line : text.split("\n")) {
							int sp = line.indexOf(' ');
							int eq = line.indexOf('=');
							if (sp > 0 && eq > sp && line.substring(sp + 1, eq).equals("path"))
								paxPath = line.substring(eq + 1);
						}
					}
					continue;
				}
				if (longName != null)
					name = longName;
				if (paxPath != null)
					name = paxPath;
				longName = null;
				paxPath = null;

				Path out = root.resolve(name).normalize();
				if (!out.startsWith(root))
					throw new IOException("Unsafe path in archive: " + name);
				if (type == '5') {
					Files.createDirectories(out);
				} else if (type == '0' || type == '7') {
					if (out.getParent() != null)
						Files.createDirectories(out.getParent());
					try (OutputStream os = new BufferedOutputStream(Files.newOutputStream(out), 65536)) {
						long left = size;
						byte[] buf = new byte[65536];
						while (left > 0) {
							int n = in.read(buf, 0, (int) Math.min(buf.length, left));
							if (n < 0)
								throw new EOFException("Archive is truncated");
							os.write(buf, 0, n);
							left -= n;
						}
					}
					if ((mode & 0111) != 0)
						out.toFile().setExecutable(true, false);
					skip(in, padding(size));
				} else {
					skip(in, size + padding(size)); // links and other special entries are not needed
				}
			}
		}
	}

	private static long padding(long size) {
		return (512 - (size % 512)) % 512;
	}

	private static void skip(InputStream in, long n) throws IOException {
		while (n > 0) {
			long s = in.skip(n);
			if (s <= 0) {
				if (in.read() < 0)
					throw new EOFException();
				s = 1;
			}
			n -= s;
		}
	}

	private static int readFully(InputStream in, byte[] buf, int len) throws IOException {
		int total = 0;
		while (total < len) {
			int n = in.read(buf, total, len - total);
			if (n < 0)
				break;
			total += n;
		}
		return total;
	}

	private static String cString(byte[] b, int off, int len) {
		int end = off;
		while (end < off + len && b[end] != 0)
			end++;
		return new String(b, off, end - off, StandardCharsets.UTF_8);
	}

	private static long octal(byte[] b, int off, int len) {
		if ((b[off] & 0x80) != 0) { // base-256 number
			long v = b[off] & 0x7f;
			for (int i = 1; i < len; i++)
				v = (v << 8) | (b[off + i] & 0xff);
			return v;
		}
		String s = cString(b, off, len).trim();
		return s.isEmpty() ? 0 : Long.parseLong(s, 8);
	}

}
