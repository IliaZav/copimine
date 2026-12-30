(function () {
  'use strict';
  const params = new URLSearchParams(window.location.search || '');
  const port = String(params.get('port') || '').trim();
  const state = String(params.get('state') || '').trim();
  const cc = String(params.get('cc') || '').trim();
  let target = '/#launcher-link';
  if (/^\d{4,5}$/.test(port) && Number(port) >= 1024 && Number(port) <= 65535
      && /^[A-Za-z0-9_-]{12,128}$/.test(state) && /^[A-Za-z0-9_-]{43,128}$/.test(cc)) {
    const out = new URLSearchParams({ port, state, cc });
    const device = String(params.get('device') || '').trim().slice(0, 64);
    const os = String(params.get('os') || '').trim().slice(0, 40);
    const mode = String(params.get('mode') || '').trim().toLowerCase();
    const activation=String(params.get("activation")||"");
    if(/^[0-9a-f]{32}$/.test(activation))out.set("activation",activation);
    if (device) out.set('device', device);
    if (os) out.set('os', os);
    if (mode === 'login' || mode === 'register') out.set('mode', mode);
    target = '/#launcher-link?' + out.toString();
  } else {
    const rawCode = String(params.get('code') || '').trim().toUpperCase();
    if (/^[A-Z2-9-]{4,12}$/.test(rawCode)) target = '/#launcher-link?code=' + encodeURIComponent(rawCode);
  }
  const link = document.querySelector('a[href^="/#launcher-link"]');
  if (link) link.setAttribute('href', target);
  window.location.replace(target);
})();
