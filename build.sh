#!/usr/bin/env bash
# Builds Blockbench and packs the MCreator plugin (Linux / macOS).
set -e
cd "$(dirname "$0")"

if [ -z "$BB_SKIP_NPM" ]; then
  command -v node >/dev/null 2>&1 || { echo "Node.js не найден. Установите его с https://nodejs.org (версия 20 или новее)."; exit 1; }
  command -v npm  >/dev/null 2>&1 || { echo "npm не найден. Он ставится вместе с Node.js."; exit 1; }
  echo "[1/3] Установка зависимостей Blockbench (нужен интернет, один раз)..."
  (cd blockbench-src && npm ci --ignore-scripts)
  echo "[2/3] Сборка Blockbench..."
  (cd blockbench-src && npm run build-web)
fi

[ -f blockbench-src/dist/bundle.js ] || { echo "Не найден blockbench-src/dist/bundle.js: сборка не удалась."; exit 1; }

echo "[3/3] Упаковка плагина..."
rm -rf plugin/blockbench
mkdir -p plugin/blockbench/dist
cp blockbench-src/dist/bundle.js plugin/blockbench/dist/
cp blockbench-src/index.html blockbench-src/favicon.png blockbench-src/icon*.png plugin/blockbench/
cp -r blockbench-src/css blockbench-src/assets blockbench-src/font blockbench-src/lib plugin/blockbench/

OUT="$PWD/bcreator_v1-20263-0.zip"
rm -f "$OUT"
if command -v zip >/dev/null 2>&1; then
  (cd plugin && zip -r -q "$OUT" plugin.json LICENSE.txt NOTICE.txt lang net blockbench)
else
  python3 -c "import shutil,sys; shutil.make_archive(sys.argv[1], 'zip', 'plugin')" "${OUT%.zip}"
fi
echo "Готово: $OUT"
echo "Положите этот файл в MCreator: Настройки - Плагины - Загрузить плагин из файла."
