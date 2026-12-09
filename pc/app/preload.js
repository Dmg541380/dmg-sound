/* Puente entre la interfaz y el proceso principal. La interfaz no toca Node:
   solo ve estas funciones. Si window.dmg no existe, la misma página funciona
   como app web normal en el navegador. */
"use strict";
const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("dmg", {
  app: true,
  pickFolder: () => ipcRenderer.invoke("pick-folder"),
  rescan: dir => ipcRenderer.invoke("rescan", dir),
  ytSearch: q => ipcRenderer.invoke("yt-search", q),
  ytHome: () => ipcRenderer.invoke("yt-home"),
  ytRelated: id => ipcRenderer.invoke("yt-related", id),
  ytPlaylist: q => ipcRenderer.invoke("yt-playlist", q),
  ytLastError: () => ipcRenderer.invoke("yt-last-error"),
  storeGet: () => ipcRenderer.invoke("store-get"),
  storeSet: d => ipcRenderer.invoke("store-set", d),
  ytLogin: () => ipcRenderer.invoke("yt-login"),
  ytLog: () => ipcRenderer.invoke("yt-log"),
  modelReady: () => ipcRenderer.invoke("model-ready"),
  modelEnsure: () => ipcRenderer.invoke("model-ensure"),
  onModelProgress: cb => ipcRenderer.on("model-progress", (e, f) => cb(f)),
  lyrics: q => ipcRenderer.invoke("lyrics", q),
  karaokeRun: id => ipcRenderer.invoke("karaoke-run", id),
  karaokeCancel: () => ipcRenderer.invoke("karaoke-cancel"),
  onKaraokeProgress: cb => ipcRenderer.on("karaoke-progress", (e, m) => cb(m)),
  win: action => ipcRenderer.invoke("win", action),
  openExternal: url => ipcRenderer.invoke("open-external", url),
  onWinState: cb => ipcRenderer.on("win-state", (e, max) => cb(max)),
  updateCheck: () => ipcRenderer.invoke("update-check"),
  updateGet: () => ipcRenderer.invoke("update-get"),
  onUpdate: cb => ipcRenderer.on("update-found", (e, n) => cb(n)),
  onUpdateProgress: cb => ipcRenderer.on("update-progress", (e, f) => cb(f)),
  // mini reproductor
  miniAbrir: () => ipcRenderer.invoke("mini-abrir"),
  miniState: s => ipcRenderer.send("mini-state", s),
  miniCmd: c => ipcRenderer.send("mini-cmd", c),
  onMiniState: cb => ipcRenderer.on("mini-state", (e, s) => cb(s)),
  onMiniCmd: cb => ipcRenderer.on("mini-cmd", (e, c) => cb(c)),
  onMiniOpen: cb => ipcRenderer.on("mini-open", (e, on) => cb(on))
});
