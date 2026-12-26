# CopiMine — Handoff для Codex / Antigravity (после R78)

Дата: 2026-12-27. Состояние прода и репозитория синхронизировано на `R78`.

## 1. Рабочие пути на ПК

- Основная папка проекта: `D:\Desktop\CopiMine`
- Чистый GitHub worktree (эта ветка): `D:\Desktop\CopiMine\copimine-gh-sync` (ветка `release/copimine-r78-20261227`, remote `https://github.com/IliaZav/copimine.git`, создана от `origin/main`).
- Грязный рабочий чекаут сайта (не трогать чужие правки): `D:\Desktop\CopiMine\copimine-site` (`codex/site-v7-production-20261023`).
- Лаунчер Rust/Tauri `v2.0.3`: `D:\Desktop\CopiMine\copimine_launcher_rs` (собранный EXE: `D:\Desktop\CopimineLauncher.exe` и `D:\Desktop\CopiMine\copimine_launcher_rs\dist\CopimineLauncher.exe`).
- Мод / ивент «Разлом Энда» (локальные сборки, патчи и стенды): `D:\Desktop\CopiMine\event-2612`
  - База для civic-моста: `r76-civic/` и `CopiMine-R76.jar` (`38abd232d1c7ee7db15eb07fc3b3921e30d64c3d092169065f6e48e1ec9c2f5f`)
  - Исходники и патчи `R77`: `r77/` и `release77/` (`CopiMine-R77.jar`: `0afd13456778cfa3dcb6d5f31b29bd436f453c630f59b3704d1ca9e2000963f6`)
  - Текущий релиз `R78`: `r78/` и `release78/` (`CopiMine-R78.jar`: `22326fcd499eb201b4e520d612e4ac26fc5c630d01bd90f2f5aef2745165e725`)
- Спецификация экономики (`single_treasury`): `D:\Desktop\CopiMine\docs\ECONOMY_SPEC.md`
- Прототип 3D-демо алхимии (локально, не публиковать в публичный сайт): `C:\Users\zavod\.gemini\antigravity\scratch\copimine-alchemy-demo`

## 2. Текущее состояние прода (`copimine.ru`)

- Minecraft Fabric: **26.4**, build `0.15.2+26.4`, мод `CopiMine-0.15.2-rift-R78-26.4.jar` (`41 090 316` B, SHA-256 `22326fcd499eb201b4e520d612e4ac26fc5c630d01bd90f2f5aef2745165e725`).
- Служба: `copimine-fabric-test.service`, каталог `/var/lib/copimine-fabric-test/server`, мод `/var/lib/copimine-fabric-test/server/mods/CopiMine.jar`.
- Экономика / civic-мост: `bridgeMode: "civic_v2"`, `funds.connected: true`, `model: "single_treasury"`, порт моста `127.0.0.1:25845` (`COPIMINE_SITE_BRIDGE_READY`). Все **25/25** классов `R76` (`me/copimine/fabric/election/*` и `me/copimine/fabric/platform/NativeSiteModule*`) сохраняются байт-в-байт.
- Лаунчер: `v2.0.3` (`CopimineLauncher-2.0.3-88f83414.exe`, `8 043 008` B, SHA-256 `88f83414b9b8326df414661817a9ebc52f26e488a1b8b2ef9b56c846cb2198e8`).
- Бэкап `R77` перед `R78`: `/opt/copimine-backups/rift-r78-22326fcd499e/` (`prior.jar`, `config.tar`, `world.tar`) и `/opt/copimine-backups/mod-deploys/mod-20261227-044131-9ddada27957b45a8/`.
- Безопасность: `/api/v6/admin/narcotics` без авторизации возвращает `401`. Публичной витрины алхимии нет.

## 3. Сборка, тесты и выкладка (ловушки)

- **JDK 25** (в `PATH` по умолчанию стоит JDK 21!):
  `C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot`
  Перед сборкой и тестами:
  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.2.10-hotspot'
  $env:Path = "$env:JAVA_HOME\bin;$env:Path"
  ```
- **Сборка и проверки `R78`** (из `D:\Desktop\CopiMine\event-2612`):
  - `python r78\build_r78.py qa` (база строго `CopiMine-R77.jar`; не запускает повторно патчи `R77`, но накатывает `PhaseThreePatch`, `PhaseFourScalePatch`, `AnimaticsPatch` и выборочный оверлей `r78/assets/` с проверкой JSON и `25/25` классов `R76`).
  - `python r78\tests\package_check.py`
  - `CivicBridgeTest` (`r76-civic\tests\CivicBridgeTest.java` против `CopiMine-R78.jar`)
  - `python r78\tests\verify_motion.py` (`MOTION_CHECK PASS`, `maxP4Jump <= 18.0`)
  - `python r78\trial.py route78 1 play`
  - `python r78\trial.py plate78 10 none`
  - `python r78\trial.py full78 10 none`
- **Сеть на Windows**: при обращении к `copimine.ru` через `curl.exe`/SSH/SCP из-за TUN-маршрута нужно привязываться к локальному Ethernet IP (`--interface 192.168.0.44` / `-b 192.168.0.44` / `-o BindAddress=192.168.0.44`).
- **Деплой**: всегда проверять `players == 0`, снимать бэкап, запускать `apply_staged_mod.sh --dry-run` → live → проверять `ready:true` + `COPIMINE_SITE_BRIDGE_READY port=25845` + `bridgeMode: "civic_v2"` + `funds.connected: true`, избегать `grep -q` под `set -o pipefail` (использовать `grep -F ... >/dev/null`).
- **Ограничения**: клиент Minecraft не запускать (только серверные тесты и математика поз/байткода). Секреты, `.env`, токены и JAR/EXE в Git не коммитить.

## 4. Что осталось сделать / обсудить дальше

1. **Визуальный прогон в клиенте `R78` (по разрешению владельца)**:
   - Снять кадры фазы III (`METEORS`, `FORGE`, `KILN` проломы и струи лавы, `kiln_ground_tear` на `t=340`), фазы IV на большой арене (`MASS=1.75`, `RING_WAVES`, `SWEEP360`, `ERUPTION`, `SCATTER`), неба Разлома (`VaultClient`, `WallVeins`, `ArenaCrown`, `Cinema.ribs`), `AncientGateR18`, `FinaleCoda` + аудио `FALL`/`SETTLE`/`CLOSE`.
   - При необходимости отдельно доработать `assets/copimineclient/shaders/core/wave3_portal.fsh` (в `R78` оставлен оригинал из `R77`).
   - В `plate78` обе плиты и обе струи отработали (`firstJet=true`, `secondJet=true`), но боты стояли возле босса вдали от стен (`jet=0`, `plate=0` в этом прогоне; в `plate77` плита попала `2` раза). Можно добавить отдельный сценарий в `NativePhaseThreeTrial`, который проверяет попадание игрока прямо в `splashPool` струи.
2. **Новая интерактивная варка без меню (на этапе обсуждения, код не начат)**:
   - Существующий модуль в JAR: `me.copimine.fabric.narcotics.{AlchemyIngredient, AlchemySession, Laboratory, NarcoticsModule, RecipeBook, Resonance}` (78 классов в `CopiMine-R78.jar`).
   - Согласованное направление: без GUI-меню, стиль `Create: Alconautics`, но проще и на своей архитектуре (горелка → котёл/реактор → труба/змеевик с клапаном → финальный модуль по типу продукта: бочка/сушилка/ступка-пресс).
   - Требования владельца: физический пар из котла и труб; возможность пробить дырку/вытяжку на улицу; если варить в закрытом помещении — пар/налёт накапливается и оседает на блоках (атмосфера + прямые улики для рейда); разные формы продуктов (жидкость, порошок, курительные смеси, таблетки); реальный ручной интерактив (топливо, вода, помешивание, сброс давления, охлаждение).
   - **Перед началом кодирования** согласовать с владельцем минимальный MVP, список блоков и политику автоматизации (полностью вручную vs частичная подача воронками).
