// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).
// Part of BenchCreator (a modified version of Blockbench by JannisX11 and contributors).
// MCreator 2024.4 version: Blockbench runs in the system browser and talks to the plugin
// through a local HTTP server. This shim recreates the window.mcbridge object that the
// embedded (2026.3) version gets from MCreator: every call mcbridge.method(args..., {callback})
// becomes POST api/<method> with the arguments as a JSON array.
(function () {
	if (window.mcbridge || location.protocol.indexOf('http') !== 0) return;
	var base = location.pathname.replace(/[^\/]*$/, '');
	window.mcbridge = new Proxy({}, {
		get: function (target, name) {
			if (typeof name !== 'string' || name === 'then' || name === 'toJSON') return undefined;
			return function () {
				var args = Array.prototype.slice.call(arguments);
				var last = args[args.length - 1];
				var callback = null;
				if (last && typeof last === 'object' && typeof last.callback === 'function') {
					callback = last.callback;
					args.pop();
				}
				var done = function (result) {
					if (!callback) return;
					try { callback(result); } catch (e) { console.error(e); }
				};
				try {
					fetch(base + 'api/' + encodeURIComponent(name), {
						method: 'POST',
						headers: { 'Content-Type': 'application/json', 'X-BenchCreator': '1' },
						body: JSON.stringify(args),
						cache: 'no-store'
					}).then(function (response) {
						if (!response.ok) throw new Error('HTTP ' + response.status);
						return response.json();
					}).then(done, function (error) {
						done({ ok: false, error: String(error && error.message || error) });
					});
				} catch (e) {
					done({ ok: false, error: String(e) });
				}
			};
		}
	});
})();
