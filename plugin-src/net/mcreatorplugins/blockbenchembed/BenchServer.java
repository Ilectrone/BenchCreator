// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).

package net.mcreatorplugins.blockbenchembed;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * Local web server that serves Blockbench to the system browser and gives the page access to the
 * {@link BlockbenchBridge} of one workspace (MCreator 2024.4 cannot show Blockbench inside its window,
 * because its built-in browser has no WebGL).
 *
 * Safety: listens on 127.0.0.1 only, every workspace gets its own random token that is part of the
 * address, the Host header is checked (DNS rebinding) and API calls must carry a custom header
 * (a foreign web page cannot send it without a CORS preflight, which is never answered).
 */
final class BenchServer {

	private static final Logger LOG = LogManager.getLogger("BlockbenchEmbed");

	/** Fixed port, so the browser keeps the Blockbench settings (they belong to the address). */
	static final int PREFERRED_PORT = 38241;
	private static final long MAX_BODY = 256L * 1024 * 1024;
	private static final Gson GSON = new Gson();
	private static final SecureRandom RANDOM = new SecureRandom();

	private static BenchServer instance;

	private final HttpServer http;
	private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
		Thread t = new Thread(r, "BenchCreator-http");
		t.setDaemon(true);
		return t;
	});
	private final Map<String, BlockbenchBridge> sessions = new ConcurrentHashMap<>();

	private BenchServer(int port) throws IOException {
		http = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0);
		http.createContext("/", this::handle);
		http.setExecutor(pool);
		http.start();
	}

	static synchronized BenchServer instance() throws IOException {
		if (instance == null) {
			try {
				instance = new BenchServer(PREFERRED_PORT);
			} catch (java.net.BindException e) {
				instance = new BenchServer(0);
			}
			LOG.info("BenchCreator server started on port {}", instance.port());
		}
		return instance;
	}

	int port() {
		return http.getAddress().getPort();
	}

	/** Registers a workspace and returns the address of the editor for it. */
	String register(BlockbenchBridge bridge) {
		byte[] raw = new byte[24];
		RANDOM.nextBytes(raw);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
		sessions.put(token, bridge);
		return "http://127.0.0.1:" + port() + "/s/" + token + "/index.html";
	}

	boolean hasSession(BlockbenchBridge bridge) {
		return sessions.containsValue(bridge);
	}

	/** Forgets the workspace. The server stops when nobody uses it any more. */
	static synchronized void unregister(BlockbenchBridge bridge) {
		if (instance == null)
			return;
		instance.sessions.values().removeIf(b -> b == bridge);
		if (instance.sessions.isEmpty()) {
			instance.http.stop(0);
			instance.pool.shutdownNow();
			instance = null;
			LOG.info("BenchCreator server stopped");
		}
	}

	// ------------------------------------------------------------------ requests

	private void handle(HttpExchange ex) throws IOException {
		try {
			if (!hostAllowed(ex)) {
				send(ex, 403, "text/plain", "Forbidden".getBytes(StandardCharsets.UTF_8));
				return;
			}
			String path = ex.getRequestURI().getRawPath();
			if (path == null || !path.startsWith("/s/")) {
				send(ex, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8));
				return;
			}
			int slash = path.indexOf('/', 3);
			String token = slash < 0 ? path.substring(3) : path.substring(3, slash);
			String rest = slash < 0 ? "" : path.substring(slash + 1);
			BlockbenchBridge bridge = sessions.get(token);
			if (bridge == null) {
				send(ex, 404, "text/plain", "Session not found. Open the editor again from MCreator.".getBytes(
						StandardCharsets.UTF_8));
				return;
			}
			if (rest.startsWith("api/"))
				handleApi(ex, bridge, rest.substring(4));
			else
				handleStatic(ex, rest);
		} catch (Throwable e) {
			LOG.warn("Request failed: {}", ex.getRequestURI(), e);
			try {
				send(ex, 500, "text/plain", "Internal error".getBytes(StandardCharsets.UTF_8));
			} catch (Throwable ignored) {
			}
		} finally {
			ex.close();
		}
	}

	static boolean hostAllowed(HttpExchange ex) {
		String host = ex.getRequestHeaders().getFirst("Host");
		int port = ((InetSocketAddress) ex.getLocalAddress()).getPort();
		if (host == null || !(host.equals("127.0.0.1:" + port) || host.equals("localhost:" + port)))
			return false;
		String origin = ex.getRequestHeaders().getFirst("Origin");
		return origin == null || origin.equals("http://127.0.0.1:" + port) || origin.equals("http://localhost:" + port);
	}

	private void handleStatic(HttpExchange ex, String rest) throws IOException {
		if (!ex.getRequestMethod().equals("GET") && !ex.getRequestMethod().equals("HEAD")) {
			send(ex, 405, "text/plain", new byte[0]);
			return;
		}
		if (rest.isEmpty())
			rest = "index.html";
		String name = java.net.URLDecoder.decode(rest.replace("+", "%2B"), StandardCharsets.UTF_8);
		if (name.contains("..") || name.contains("\\") || name.startsWith("/") || name.contains(":")
				|| name.contains("\0") || !name.substring(name.lastIndexOf('/') + 1).contains(".")) {
			send(ex, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8));
			return;
		}
		try (InputStream in = BenchServer.class.getResourceAsStream("/blockbench/" + name)) {
			if (in == null) {
				send(ex, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8));
				return;
			}
			send(ex, 200, mime(name), in.readAllBytes());
		}
	}

	static String mime(String name) {
		String n = name.toLowerCase(java.util.Locale.ROOT);
		if (n.endsWith(".html")) return "text/html; charset=utf-8";
		if (n.endsWith(".js") || n.endsWith(".mjs")) return "text/javascript; charset=utf-8";
		if (n.endsWith(".css")) return "text/css; charset=utf-8";
		if (n.endsWith(".json") || n.endsWith(".webmanifest")) return "application/json; charset=utf-8";
		if (n.endsWith(".png")) return "image/png";
		if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
		if (n.endsWith(".gif")) return "image/gif";
		if (n.endsWith(".svg")) return "image/svg+xml";
		if (n.endsWith(".ico")) return "image/x-icon";
		if (n.endsWith(".woff2")) return "font/woff2";
		if (n.endsWith(".woff")) return "font/woff";
		if (n.endsWith(".ttf")) return "font/ttf";
		if (n.endsWith(".wasm")) return "application/wasm";
		if (n.endsWith(".mp3")) return "audio/mpeg";
		if (n.endsWith(".ogg")) return "audio/ogg";
		if (n.endsWith(".txt") || n.endsWith(".md")) return "text/plain; charset=utf-8";
		return "application/octet-stream";
	}

	private void handleApi(HttpExchange ex, BlockbenchBridge bridge, String method) throws Exception {
		if (!ex.getRequestMethod().equals("POST") || !"1".equals(ex.getRequestHeaders().getFirst("X-BenchCreator"))) {
			send(ex, 403, "text/plain", "Forbidden".getBytes(StandardCharsets.UTF_8));
			return;
		}
		byte[] body;
		try (InputStream in = ex.getRequestBody()) {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			byte[] buf = new byte[65536];
			long total = 0;
			int n;
			while ((n = in.read(buf)) > 0) {
				total += n;
				if (total > MAX_BODY) {
					send(ex, 413, "text/plain", "Too large".getBytes(StandardCharsets.UTF_8));
					return;
				}
				out.write(buf, 0, n);
			}
			body = out.toByteArray();
		}
		JsonElement parsed = JsonParser.parseString(body.length == 0 ? "[]" : new String(body, StandardCharsets.UTF_8));
		if (!parsed.isJsonArray()) {
			send(ex, 400, "text/plain", "Bad request".getBytes(StandardCharsets.UTF_8));
			return;
		}
		Object result;
		try {
			result = invoke(bridge, method, parsed.getAsJsonArray(), 30, TimeUnit.MINUTES);
		} catch (NoSuchMethodException e) {
			send(ex, 404, "text/plain", "Unknown method".getBytes(StandardCharsets.UTF_8));
			return;
		}
		send(ex, 200, "application/json; charset=utf-8", GSON.toJson(result).getBytes(StandardCharsets.UTF_8));
	}

	/**
	 * Calls the bridge method with the given name (the one whose last parameter is a Consumer and whose other
	 * parameters match the JSON arguments) and waits for its callback.
	 */
	static Object invoke(BlockbenchBridge bridge, String name, JsonArray args, long timeout, TimeUnit unit)
			throws Exception {
		for (Method m : BlockbenchBridge.class.getDeclaredMethods()) {
			Class<?>[] types = m.getParameterTypes();
			if (!Modifier.isPublic(m.getModifiers()) || Modifier.isStatic(m.getModifiers()) || !m.getName().equals(name)
					|| types.length != args.size() + 1 || types[types.length - 1] != Consumer.class)
				continue;
			Object[] values = new Object[types.length];
			for (int i = 0; i < args.size(); i++) {
				JsonElement el = args.get(i);
				if (el.isJsonNull())
					values[i] = null;
				else if (types[i] == String.class)
					values[i] = el.isJsonPrimitive() ? el.getAsString() : el.toString();
				else
					values[i] = GSON.fromJson(el, Object.class);
			}
			CompletableFuture<Object> future = new CompletableFuture<>();
			values[types.length - 1] = (Consumer<Object>) future::complete;
			try {
				m.invoke(bridge, values);
			} catch (java.lang.reflect.InvocationTargetException e) {
				throw e.getCause() instanceof Exception ex ? ex : e;
			}
			return future.get(timeout, unit);
		}
		throw new NoSuchMethodException(name);
	}

	private static void send(HttpExchange ex, int code, String type, byte[] data) throws IOException {
		ex.getResponseHeaders().set("Content-Type", type);
		ex.getResponseHeaders().set("Cache-Control", "no-store");
		ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
		boolean head = ex.getRequestMethod().equals("HEAD");
		ex.sendResponseHeaders(code, head ? -1 : (data.length == 0 ? -1 : data.length));
		if (!head && data.length > 0) {
			try (OutputStream out = ex.getResponseBody()) {
				out.write(data);
			}
		}
	}

}
