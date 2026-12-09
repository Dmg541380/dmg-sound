/* Comprueba que el instalador lleva dentro todo lo que la app pide al arrancar.
 *
 * Existe porque la 1.2.3 y la 1.2.4 salieron sin net.js: el archivo estaba en
 * el proyecto pero no en la lista de "files" del empaquetado, así que la app
 * moría nada más abrir pidiendo un archivo que no venía.
 *
 *   node tools/check-pack.js        (después de empaquetar, antes del instalador)
 */
"use strict";

const path = require("path");
const fs = require("fs");
const asar = require("@electron/asar");

const RAIZ = path.join(__dirname, "..");
const ASAR = path.join(RAIZ, "..", "dist", "win-unpacked", "resources", "app.asar");

/** Los require("./algo") de un archivo, con su extensión puesta. */
function requiereLocales(archivo) {
  const txt = fs.readFileSync(archivo, "utf8");
  const out = new Set();
  const re = /require\(\s*["'](\.\.?\/[^"']+)["']\s*\)/g;
  let m;
  while ((m = re.exec(txt))) {
    let p = m[1];
    if (!/\.[a-z]+$/i.test(p)) p += ".js";
    out.add(path.posix.normalize(p));
  }
  return [...out];
}

function main() {
  if (!fs.existsSync(ASAR)) {
    console.error("check-pack: no encuentro", ASAR, "— empaqueta primero");
    process.exit(1);
  }
  const dentro = new Set(
    asar.listPackage(ASAR).map(p => p.replace(/\\/g, "/").replace(/^\//, ""))
  );

  const fallan = [];
  // se revisan los archivos que carga el proceso principal
  for (const entrada of ["main.js", "preload.js"]) {
    if (!dentro.has(entrada)) { fallan.push(entrada + " (no está en el paquete)"); continue; }
    for (const rel of requiereLocales(path.join(RAIZ, entrada))) {
      const destino = path.posix.normalize(path.posix.join(path.posix.dirname(entrada), rel));
      if (!dentro.has(destino)) fallan.push(destino + " — lo pide " + entrada);
    }
  }
  // y lo que la interfaz necesita sí o sí
  for (const must of ["renderer/index.html", "renderer/mini.html", "renderer/karaoke.worker.js",
                      "renderer/karaoke-dsp.js", "renderer/ort/ort.wasm.min.js",
                      "renderer/ort/ort-wasm-simd-threaded.wasm", "vendor/youtubei.cjs", "vendor/bgpo.js"]) {
    if (!dentro.has(must)) fallan.push(must + " — hace falta para la interfaz");
  }

  if (fallan.length) {
    console.error("check-pack: FALTAN archivos en el instalador:");
    for (const f of fallan) console.error("   · " + f);
    console.error('Añádelos a "build.files" en package.json.');
    process.exit(1);
  }
  console.log("check-pack: el paquete lleva todo lo que pide la app (" + dentro.size + " archivos)");
}

main();
