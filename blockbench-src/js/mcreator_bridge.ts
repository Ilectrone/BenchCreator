// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 4_Ilectrone_2. Developed together with Claude (Anthropic).
// Part of BenchCreator (a modified version of Blockbench by JannisX11 and contributors).
// MCreator integration: routes file saving and opening through the Java side
// of the "Blockbench Embedded Editor" MCreator plugin (window.mcbridge).
// When the bridge is not present (normal web version), the original
// behaviour of the file-saver library is used.
import fileSaverSaveAs from 'file-saver';

declare const Blockbench: any;

// Texts of the MCreator integration: English and Russian. The language follows the Blockbench interface
// language ("Default" in the Blockbench settings = language of MCreator).
const MC_TEXTS: Record<string, Record<string, string>> = {
	en: {
		saved: 'Saved: {0}',
		saved_size: 'Saved: {0} ({1} KB)',
		cancelled: 'Saving cancelled',
		save_failed: 'Could not save the file: {0}',
		open_failed: 'Could not open the file: {0}',
		project_open_failed: 'Could not open the project: {0}',
		unknown_error: 'unknown error'
	},
	ru: {
		saved: 'Сохранено: {0}',
		saved_size: 'Сохранено: {0} ({1} КБ)',
		cancelled: 'Сохранение отменено',
		save_failed: 'Не удалось сохранить файл: {0}',
		open_failed: 'Не удалось открыть файл: {0}',
		project_open_failed: 'Не удалось открыть проект: {0}',
		unknown_error: 'неизвестная ошибка'
	}
};

export function mcText(key: string, ...args: any[]): string {
	let code = 'en';
	try {
		code = String((window as any).Language && (window as any).Language.code || 'en');
	} catch (e) {}
	const table = MC_TEXTS[code] || MC_TEXTS.en;
	let text = table[key] || MC_TEXTS.en[key] || key;
	args.forEach((arg, i) => {
		text = text.split('{' + i + '}').join(String(arg));
	});
	return text;
}
Object.assign(window, {__mcT: mcText});

function getBridge(): any {
	return (window as any).mcbridge;
}

export function isMCreatorBridgeAvailable(): boolean {
	return !!getBridge();
}

function showMessage(text: string, time = 4000) {
	try {
		Blockbench.showQuickMessage(text, time);
	} catch (err) {
		console.log(text);
	}
}

function blobToBase64(blob: Blob): Promise<string> {
	return new Promise((resolve, reject) => {
		const reader = new FileReader();
		reader.onloadend = () => {
			const result = String(reader.result || '');
			const index = result.indexOf(',');
			resolve(index >= 0 ? result.substring(index + 1) : '');
		};
		reader.onerror = () => reject(reader.error);
		reader.readAsDataURL(blob);
	});
}

async function toBlob(data: Blob | string): Promise<Blob> {
	if (data instanceof Blob) return data;
	// data: URLs are decoded directly (no network involved)
	const match = /^data:([^;,]*)((?:;[^;,]*)*?),(.*)$/s.exec(data);
	if (match) {
		const isBase64 = /;base64/i.test(match[2]);
		const payload = match[3];
		const bytes = isBase64 ? base64ToBytes(payload.replace(/\s/g, '')) : new TextEncoder().encode(decodeURIComponent(payload));
		return new Blob([bytes as BlobPart], {type: match[1] || 'application/octet-stream'});
	}
	// blob: URL or a file served from the same origin
	const response = await fetch(data);
	return await response.blob();
}

function base64ToBytes(base64: string): Uint8Array {
	const binary = atob(base64);
	const bytes = new Uint8Array(binary.length);
	for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
	return bytes;
}

/**
 * Drop-in replacement for file-saver's saveAs. Inside MCreator the file is
 * written into the MCreator workspace instead of being downloaded.
 */
export default function saveAs(data: Blob | string, filename?: string, options?: any): void {
	const bridge = getBridge();
	if (!bridge) {
		(fileSaverSaveAs as any)(data, filename, options);
		return;
	}
	const name = filename || 'file';
	// Must be read now: the export code resets this flag right after calling saveAs
	const isImage = /\.(png|jpe?g|tga|bmp|gif)$/i.test(name);
	// textures written together with "Save project" go silently into the textures folder
	const silent = !!(window as any).__mcSilentSave ||
		(isImage && Date.now() < ((window as any).__mcTexturesSilentUntil || 0));
	let formatId = '';
	try {
		formatId = String((window as any).Format && (window as any).Format.id || '');
	} catch (e) {}
	toBlob(data)
		.then(blobToBase64)
		.then((base64) => {
			bridge.saveFile(name, base64, formatId, silent, {
				callback: (result: any) => {
					if (result && result.ok) {
						showMessage(result.size != null ? mcText('saved_size', result.path, Math.max(1, Math.round(result.size / 1024))) : mcText('saved', result.path));
						if (/\.bbmodel$/i.test(String(result.name || ''))) {
							saveThumbnailFor(String(result.name));
						} else {
							try { (window as any).__mcRefreshProjects?.(); } catch (e) {}
						}
					} else if (result && result.cancelled) {
						showMessage(mcText('cancelled'));
					} else {
						showMessage(mcText('save_failed', (result && result.error) || mcText('unknown_error')), 7000);
					}
				}
			});
		})
		.catch((err) => {
			console.error(err);
			showMessage(mcText('save_failed', err), 7000);
		});
}

/**
 * Shows the MCreator file chooser and returns the chosen files as browser
 * File objects, so the regular Blockbench import code can read them.
 */
export function pickFilesFromMCreator(
	options: { extensions?: string[]; title?: string; multiple?: boolean },
	callback: (files: File[]) => void
): void {
	const bridge = getBridge();
	if (!bridge) return;
	let extensions = options.extensions || [];
	if (extensions.some((ext) => ext.includes('/'))) {
		extensions = ['png', 'jpg', 'jpeg', 'bmp', 'tga', 'gif'];
	}
	bridge.pickFile(extensions.join(','), options.title || '', options.multiple === true, {
		callback: (result: any) => {
			if (!result || result.cancelled || !result.files) return;
			if (result.error) {
				showMessage(mcText('open_failed', result.error), 7000);
				return;
			}
			const files = result.files.map((file: any) => new File([base64ToBytes(file.base64) as BlobPart], file.name));
			if (files.length) callback(files);
		}
	});
}


/**
 * Renders a small preview picture of the current project (same idea as the desktop app uses
 * for the "Recent" list on the start page). Returns a PNG data URL or null.
 */
export async function makeProjectThumbnail(): Promise<string | null> {
	const w = window as any;
	const W = 270, H = 150;
	try {
		if (!w.Project) return null;
		if (w.Format && w.Format.image_editor && w.Texture && w.Texture.all.length) {
			const tex = w.Texture.getDefault();
			const canvas = document.createElement('canvas');
			canvas.width = W; canvas.height = H;
			const ctx = canvas.getContext('2d')!;
			ctx.imageSmoothingEnabled = false;
			let width = tex.width, height = tex.height;
			if (width > W) { height /= width / W; width = W; }
			if (height > H) { width /= height / H; height = H; }
			if (width < W && height < H) {
				const factor = Math.min(W / width, H / height) * 0.92;
				height *= factor; width *= factor;
			}
			ctx.drawImage(tex.img, (W - width) / 2, (H - height) / 2, width, height);
			return canvas.toDataURL();
		}
		if (!w.Outliner || w.Outliner.elements.length == 0 || !w.MediaPreview) return null;
		const preview = w.MediaPreview;
		preview.resize(W, H);
		preview.loadAnglePreset(w.DefaultCameraPresets[0]);
		preview.setFOV(30);
		const box = w.Canvas.getModelBoundingBox();
		if (box.isEmpty()) preview.controls.target.set(0, 0, 0);
		else box.getCenter(preview.controls.target);
		const size3 = w.Canvas.getModelSize();
		const size = Math.max(size3[0], size3[1] * 2);
		const dist = preview.camera.position.length();
		preview.camera.position.multiplyScalar(size / dist * 1.2);
		return await new Promise<string | null>((resolve) => {
			const timer = setTimeout(() => resolve(null), 4000);
			preview.screenshot({crop: false}, (url: string) => {
				clearTimeout(timer);
				resolve(url);
			});
		});
	} catch (err) {
		console.warn('Thumbnail failed', err);
		return null;
	}
}

/** Creates the preview for the current project and stores it next to the saved .bbmodel. */
export function saveThumbnailFor(fileName: string) {
	const bridge = getBridge();
	if (!bridge) return;
	setTimeout(() => {
		makeProjectThumbnail().then((url) => {
			if (!url) return;
			const index = url.indexOf(',');
			bridge.saveThumbnail(fileName, url.substring(index + 1), {
				callback: () => {
					try { (window as any).__mcRefreshProjects?.(); } catch (e) {}
				}
			});
		});
	}, 300);
}
Object.assign(window, {__mcSaveThumbnailFor: saveThumbnailFor});
