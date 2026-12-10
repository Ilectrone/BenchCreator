// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).
// Part of BenchCreator (a modified version of Blockbench by JannisX11 and contributors).
// Runtime helpers for the MCreator (BenchCreator) version of Blockbench.
// Loaded before the main bundle. Everything here is a no-op when window.mcbridge is missing.
//  - keeps settings (localStorage) and installed plugin files between MCreator restarts
//  - lists saved .bbmodel files on the start page
//  - opens links in the system browser
(function () {
	var rawSet = Storage.prototype.setItem;
	var rawRemove = Storage.prototype.removeItem;
	var rawClear = Storage.prototype.clear;
	var MAX_VALUE = 256 * 1024;
	var frozen = false; // true while the page is about to be reloaded: nothing may overwrite the restored values
	var mirrorOn = false;
	var mirrorTimer = 0;

	function bridge() {
		return window.mcbridge;
	}

	// ---------- diagnostics: JavaScript problems are written to the MCreator log ----------
	var logCount = 0;
	function log(message) {
		try {
			if (bridge() && logCount++ < 30) bridge().log(String(message), { callback: function () {} });
		} catch (e) {}
	}
	window.addEventListener('error', function (event) {
		log('error: ' + event.message + ' @ ' + (event.filename || '') + ':' + (event.lineno || ''));
	});
	window.addEventListener('unhandledrejection', function (event) {
		log('rejection: ' + (event.reason && (event.reason.stack || event.reason.message) || event.reason));
	});

	// ---------- links ----------
	document.addEventListener('click', function (event) {
		var node = event.target;
		while (node && node.nodeType === 1 && node.tagName !== 'A') node = node.parentNode;
		if (!node || node.tagName !== 'A') return;
		var href = node.getAttribute('href') || '';
		if (!/^https?:\/\//i.test(href)) return;
		if (href.indexOf(location.origin) === 0) return;
		event.preventDefault();
		event.stopPropagation();
		if (bridge()) bridge().openLink(href, { callback: function () {} });
	}, true);

	// ---------- persistence ----------
	function dumpStorage() {
		var out = {};
		for (var i = 0; i < localStorage.length; i++) {
			var key = localStorage.key(i);
			var value = localStorage.getItem(key);
			if (value != null && value.length <= MAX_VALUE) out[key] = value;
		}
		return JSON.stringify(out);
	}
	function scheduleMirror() {
		if (!mirrorOn || !bridge()) return;
		clearTimeout(mirrorTimer);
		mirrorTimer = setTimeout(flushState, 400);
	}
	function flushState() {
		if (!mirrorOn || !bridge()) return;
		try {
			var json = dumpStorage();
			bridge().saveState(json, {
				callback: function (result) {
					if (!result || !result.ok) log('saveState failed (' + json.length + ' chars)');
				}
			});
		} catch (e) {
			log('saveState error: ' + e);
		}
	}
	window.__mcFlushState = flushState;

	Storage.prototype.setItem = function (key, value) {
		if (frozen && this === window.localStorage) return;
		var result = rawSet.apply(this, arguments);
		if (this === window.localStorage) scheduleMirror();
		return result;
	};
	Storage.prototype.removeItem = function (key) {
		if (frozen && this === window.localStorage) return;
		var result = rawRemove.apply(this, arguments);
		if (this === window.localStorage) scheduleMirror();
		return result;
	};
	Storage.prototype.clear = function () {
		if (frozen && this === window.localStorage) return;
		var result = rawClear.apply(this, arguments);
		if (this === window.localStorage) scheduleMirror();
		return result;
	};
	window.addEventListener('beforeunload', function () { if (!frozen) flushState(); });

	window.__mcPersistPlugin = function (id, content) {
		if (!mirrorOn || !bridge()) return;
		try {
			bridge().savePlugin(String(id), content == null ? '' : String(content), { callback: function () {} });
		} catch (e) {}
	};

	function openPluginDb() {
		return new Promise(function (resolve, reject) {
			var request = indexedDB.open('plugin_sources', 1);
			request.onupgradeneeded = function () {
				request.result.createObjectStore('sources', { keyPath: 'id' });
			};
			request.onsuccess = function () { resolve(request.result); };
			request.onerror = function () { reject(request.error); };
		});
	}
	function restorePlugins(plugins) {
		if (!plugins || !plugins.length) return Promise.resolve(false);
		return openPluginDb().then(function (db) {
			var changed = false;
			return Promise.all(plugins.map(function (plugin) {
				return new Promise(function (resolve) {
					var store = db.transaction('sources', 'readwrite').objectStore('sources');
					var get = store.get(plugin.id);
					get.onsuccess = function () {
						if (!get.result || get.result.content !== plugin.content) {
							store.put({ id: plugin.id, content: plugin.content });
							changed = true;
						}
						resolve();
					};
					get.onerror = function () { resolve(); };
				});
			})).then(function () { return changed; });
		}).catch(function () { return false; });
	}

	// ---------- start page: saved projects ----------
	function dayOfYear(date) {
		var start = new Date(date.getFullYear(), 0, 0);
		return Math.floor((date - start) / 86400000);
	}
	var lastProjects = null;
	var lastThumbnails = {};
	function applyProjects() {
		if (!lastProjects) return;
		if (window.__mcSetProjects) {
			window.__mcSetProjects(lastProjects, lastThumbnails);
			return;
		}
		// the start page is created a little later than this script
		var tries = 0;
		var timer = setInterval(function () {
			tries++;
			if (window.__mcSetProjects) {
				clearInterval(timer);
				window.__mcSetProjects(lastProjects, lastThumbnails);
			} else if (tries > 120) {
				clearInterval(timer);
			}
		}, 500);
	}
	window.__mcRefreshProjects = function () {
		if (!bridge()) return;
		bridge().listProjects({
			callback: function (result) {
				if (!result || !result.projects) return;
				lastProjects = result.projects.map(function (project) {
					var format = window.Formats && window.Formats[project.format];
					return {
						name: project.name,
						path: project.path,
						icon: (format && format.icon) || 'insert_drive_file',
						day: dayOfYear(new Date(project.mtime)),
						favorite: false,
						mc: true
					};
				});
				lastThumbnails = {};
				result.projects.forEach(function (project) {
					if (project.thumbnail) lastThumbnails[project.path] = project.thumbnail;
				});
				applyProjects();
			}
		});
	};
	window.__mcOpenProject = function (path) {
		if (!bridge()) return;
		bridge().readProject(path, {
			callback: function (result) {
				if (!result || !result.base64) {
					if (window.Blockbench) Blockbench.showQuickMessage(window.__mcT ? window.__mcT('project_open_failed', (result && result.error) || '') : String((result && result.error) || ''), 6000);
					return;
				}
				var binary = atob(result.base64);
				var bytes = new Uint8Array(binary.length);
				for (var i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
				var file = new File([bytes], result.name);
				Blockbench.read([file], {}, function (files) {
					window.loadModelFile(files[0]);
					if (window.__mcSaveThumbnailFor) {
						setTimeout(function () { window.__mcSaveThumbnailFor(result.name); }, 800);
					}
				});
			}
		});
	};

	// ---------- language "Default" = language of MCreator ----------
	function chosenLanguage() {
		try {
			var settings = JSON.parse(localStorage.getItem('settings'));
			return settings && settings.language && settings.language.value;
		} catch (e) {
			return '';
		}
	}
	// Returns true when the page has to be reloaded to show the MCreator language
	function applyDefaultLanguage(lang) {
		if (!lang) return false;
		if (localStorage.getItem('mc_default_lang') !== lang) rawSet.call(localStorage, 'mc_default_lang', lang);
		var chosen = chosenLanguage();
		if (chosen && chosen !== 'default') return false;
		return !!(window.Language && window.Language.code !== lang && window.Language.options && window.Language.options[lang]);
	}

	// ---------- start ----------
	// Runs once per page load as soon as the Java side has installed window.mcbridge.
	window.__mcStart = function () {
		if (window.__mcStarted || !bridge()) return;
		window.__mcStarted = true;
		log('BenchCreator runtime started');
		bridge().loadState({
			callback: function (result) {
				var saved = {};
				try { saved = JSON.parse((result && result.state) || '{}'); } catch (e) {}
				var changed = false;
				Object.keys(saved).forEach(function (key) {
					if (localStorage.getItem(key) !== saved[key]) {
						rawSet.call(localStorage, key, saved[key]);
						changed = true;
					}
				});
				log('restoring: ' + Object.keys(saved).length + ' settings keys, ' + ((result && result.plugins) || []).length + ' plugins');
				restorePlugins(result && result.plugins).then(function (pluginsChanged) {
					var languageChanged = applyDefaultLanguage(result && result.lang);
					if ((changed || pluginsChanged || languageChanged) && window.name !== 'mc_restored') {
						// Blockbench has already started with other settings: start it again with the restored ones.
						// Nothing may be written to localStorage any more, otherwise the restored values could be overwritten.
						frozen = true;
						window.name = 'mc_restored';
						location.reload();
						return;
					}
					if (window.name === 'mc_restored') window.name = '';
					mirrorOn = true;
					window.__mcRefreshProjects();
					flushState();
				});
			}
		});
	};

	// ---------- commands from the Java side (reload button) ----------
	function startCommandPolling() {
		setInterval(function () {
			if (!bridge()) return;
			try {
				bridge().pollCommand({
					callback: function (result) {
						var command = result && result.command;
						if (command === 'reload') {
							flushState();
							setTimeout(function () { location.reload(); }, 250);
						} else if (command === 'refresh_projects') {
							window.__mcRefreshProjects();
						}
					}
				});
			} catch (e) {}
		}, 500);
	}

	// The bridge is installed by MCreator after the page has loaded: wait for it.
	var waitTries = 0;
	var waitTimer = setInterval(function () {
		waitTries++;
		if (bridge()) {
			clearInterval(waitTimer);
			startCommandPolling();
			try {
				window.__mcStart();
			} catch (e) {
				log('start failed: ' + e);
			}
		} else if (waitTries > 240) {
			clearInterval(waitTimer);
		}
	}, 250);
})();
