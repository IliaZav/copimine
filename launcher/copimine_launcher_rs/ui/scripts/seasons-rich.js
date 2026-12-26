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
      const blkMap = {
        newyear: 'assets/px/mc-block-snow.png',
        winter: 'assets/px/mc-block-snow.png',
        sakura: 'assets/px/mc-block-sakura.png',
        valentine: 'assets/px/mc-block-sakura.png',
        autumn: 'assets/px/mc-block-autumn.png',
        autumn_eq: 'assets/px/mc-block-autumn.png',
        halloween: 'assets/px/mc-block-pumpkin.png',
        cosmo: 'assets/px/mc-block-obsidian.png',
        meteors: 'assets/px/mc-block-obsidian.png',
      };
      blk.src = blkMap[themeId] || 'assets/px/mc-block-grass.png';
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
    }, 320);
  }

  window.__CMRich = { applySeasonDiorama, updateRamAdvisor };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', wire, { once: true });
  else wire();
})();
