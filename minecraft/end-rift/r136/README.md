# R136 Native registry compatibility (proposal; no production edits)

Root cause proven in actual Fabric 26.4 / GrimAC 2.3.76-6fa07ea / PacketEvents 2.15.2+15c3cc2-SNAPSHOT: Grim's native inventory converter serializes authentic server ItemStack then creates a universal PE wrapper without User. R119 native overlay is per-user; universal wrapper looked up the vanilla item mapping, rejected native `copimine:rift_charge #1741`, logged `Can't resolve #1741 (V_26_4)`, and returned EMPTY. Patch intercepts only the converter's exact wrapper factory call, offers the already-verified immutable native registry for minecraft:item and exact V_26_4, preserves other delegates. Version-gated optional server-only mixin. No flag cancellation, permissions exemption, auth policy, player whitelist, input physics, Grim/PE bytes, client dependencies or client mixin changes.

## Exact inputs and artifact
- R135 SHA256 `8673528d4ebf51780b9c7298d25a607afc2e68da241ef41d421c26a4f23dd403`
- R136 tested candidate SHA256 `a074e59f2ba73ad57405183679b0e4e532fe110d30bb58e6d42f0e3347ab69c1`
- Grim original SHA256 `22dde5fb2564812be660f3c9e5007c8902d83f0e04fd8bb0ee9abe4caa4ed768`
- Cloud standalone SHA256 `df936e5a5e908e51ab235e6247702c9e9e9902f600d08b60a234eaa22dea0b73`
- LuckPerms SHA256 `b6f3db94bc1d1e5abb374c2c8b0250a63193388ffee00b4bbc63428f9fe67df8`
- SQLite driver SHA256 `416dcb11a96f9a78105809eceebdafbc75c102a39070a1f5b3c3c8fb1b393f72`

Existing ZIP entry changed: `fabric.mod.json` (new server-only config declaration). Added three entries: `copimine.grim-native-registry.server.mixins.json`, `me/copimine/fabric/anticheat/grimmixin/GrimNativeConversionPlugin.class`, `me/copimine/fabric/anticheat/grimmixin/NativeInventoryConversionMixin.class`. Every other original entry byte-identical.

## Build and tests (paths supplied by operator; no fetching or live paths)
Use JDK25, original trusted Fabric 26.4 lab, original vendor artifacts. From this folder, e.g.:
```
python prepare-dependencies.py --grim PATH_TO_GRIM.jar --out fresh-deps
python build.py --base PATH_TO_R135.jar --out candidate.jar --lab PATH_TO_LAB --jdk PATH_TO_JDK25 --dependencies fresh-deps
python run_native_items.py --jar PATH_TO_R135.jar --lab PATH_TO_LAB --jdk PATH_TO_JDK25 --dependencies fresh-deps --cloud-dir PATH_TO_TEST_DEPS --output-dir qa --label red
python run_native_items.py --jar candidate.jar --lab PATH_TO_LAB --jdk PATH_TO_JDK25 --dependencies fresh-deps --cloud-dir PATH_TO_TEST_DEPS --output-dir qa --label green
```
`PATH_TO_TEST_DEPS` contains original pinned `grim.jar`, `lp.jar`, tested Cloud, SQLite, lab `alchemy.json` and preloaded LuckPerms libs. `red` MUST fail with missing registry; `green` MUST pass. `tests/ClientMetadataTrial.java` can be executed in JDK25 source mode with ONLY Fabric Loader 0.20.1 on classpath, arguments R135 and candidate; no Minecraft client launch needed. `signed-qa/run_wave1.py` accepts arguments `--jar --jdk --lab --sqlite --alchemy --dependencies --cloud-dir --members 1 --name fresh-run`, uses an isolated loopback server and generated fixture key; only synthetic identity `ScaleLab0` and synthetic negative peer, no live data or actual keys. Runner retains production checks and loads LuckPerms fixture via normal API, uses actual native item, authentic origin, native server startUsingItem, and actual Grim classes; predictor analysis is deterministic. No GUI/networked full player movement replay is covered. No prod deployment here.

## Test receipts
- RED: R135 exact actual Fabric isolated run `NATIVE_OVERLAY_PRESENT copimine:rift_charge #1741`, `Failed to encode ItemStack: 1 copimine:rift_charge ... Can't resolve #1741 (V_26_4)`, `R136_FAIL ... -> ItemStack[EMPTY]`, runner exit 1.
- GREEN: exact candidate, actual native converter maps 61/61 bridge-registered custom items; real charge count/type and default use multiplier 0.2 preserved; custom name, changed use-effects and stack count survive; vanilla golden apple and EMPTY remain correct. Runner exit 0.
- Fabric loader parser GREEN (`R136_CLIENT_METADATA_PASS ... clientMixinsUnchanged=31 serverOnlyMixin=true dependenciesUnchanged=true`), no Grim classes on classpath, no gameplay client run.
- Signed W1 native fixture GREEN: survival=true attested=true genuineOrigin=true actual carrier death/pickup; native `ChargeItem.use` accepted; actual Grim platform inventory sees genuine custom-data stack; correct native use-speed/predictor match, noSlowViolations=0.0; separate synthetic vanilla positive violation detection yields 4.0, unchanged checks; W1_SCALE_PASS, process exit 0. This does not claim GUI-client movement network replay or all possible NoSlow false-positive causes are fixed. Native item mapping corruption is independently reproduced and repaired. In installed native client, LocalPlayer explicitly starts/stops use on authoritative living flags; no speculative client timing edits made.