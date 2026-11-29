// Entrada para empaquetar youtubei.js (que solo se publica como modulo ES) en
// un archivo CommonJS que el proceso principal de Electron pueda cargar.
export { Innertube, UniversalCache, Platform } from "youtubei.js";
