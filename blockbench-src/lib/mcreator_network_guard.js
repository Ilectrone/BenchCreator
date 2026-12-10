// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).
// Part of BenchCreator (a modified version of Blockbench by JannisX11 and contributors).
// Network guard for the embedded (MCreator) version of Blockbench.
// Blockbench itself works fully offline. Plugins may use the internet when the computer is online,
// so only the statistics / telemetry requests of Blockbench are blocked here.
(function () {
	var BLOCKED_PREFIXES = [
		'https://blckbn.ch/api/event',
		'http://blckbn.ch/api/event'
	];
	function isBlocked(url) {
		var text = String(url);
		for (var i = 0; i < BLOCKED_PREFIXES.length; i++) {
			if (text.indexOf(BLOCKED_PREFIXES[i]) === 0) return true;
		}
		return false;
	}
	var BLOCKED_URL = location.origin + '/__network_blocked__';

	var originalFetch = window.fetch;
	if (originalFetch) {
		window.fetch = function (input, init) {
			var url = typeof input === 'string' ? input : input && input.url;
			if (isBlocked(url)) {
				return Promise.reject(new TypeError('Blocked: Blockbench statistics are disabled in MCreator'));
			}
			return originalFetch.apply(this, arguments);
		};
	}

	var originalOpen = XMLHttpRequest.prototype.open;
	XMLHttpRequest.prototype.open = function (method, url) {
		if (isBlocked(url)) {
			arguments[1] = BLOCKED_URL;
		}
		return originalOpen.apply(this, arguments);
	};

	var originalBeacon = navigator.sendBeacon;
	if (originalBeacon) {
		navigator.sendBeacon = function (url) {
			if (isBlocked(url)) return false;
			return originalBeacon.apply(navigator, arguments);
		};
	}

	// The service worker is not needed (and not available) inside MCreator
	try {
		if (navigator.serviceWorker) {
			navigator.serviceWorker.register = function () {
				return Promise.reject(new Error('Disabled'));
			};
		}
	} catch (err) {}
})();
