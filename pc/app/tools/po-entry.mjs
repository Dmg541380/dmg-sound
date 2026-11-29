import { BotGuardClient, getChallenge } from 'bgutils-js/botguard';
import { buildURL, getHeaders } from 'bgutils-js/utils';
import { WebPoMinter } from 'bgutils-js/webpo';

const REQUEST_KEY = 'O43z0dpjhgX20SCx4KAo';
let minter = null, until = 0, busy = null;

async function challenge() {
  const f = window.fetch.bind(window);
  try { return await getChallenge({ fetchFunction: f, requestKey: REQUEST_KEY, useYouTubeAPI: true }); }
  catch (e) { return await getChallenge({ fetchFunction: f, requestKey: REQUEST_KEY }); }
}

async function init() {
  const ch = await challenge();
  const js = ch.interpreterJavascript && ch.interpreterJavascript.privateDoNotAccessOrElseSafeScriptWrappedValue;
  if (!js) throw new Error('BotGuard: sin intérprete');
  new Function(js)();
  const bg = await BotGuardClient.create({ program: ch.program, globalName: ch.globalName, globalObject: window });
  const out = [];
  const resp = await bg.snapshot({ webPoSignalOutput: out });
  const r = await fetch(buildURL('GenerateIT', true), {
    method: 'POST', headers: getHeaders(), body: JSON.stringify([REQUEST_KEY, resp])
  });
  if (!r.ok) throw new Error('GenerateIT HTTP ' + r.status);
  const [integrityToken, estimatedTtlSecs, mintRefreshThreshold, websafeFallbackToken] = await r.json();
  if (!integrityToken) throw new Error('GenerateIT sin token');
  minter = await WebPoMinter.create({ integrityToken, estimatedTtlSecs, mintRefreshThreshold, websafeFallbackToken }, out);
  until = Date.now() + Math.max(600, (estimatedTtlSecs || 3600) - 300) * 1000;
}

window.__dmgPo = async (id) => {
  if (!minter || Date.now() > until) {
    if (!busy) busy = init().finally(() => { busy = null; });
    await busy;
  }
  return await minter.mintAsWebsafeString(String(id));
};
