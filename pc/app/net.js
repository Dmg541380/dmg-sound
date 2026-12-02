/* La red de la app.
 *
 * Todo sale por la red de Chromium (net.fetch), no por el cliente de Node:
 * mismo proxy del sistema, mismos certificados y las mismas cookies que la
 * ventana de inicio de sesión. Si el navegador entra a YouTube, la app también.
 *
 * youtubei.js llama a fetch de tres formas distintas —con una URL, con una URL
 * más opciones, o con un objeto Request (a veces además con opciones)— y hay
 * que respetar el método y el cuerpo de cada una: un GET con cuerpo lo rechaza
 * Chromium con "Request with GET/HEAD method cannot have body".
 */
"use strict";

const { net, session: eSession } = require("electron");

const SIN_CUERPO = /^(GET|HEAD)$/i;

/** Cabeceras a objeto simple, vengan como Headers o como objeto. */
function plano(h) {
  if (!h) return undefined;
  if (typeof h.forEach === "function" && typeof h.get === "function") {
    const o = {};
    h.forEach((v, k) => { o[k] = v; });
    return o;
  }
  if (Array.isArray(h)) {
    const o = {};
    for (const par of h) if (par && par.length === 2) o[par[0]] = par[1];
    return o;
  }
  return h;
}

/** El cuerpo en algo que net.fetch acepte. */
function cuerpo(b) {
  if (b == null) return undefined;
  if (typeof b === "string" || Buffer.isBuffer(b)) return b;
  if (b instanceof ArrayBuffer) return Buffer.from(b);
  if (ArrayBuffer.isView(b)) return Buffer.from(b.buffer, b.byteOffset, b.byteLength);
  return b;
}

function esRequest(x) {
  return !!x && typeof x === "object" && typeof x.url === "string" && typeof x.method === "string";
}

/** @param particion partición de sesión de Electron (cookies compartidas) */
function crear(particion) {
  return async function appFetch(input, init) {
    let url, metodo, cabeceras, body;

    if (esRequest(input)) {
      url = input.url;
      metodo = String((init && init.method) || input.method || "GET").toUpperCase();
      cabeceras = plano((init && init.headers) || input.headers);
      if (init && "body" in init) {
        body = cuerpo(init.body);
      } else if (!SIN_CUERPO.test(metodo)) {
        try { body = Buffer.from(await input.arrayBuffer()); } catch (e) { body = undefined; }
      }
    } else {
      url = typeof input === "string" ? input : String((input && input.url) || input);
      metodo = String((init && init.method) || "GET").toUpperCase();
      cabeceras = plano(init && init.headers);
      body = cuerpo(init && init.body);
    }

    const opts = { method: metodo, session: eSession.fromPartition(particion), useSessionCookies: true };
    if (cabeceras) opts.headers = cabeceras;
    // un GET o un HEAD nunca llevan cuerpo: Chromium lo rechaza de plano
    if (body != null && !SIN_CUERPO.test(metodo)) opts.body = body;
    if (init && init.signal) opts.signal = init.signal;
    if (init && init.redirect) opts.redirect = init.redirect;

    return net.fetch(url, opts);
  };
}

/** El motivo de verdad: "fetch failed" a secas no dice nada. */
function porque(e) {
  const c = e && e.cause;
  const extra = c ? (c.code || c.errno || c.message || String(c)) : "";
  return String((e && e.message) || e) + (extra ? " (" + extra + ")" : "");
}

module.exports = { crear, porque, plano, cuerpo };
