# Asset provenance

The distributed resourcepack forbids network hotlinks inside
`resourcepacks/src/assets/**`; `tests/ValidateCopiMineNarcoticsNoHotlinking.ps1`
rejects any `http(s)://` string there. Provenance that used to live in an asset
manifest is recorded here instead.

## Heavy Boss Battle 1

- Use: Overload phase arrangement, `boss_overload.ogg`
- Author: Jan125 (OpenGameArt)
- License: CC0-1.0
- Page: https://opengameart.org/content/heavy-boss-battle-1
- Source SHA-256 (immutable input):
  `4db07e3d7c7ed1bc662cea9481b87d53ad29c105dd921d1006373242bf459b8d`
- Manifest: `resourcepacks/src/assets/copimine/sounds/end_rift/guardian_music_v2_manifest.json`
  (`tracks[phase=overload]` carries `sourceSha256`, `license` and `sourceCommit`; the
  page URL is recorded only here, because the resourcepack validators reject any
  `http(s)://` string inside `resourcepacks/src/assets/**`).
