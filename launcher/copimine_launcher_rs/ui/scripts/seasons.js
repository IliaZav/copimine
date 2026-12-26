/* CopiMine Launcher — 4 Seasons + 12 Neutral Events Engine & 16 Unique Play Animations */
(function () {
  'use strict';

  const SEASON_IDS = [
    'winter', 'spring', 'summer', 'autumn',
    'newyear', 'valentine', 'sakura', 'april1',
    'cosmo', 'earthday', 'solstice', 'copimine_bday',
    'meteors', 'autumn_eq', 'halloween', 'minecraft_day',
  ];

  const SCHEDULE_ORDER = [
    'newyear', 'valentine', 'sakura', 'april1',
    'cosmo', 'earthday', 'solstice', 'copimine_bday',
    'meteors', 'autumn_eq', 'halloween', 'minecraft_day',
  ];

  const THEMES = {
    winter:        { id: 'winter',        label: 'Зима',                    kind: 'season', ambient: 'snow',    colors: ['#eef8ff', '#a8dbff', '#62b6ff'] },
    spring:        { id: 'spring',        label: 'Весна',                   kind: 'season', ambient: 'petal',   colors: ['#ffd1e6', '#8af2a3', '#fff5b8'] },
    summer:        { id: 'summer',        label: 'Лето',                    kind: 'season', ambient: 'firefly', colors: ['#fff18c', '#74f26b', '#b8ffcf'] },
    autumn:        { id: 'autumn',        label: 'Осень',                   kind: 'season', ambient: 'leaf',    colors: ['#ff9c38', '#e65824', '#ffd366'] },
    newyear:       { id: 'newyear',       label: 'Новый год',               kind: 'event',  ambient: 'snow',    colors: ['#ffffff', '#dcf0ff', '#ffe88a'] },
    valentine:     { id: 'valentine',     label: 'День любви и дружбы',     kind: 'event',  ambient: 'heart',   colors: ['#ff6e9c', '#ffb8d0', '#ffffff'] },
    sakura:        { id: 'sakura',        label: 'Фестиваль сакуры',        kind: 'event',  ambient: 'petal',   colors: ['#ffb8d6', '#ff85ba', '#fff2f7'] },
    april1:        { id: 'april1',        label: 'День смеха (1 апреля)',   kind: 'event',  ambient: 'confetti',colors: ['#ff5e7e', '#ffd447', '#5ce67a', '#52b8ff', '#c26eff'] },
    cosmo:         { id: 'cosmo',         label: 'День космоса',            kind: 'event',  ambient: 'star',    colors: ['#9cd5ff', '#d6b8ff', '#ffffff'] },
    earthday:      { id: 'earthday',      label: 'День Земли',              kind: 'event',  ambient: 'leaf',    colors: ['#69e88f', '#5cd6ff', '#d8ffdf'] },
    solstice:      { id: 'solstice',      label: 'Летнее солнцестояние',    kind: 'event',  ambient: 'firefly', colors: ['#ffe666', '#ffb429', '#fffad1'] },
    copimine_bday: { id: 'copimine_bday', label: 'День CopiMine',           kind: 'event',  ambient: 'spark',   colors: ['#42eb99', '#ffe86b', '#7ef7ff'] },
    meteors:       { id: 'meteors',       label: 'Звездопад Персеиды',      kind: 'event',  ambient: 'meteor',  colors: ['#8cb8ff', '#ffe582', '#ffffff'] },
    autumn_eq:     { id: 'autumn_eq',     label: 'Осеннее равноденствие',   kind: 'event',  ambient: 'leaf',    colors: ['#f5b642', '#d46b24', '#ffe7a3'] },
    halloween:     { id: 'halloween',     label: 'Хэллоуин',                kind: 'event',  ambient: 'ember',   colors: ['#ff8826', '#b85cff', '#ffd470'] },
    minecraft_day: { id: 'minecraft_day', label: 'День рождения Minecraft', kind: 'event',  ambient: 'xp',      colors: ['#8eff38', '#42d42a', '#ffe85c'] },
  };

  /* Crisp 12x12 pixel SVG badges for Play button corner */
  const BADGES = {
    winter: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M5 0h2v12H5zM0 5h12v2H0zM2 2h2v2H2zM8 2h2v2H8zM2 8h2v2H2zM8 8h2v2H8z" fill="#e6f6ff"/><path d="M5 5h2v2H5z" fill="#70c4ff"/></svg>',
    spring: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M4 1h4v2H4zM1 4h2v4H1zM9 4h2v4H9zM4 9h4v2H4zM3 3h6v6H3z" fill="#ffb8d9"/><path d="M5 5h2v2H5z" fill="#ffe86b"/></svg>',
    summer: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M5 0h2v2H5zM5 10h2v2H5zM0 5h2v2H0zM10 5h2v2h-2zM2 2h2v2H2zM8 2h2v2H8zM2 8h2v2H2zM8 8h2v2H8z" fill="#ffe866"/><path d="M3 3h6v6H3z" fill="#ffd02b"/><path d="M4 4h4v2H4z" fill="#fff7b8"/></svg>',
    autumn: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M5 1h2v2H5zM3 3h6v2H3zM1 5h10v2H1zM3 7h6v2H3zM5 9h2v3H5z" fill="#f58a27"/><path d="M4 4h4v3H4z" fill="#ffd15c"/></svg>',
    newyear: '<svg viewBox="0 0 12 12" width="24" height="22" shape-rendering="crispEdges"><path d="M3 2h5v2H3zM2 4h7v4H2z" fill="#e02b3b"/><path d="M8 1h3v3H8zM1 8h10v3H1z" fill="#ffffff"/></svg>',
    valentine: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M2 2h3v1h2V2h3v1h1v3h-1v2H8v2H7v1H5v-1H4V8H2V6H1V3h1z" fill="#ff4f8b"/><path d="M3 3h2v2H3z" fill="#ffc4d9"/></svg>',
    sakura: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M4 1h4v3H4zM1 4h3v4H1zM8 4h3v4H8zM4 8h4v3H4z" fill="#ff9ec9"/><path d="M4 4h4v4H4z" fill="#ffd9ea"/><path d="M5 5h2v2H5z" fill="#ffdf66"/></svg>',
    april1: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M5 1h2v3H5zM1 5h3v2H1zM8 5h3v2H8zM5 8h2v3H5z" fill="#ffd447"/><path d="M3 3h2v2H3z" fill="#ff5e7e"/><path d="M7 3h2v2H7z" fill="#52b8ff"/><path d="M3 7h2v2H3z" fill="#63e66e"/><path d="M7 7h2v2H7z" fill="#c26eff"/></svg>',
    cosmo: '<svg viewBox="0 0 14 12" width="26" height="22" shape-rendering="crispEdges"><path d="M4 2h6v8H4zM3 4h8v4H3z" fill="#4f82eb"/><path d="M0 7h14v2H0zM1 6h2v1H1zM11 8h2v1h-2z" fill="#a8dcff"/><path d="M5 4h2v2H5z" fill="#d8eeff"/></svg>',
    earthday: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M3 1h6v1h2v2h1v4h-1v2H9v1H3v-1H1V8H0V4h1V2h2z" fill="#3299e6"/><path d="M3 2h3v3H3zM7 4h3v4H7zM2 7h3v2H2z" fill="#59db6b"/></svg>',
    solstice: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M5 0h2v3H5zM5 9h2v3H5zM0 5h3v2H0zM9 5h3v2H9zM2 2h2v2H2zM8 2h2v2H8zM2 8h2v2H2zM8 8h2v2H8z" fill="#fff399"/><path d="M3 3h6v6H3z" fill="#ffbe26"/></svg>',
    copimine_bday: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M1 3h2v3H1zM5 1h2v5H5zM9 3h2v3H9zM1 6h10v4H1z" fill="#ffd947"/><path d="M3 7h2v2H3zM7 7h2v2H7z" fill="#42eb99"/></svg>',
    meteors: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M8 1h3v3H8zM6 3h2v2H6zM4 5h2v2H4zM2 7h2v2H2zM0 9h2v2H0z" fill="#ffe582"/><path d="M8 1h2v2H8z" fill="#ffffff"/></svg>',
    autumn_eq: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M5 1h2v10H5zM2 4h3v3H2z" fill="#ffd15c"/><path d="M7 4h3v3H7z" fill="#d95b1e"/></svg>',
    halloween: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M5 1h2v2H5z" fill="#52943b"/><path d="M2 3h8v7H2zM1 4h10v5H1z" fill="#ff7b1c"/><path d="M3 5h2v2H3zM7 5h2v2H7zM4 8h4v1H4z" fill="#260c1f"/></svg>',
    minecraft_day: '<svg viewBox="0 0 12 12" width="22" height="22" shape-rendering="crispEdges"><path d="M1 1h10v4H1z" fill="#6ee33d"/><path d="M1 5h10v6H1z" fill="#7a5130"/><path d="M3 4h2v2H3zM7 4h2v1H7z" fill="#48a825"/><path d="M3 7h2v2H3zM8 8h2v2H8z" fill="#593a20"/></svg>',
  };

  /* 16 UNIQUE PLAY CLICK PIXEL-BURST PATTERNS */
  const BURST_PATTERNS = {
    winter: {
      shape: 'crystal',
      count: 26,
      spread: 'radial',
      speed: [1.6, 4.2],
      gravity: 0.06,
      size: [4, 7],
      life: 44,
      colors: ['#ffffff', '#c7ebff', '#74c2ff'],
    },
    spring: {
      shape: 'petal',
      count: 24,
      spread: 'ring',
      speed: [2.0, 3.8],
      gravity: 0.04,
      size: [5, 7],
      life: 48,
      colors: ['#ffb8d9', '#7ef29d', '#fff0a6'],
    },
    summer: {
      shape: 'firefly',
      count: 22,
      spread: 'scatter',
      speed: [1.2, 3.2],
      gravity: -0.05,
      size: [4, 6],
      life: 52,
      colors: ['#fff282', '#9aff70', '#ffffff'],
    },
    autumn: {
      shape: 'maple',
      count: 26,
      spread: 'cascade',
      speed: [1.8, 4.0],
      gravity: 0.09,
      size: [5, 8],
      life: 50,
      colors: ['#ff9c38', '#d94d1a', '#ffd35c'],
    },
    newyear: {
      shape: 'spark',
      count: 34,
      spread: 'fountain',
      speed: [2.6, 5.6],
      gravity: 0.11,
      size: [4, 6],
      life: 46,
      colors: ['#ffe870', '#ff5263', '#ffffff', '#75e8ff'],
    },
    valentine: {
      shape: 'heart',
      count: 20,
      spread: 'rise',
      speed: [1.4, 3.4],
      gravity: -0.06,
      size: [6, 8],
      life: 54,
      colors: ['#ff5c93', '#ffb3cc', '#ffffff'],
    },
    sakura: {
      shape: 'petal',
      count: 28,
      spread: 'swirl',
      speed: [1.8, 4.0],
      gravity: 0.04,
      size: [5, 7],
      life: 52,
      colors: ['#ffc4df', '#ff82b8', '#fff5fa'],
    },
    april1: {
      shape: 'confetti',
      count: 36,
      spread: 'cannon',
      speed: [2.4, 5.8],
      gravity: 0.10,
      size: [4, 7],
      life: 48,
      colors: ['#ff5e7e', '#ffd447', '#63e66e', '#52b8ff', '#c26eff'],
    },
    cosmo: {
      shape: 'star',
      count: 28,
      spread: 'warp',
      speed: [2.8, 5.4],
      gravity: 0.0,
      size: [4, 7],
      life: 42,
      colors: ['#9cd5ff', '#d6b8ff', '#ffffff'],
    },
    earthday: {
      shape: 'sprout',
      count: 24,
      spread: 'bloom',
      speed: [1.8, 3.9],
      gravity: 0.05,
      size: [5, 7],
      life: 48,
      colors: ['#59e883', '#4dc9ff', '#d1ffe0'],
    },
    solstice: {
      shape: 'ray',
      count: 24,
      spread: 'rays',
      speed: [2.4, 4.8],
      gravity: 0.0,
      size: [5, 8],
      life: 40,
      colors: ['#ffeb70', '#ffad1f', '#ffffff'],
    },
    copimine_bday: {
      shape: 'emerald',
      count: 32,
      spread: 'crown',
      speed: [2.4, 5.2],
      gravity: 0.08,
      size: [5, 8],
      life: 50,
      colors: ['#42eb99', '#ffe86b', '#6ef7ff'],
    },
    meteors: {
      shape: 'meteor',
      count: 18,
      spread: 'streak',
      speed: [3.8, 6.6],
      gravity: 0.03,
      size: [4, 7],
      life: 36,
      colors: ['#8cb8ff', '#ffe582', '#ffffff'],
    },
    autumn_eq: {
      shape: 'dual_leaf',
      count: 24,
      spread: 'dual_spiral',
      speed: [1.8, 3.8],
      gravity: 0.06,
      size: [5, 7],
      life: 50,
      colors: ['#f5b642', '#d46b24', '#ffe7a3'],
    },
    halloween: {
      shape: 'bat',
      count: 22,
      spread: 'spooky',
      speed: [1.8, 4.2],
      gravity: -0.04,
      size: [6, 8],
      life: 50,
      colors: ['#ff8826', '#b85cff', '#ffd470'],
    },
    minecraft_day: {
      shape: 'xp_orb',
      count: 30,
      spread: 'fountain',
      speed: [2.2, 4.8],
      gravity: 0.10,
      size: [4, 7],
      life: 46,
      colors: ['#8eff38', '#42d42a', '#ffe85c'],
    },
    default: {
      shape: 'square',
      count: 16,
      spread: 'fountain',
      speed: [1.8, 3.8],
      gravity: 0.09,
      size: [4, 6],
      life: 36,
      colors: ['#8eff38', '#53c828', '#ffffff'],
    },
  };

  let currentStyling = { holidayEnabled: true, seasonMode: 'auto', holidaySchedules: null };
  let currentOverride = 'auto';
  let activeThemeId = 'default';
  let particles = [];
  let rafId = 0;
  let lastBurst = null;
  let clickResetTimer = 0;

  function moscowMonthDay(date) {
    try {
      const parts = new Intl.DateTimeFormat('en-CA', {
        timeZone: 'Europe/Moscow',
        month: '2-digit',
        day: '2-digit',
      }).formatToParts(date || new Date());
      return [
        Number(parts.find(p => p.type === 'month')?.value || 1),
        Number(parts.find(p => p.type === 'day')?.value || 1),
      ];
    } catch {
      const dt = date || new Date();
      return [dt.getMonth() + 1, dt.getDate()];
    }
  }

  function autoThemeId(date) {
    const [m, d] = moscowMonthDay(date);
    const md = m * 100 + d;
    if (md >= 1220 || md <= 114) return 'newyear';
    if (md >= 212 && md <= 216) return 'valentine';
    if (md >= 320 && md <= 403) return md >= 401 && md <= 402 ? 'april1' : 'sakura';
    if (md >= 411 && md <= 413) return 'cosmo';
    if (md >= 421 && md <= 424) return 'earthday';
    if (md >= 620 && md <= 623) return 'solstice';
    if (md >= 811 && md <= 814) return 'meteors';
    if (md >= 921 && md <= 925) return 'autumn_eq';
    if (md >= 1025 && md <= 1102) return 'halloween';
    if (md >= 1117 && md <= 1119) return 'minecraft_day';
    if (m === 12 || m === 1 || m === 2) return 'winter';
    if (m >= 3 && m <= 5) return 'spring';
    if (m >= 6 && m <= 8) return 'summer';
    return 'autumn';
  }

  function resolveServerThemeId(styling, date) {
    const c = styling || {};
    if (c.holidayEnabled === false || c.seasonMode === 'off') return 'default';
    const mode = c.seasonMode || 'auto';
    if (mode !== 'auto' && THEMES[mode]) return mode;

    if (c.holidaySchedules && typeof c.holidaySchedules === 'object') {
      const [m, d] = moscowMonthDay(date);
      const md = m * 100 + d;
      const inW = (a, b) => {
        const rx = /^(\d{2})-(\d{2})$/;
        const ma = rx.exec(String(a || ''));
        const mb = rx.exec(String(b || ''));
        if (!ma || !mb) return false;
        const s0 = Number(ma[1]) * 100 + Number(ma[2]);
        const s1 = Number(mb[1]) * 100 + Number(mb[2]);
        return s0 <= s1 ? (md >= s0 && md <= s1) : (md >= s0 || md <= s1);
      };
      for (const k of SCHEDULE_ORDER) {
        const w = c.holidaySchedules[k];
        if (w && w.enabled && inW(w.start, w.end) && THEMES[k]) return k;
      }
      if (m === 12 || m === 1 || m === 2) return 'winter';
      if (m >= 3 && m <= 5) return 'spring';
      if (m >= 6 && m <= 8) return 'summer';
      return 'autumn';
    }
    return autoThemeId(date);
  }

  function resolveActiveThemeId(styling, overrideMode, date) {
    if (overrideMode === 'off' || overrideMode === 'default') return 'default';
    if (overrideMode && overrideMode !== 'auto' && THEMES[overrideMode]) return overrideMode;
    return resolveServerThemeId(styling, date);
  }

  function syncAmbientParticles(themeId) {
    const host = document.getElementById('cm-season-particles');
    if (!host) return;
    host.innerHTML = '';
    const theme = THEMES[themeId];
    if (!theme) return;
    const isSnow = theme.ambient === 'snow';
    const isPetal = theme.ambient === 'petal';
    const isLeaf = theme.ambient === 'leaf';
    const isFirefly = theme.ambient === 'firefly';
    const count = isSnow ? 54 : (isPetal || isLeaf ? 34 : (isFirefly ? 28 : 22));
    const frag = document.createDocumentFragment();
    for (let i = 0; i < count; i++) {
      const el = document.createElement('i');
      let cls = 'cm-sp';
      if (isSnow) {
        const layer = i % 3;
        cls += layer === 0 ? ' is-snow-far' : layer === 1 ? ' is-snow-mid' : ' is-snow-near';
        const dur = layer === 0 ? (15.5 + (i % 6) * 1.4) : layer === 1 ? (10.5 + (i % 5) * 1.1) : (6.8 + (i % 4) * 0.9);
        const sz = layer === 0 ? 2 : layer === 1 ? 3 : 4;
        const op = layer === 0 ? 0.44 : layer === 1 ? 0.78 : 0.92;
        el.className = cls;
        el.style.setProperty('--x', `${((i * 19.3 + 4) % 96).toFixed(1)}%`);
        el.style.setProperty('--sz', `${sz}px`);
        el.style.setProperty('--dur', `${dur.toFixed(1)}s`);
        el.style.setProperty('--del', `${(-(i * 0.92)).toFixed(2)}s`);
        el.style.setProperty('--dx', `${(i % 2 === 0 ? 1 : -1) * (18 + (i % 5) * 10)}px`);
        el.style.setProperty('--op', `${op}`);
        el.style.background = themeId === 'newyear' && i % 9 === 0 ? '#ffe88a' : (layer === 2 ? '#ffffff' : theme.colors[i % theme.colors.length]);
      } else if (isPetal) {
        const layer = i % 2;
        cls += layer === 0 ? ' is-petal-far' : ' is-petal-near';
        el.className = cls;
        el.style.setProperty('--x', `${((i * 15.1 + 3) % 95).toFixed(1)}%`);
        el.style.setProperty('--sz', `${layer === 0 ? 4 : 6}px`);
        el.style.setProperty('--dur', `${(layer === 0 ? 13.0 + (i % 5) * 1.3 : 8.5 + (i % 4) * 1.0).toFixed(1)}s`);
        el.style.setProperty('--del', `${(-(i * 0.78)).toFixed(2)}s`);
        el.style.setProperty('--dx', `${(i % 2 === 0 ? 1 : -1) * (26 + (i % 4) * 12)}px`);
        el.style.setProperty('--op', `${layer === 0 ? 0.68 : 0.9}`);
        el.style.background = theme.colors[i % theme.colors.length];
      } else if (isLeaf) {
        const layer = i % 2;
        cls += layer === 0 ? ' is-leaf-far' : ' is-leaf-near';
        el.className = cls;
        el.style.setProperty('--x', `${((i * 14.3 + 2) % 95).toFixed(1)}%`);
        el.style.setProperty('--sz', `${layer === 0 ? 5 : 7}px`);
        el.style.setProperty('--dur', `${(layer === 0 ? 12.2 + (i % 5) * 1.3 : 7.8 + (i % 4) * 0.9).toFixed(1)}s`);
        el.style.setProperty('--del', `${(-(i * 0.74)).toFixed(2)}s`);
        el.style.setProperty('--dx', `${(i % 2 === 0 ? 1 : -1) * (30 + (i % 4) * 12)}px`);
        el.style.setProperty('--op', `${layer === 0 ? 0.76 : 0.95}`);
        el.style.background = theme.colors[i % theme.colors.length];
      } else if (isFirefly) {
        cls += ' is-firefly';
        el.className = cls;
        el.style.setProperty('--x', `${((i * 17.7 + 4) % 92).toFixed(1)}%`);
        el.style.setProperty('--y', `${((i * 23.1 + 10) % 78).toFixed(1)}%`);
        el.style.setProperty('--sz', `${i % 3 === 0 ? 4 : 3}px`);
        el.style.setProperty('--dur', `${(5.2 + (i % 5) * 1.2).toFixed(1)}s`);
        el.style.setProperty('--del', `${(-(i * 0.7)).toFixed(2)}s`);
        el.style.setProperty('--dx', `${(i % 2 === 0 ? 1 : -1) * (18 + (i % 4) * 8)}px`);
        el.style.setProperty('--op', `${(0.6 + (i % 3) * 0.14).toFixed(2)}`);
        el.style.background = theme.colors[i % theme.colors.length];
      } else {
        if (theme.ambient === 'ember' || theme.ambient === 'heart' || theme.ambient === 'xp' || theme.ambient === 'spark') {
          cls += ' is-rise';
        } else if (theme.ambient === 'meteor') {
          cls += i % 3 === 0 ? ' is-diag' : ' is-twinkle';
        } else if (theme.ambient === 'star') {
          cls += ' is-twinkle';
        } else if (theme.ambient === 'confetti') {
          cls += ' is-confetti';
        }
        el.className = cls;
        el.style.setProperty('--x', `${((i * 13.7 + 3) % 94).toFixed(1)}%`);
        el.style.setProperty('--y', `${((i * 17.1 + 8) % 82).toFixed(1)}%`);
        el.style.setProperty('--sz', `${i % 4 === 0 ? 5 : i % 2 === 0 ? 4 : 3}px`);
        el.style.setProperty('--dur', `${(7.2 + (i % 6) * 1.4).toFixed(1)}s`);
        el.style.setProperty('--del', `${(-(i * 0.85)).toFixed(2)}s`);
        el.style.setProperty('--dx', `${(i % 2 === 0 ? 1 : -1) * (16 + (i % 4) * 8)}px`);
        el.style.setProperty('--op', `${(0.42 + (i % 4) * 0.14).toFixed(2)}`);
        el.style.background = theme.colors[i % theme.colors.length];
      }
      frag.appendChild(el);
    }
    host.appendChild(frag);
  }

  function applyTheme(styling, overrideMode) {
    if (styling && typeof styling === 'object') currentStyling = { ...currentStyling, ...styling };
    if (overrideMode !== undefined) currentOverride = overrideMode || 'auto';

    activeThemeId = resolveActiveThemeId(currentStyling, currentOverride);
    const win = document.getElementById('win');
    const playBtn = document.getElementById('play-btn');
    const badge = document.getElementById('play-season-badge');

    if (win) win.setAttribute('data-cm-theme', activeThemeId);
    if (playBtn) playBtn.setAttribute('data-cm-theme', activeThemeId);
    if (activeThemeId !== 'default') {
      document.documentElement.setAttribute('data-cm-season', activeThemeId);
    } else {
      document.documentElement.removeAttribute('data-cm-season');
    }

    if (badge) {
      badge.innerHTML = BADGES[activeThemeId] || '';
      badge.setAttribute('data-badge', activeThemeId);
    }

    syncAmbientParticles(activeThemeId);
    return activeThemeId;
  }

  function spawnParticles(themeId) {
    const canvas = document.getElementById('cm-burst-canvas');
    const playBtn = document.getElementById('play-btn');
    const win = document.getElementById('win');
    if (!canvas || !playBtn || !win) return null;

    const btnRect = playBtn.getBoundingClientRect();
    const winRect = win.getBoundingClientRect();
    const cx = btnRect.width ? (btnRect.left - winRect.left + btnRect.width / 2) : 480;
    const cy = btnRect.height ? (btnRect.top - winRect.top + btnRect.height / 2) : 508;

    const cfg = BURST_PATTERNS[themeId] || BURST_PATTERNS.default;
    const spawned = [];

    for (let i = 0; i < cfg.count; i++) {
      const frac = i / Math.max(1, cfg.count);
      let angle = frac * Math.PI * 2;
      if (cfg.spread === 'fountain' || cfg.spread === 'crown' || cfg.spread === 'cannon') {
        angle = -Math.PI + (0.15 + 0.7 * frac) * Math.PI;
      } else if (cfg.spread === 'rise') {
        angle = -Math.PI / 2 + (frac - 0.5) * 1.3;
      } else if (cfg.spread === 'streak') {
        angle = -Math.PI * 0.8 + (frac - 0.5) * 0.5;
      } else if (cfg.spread === 'cascade') {
        angle = -Math.PI * 0.75 + frac * Math.PI * 0.5;
      } else if (cfg.spread === 'dual_spiral') {
        angle = (i % 2 === 0 ? 0 : Math.PI) + frac * Math.PI;
      } else {
        angle += ((i % 3) - 1) * 0.14;
      }

      const spd = cfg.speed[0] + ((i * 37) % 100) / 100 * (cfg.speed[1] - cfg.speed[0]);
      const sz = cfg.size[0] + (i % (cfg.size[1] - cfg.size[0] + 1));
      const ox = ((i % 7) - 3) * (btnRect.width ? Math.min(28, btnRect.width * 0.1) : 22);
      const oy = ((i % 3) - 1) * 6;

      spawned.push({
        x: Math.round(cx + ox),
        y: Math.round(cy + oy),
        vx: Math.cos(angle) * spd,
        vy: Math.sin(angle) * spd,
        gravity: cfg.gravity,
        sz,
        color: cfg.colors[i % cfg.colors.length],
        shape: cfg.shape,
        life: cfg.life,
        maxLife: cfg.life,
        spin: (i % 2 === 0 ? 1 : -1) * 0.18,
      });
    }

    particles = particles.concat(spawned);
    if (!rafId) rafId = requestAnimationFrame(tickBurst);

    lastBurst = {
      themeId,
      shape: cfg.shape,
      spread: cfg.spread,
      particleCount: cfg.count,
      animationName: `cm-play-anim-${themeId}`,
      timestamp: Date.now(),
    };
    return lastBurst;
  }

  function drawPixelParticle(ctx, p) {
    const px = Math.round(p.x / 2) * 2;
    const py = Math.round(p.y / 2) * 2;
    const s = p.sz;
    ctx.fillStyle = p.color;

    if (p.shape === 'heart') {
      ctx.fillRect(px - s, py - s / 2, s, s);
      ctx.fillRect(px + 1, py - s / 2, s, s);
      ctx.fillRect(px - s / 2, py + s / 2, s, s / 2);
    } else if (p.shape === 'crystal' || p.shape === 'star' || p.shape === 'emerald') {
      ctx.fillRect(px - 1, py - s, 2, s * 2);
      ctx.fillRect(px - s, py - 1, s * 2, 2);
    } else if (p.shape === 'bat') {
      ctx.fillRect(px - s, py - 2, s - 1, 2);
      ctx.fillRect(px + 2, py - 2, s - 1, 2);
      ctx.fillRect(px - 1, py - 1, 3, 3);
    } else if (p.shape === 'meteor' || p.shape === 'ray') {
      ctx.fillRect(px, py, s, s);
      ctx.fillRect(Math.round(px - p.vx * 1.6), Math.round(py - p.vy * 1.6), Math.max(2, s - 2), Math.max(2, s - 2));
    } else {
      ctx.fillRect(px, py, s, s);
    }
  }

  function tickBurst() {
    const canvas = document.getElementById('cm-burst-canvas');
    if (!canvas) { rafId = 0; return; }
    const ctx = canvas.getContext('2d');
    ctx.clearRect(0, 0, canvas.width, canvas.height);

    const alive = [];
    for (let i = 0; i < particles.length; i++) {
      const p = particles[i];
      p.x += p.vx;
      p.y += p.vy;
      p.vy += p.gravity;
      p.life -= 1;
      if (p.life > 0) {
        ctx.globalAlpha = Math.max(0.1, p.life / p.maxLife);
        drawPixelParticle(ctx, p);
        alive.push(p);
      }
    }
    ctx.globalAlpha = 1;
    particles = alive;
    if (particles.length > 0) {
      rafId = requestAnimationFrame(tickBurst);
    } else {
      rafId = 0;
    }
  }

  function triggerPlayAnimation(overrideThemeId) {
    const playBtn = document.getElementById('play-btn');
    const id = overrideThemeId || activeThemeId || 'default';
    if (playBtn) {
      playBtn.classList.remove('is-clicking');
      void playBtn.offsetWidth;
      playBtn.classList.add('is-clicking');
      clearTimeout(clickResetTimer);
      clickResetTimer = setTimeout(() => playBtn.classList.remove('is-clicking'), 650);
    }
    return spawnParticles(id);
  }

  window.CMSeasons = {
    SEASON_IDS,
    THEMES,
    BADGES,
    BURST_PATTERNS,
    moscowMonthDay,
    autoThemeId,
    resolveServerThemeId,
    resolveActiveThemeId,
    applyTheme,
    triggerPlayAnimation,
    getActiveThemeId: () => activeThemeId,
    getLastBurst: () => (lastBurst ? { ...lastBurst } : null),
  };
})();
