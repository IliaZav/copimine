# End Rift GPU freeze investigation — Echo and Wave 4 obelisks

Date: 2026-12-16

## Symptom in the owner's logs

`logs/latest.log` on the Copimine instance (2026-12-13, test wave started at
21:02:33) records a single-frame resize of the vanilla Dynamic Transforms UBO:

```
[21:03:19] Resizing Dynamic Transforms UBO, capacity limit of 32 -> 64
[21:03:19] Resizing Dynamic Transforms UBO, capacity limit of 64 -> 128
...
[21:03:19] Resizing Dynamic Transforms UBO, capacity limit of 32768 -> 65536
```

More than 32,768 `DynamicGpuData.writeTransform` calls happened in one frame.
The buffer is mapped twice per frame, so this resize also allocates a new mapped
GPU ring at `65536 * aligned(TRANSFORM_UBO_SIZE)` bytes; the log alone cannot prove which draw caused the AMD timeout.

## What produced the transforms

The installed mod set contains both Nuit and Skyboxify (`skyboxify-3.4+26.3-fabric.jar`).
The owner has the Skyboxify config enabled (`config/skyboxify.json`: `enabled=true`,
`renderSky=true`). `skyboxify` is a feature renderer that stores every submit in
a per-frame list and writes one transform per submit in `endFrame`:

* `btw.lowercase.skyboxify.skybox.renderer.FeatureRenderer` has
  `protected final List<T> submits`, filled by `submit(...)`.
* `SkyFeatureRenderer.endFrame(RenderPass)` iterates `submits`, calls
  `DynamicGpuData.writeTransform(Matrix4f, Vector4f)` on each entry and draws it,
  then calls `FeatureRenderer.endFrame` which clears the list.
* `btw.lowercase.skyboxify.mixins.MixinLevelRenderer_SkyEvents.skyboxify$getLocals`
  extracts the sky into that list from the level render-state extraction, **before**
  vanilla `LevelRenderer.addSkyPass` decides whether to draw the sky.
* `LevelRenderer.addSkyPass` returns early while the camera entity has a
  mob effect that blocks the sky (`doesMobEffectBlockSky`, e.g. Blindness or
  Darkness) or while `FogType` is lava/powder snow. When it returns early,
  Skyboxify's `endFrame` never runs and the extracted submits are never cleared.

Every extracted frame adds its active sky layers to `submits`. When the blocking
effect expires, `endFrame` processes every accumulated frame in one call, one
`writeTransform` per submit. This can account for a large transform burst. No frame capture measured the actual layer count during the incident.

End Rift can keep the sky pass blocked for long periods:

* Wave 4 Rift Fireballs apply 40 ticks of Blindness on impact
  (`RiftFireballPolicy.scaledFireballEffects`); the configured cadence is
  26 ticks + 20 setup ticks across up to 6 obelisks (`config.yml`), so impacts
  arrive close enough to keep Blindness refreshed during the tower phase.
* Wave 7 Warden beam hits apply 36 ticks of Blindness; the Rift Ram charge applies
  40 ticks (`RiftRamPolicy.CHARGE_BLINDNESS_TICKS`); the half-health repel applies
  Darkness for 60 ticks (`BossRepelPolicy.DARKNESS_TICKS`).

## Fix

`SkyboxifyExtractionMixin` injects at the HEAD of
`SkyboxManager.extractSkyboxes(SkyFeatureRenderer, ClientLevel, float)` and calls
`SkyFrameQueue.discardPrevious(submits)` through `SkyboxifyQueueMixin` on
`FeatureRenderer`. Each new extraction discards the previous frame's unrendered
submits, so a skipped sky pass can never accumulate more than one frame of layers.
The remaining submits are the current frame's layers and render normally once the
sky pass resumes. The Skyboxify mod jar is **not** modified and no owner shaderpack
is disabled.

Verified against the installed jar with `javap`:
`SkyboxManager.extractSkyboxes(Lbtw/lowercase/skyboxify/skybox/renderer/SkyFeatureRenderer;Lnet/minecraft/client/multiplayer/ClientLevel;F)V`
and `FeatureRenderer.submits:Ljava/util/List;` exist with the exact descriptors used
by the two `@Pseudo` mixins.

## Additional renderer budgets added on top

* `RiftTransformMixin` remains a last-resort fail-safe at 1920 unique frame-local
  transforms (it does not intercept normal frames) and logs `RIFT_FRAME_PRESSURE`
  when a frame still produces pathological transform pressure.
* Render types for spell batches, arena roots, tentacle carriers, guardian shields,
  decoy cut-ins, Wave 2 phantoms, Ritual spheres and VFX layers are now shared
  immutable descriptors instead of being recreated per submission. Reusing the same
  `RenderType` instance lets 26.3's `RenderTypeFeatureRenderer` consolidate
  consecutive draws instead of calling `RenderType.prepare()` (and therefore
  `DynamicGpuData.writeTransform`) for every body or batch.
* Guardian decoys/replicas now use the same live four-phase skin selection and
  shared cutout layer as the boss rather than rebuilding `bossTexture()` per frame.
* Last Seal collapse roots now bend and rise into arena-wrapping tentacles by
  reshaping the existing 8064-vertex crown batch. The additional six outer
  limbs share one textured submission at 3072 vertices plus transient debris.

## Remaining verification category

Automated checks cannot measure the owner's GPU frame time or confirm the absence
of a visual regression. Runtime FPS / 1% low / GPU memory and visual acceptance
remain `OWNER_VISUAL_PENDING`; the client was not launched by this session.
