/* CopiMine Rich Experience v7: Clean Static Hand-Pixel Diorama & RAM Advisor */
(function () {
  'use strict';

  const $ = id => document.getElementById(id);

  // Clean zero-overlap flanking groves across 960px dock (center stays wide open for the Play chest!)
  const SEASON_META = {
    newyear: {
      accent: '#ff5c6e',
      trim: 'assets/seasonal/trim-snow.png',
      props: [
        { src: 'assets/seasonal/px-spruce-ny-tall.png', left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-gift-red.png',       left: '90px',  h: 40 },
        { src: 'assets/seasonal/px-spruce-ny-mid.png',  left: '134px', h: 86 },
        { src: 'assets/seasonal/px-gift-gold.png',      left: '200px', h: 38 },

        { src: 'assets/seasonal/px-snowman.png',        right: '240px', h: 78 },
        { src: 'assets/seasonal/px-gift-mint.png',      right: '198px', h: 40 },
        { src: 'assets/seasonal/px-spruce-ny-mid.png',  right: '134px', h: 86 },
        { src: 'assets/seasonal/px-lantern.png',        right: '96px',  h: 44 },
        { src: 'assets/seasonal/px-spruce-ny-tall.png', right: '10px',  h: 108 },
      ],
    },
    winter: {
      accent: '#74c2ff',
      trim: 'assets/seasonal/trim-snow.png',
      props: [
        { src: 'assets/seasonal/px-spruce-tall.png', left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-gift-red.png',    left: '90px',  h: 40 },
        { src: 'assets/seasonal/px-spruce-mid.png',  left: '134px', h: 86 },
        { src: 'assets/seasonal/px-lantern.png',     left: '202px', h: 44 },

        { src: 'assets/seasonal/px-snowman.png',     right: '234px', h: 78 },
        { src: 'assets/seasonal/px-gift-mint.png',   right: '192px', h: 40 },
        { src: 'assets/seasonal/px-spruce-mid.png',  right: '128px', h: 86 },
        { src: 'assets/seasonal/px-spruce-tall.png', right: '10px',  h: 108 },
      ],
    },
    spring: {
      accent: '#82f09c',
      trim: 'assets/seasonal/trim-sakura.png',
      props: [
        { src: 'assets/seasonal/px-sakura-tall.png', left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-petals.png',      left: '112px', h: 24 },
        { src: 'assets/seasonal/px-sakura-mid.png',  left: '148px', h: 86 },
        { src: 'assets/seasonal/px-flower-bush.png', right: '198px', h: 40 },
        { src: 'assets/seasonal/px-sakura-mid.png',  right: '112px', h: 86 },
        { src: 'assets/seasonal/px-sakura-tall.png', right: '10px',  h: 108 },
      ],
    },
    summer: {
      accent: '#8eff38',
      trim: 'assets/px/tex-grass-trim.png',
      props: [
        { src: 'assets/seasonal/px-oak-tall.png',  left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-sunflower.png', left: '98px',  h: 60 },
        { src: 'assets/seasonal/px-oak-mid.png',   left: '138px', h: 86 },
        { src: 'assets/seasonal/px-campfire.png',  right: '214px', h: 50 },
        { src: 'assets/seasonal/px-oak-mid.png',   right: '110px', h: 86 },
        { src: 'assets/seasonal/px-oak-tall.png',  right: '10px',  h: 108 },
      ],
    },
    autumn: {
      accent: '#ff9c38',
      trim: 'assets/seasonal/trim-autumn.png',
      props: [
        { src: 'assets/seasonal/px-autumn-tall.png', left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-leaf-pile.png',   left: '104px', h: 28 },
        { src: 'assets/seasonal/px-autumn-mid.png',  left: '148px', h: 86 },
        { src: 'assets/seasonal/px-mushrooms.png',   right: '204px', h: 44 },
        { src: 'assets/seasonal/px-autumn-mid.png',  right: '112px', h: 86 },
        { src: 'assets/seasonal/px-autumn-tall.png', right: '10px',  h: 108 },
      ],
    },
    valentine: {
      accent: '#ff6e9c',
      trim: 'assets/seasonal/trim-valentine.png',
      props: [
        { src: 'assets/seasonal/px-sakura-tall.png', left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-petals.png',      left: '114px', h: 24 },
        { src: 'assets/seasonal/px-cake.png',        right: '198px', h: 48 },
        { src: 'assets/seasonal/px-flower-bush.png', right: '122px', h: 40 },
        { src: 'assets/seasonal/px-sakura-tall.png', right: '10px',  h: 108 },
      ],
    },
    sakura: {
      accent: '#ff99c8',
      trim: 'assets/seasonal/trim-sakura.png',
      props: [
        { src: 'assets/seasonal/px-sakura-tall.png', left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-petals.png',      left: '112px', h: 24 },
        { src: 'assets/seasonal/px-sakura-mid.png',  left: '152px', h: 86 },
        { src: 'assets/seasonal/px-lantern.png',     right: '204px', h: 44 },
        { src: 'assets/seasonal/px-sakura-mid.png',  right: '114px', h: 86 },
        { src: 'assets/seasonal/px-sakura-tall.png', right: '10px',  h: 108 },
      ],
    },
    april1: {
      accent: '#ffd447',
      trim: 'assets/seasonal/trim-april1.png',
      props: [
        { src: 'assets/seasonal/px-oak-tall.png',  left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-balloons.png',  left: '98px',  h: 72 },
        { src: 'assets/seasonal/px-gift-red.png',  right: '198px', h: 40 },
        { src: 'assets/seasonal/px-balloons.png',  right: '102px', h: 72 },
        { src: 'assets/seasonal/px-oak-tall.png',  right: '10px',  h: 108 },
      ],
    },
    cosmo: {
      accent: '#8cb8ff',
      trim: 'assets/seasonal/trim-cosmo.png',
      props: [
        { src: 'assets/seasonal/px-rocket.png',        left: '26px',  h: 100 },
        { src: 'assets/seasonal/px-telescope.png',     left: '96px',  h: 64 },
        { src: 'assets/seasonal/px-soul-lantern.png',  right: '176px', h: 44 },
        { src: 'assets/seasonal/px-spruce-mid.png',    right: '88px',  h: 84 },
        { src: 'assets/seasonal/px-rocket.png',        right: '18px',  h: 96 },
      ],
    },
    earthday: {
      accent: '#59e883',
      trim: 'assets/seasonal/trim-earth.png',
      props: [
        { src: 'assets/seasonal/px-oak-tall.png',    left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-sakura-mid.png',  left: '98px',  h: 84 },
        { src: 'assets/seasonal/px-sunflower.png',   right: '202px', h: 58 },
        { src: 'assets/seasonal/px-flower-bush.png', right: '116px', h: 40 },
        { src: 'assets/seasonal/px-oak-tall.png',    right: '10px',  h: 108 },
      ],
    },
    solstice: {
      accent: '#ffe666',
      trim: 'assets/seasonal/trim-solstice.png',
      props: [
        { src: 'assets/seasonal/px-oak-tall.png',  left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-sunflower.png', left: '100px', h: 62 },
        { src: 'assets/seasonal/px-campfire.png',  right: '188px', h: 52 },
        { src: 'assets/seasonal/px-sunflower.png', right: '102px', h: 62 },
        { src: 'assets/seasonal/px-oak-tall.png',  right: '10px',  h: 108 },
      ],
    },
    copimine_bday: {
      accent: '#42eb99',
      trim: 'assets/seasonal/trim-mcday.png',
      props: [
        { src: 'assets/seasonal/px-oak-tall.png',  left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-balloons.png',  left: '96px',  h: 72 },
        { src: 'assets/seasonal/px-gift-gold.png', left: '158px', h: 40 },
        { src: 'assets/seasonal/px-cake.png',      right: '192px', h: 48 },
        { src: 'assets/seasonal/px-gift-mint.png', right: '124px', h: 40 },
        { src: 'assets/seasonal/px-oak-tall.png',  right: '10px',  h: 108 },
      ],
    },
    meteors: {
      accent: '#ffe582',
      trim: 'assets/seasonal/trim-meteors.png',
      props: [
        { src: 'assets/seasonal/px-spruce-tall.png',  left: '10px',  h: 104 },
        { src: 'assets/seasonal/px-telescope.png',    left: '92px',  h: 64 },
        { src: 'assets/seasonal/px-campfire.png',     right: '186px', h: 52 },
        { src: 'assets/seasonal/px-soul-lantern.png', right: '112px', h: 44 },
        { src: 'assets/seasonal/px-spruce-tall.png',  right: '10px',  h: 104 },
      ],
    },
    autumn_eq: {
      accent: '#f5b642',
      trim: 'assets/seasonal/trim-autumn.png',
      props: [
        { src: 'assets/seasonal/px-autumn-tall.png', left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-pumpkin-sm.png',  left: '108px', h: 42 },
        { src: 'assets/seasonal/px-campfire.png',    right: '188px', h: 50 },
        { src: 'assets/seasonal/px-mushrooms.png',   right: '116px', h: 42 },
        { src: 'assets/seasonal/px-autumn-tall.png', right: '10px',  h: 108 },
      ],
    },
    halloween: {
      accent: '#ff8826',
      trim: 'assets/seasonal/trim-halloween.png',
      props: [
        { src: 'assets/seasonal/px-dead-tree.png',    left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-pumpkin-big.png',  left: '106px', h: 54 },
        { src: 'assets/seasonal/px-candles.png',      left: '166px', h: 48 },
        { src: 'assets/seasonal/px-gravestone.png',   right: '202px', h: 54 },
        { src: 'assets/seasonal/px-soul-lantern.png', right: '132px', h: 44 },
        { src: 'assets/seasonal/px-dead-tree.png',    right: '10px',  h: 108 },
      ],
    },
    minecraft_day: {
      accent: '#8eff38',
      trim: 'assets/seasonal/trim-mcday.png',
      props: [
        { src: 'assets/seasonal/px-oak-tall.png',  left: '10px',  h: 108 },
        { src: 'assets/seasonal/px-balloons.png',  left: '96px',  h: 72 },
        { src: 'assets/seasonal/px-cake.png',      right: '188px', h: 48 },
        { src: 'assets/seasonal/px-gift-mint.png', right: '116px', h: 40 },
        { src: 'assets/seasonal/px-oak-tall.png',  right: '10px',  h: 108 },
      ],
    },
  };

  const LOGO_MOTTOS = [
    'COPIMINE · 26.4 FABRIC',
    'GRIMAC НА СТРАЖЕ',
    'КЛИКНИ IP ДЛЯ КОПИИ',
    'УДАЧИ В ЭНДЕ!',
  ];
  let mottoIdx = 0;

  function spawnPixelHearts(host) {
    for (let i = 0; i < 3; i++) {
      setTimeout(() => {
        const h = document.createElement('span');
        h.className = 'cm-pet-heart';
        h.style.left = `${22 + i * 16}px`;
        host.appendChild(h);
        setTimeout(() => h.remove(), 950);
      }, i * 100);
    }
  }

  function wireCat(pet) {
    let clicks = 0;
    let resetTimer = 0;
    let stateTimer = 0;
    pet.addEventListener('click', () => {
      if (pet.classList.contains('is-fallen')) return;
      clicks += 1;
      clearTimeout(resetTimer);
      resetTimer = setTimeout(() => {
        clicks = 0;
        pet.classList.remove('is-wobble');
      }, 2800);

      if (clicks >= 5) {
        clicks = 0;
        pet.classList.remove('is-petted', 'is-wobble');
        void pet.offsetWidth;
        pet.classList.add('is-fallen');
        clearTimeout(stateTimer);
        stateTimer = setTimeout(() => pet.classList.remove('is-fallen'), 3000);
      } else if (clicks >= 3) {
        pet.classList.remove('is-petted');
        pet.classList.add('is-wobble');
      } else {
        pet.classList.remove('is-petted');
        void pet.offsetWidth;
        pet.classList.add('is-petted');
        spawnPixelHearts(pet);
        clearTimeout(stateTimer);
        stateTimer = setTimeout(() => pet.classList.remove('is-petted'), 680);
      }
    });
  }

  /* Real Minecraft block textures rendered client-side from the player's own client jar */
  const REAL_BLOCKS = {};
  let realBlocksLoading = false;
  let realBlocksLoadedFor = '';

  const THEME_BLOCK_KEY = {
    newyear: 'snow',
    winter: 'snow',
    spring: 'spring',
    earthday: 'spring',
    summer: 'grass',
    solstice: 'grass',
    copimine_bday: 'grass',
    minecraft_day: 'grass',
    april1: 'grass',
    sakura: 'sakura',
    valentine: 'sakura',
    autumn: 'autumn',
    autumn_eq: 'autumn',
    halloween: 'pumpkin',
    cosmo: 'obsidian',
    meteors: 'obsidian',
  };

  const BLOCK_TITLES = {
    snow: 'Зима · Снежный дёрн',
    spring: 'Весна · Цветущий дёрн',
    grass: 'Лето · Блок дёрна',
    autumn: 'Осень · Подзол',
    sakura: 'Сакура · Цветущий блок',
    pumpkin: 'Хэллоуин · Светильник Джека',
    obsidian: 'Космос · Плачущий обсидиан',
  };

  const FALLBACK_BLOCK_MAP = {
    grass: 'assets/px/mc-block-grass.png',
    spring: 'assets/px/mc-block-grass.png',
    snow: 'assets/px/mc-block-snow.png',
    sakura: 'assets/px/mc-block-sakura.png',
    autumn: 'assets/px/mc-block-autumn.png',
    pumpkin: 'assets/px/mc-block-pumpkin.png',
    obsidian: 'assets/px/mc-block-obsidian.png',
  };

  function calendarSeasonBlockKey(date) {
    let month = 1;
    try {
      const parts = new Intl.DateTimeFormat('en-CA', {
        timeZone: 'Europe/Moscow',
        month: '2-digit',
      }).formatToParts(date || new Date());
      month = Number(parts.find(p => p.type === 'month')?.value || 1);
    } catch {
      month = (date || new Date()).getMonth() + 1;
    }
    if (month === 12 || month === 1 || month === 2) return 'snow';
    if (month >= 3 && month <= 5) return 'spring';
    if (month >= 6 && month <= 8) return 'grass';
    return 'autumn';
  }

  function getActiveBlockKey(themeId) {
    const tid = themeId || $('win')?.getAttribute('data-cm-theme') || 'default';
    if (THEME_BLOCK_KEY[tid]) return THEME_BLOCK_KEY[tid];
    return calendarSeasonBlockKey();
  }

  function getBlockUrl(key) {
    const k = key || calendarSeasonBlockKey();
    return REAL_BLOCKS[k] || FALLBACK_BLOCK_MAP[k] || FALLBACK_BLOCK_MAP.grass;
  }

  function loadImg(src) {
    return new Promise((resolve, reject) => {
      const im = new Image();
      im.onload = () => resolve(im);
      im.onerror = reject;
      im.src = src;
    });
  }

  function readFacePixels(img, tintRgb, overlayImg, overlayTintRgb, tintGain) {
    const w = img.naturalWidth || img.width || 16;
    const h = img.naturalHeight || img.height || 16;
    const c = document.createElement('canvas');
    c.width = w;
    c.height = h;
    const ctx = c.getContext('2d', { willReadFrequently: true });
    ctx.imageSmoothingEnabled = false;
    ctx.drawImage(img, 0, 0, w, h);
    const data = ctx.getImageData(0, 0, w, h).data;
    const gain = tintGain || 1;
    if (tintRgb) {
      const [tr, tg, tb] = tintRgb;
      for (let i = 0; i < data.length; i += 4) {
        data[i] = Math.min(255, (data[i] * tr * gain) / 255);
        data[i + 1] = Math.min(255, (data[i + 1] * tg * gain) / 255);
        data[i + 2] = Math.min(255, (data[i + 2] * tb * gain) / 255);
      }
    }
    if (overlayImg) {
      const oc = document.createElement('canvas');
      oc.width = w;
      oc.height = h;
      const octx = oc.getContext('2d', { willReadFrequently: true });
      octx.imageSmoothingEnabled = false;
      octx.drawImage(overlayImg, 0, 0, w, h);
      const odata = octx.getImageData(0, 0, w, h).data;
      const [otr, otg, otb] = overlayTintRgb || [255, 255, 255];
      for (let i = 0; i < data.length; i += 4) {
        const oa = odata[i + 3] / 255;
        if (oa <= 0) continue;
        const or = Math.min(255, (odata[i] * otr * gain) / 255);
        const og = Math.min(255, (odata[i + 1] * otg * gain) / 255);
        const ob = Math.min(255, (odata[i + 2] * otb * gain) / 255);
        const inv = 1 - oa;
        data[i] = or * oa + data[i] * inv;
        data[i + 1] = og * oa + data[i + 1] * inv;
        data[i + 2] = ob * oa + data[i + 2] * inv;
        data[i + 3] = Math.min(255, odata[i + 3] + data[i + 3] * inv);
      }
    }
    return { w, h, data };
  }

  // Exact Minecraft GUI orthographic cube projection (rotY=45 deg, rotX=30 deg)
  function renderIsoBlock(topFace, leftFace, rightFace, shade) {
    const size = 144;
    const ss = 2;
    const c45 = Math.SQRT1_2;
    const c30 = Math.cos(Math.PI / 6);
    const s30 = 0.5;
    const [lt, ll, lr] = shade || [1.0, 0.80, 0.60];
    const scale = (size * 0.94) / (2 * (0.5 * c30 + c45 * s30));
    const cx = size * 0.5;
    const cy = size * 0.5;
    const invSs = 1 / ss;
    const invN = 1 / (ss * ss);

    const canvas = document.createElement('canvas');
    canvas.width = size;
    canvas.height = size;
    const ctx = canvas.getContext('2d');
    const out = ctx.createImageData(size, size);
    const dst = out.data;

    for (let oy = 0; oy < size; oy++) {
      for (let ox = 0; ox < size; ox++) {
        let ar = 0, ag = 0, ab = 0, aa = 0;
        for (let j = 0; j < ss; j++) {
          for (let i = 0; i < ss; i++) {
            const sx = (ox + (i + 0.5) * invSs - cx) / scale;
            const sy = (cy - (oy + (j + 0.5) * invSs)) / scale;
            const A = sx / c45;
            const B = (0.5 * c30 - sy) / (c45 * s30);
            let face = null;
            let u = 0, v = 0, mul = 1;

            const tdx = 0.5 * (A + B);
            const tdz = 0.5 * (B - A);
            if (tdx >= -0.5 && tdx < 0.5 && tdz >= -0.5 && tdz < 0.5) {
              face = topFace;
              u = tdx + 0.5;
              v = tdz + 0.5;
              mul = lt;
            } else {
              const ldx = A + 0.5;
              if (ldx >= -0.5 && ldx < 0.5) {
                const ldy = (sy + (ldx + 0.5) * c45 * s30) / c30;
                if (ldy >= -0.5 && ldy < 0.5) {
                  face = leftFace;
                  u = ldx + 0.5;
                  v = 0.5 - ldy;
                  mul = ll;
                }
              }
              if (!face) {
                const rdz = 0.5 - A;
                if (rdz >= -0.5 && rdz < 0.5) {
                  const rdy = (sy + (0.5 + rdz) * c45 * s30) / c30;
                  if (rdy >= -0.5 && rdy < 0.5) {
                    face = rightFace;
                    u = 0.5 - rdz;
                    v = 0.5 - rdy;
                    mul = lr;
                  }
                }
              }
            }

            if (face) {
              const tx = Math.min(face.w - 1, Math.max(0, Math.floor(u * face.w)));
              const ty = Math.min(face.h - 1, Math.max(0, Math.floor(v * face.h)));
              const p = (ty * face.w + tx) * 4;
              ar += face.data[p] * mul;
              ag += face.data[p + 1] * mul;
              ab += face.data[p + 2] * mul;
              aa += face.data[p + 3];
            }
          }
        }
        if (aa > 0) {
          const idx = (oy * size + ox) * 4;
          const norm = aa / 255;
          dst[idx] = Math.min(255, Math.round(ar / norm));
          dst[idx + 1] = Math.min(255, Math.round(ag / norm));
          dst[idx + 2] = Math.min(255, Math.round(ab / norm));
          dst[idx + 3] = Math.min(255, Math.round(aa * invN));
        }
      }
    }
    ctx.putImageData(out, 0, 0);
    return canvas.toDataURL('image/png');
  }

  async function refreshMcBlocks(force) {
    const api = window.pywebview?.api;
    if (!api?.get_mc_block_textures || realBlocksLoading) return false;
    const mcVer = window.__CMLauncher?.getState?.()?.manifest?.minecraft || '26.4';
    if (!force && realBlocksLoadedFor === mcVer && REAL_BLOCKS.grass) return true;
    realBlocksLoading = true;
    try {
      const res = await api.get_mc_block_textures(mcVer);
      if (!res || !res.ok || !res.textures) return false;
      const t = res.textures;
      const loadOpt = async (k) => (t[k] ? loadImg(t[k]).catch(() => null) : null);
      const [gTop, gSide, gOv, gSnow, snow, podTop, podSide, petals, pTop, pSide, pJack, cry] = await Promise.all([
        loadOpt('grass_block_top'),
        loadOpt('grass_block_side'),
        loadOpt('grass_block_side_overlay'),
        loadOpt('grass_block_snow'),
        loadOpt('snow'),
        loadOpt('podzol_top'),
        loadOpt('podzol_side'),
        loadOpt('pink_petals'),
        loadOpt('pumpkin_top'),
        loadOpt('pumpkin_side'),
        loadOpt('jack_o_lantern'),
        loadOpt('crying_obsidian'),
      ]);
      if (gTop && gSide) {
        const grassTint = [121, 192, 90];
        const gt = readFacePixels(gTop, grassTint);
        const gs = readFacePixels(gSide, null, gOv, grassTint);
        REAL_BLOCKS.grass = renderIsoBlock(gt, gs, gs);

        const springTint = [138, 224, 94];
        const spt = readFacePixels(gTop, springTint, petals, [255, 255, 255]);
        const sps = readFacePixels(gSide, null, gOv, springTint);
        REAL_BLOCKS.spring = renderIsoBlock(spt, sps, sps);

        const sakuraTint = [255, 178, 214];
        const st = readFacePixels(gTop, sakuraTint, petals, [255, 255, 255], 1.38);
        const ss = readFacePixels(gSide, null, gOv, sakuraTint, 1.38);
        REAL_BLOCKS.sakura = renderIsoBlock(st, ss, ss);

        if (!podTop || !podSide) {
          const autumnTint = [245, 148, 44];
          const at = readFacePixels(gTop, autumnTint, null, null, 1.38);
          const as = readFacePixels(gSide, null, gOv, autumnTint, 1.38);
          REAL_BLOCKS.autumn = renderIsoBlock(at, as, as);
        }
      }
      if (podTop && podSide) {
        const pt = readFacePixels(podTop);
        const ps = readFacePixels(podSide);
        REAL_BLOCKS.autumn = renderIsoBlock(pt, ps, ps);
      }
      if (snow && gSnow) {
        const snT = readFacePixels(snow);
        const snS = readFacePixels(gSnow);
        REAL_BLOCKS.snow = renderIsoBlock(snT, snS, snS);
      }
      if (pTop && pSide && pJack) {
        REAL_BLOCKS.pumpkin = renderIsoBlock(
          readFacePixels(pTop),
          readFacePixels(pJack),
          readFacePixels(pSide),
        );
      }
      if (cry) {
        const cf = readFacePixels(cry);
        REAL_BLOCKS.obsidian = renderIsoBlock(cf, cf, cf, [1.0, 0.86, 0.72]);
      }
      realBlocksLoadedFor = res.mcVersion || mcVer;
      const win = $('win');
      applySeasonDiorama(win?.getAttribute('data-cm-theme') || 'default');
      // Refresh any already-mounted library cards that fell back to the static grass icon
      const curFallback = getBlockUrl(getActiveBlockKey());
      if (curFallback && curFallback.startsWith('data:image/')) {
        document.querySelectorAll('img.lib-icon[src$="mc-block-grass.png"]').forEach((el) => {
          el.src = curFallback;
        });
      }
      return Boolean(REAL_BLOCKS.grass);
    } catch {
      return false;
    } finally {
      realBlocksLoading = false;
    }
  }

  function applySeasonDiorama(themeId) {
    const meta = SEASON_META[themeId] || (themeId === 'default' ? null : SEASON_META.summer);
    const win = $('win');
    if (win) win.style.setProperty('--cm-season-accent', meta ? meta.accent : '#55e044');

    const trim = $('grass-trim');
    if (trim) {
      trim.style.backgroundImage = `url('${meta ? meta.trim : 'assets/px/tex-grass-trim.png'}')`;
    }

    const blk = $('ver-block-img');
    if (blk) {
      const blkKey = getActiveBlockKey(themeId);
      blk.src = getBlockUrl(blkKey);
      blk.title = BLOCK_TITLES[blkKey] || 'CopiMine · 26.4';
    }

    const dio = $('cm-dock-diorama');
    if (!dio) return;
    dio.innerHTML = '';
    if (!meta) return;

    for (const pr of (meta.props || [])) {
      const img = document.createElement('img');
      img.className = 'cm-prop';
      img.src = pr.src;
      img.alt = '';
      if (pr.right) img.style.right = pr.right;
      if (pr.left) img.style.left = pr.left;
      if (pr.h) {
        img.style.height = `${pr.h}px`;
        img.style.width = 'auto';
      } else if (pr.w) {
        img.style.width = `${pr.w}px`;
      }
      dio.appendChild(img);
    }
  }

  function updateRamAdvisor() {
    const ram = $('ram');
    const hint = $('ram-hint');
    if (!ram || !hint) return;
    const val = Number(ram.value || 6);
    const total = Number(window.__CMLauncher?.getState?.()?.settings?.totalRamGb || 16);
    hint.classList.remove('ram-hint-ok', 'ram-hint-warn');
    if (val < 4) {
      hint.textContent = `Мало для шейдеров (рекомендуем 4–8 ГБ)`;
      hint.classList.add('ram-hint-warn');
    } else if (val > total * 0.72) {
      hint.textContent = `Многовато — оставьте запас для Windows (всего ${total} ГБ)`;
      hint.classList.add('ram-hint-warn');
    } else {
      hint.textContent = `Оптимально · на компьютере ${total} ГБ`;
      hint.classList.add('ram-hint-ok');
    }
  }

  function applyPerfToggles() {
    const s = window.__CMLauncher?.getState?.()?.settings || {};
    document.body.classList.toggle('cm-low-motion', Boolean(s.lowMotion));
    document.body.classList.toggle('cm-no-pets', s.showPets === false);
    if ($('set-low-motion')) $('set-low-motion').checked = Boolean(s.lowMotion);
    if ($('set-show-pets')) $('set-show-pets').checked = s.showPets !== false;
    if ($('set-send-crashes')) $('set-send-crashes').checked = Boolean(s.sendCrashReports);
    if ($('set-launcher-presence')) $('set-launcher-presence').checked = s.sendLauncherPresence !== false;
  }

  function wire() {
    const win = $('win');
    if (win) {
      const obs = new MutationObserver(() => {
        applySeasonDiorama(win.getAttribute('data-cm-theme') || 'newyear');
      });
      obs.observe(win, { attributes: true, attributeFilter: ['data-cm-theme'] });
      applySeasonDiorama(win.getAttribute('data-cm-theme') || 'newyear');
    }

    const logo = document.querySelector('.hero-center img.logo');
    if (logo) {
      logo.addEventListener('click', () => {
        logo.classList.remove('is-boop');
        void logo.offsetWidth;
        logo.classList.add('is-boop');
      });
    }

    const plaque = $('status-plaque');
    if (plaque) {
      plaque.title = 'Скопировать адрес сервера';
      plaque.addEventListener('click', async () => {
        const ip = ($('server-address')?.textContent || 'copimine.ru').trim();
        try { await window.pywebview?.api?.copy_text(ip); } catch {}
        plaque.classList.add('is-copied');
        const ipEl = $('server-address');
        if (ipEl) {
          const prev = ipEl.textContent;
          ipEl.textContent = 'Скопировано';
          setTimeout(() => {
            ipEl.textContent = prev;
            plaque.classList.remove('is-copied');
          }, 1200);
        }
      });
    }

    $('ram')?.addEventListener('input', updateRamAdvisor);
    $('btn-settings')?.addEventListener('click', () => {
      setTimeout(() => {
        updateRamAdvisor();
        applyPerfToggles();
      }, 40);
    });

    setTimeout(() => {
      updateRamAdvisor();
      applyPerfToggles();
      refreshMcBlocks(false);
    }, 320);
    setTimeout(() => {
      if (!REAL_BLOCKS.grass) refreshMcBlocks(false);
    }, 2800);
  }

  window.__CMRich = { applySeasonDiorama, updateRamAdvisor, refreshMcBlocks, getBlockUrl, calendarSeasonBlockKey, getActiveBlockKey };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', wire, { once: true });
  else wire();
})();
