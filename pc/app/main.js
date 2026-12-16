/* DMG Sound PC — proceso principal.
 *
 * Abre la ventana, sirve la interfaz y la música por un servidor local
 * (127.0.0.1) para que el motor de audio pueda procesar tanto los archivos del
 * equipo como el audio de YouTube Music, y habla con YouTube Music a través de
 * youtubei.js (el mismo camino que NewPipe Extractor en la app de Android).
 */
"use strict";

const { app, BrowserWindow, ipcMain, dialog, shell, nativeImage, net, screen,
        session: eSession } = require("electron");
const path = require("path");
const fs = require("fs");
const fsp = fs.promises;
const http = require("http");
const { Readable } = require("stream");

const AUDIO = /\.(mp3|m4a|aac|flac|wav|ogg|oga|opus|wma|aiff?|mp4)$/i;
const RENDERER = path.join(__dirname, "renderer");

let win = null;
let port = 0;

/* Un fallo de YouTube (o de la red) no debe tumbar la app con un cuadro de
   error: se anota para poder enseñarlo en la interfaz y se sigue. */
let lastYtError = "";
function ytLog(msg) {
  try {
    const f = path.join(path.dirname(process.execPath), "dmg-yt.log");
    fs.appendFileSync(f, new Date().toISOString() + " " + msg + "\n");
  } catch (e) {}
}
function note(tag, e) {
  lastYtError = tag + ": " + String((e && e.message) || e);
  console.error("[DMG]", tag, e);
  ytLog("[" + tag + "] " + String((e && (e.stack || e.message)) || e));
}
process.on("uncaughtException", e => note("fallo", e));
process.on("unhandledRejection", e => note("fallo", e));

/** Reenvía un flujo a la respuesta sin que un corte a mitad rompa nada. */
function pipeSafe(stream, res) {
  const rs = stream && typeof stream.pipe === "function" ? stream : Readable.fromWeb(stream);
  rs.on("error", e => { note("flujo", e); res.destroy(); });
  res.on("close", () => { try { rs.destroy(); } catch (e) {} });
  rs.pipe(res);
}

/* ------------------------------ YouTube Music ----------------------------- */
let innertube = null, ytReady = null;

async function yt() {
  if (innertube) return innertube;
  if (!ytReady) {
    ytReady = (async () => {
      // youtubei.js solo se publica como modulo ES; se empaqueta a CommonJS con
      // esbuild (npm run bundle) para poder cargarlo desde aqui y desde el asar.
      const { Innertube, UniversalCache, Platform } = require("./vendor/youtubei.cjs");
      // Evaluador de JavaScript para descifrar las firmas y el parametro n de los
      // enlaces de audio (las versiones nuevas de youtubei.js lo exigen).
      Platform.shim.eval = async (data) => new Function(data.output)();
      // Sesión real de YouTube (visitorData auténtico): con una sesión inventada
      // localmente YouTube niega el audio ("Streaming data not available" / 403).
      const cookie = await ytCookie();
      try {
        innertube = await Innertube.create(Object.assign({
          cache: new UniversalCache(false),
          generate_session_locally: false,
          retrieve_player: true,
          fetch: appFetch
        }, cookie ? { cookie } : {}));
        ytLog(cookie ? "con cuenta de YouTube iniciada" : "sin cuenta de YouTube");
        ytLog("sesión real OK, visitor=" + String(innertube.session.context.client.visitorData || "").slice(0, 12));
      } catch (e) {
        ytLog("sesión real falló (" + porque(e) + "), uso la local");
        innertube = await Innertube.create({
          cache: new UniversalCache(false),
          generate_session_locally: true,
          retrieve_player: true,
          fetch: appFetch
        });
      }
      return innertube;
    })().catch(e => { ytReady = null; throw e; });
  }
  return ytReady;
}

/* ----------------------- inicio de sesión en YouTube ----------------------
   Si YouTube pide "confirma que no eres un bot", la única salida estable es
   usar la cuenta del usuario: se abre una ventana de Google, el usuario entra,
   y la app usa esas cookies (guardadas solo en este PC). */
const YT_PART = "persist:youtube";
const FIREFOX = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0";
async function ytCookie() {
  try {
    const list = await eSession.fromPartition(YT_PART).cookies.get({ url: "https://www.youtube.com" });
    if (!list.some(c => c.name === "SAPISID" || c.name === "__Secure-3PAPISID")) return "";
    return list.map(c => c.name + "=" + c.value).join("; ");
  } catch (e) { return ""; }
}

/* La red de la app vive en net.js: todo pasa por Chromium. */
const dmgNet = require("./net.js");
const porque = dmgNet.porque;
let _appFetch = null;
const appFetch = (input, init) => {
  if (!_appFetch) _appFetch = dmgNet.crear(YT_PART);
  return _appFetch(input, init);
};

let loginWin = null, loginAsked = false;
function ytLogin() {
  if (loginWin) { loginWin.focus(); return; }
  loginWin = new BrowserWindow({
    width: 480, height: 720, parent: win || undefined, autoHideMenuBar: true,
    title: "DMG Sound · Inicia sesión en YouTube para reproducir",
    webPreferences: { partition: YT_PART, contextIsolation: true, nodeIntegration: false }
  });
  loginWin.webContents.setUserAgent(FIREFOX);
  const check = async () => {
    const u = loginWin && loginWin.webContents.getURL() || "";
    if (/^https:\/\/(www|music|m)\.youtube\.com/.test(u) && await ytCookie()) {
      ytLog("sesión de YouTube iniciada");
      innertube = null; ytReady = null; urlCache.clear();   // la próxima canción usa la cuenta
      loginWin.close();
    }
  };
  loginWin.webContents.on("did-navigate", check);
  loginWin.webContents.on("did-navigate-in-page", check);
  loginWin.on("page-title-updated", e => e.preventDefault());
  loginWin.on("closed", () => { loginWin = null; });
  loginWin.loadURL("https://accounts.google.com/ServiceLogin?service=youtube&continue=" +
    encodeURIComponent("https://www.youtube.com/signin?action_handle_signin=true&next=%2F"));
}

/* ------------------------- PO Token (BotGuard) ---------------------------
   YouTube exige una "prueba de origen" para entregar el audio a clientes web.
   Se genera con BotGuard dentro de una ventana invisible de Chromium (un
   navegador real), igual que hace youtube.com, y se ata a cada canción. */
let poWin = null, poReady = null;
function poInit() {
  if (poReady) return poReady;
  poReady = new Promise((resolve, reject) => {
    poWin = new BrowserWindow({
      show: false, width: 400, height: 300,
      webPreferences: { partition: "persist:ytpo", webSecurity: false, backgroundThrottling: false,
                        contextIsolation: true, nodeIntegration: false }
    });
    poWin.webContents.setUserAgent(CHROME);
    poWin.on("closed", () => { poWin = null; poReady = null; });
    poWin.webContents.once("did-finish-load", async () => {
      try {
        const code = fs.readFileSync(path.join(__dirname, "vendor", "bgpo.js"), "utf8");
        await poWin.webContents.executeJavaScript(code + ";true");
        resolve(true);
      } catch (e) { reject(e); }
    });
    poWin.webContents.once("did-fail-load", (_e, c, d) => reject(new Error("carga " + c + " " + d)));
    poWin.loadURL("https://www.youtube.com/robots.txt");
  }).catch(e => { poReady = null; try { poWin && poWin.destroy(); } catch (x) {} throw e; });
  return poReady;
}
const poCache = new Map();
async function poToken(id) {
  const hit = poCache.get(id);
  if (hit && Date.now() - hit.at < 3 * 60 * 60 * 1000) return hit.tok;
  try {
    await poInit();
    const tok = await Promise.race([
      poWin.webContents.executeJavaScript("window.__dmgPo(" + JSON.stringify(id) + ")"),
      new Promise((_, rej) => setTimeout(() => rej(new Error("tiempo agotado")), 30000))
    ]);
    if (typeof tok !== "string" || tok.length < 40) throw new Error("token inválido");
    poCache.set(id, { tok, at: Date.now() });
    ytLog("PO token OK (" + tok.length + " chars) para " + id);
    return tok;
  } catch (e) {
    ytLog("PO token falló: " + (e && e.message || e));
    return "";
  }
}
const WEB_C = new Set(["WEB", "WEB_REMIX", "MWEB", "WEB_EMBEDDED_PLAYER"]);
function withPot(url, tok) {
  if (!tok || !url) return url;
  try {
    const u = new URL(url);
    if (u.searchParams.get("sabr") === "1" || !WEB_C.has(u.searchParams.get("c") || "")) return url;
    u.searchParams.set("pot", tok);
    return u.toString();
  } catch (e) { return url; }
}

const secs = s => {
  if (!s) return 0;
  const p = String(s).split(":").map(Number);
  if (p.some(isNaN)) return 0;
  return p.reduce((a, b) => a * 60 + b, 0);
};
const textOf = v => {
  if (!v) return "";
  if (typeof v === "string") return v;
  if (typeof v.text === "string") return v.text;
  if (typeof v.toString === "function") { const s = v.toString(); return s === "[object Object]" ? "" : s; }
  return "";
};
function thumbOf(item) {
  const t = (item && (item.thumbnail || item.thumbnails)) || null;
  const list = Array.isArray(t) ? t : (t && Array.isArray(t.contents) ? t.contents : null);
  if (!list || !list.length) return null;
  const best = list[list.length - 1];
  return best && best.url ? best.url : null;
}
/** Deja cada resultado de YouTube Music en la forma que usa la interfaz. */
function song(item) {
  const id = item.id || item.video_id || (item.endpoint && item.endpoint.payload && item.endpoint.payload.videoId);
  if (!id) return null;
  const artist = (item.artists && item.artists.length ? item.artists.map(a => a.name).join(", ") : "")
    || textOf(item.author) || textOf(item.subtitle) || "YouTube Music";
  return {
    yt: id,
    title: textOf(item.title) || "Sin título",
    artist,
    album: (item.album && (item.album.name || textOf(item.album))) || "",
    dur: item.duration ? (item.duration.seconds || secs(textOf(item.duration.text))) : secs(textOf(item.duration)),
    pic: thumbOf(item)
  };
}
function harvest(node, out, seen, max) {
  if (!node || typeof node !== "object" || out.length >= (max || 60)) return;
  if (Array.isArray(node)) { for (const n of node) harvest(n, out, seen, max); return; }
  const type = node.type || "";
  if ((type === "MusicResponsiveListItem" || type === "MusicTwoRowItem") && (node.id || node.video_id)) {
    const s = song(node);
    if (s && !seen.has(s.yt)) { seen.add(s.yt); out.push(s); }
    return;
  }
  for (const k of ["contents", "items", "sections", "results", "header", "shelves"]) {
    if (node[k]) harvest(node[k], out, seen, max);
  }
}

/** Las listas que encuentra la búsqueda (no las canciones sueltas). */
function harvestLists(node, out, seen) {
  if (!node || typeof node !== "object" || out.length >= 12) return;
  if (Array.isArray(node)) { for (const n of node) harvestLists(n, out, seen); return; }
  const tipo = node.type || "";
  if ((tipo === "MusicResponsiveListItem" || tipo === "MusicTwoRowItem")
      && node.item_type === "playlist" && node.id && !seen.has(node.id)) {
    seen.add(node.id);
    out.push({ id: node.id, title: textOf(node.title) });
    return;
  }
  for (const k of ["contents", "items", "sections", "results", "header", "shelves"]) {
    if (node[k]) harvestLists(node[k], out, seen);
  }
}

/** Busca canciones y sigue pidiendo páginas hasta juntar unas cuantas. */
async function ytSearch(query, max) {
  max = max || 100;
  const tube = await yt();
  let res = await tube.music.search(query, { type: "song" });
  const out = [], seen = new Set();
  harvest(res, out, seen, max);
  let vueltas = 0;
  while (res && res.has_continuation && out.length < max && vueltas++ < 8) {
    try { res = await res.getContinuation(); } catch (e) { ytLog("continuación: " + porque(e)); break; }
    harvest(res, out, seen, max);
  }
  if (!out.length) harvest(await tube.music.search(query), out, seen, max);
  ytLog("búsqueda \"" + query + "\": " + out.length + " canciones");
  return out.slice(0, max);
}

/** Una lista de verdad de YouTube Music, entera. */
async function ytPlaylist(query, max) {
  max = max || 200;
  const tube = await yt();
  const res = await tube.music.search(query, { type: "playlist" });
  const listas = [];
  harvestLists(res, listas, new Set());
  for (const l of listas.slice(0, 3)) {
    try {
      let pl = await tube.music.getPlaylist(l.id);
      const out = [], seen = new Set();
      harvest(pl, out, seen, max);
      let vueltas = 0;
      while (pl && pl.has_continuation && out.length < max && vueltas++ < 20) {
        pl = await pl.getContinuation();
        harvest(pl, out, seen, max);
      }
      if (out.length >= 8) {
        ytLog("lista \"" + l.title + "\": " + out.length + " canciones");
        return { items: out.slice(0, max), title: l.title || query };
      }
    } catch (e) { ytLog("lista " + l.id + ": " + porque(e)); }
  }
  return null;
}
async function ytHome() {
  const tube = await yt();
  const feed = await tube.music.getHomeFeed();
  const out = [], seen = new Set();
  harvest(feed, out, seen, 80);
  return out.slice(0, 80);
}
async function ytRelated(id) {
  const tube = await yt();
  let up = await tube.music.getUpNext(id);
  const out = [], seen = new Set([id]);
  harvest(up, out, seen, 80);
  let vueltas = 0;
  while (up && up.has_continuation && out.length < 80 && vueltas++ < 4) {
    try { up = await up.getContinuation(); } catch (e) { break; }
    harvest(up, out, seen, 80);
  }
  return out.slice(0, 80);
}
/* Google comprueba que el stream se baje con las mismas cabeceras del cliente
   con el que se pidió: si se mezclan, responde 403. Por eso cada cliente lleva
   su propio navegador declarado. */
const CLIENTS = ["TV", "ANDROID_VR", "VISIONOS", "YTMUSIC_ANDROID", "IOS", "TV_EMBEDDED", "WEB_EMBEDDED",
                 "ANDROID", "MWEB", "YTMUSIC", "WEB"];
const CHROME = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
const COBALT = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/25.lts.1 (Unlike Gecko) v8/8.8.278.8-jit gles Starboard/15";
const HEADERS = {
  TV: { "user-agent": COBALT, origin: "https://www.youtube.com", referer: "https://www.youtube.com/" },
  ANDROID_VR: { "user-agent": "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12) gzip" },
  YTMUSIC_ANDROID: { "user-agent": "com.google.android.apps.youtube.music/7.27.52 (Linux; U; Android 14) gzip" },
  IOS: { "user-agent": "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X)" },
  ANDROID: { "user-agent": "com.google.android.youtube/19.45.38 (Linux; U; Android 14) gzip" },
  TV_EMBEDDED: { "user-agent": COBALT, origin: "https://www.youtube.com", referer: "https://www.youtube.com/" },
  WEB_EMBEDDED: { "user-agent": CHROME, origin: "https://www.youtube.com", referer: "https://www.youtube.com/" },
  MWEB: { "user-agent": CHROME, origin: "https://m.youtube.com", referer: "https://m.youtube.com/" },
  YTMUSIC: { "user-agent": CHROME, origin: "https://music.youtube.com", referer: "https://music.youtube.com/" },
  WEB: { "user-agent": CHROME, origin: "https://www.youtube.com", referer: "https://www.youtube.com/" }
};

/** URL ya resuelta de cada canción: al mover la canción no se vuelve a pedir. */
const urlCache = new Map();

/** Todas las formas de obtener el audio, de la más fiable a la menos. */
async function* ytCandidates(id, fails) {
  const tube = await yt();
  const pot = await poToken(id);
  // primero por la puerta de YouTube Music, que es de donde sale la canción
  try {
    const info = await tube.music.getInfo(id);
    const fmt = info.chooseFormat({ type: "audio", quality: "best" });
    const url = withPot(typeof fmt.decipher === "function" ? await fmt.decipher(tube.session.player) : fmt.url, pot);
    if (url) yield { url, mime: (fmt.mime_type || "audio/mp4").split(";")[0], client: "YTMUSIC" };
  } catch (e) { fails.push("music: " + (e && e.message || e)); }

  for (const client of (pot ? [...new Set(["YTMUSIC", "WEB", "MWEB", ...CLIENTS])] : CLIENTS)) {
    try {
      const web = ["YTMUSIC", "WEB", "MWEB", "WEB_EMBEDDED"].includes(client);
      const info = await tube.getBasicInfo(id, pot && web ? { client, po_token: pot } : { client });
      const ps = info.playability_status || {};
      if (ps.status && ps.status !== "OK") {
        ytLog("  " + client + " estado=" + ps.status + " motivo=" + (ps.reason || ""));
        if (/bot/i.test(ps.reason || "") && !tube.session.logged_in) fails.botCheck = true;
      }
      const fmt = info.chooseFormat({ type: "audio", quality: "best" });
      const url = withPot(typeof fmt.decipher === "function"
        ? await fmt.decipher(tube.session.player)
        : fmt.url, pot);
      if (url) yield { url, mime: (fmt.mime_type || "audio/mp4").split(";")[0], client };
      else fails.push(client + ": sin URL");
    } catch (e) { fails.push(client + ": " + (e && e.message || e)); }
  }
}

/** Segunda vía: que la propia librería baje el audio con su sesión. */
async function ytDownload(req, res, id, fails) {
  const tube = await yt();
  for (const client of CLIENTS) {
    try {
      const info = await tube.getBasicInfo(id, { client });
      const fmt = info.chooseFormat({ type: "audio", quality: "best" });
      const total = Number(fmt.content_length || 0);
      const m = /bytes=(\d*)-(\d*)/.exec(req.headers.range || "") || [];
      const start = m[1] ? parseInt(m[1], 10) : 0;
      const end = m[2] ? parseInt(m[2], 10) : (total ? total - 1 : start + 8 * 1024 * 1024);
      const opts = { type: "audio", quality: "best", client };
      if (total || m[1] || m[2]) opts.range = { start, end };
      const stream = await info.download(opts);
      const reader = stream.getReader();
      const first = await reader.read();               // si YouTube rechaza, falla aquí y se prueba otro cliente
      if (first.done || !first.value || !first.value.length) throw new Error("sin datos");
      const mime = (fmt.mime_type || "audio/mp4").split(";")[0];
      if (total) {
        res.writeHead(206, {
          "content-type": mime, "accept-ranges": "bytes",
          "content-range": `bytes ${start}-${end}/${total}`, "content-length": end - start + 1
        });
      } else {
        res.writeHead(200, { "content-type": mime, "accept-ranges": "none" });
      }
      res.write(Buffer.from(first.value));
      pipeSafe(new ReadableStream({
        async pull(ctl) { const r = await reader.read(); if (r.done) ctl.close(); else ctl.enqueue(r.value); },
        cancel() { try { reader.cancel(); } catch (e) {} }
      }), res);
      return true;
    } catch (e) { fails.push("descarga " + client + ": " + (e && e.message || e)); }
  }
  return false;
}

/* ------------------------------ servidor local ---------------------------- */
const MIME = { ".html":"text/html; charset=utf-8", ".js":"text/javascript", ".css":"text/css",
  ".png":"image/png", ".jpg":"image/jpeg", ".svg":"image/svg+xml", ".ico":"image/x-icon",
  // el motor del karaoke: el navegador solo importa un modulo si llega con tipo de JavaScript
  ".mjs":"text/javascript", ".wasm":"application/wasm", ".json":"application/json" };

function sendStatic(res, file) {
  fs.readFile(file, (err, data) => {
    if (err) { res.writeHead(404); res.end("no encontrado"); return; }
    res.writeHead(200, { "content-type": MIME[path.extname(file).toLowerCase()] || "application/octet-stream" });
    res.end(data);
  });
}
/** Archivo del equipo con soporte de rangos, para poder mover la canción. */
function sendLocal(req, res, file) {
  fs.stat(file, (err, st) => {
    if (err || !st.isFile()) { res.writeHead(404); res.end(); return; }
    const range = req.headers.range;
    const type = MIME[path.extname(file).toLowerCase()] || "audio/mpeg";
    if (range) {
      const m = /bytes=(\d*)-(\d*)/.exec(range) || [];
      const start = m[1] ? parseInt(m[1], 10) : 0;
      const end = m[2] ? Math.min(parseInt(m[2], 10), st.size - 1) : st.size - 1;
      if (start >= st.size) { res.writeHead(416, { "content-range": `bytes */${st.size}` }); res.end(); return; }
      res.writeHead(206, {
        "content-type": type, "accept-ranges": "bytes",
        "content-range": `bytes ${start}-${end}/${st.size}`, "content-length": end - start + 1
      });
      pipeSafe(fs.createReadStream(file, { start, end }), res);
    } else {
      res.writeHead(200, { "content-type": type, "accept-ranges": "bytes", "content-length": st.size });
      pipeSafe(fs.createReadStream(file), res);
    }
  });
}
/** Audio de YouTube Music, reenviado tal cual (con rangos) para que se pueda buscar dentro. */
async function sendYt(req, res, id) {
  const range = req.headers.range || "bytes=0-";
  const fails = [];

  /** Baja el audio con las cabeceras del cliente que dio la URL. */
  async function tryOne(c) {
    const r = await appFetch(c.url, { headers: Object.assign({ range }, HEADERS[c.client] || {}) });
    if (!r.ok && r.status !== 206) { fails.push(c.client + " → HTTP " + r.status); return false; }
    const h = { "content-type": c.mime, "accept-ranges": "bytes" };
    for (const k of ["content-length", "content-range"]) {
      const v = r.headers.get(k); if (v) h[k] = v;
    }
    res.writeHead(r.status === 206 ? 206 : 200, h);
    if (r.body) pipeSafe(r.body, res); else res.end();
    return true;
  }

  try {
    const hit = urlCache.get(id);                       // al mover la canción, misma URL
    if (hit && Date.now() - hit.at < 5 * 60 * 1000) {
      if (await tryOne(hit)) return;
      urlCache.delete(id);
    }
    for await (const c of ytCandidates(id, fails)) {
      let ok = false;
      try { ok = await tryOne(c); }
      catch (e) { fails.push(c.client + " → " + (e && e.message || e)); }
      if (ok) { urlCache.set(id, Object.assign({ at: Date.now() }, c)); return; }
    }
    if (await ytDownload(req, res, id, fails)) return;
    ytLog("FALLO " + id + "\n  " + fails.join("\n  "));
    if (fails.botCheck) {
      if (!loginAsked) { loginAsked = true; setImmediate(ytLogin); }
      throw new Error("YouTube pide confirmar que no eres un bot: inicia sesión en la ventana de YouTube y vuelve a darle play");
    }
    throw new Error(fails.length ? fails.slice(0, 4).join(" · ") : "ningún cliente de YouTube devolvió audio");
  } catch (e) {
    lastYtError = String(e && e.message || e);
    if (!res.headersSent) {
      res.writeHead(502, { "content-type": "text/plain; charset=utf-8" });
      res.end("YouTube Music no entregó el audio: " + lastYtError);
    } else {
      res.end();
    }
  }
}
/** Carátulas de YouTube: se reenvían para que el lienzo pueda leer sus colores. */
async function sendArt(req, res, url) {
  // solo portadas de internet: nada de file:// ni otras rutas del equipo
  if (!/^https?:\/\//i.test(url)) { res.writeHead(400); res.end(); return; }
  try {
    const r = await appFetch(url, { headers: { "user-agent": "Mozilla/5.0" } });
    res.writeHead(r.status, { "content-type": r.headers.get("content-type") || "image/jpeg" });
    if (r.body) pipeSafe(r.body, res); else res.end();
  } catch (e) { res.writeHead(502); res.end(); }
}

/* ------------------------------ karaoke: modelo ---------------------------
   El mismo modelo y la misma huella que la app de Android. Se baja una vez
   (unos 64 MB), se comprueba su SHA-256 y se guarda junto a los datos de la
   app; si la huella no cuadra, se borra y no se usa. */
const MODEL_URL = "https://github.com/TRvlvr/model_repo/releases/download/all_public_uvr_models/UVR-MDX-NET-Inst_HQ_3.onnx";
const MODEL_BYTES = 66759214;
const MODEL_SHA256 = "317554b07fe1ea5279a77f2b1520a41ea4b93432560c4ffd08792c30fddf9adc";
const modelPath = () => path.join(app.getPath("userData"), "UVR-MDX-NET-Inst_HQ_3.onnx");

function modelReady() {
  try { return fs.statSync(modelPath()).size === MODEL_BYTES; } catch (e) { return false; }
}
let downloading = null;
async function ensureModel(onProgress) {
  if (modelReady()) return { ok: true };
  if (downloading) return downloading;
  downloading = (async () => {
    const dest = modelPath(), part = dest + ".part";
    try {
      const r = await appFetch(MODEL_URL, { headers: { "user-agent": "DMGSoundPC/1.1" } });
      if (!r.ok) throw new Error("HTTP " + r.status);
      const total = Number(r.headers.get("content-length")) || MODEL_BYTES;
      const out = fs.createWriteStream(part);
      const hash = require("crypto").createHash("sha256");
      let got = 0, lastSaid = 0;
      for await (const chunk of Readable.fromWeb(r.body)) {
        hash.update(chunk);
        got += chunk.length;
        out.write(chunk);
        if (got - lastSaid > 1 << 20) { lastSaid = got; onProgress && onProgress(got / total); }
      }
      await new Promise((ok, bad) => out.end(err => err ? bad(err) : ok()));
      const sum = hash.digest("hex");
      if (sum !== MODEL_SHA256) {
        fs.unlinkSync(part);
        throw new Error("el modelo descargado no coincide con la versión esperada");
      }
      fs.renameSync(part, dest);
      return { ok: true };
    } catch (e) {
      try { fs.existsSync(part) && fs.unlinkSync(part); } catch (_) {}
      return { ok: false, error: String(e && e.message || e) };
    } finally { downloading = null; }
  })();
  return downloading;
}

/* -------------------------------- la letra --------------------------------
   LRCLIB, la misma fuente que usa la app de Android. */
async function lyricsFor(q) {
  const base = "https://lrclib.net/api/";
  const ua = { "user-agent": "DMGSoundPC/1.1 (https://github.com/Dmg541380/dmg-sound)" };
  const enc = encodeURIComponent;
  const dur = Math.round(Number(q.duration) || 0);
  const pick = o => o && (o.syncedLyrics || o.plainLyrics)
    ? { synced: o.syncedLyrics || null, plain: o.plainLyrics || null,
        title: o.trackName || "", artist: o.artistName || "" }
    : null;
  try {
    let url = base + "get?track_name=" + enc(q.title || "") + "&artist_name=" + enc(q.artist || "");
    if (q.album) url += "&album_name=" + enc(q.album);
    if (dur > 0) url += "&duration=" + dur;
    let r = await appFetch(url, { headers: ua });
    if (r.ok) {
      const hit = pick(await r.json());
      if (hit) return { ok: true, ...hit };
    }
    r = await appFetch(base + "search?q=" + enc(((q.title || "") + " " + (q.artist || "")).trim()), { headers: ua });
    if (!r.ok) return { ok: false, error: "HTTP " + r.status };
    const list = await r.json();
    if (!Array.isArray(list) || !list.length) return { ok: false, error: "sin resultados" };
    // la más parecida en duración, y entre esas, la que venga sincronizada
    const score = o => (o.syncedLyrics ? 0 : 50) + (dur > 0 ? Math.abs((o.duration || 0) - dur) : 0);
    list.sort((a, b) => score(a) - score(b));
    const hit = pick(list[0]);
    return hit ? { ok: true, ...hit } : { ok: false, error: "sin letra" };
  } catch (e) {
    return { ok: false, error: String(e && e.message || e) };
  }
}

/* --------------------------- karaoke: la separación -----------------------
   El audio llega ya descodificado desde la interfaz, se guarda en un archivo
   temporal y lo procesa otro proceso aparte, para que la ventana siga fluida. */
const kDir = () => path.join(app.getPath("userData"), "karaoke");
let kProc = null;

function kPaths(id) {
  const d = kDir();
  return { pcm: path.join(d, id + ".pcm"), inst: path.join(d, id + "-pista.wav"), voice: path.join(d, id + "-voz.wav") };
}
/** Guarda el audio que manda la interfaz y devuelve su identificador. */
function recvPcm(req, res) {
  try { fs.mkdirSync(kDir(), { recursive: true }); } catch (e) {}
  const id = "k" + Date.now().toString(36);
  const p = kPaths(id);
  const out = fs.createWriteStream(p.pcm);
  req.pipe(out);
  out.on("error", e => { note("karaoke", e); res.writeHead(500); res.end(); });
  out.on("finish", () => {
    res.writeHead(200, { "content-type": "application/json" });
    res.end(JSON.stringify({ id, bytes: fs.statSync(p.pcm).size }));
  });
}
function karaokeRun(id, onProgress) {
  return new Promise(resolve => {
    const p = kPaths(id);
    if (!fs.existsSync(p.pcm)) return resolve({ ok: false, error: "no encontré el audio" });
    const job = JSON.stringify({
      model: modelPath(), pcm: p.pcm, inst: p.inst, voice: p.voice,
      threads: Math.max(2, Math.min(8, require("os").cpus().length))
    });
    const { utilityProcess } = require("electron");
    kProc = utilityProcess.fork(path.join(__dirname, "karaoke-native.js"), [job], { stdio: "pipe" });
    let childSaid = "";
    const listen = s => s && s.on("data", d => {
      childSaid += String(d);
      if (childSaid.length > 2000) childSaid = childSaid.slice(-2000);
      console.error("[DMG karaoke]", String(d).trim());
    });
    listen(kProc.stdout); listen(kProc.stderr);
    let done = false;
    kProc.on("message", m => {
      if (!m) return;
      if (m.type === "progress") onProgress && onProgress(m);
      else if (m.type === "done") {
        done = true;
        resolve({ ok: true, inst: "/local?p=" + encodeURIComponent(Buffer.from(p.inst).toString("base64")),
                  voice: "/local?p=" + encodeURIComponent(Buffer.from(p.voice).toString("base64")),
                  totalMs: m.totalMs, modelMs: m.modelMs, windows: m.windows });
        try { kProc.kill(); } catch (e) {}
        kProc = null;
        try { fs.unlinkSync(p.pcm); } catch (e) {}      // el audio de entrada ya no hace falta
      } else if (m.type === "error") {
        done = true;
        resolve({ ok: false, error: m.error });
        try { kProc.kill(); } catch (e) {}
        kProc = null;
      }
    });
    kProc.on("exit", code => {
      if (!done) {
        const why = childSaid.trim().split("\n").filter(Boolean).pop() || "";
        resolve({ ok: false, error: (code === 0 ? "el proceso terminó sin resultado" : "el proceso falló (código " + code + ")") + (why ? " — " + why : "") });
      }
      kProc = null;
    });
  });
}
/** Borra los temporales de sesiones anteriores. */
function karaokeClean() {
  try {
    for (const f of fs.readdirSync(kDir())) {
      try { fs.unlinkSync(path.join(kDir(), f)); } catch (e) {}
    }
  } catch (e) {}
}

/* ------------------------- servidor local: quién entra --------------------
   Solo la propia app puede usar el servidor. Antes respondía a cualquier
   página web ("access-control-allow-origin: *") y /local entregaba cualquier
   archivo del disco; ahora:
   - se rechaza lo que no llegue a 127.0.0.1:<puerto> (evita el truco de
     apuntar un dominio a 127.0.0.1),
   - se rechaza lo que el navegador marque como enviado desde otro sitio,
   - /local solo entrega canciones de la carpeta elegida y los archivos del
     karaoke, nunca otros archivos del equipo.                               */
const permitidos = new Set();            // canciones que salieron de la carpeta elegida

function permitir(lista) {
  for (const f of lista || []) if (f && f.path) permitidos.add(path.resolve(f.path));
}
function dentroDe(base, file) {
  const rel = path.relative(base, file);
  return !!rel && !rel.startsWith("..") && !path.isAbsolute(rel);
}
function archivoPermitido(file) {
  if (!file) return false;
  const f = path.resolve(file);
  return permitidos.has(f) || dentroDe(kDir(), f);
}
function peticionPropia(req) {
  const host = String(req.headers.host || "").toLowerCase();
  if (host !== `127.0.0.1:${port}` && host !== `localhost:${port}`) return false;
  const sitio = req.headers["sec-fetch-site"];
  if (sitio && sitio !== "same-origin" && sitio !== "none") return false;
  const origen = req.headers.origin;
  if (origen && origen !== `http://127.0.0.1:${port}` && origen !== `http://localhost:${port}`) return false;
  return true;
}

function startServer() {
  return new Promise(resolve => {
    const srv = http.createServer((req, res) => {
      if (!peticionPropia(req)) { res.writeHead(403); res.end(); return; }
      let u;
      try { u = new URL(req.url, "http://127.0.0.1"); } catch (e) { res.writeHead(400); res.end(); return; }
      const p = u.pathname;
      // el karaoke usa varios hilos dentro del navegador, y para eso Chromium
      // exige que la página esté aislada del resto de la web
      res.setHeader("cross-origin-opener-policy", "same-origin");
      res.setHeader("cross-origin-embedder-policy", "require-corp");
      res.setHeader("cross-origin-resource-policy", "same-origin");
      if (p === "/" || p === "/index.html") return sendStatic(res, path.join(RENDERER, "index.html"));
      if (p === "/karaoke-pcm" && req.method === "POST") return recvPcm(req, res);
      if (p === "/model") {
        if (!modelReady()) { res.writeHead(404); res.end("falta el modelo"); return; }
        return sendLocal(req, res, modelPath());
      }
      if (p === "/local") {
        const f = Buffer.from(u.searchParams.get("p") || "", "base64").toString("utf8");
        if (!archivoPermitido(f)) { res.writeHead(403); res.end(); return; }
        return sendLocal(req, res, f);
      }
      if (p === "/yt") return sendYt(req, res, u.searchParams.get("id") || "");
      if (p === "/art") return sendArt(req, res, Buffer.from(u.searchParams.get("u") || "", "base64").toString("utf8"));
      const file = path.join(RENDERER, p.replace(/^\/+/, ""));
      if (file.startsWith(RENDERER)) return sendStatic(res, file);
      res.writeHead(404); res.end();
    });
    srv.listen(0, "127.0.0.1", () => resolve(srv.address().port));
  });
}

/* --------------------------------- carpetas -------------------------------- */
async function scan(dir, out, depth) {
  if (depth > 8 || out.length > 20000) return;
  let entries = [];
  try { entries = await fsp.readdir(dir, { withFileTypes: true }); } catch (e) { return; }
  for (const e of entries) {
    const full = path.join(dir, e.name);
    if (e.isDirectory()) await scan(full, out, depth + 1);
    else if (AUDIO.test(e.name)) out.push({ path: full, name: e.name });
  }
}

/* --------------------------------- ventana --------------------------------- */
async function createWindow() {
  karaokeClean();                       // temporales de la sesión anterior
  port = await startServer();
  const icon = path.join(__dirname, "build", "icon.png");
  win = new BrowserWindow({
    width: 1280, height: 820, minWidth: 940, minHeight: 620,
    backgroundColor: "#070708",
    frame: false,
    show: false,
    icon: fs.existsSync(icon) ? nativeImage.createFromPath(icon) : undefined,
    webPreferences: { preload: path.join(__dirname, "preload.js"), contextIsolation: true, nodeIntegration: false }
  });
  win.once("ready-to-show", () => win.show());
  win.on("maximize", () => win.webContents.send("win-state", true));
  win.on("unmaximize", () => win.webContents.send("win-state", false));
  win.webContents.setWindowOpenHandler(({ url }) => { shell.openExternal(url); return { action: "deny" }; });
  await win.loadURL(`http://127.0.0.1:${port}/`);
  setTimeout(() => { mirarVersion(); }, 4000);   // sin estorbar al arranque

  win.on("minimize", () => { ytLog("ventana minimizada"); abrirMini(); });
  win.on("restore", () => cerrarMini());
  win.on("show", () => cerrarMini());
  win.on("closed", () => cerrarMini());
}

/* ------------------------- versiones nuevas (PC) --------------------------
   Se mira un archivo pequeño del repositorio al arrancar. Si hay una versión
   más nueva se avisa en la ventana; al aceptar, se baja el instalador a la
   carpeta de descargas y se abre.                                           */
const FUENTE_VER =
  "https://raw.githubusercontent.com/Dmg541380/dmg-sound/main/descargas/version.json";

/** Compara 1.4.10 con 1.4.9 como números, no como texto. */
function masNueva(a, b) {
  const pa = String(a).split(".").map(n => parseInt(n, 10) || 0);
  const pb = String(b).split(".").map(n => parseInt(n, 10) || 0);
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const x = pa[i] || 0, y = pb[i] || 0;
    if (x !== y) return x > y;
  }
  return false;
}

let novedad = null;                     // { version, exe, notas }

async function mirarVersion() {
  try {
    const r = await appFetch(FUENTE_VER, { headers: { "Cache-Control": "no-cache" } });
    if (!r.ok) throw new Error("HTTP " + r.status);
    const j = JSON.parse(await r.text());
    const pc = j && j.pc;
    ytLog("versión publicada: " + (pc && pc.version) + " · instalada: " + app.getVersion());
    if (!pc || !pc.version || !masNueva(pc.version, app.getVersion())) return null;
    novedad = { version: pc.version, exe: pc.exe || "", notas: pc.notas || "" };
    if (win && !win.isDestroyed()) win.webContents.send("update-found", novedad);
    return novedad;
  } catch (e) {
    ytLog("versión: " + porque(e));
    return null;
  }
}

/** Baja el instalador contando el avance y lo abre al terminar. */
async function bajarActualizacion() {
  if (!novedad || !novedad.exe) throw new Error("No hay instalador publicado todavía");
  const destino = path.join(app.getPath("downloads"),
    "DMG-Sound-PC-" + novedad.version + "-instalador.exe");
  ytLog("bajando " + novedad.exe + " → " + destino);
  const r = await appFetch(novedad.exe);
  if (!r.ok) throw new Error("HTTP " + r.status);
  if (!r.body) throw new Error("respuesta sin cuerpo");
  const total = parseInt(r.headers.get("content-length") || "0", 10);
  const parcial = destino + ".parte";
  const salida = fs.createWriteStream(parcial);
  let bajado = 0, ultimo = 0;
  const lector = r.body.getReader();
  for (;;) {
    const { done, value } = await lector.read();
    if (done) break;
    bajado += value.length;
    salida.write(Buffer.from(value));
    const ahora = Date.now();
    if (ahora - ultimo > 200) {
      ultimo = ahora;
      try {
        if (win && !win.isDestroyed()) {
          win.webContents.send("update-progress", total ? bajado / total : 0);
        }
      } catch (_) {}
    }
  }
  await new Promise(res => salida.end(res));
  await fsp.rename(parcial, destino);
  shell.openPath(destino);               // lo abre el instalador de Windows
  return destino;
}

/* ------------------------- mini reproductor ------------------------------
   Al minimizar la ventana grande se abre una tarjeta pequeña, siempre
   visible, con la canción y los mandos. El audio sigue sonando en la ventana
   grande: esta solo enseña el estado y le manda órdenes.                    */
let mini = null;

function abrirMini() {
  if (mini && !mini.isDestroyed()) { mini.showInactive(); return; }
  const pantalla = screen.getPrimaryDisplay().workArea;
  const ancho = 380, alto = 132;
  mini = new BrowserWindow({
    width: ancho,
    height: alto,
    x: pantalla.x + pantalla.width - ancho - 18,
    y: pantalla.y + pantalla.height - alto - 18,
    frame: false,
    transparent: true,
    resizable: false,
    maximizable: false,
    fullscreenable: false,
    alwaysOnTop: true,
    skipTaskbar: true,
    show: false,
    webPreferences: { preload: path.join(__dirname, "preload.js"), contextIsolation: true }
  });
  mini.loadURL(`http://127.0.0.1:${port}/mini.html`);
  mini.once("ready-to-show", () => {
    mini.showInactive();                       // aparece sin robar el foco
    if (win && !win.isDestroyed()) win.webContents.send("mini-open", true);
  });
  mini.on("closed", () => { mini = null; });
}

function cerrarMini() {
  if (mini && !mini.isDestroyed()) mini.close();
  mini = null;
  if (win && !win.isDestroyed()) win.webContents.send("mini-open", false);
}

app.whenReady().then(createWindow);
app.on("window-all-closed", () => app.quit());
app.on("activate", () => { if (!BrowserWindow.getAllWindows().length) createWindow(); });

/* ----------------------------------- IPC ----------------------------------- */
ipcMain.handle("port", () => port);
ipcMain.handle("mini-abrir", () => {
  abrirMini();
  if (win && !win.isDestroyed()) win.minimize();
  return true;
});
ipcMain.on("mini-state", (e, estado) => {
  if (mini && !mini.isDestroyed()) mini.webContents.send("mini-state", estado);
});
ipcMain.on("mini-cmd", (e, orden) => {
  if (orden === "abrir") {
    cerrarMini();
    if (win && !win.isDestroyed()) { win.restore(); win.show(); win.focus(); }
    return;
  }
  if (win && !win.isDestroyed()) win.webContents.send("mini-cmd", orden);
});

ipcMain.handle("update-check", async () => {
  const n = await mirarVersion();
  return { ok: true, novedad: n, version: app.getVersion() };
});
ipcMain.handle("update-get", async () => {
  try {
    const f = await bajarActualizacion();
    ytLog("actualización bajada en " + f);
    return { ok: true, archivo: f };
  } catch (e) {
    ytLog("actualización falló: " + porque(e));
    return { ok: false, error: porque(e) };
  }
});
/* Los ajustes van a un archivo propio: el servidor local abre un puerto
   distinto en cada arranque y el almacen del navegador se guarda por origen,
   asi que alli se perdia todo entre arranques. */
const ajustesFile = () => path.join(app.getPath("userData"), "ajustes.json");
ipcMain.handle("store-get", () => {
  try { return JSON.parse(fs.readFileSync(ajustesFile(), "utf8")) || {}; }
  catch (e) { return {}; }
});
ipcMain.handle("store-set", (e, data) => {
  try { fs.writeFileSync(ajustesFile(), JSON.stringify(data || {}, null, 1)); return true; }
  catch (err) { note("ajustes", err); return false; }
});
ipcMain.handle("yt-login", () => { ytLogin(); return true; });
/** Las últimas líneas del registro, para poder verlas sin salir de la app. */
ipcMain.handle("yt-log", () => {
  try {
    const f = path.join(path.dirname(process.execPath), "dmg-yt.log");
    const txt = fs.readFileSync(f, "utf8").trim().split("\n");
    return { ok: true, file: f, lines: txt.slice(-120).join("\n") };
  } catch (e) {
    return { ok: false, error: String((e && e.message) || e) };
  }
});
ipcMain.handle("pick-folder", async () => {
  const r = await dialog.showOpenDialog(win, { properties: ["openDirectory"], title: "Elige la carpeta con tu música" });
  if (r.canceled || !r.filePaths.length) return null;
  const out = [];
  await scan(r.filePaths[0], out, 0);
  permitir(out);
  return { dir: r.filePaths[0], files: out };
});
ipcMain.handle("rescan", async (e, dir) => {
  if (!dir) return null;
  const out = [];
  await scan(dir, out, 0);
  permitir(out);
  return { dir, files: out };
});
ipcMain.handle("yt-search", async (e, q) => {
  try { return { ok: true, items: await ytSearch(q) }; }
  catch (err) { ytLog("búsqueda falló: " + porque(err)); return { ok: false, error: porque(err) }; }
});
ipcMain.handle("yt-home", async () => {
  try { return { ok: true, items: await ytHome() }; }
  catch (err) { ytLog("búsqueda falló: " + porque(err)); return { ok: false, error: porque(err) }; }
});
ipcMain.handle("yt-playlist", async (e, q) => {
  try { return { ok: true, lista: await ytPlaylist(q) }; }
  catch (err) { ytLog("lista falló: " + porque(err)); return { ok: false, error: porque(err) }; }
});
ipcMain.handle("yt-related", async (e, id) => {
  try { return { ok: true, items: await ytRelated(id) }; }
  catch (err) { ytLog("búsqueda falló: " + porque(err)); return { ok: false, error: porque(err) }; }
});
ipcMain.handle("yt-last-error", () => lastYtError);
ipcMain.handle("model-ready", () => modelReady());
ipcMain.handle("model-ensure", async e => {
  return await ensureModel(f => { try { win && win.webContents.send("model-progress", f); } catch (_) {} });
});
ipcMain.handle("lyrics", (e, q) => lyricsFor(q || {}));
ipcMain.handle("karaoke-run", async (e, id) =>
  await karaokeRun(id, m => { try { win && win.webContents.send("karaoke-progress", m); } catch (_) {} }));
ipcMain.handle("karaoke-cancel", () => {
  if (kProc) { try { kProc.kill(); } catch (e) {} kProc = null; return true; }
  return false;
});
ipcMain.handle("win", (e, action) => {
  if (!win) return false;
  if (action === "min") {
    win.minimize();
    // en algunos entornos el aviso de minimizado no llega: se comprueba a mano
    setTimeout(() => { if (win && !win.isDestroyed() && win.isMinimized()) abrirMini(); }, 150);
  }
  else if (action === "max") win.isMaximized() ? win.unmaximize() : win.maximize();
  else if (action === "close") win.close();
  return win.isMaximized();
});
ipcMain.handle("open-external", (e, url) => shell.openExternal(url));
