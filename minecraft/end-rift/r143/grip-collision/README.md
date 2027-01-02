# R143 role-21 grapple hitbox passive push

Exact R142 transport demonstrated a nonpushable role-21 grapple hitbox (`RiftMobs.Tentacle`) still initiating ordinary vanilla collision shoves into a player. `isPushable()` prevents it being picked as another actor's pushable *target*, and `push(double,double,double)` prevents it receiving a shove, but neither prevents its own inherited `LivingEntity.pushEntities()` selecting a pushable neighbor. `doPush(neighbor)` calls `neighbor.push(this)`, and native `Entity.push(Entity)` independently applies up to 0.05 horizontal force to the neighbor. This works client-side for the local player too, including during item use, without a corresponding server-authored self-motion packet. The gameplay intention is a nonpushable hitbox moved by authored grip/throw mechanics, not an ordinary collision pusher.

The narrowly scoped override `Tentacle.doPush(Entity)` returns only for `role()==21`; other tentacle roles call the original inherited method. It is the same shared entity class on server and client. No edits to Grim, its checks, rules or thresholds, to player input, grip/throw motion, hitboxes/dimensions, sever damage, cast timing, entities or network metadata. No broad player/event exemption.

## Rebuild and verify

    python build.py EXACT_R142_JAR TARGET_JAR LAB_DIR JDK_HOME
    python verify.py EXACT_R142_JAR TARGET_JAR LAB_DIR JDK_HOME

`verify.py` compiles the headless fixture only. The baseline intentionally exits nonzero with the exact native passive force assertion; the candidate must pass the same fixture, preserve ordinary native collision controls, role-24 and role-0 behavior, and original role-21 geometry/pickability. The fixture minimally allocates actual native Tentacle and Boat instances and a pushable peer with inherited native Entity collision and velocity implementation. It directly invokes the actual virtual LivingEntity.doPush method; it does not simulate full travel, damage, world tick or network latency. The diagnostic is complementary to the isolated full native client/server anti-cheat A/B test. Test-only unsafe allocation is not included in the release JAR.
