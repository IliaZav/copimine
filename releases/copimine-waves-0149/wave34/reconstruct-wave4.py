from pathlib import Path
src=Path('reviewed/me/copimine/fabric/event/WaveFourEncounter.java').read_text()
def repl(before,after):
 global src
 assert src.count(before)==1,(before,src.count(before))
 src=src.replace(before,after)
repl('''        this.clock = l;
''','''        this.clock = l;
''')
repl('''this.shotsFor(stand) >= 2L || this.targetFrom(stand.mouth()) == null) continue;
            stand.charge = this.clock;''','''this.shotsFor(stand) >= 2L) continue;
            final var locked = this.targetFrom(stand.mouth());
            if (locked == null) continue;
            stand.locked = locked;
            stand.charge = this.clock;''')
start=src.index('    private ServerPlayer targetFrom')
end=src.index('    private void release',start)
src=src[:start]+'''    private boolean ready(ServerPlayer p) {
        return p != null && this.durable != null && p.isAlive() && !p.isSpectator() && p.level() == this.world
            && (!this.durable.official || !p.isCreative()) && this.canSend(p)
            && this.viewers.get(p.getUUID()) == p && this.host.bossPlayer(p.getUUID()) == p && this.host.participant(p);
    }

    private boolean aimable(Vec3 mouth, ServerPlayer p) {
        return this.ready(p) && p.distanceToSqr(mouth) <= 4761d
            && this.clear(mouth, p.getEyePosition().add(0, -.52, 0));
    }

    private ServerPlayer targetFrom(Vec3 mouth) {
        return this.host.bossPlayers().stream().filter(p -> this.aimable(mouth, p))
            .min(Comparator.<ServerPlayer>comparingDouble(p -> p.distanceToSqr(mouth)).thenComparing(ServerPlayer::getUUID))
            .orElse(null);
    }

'''+src[end:]
repl('''        ServerPlayer serverPlayer = this.targetFrom(vec3);
        if (serverPlayer == null ||''','''        // The socket reserved this exact play session during charge. Aim at its current position
        // now, then fly straight; cancellation must not retarget a different player.
        ServerPlayer serverPlayer = stand.locked;
        stand.locked = null;
        if (!this.aimable(vec3, serverPlayer) ||''')
repl('''new Shot(fireball, stand, vec33, this.clock, serverPlayer.getUUID())''','''new Shot(fireball, stand, vec33, this.clock, serverPlayer.getUUID(),
            new WaveFourCommit.Flight<>(serverPlayer, this.host.bossPlayers().stream().filter(this::ready).toList()))''')
repl('''shot.reflected ? List.of() : this.host.bossPlayers(), aABB''','''shot.reflected ? List.of() : shot.flight.contacts(this.host.bossPlayers(), this::ready), aABB''')
start=src.index('        ServerPlayer serverPlayer;',src.index('    boolean reflect('))
end=src.index('        double d =',start)
src=src[:start]+'''        Shot shot = this.shots.get(fireball.getUUID());
        if (!this.valid(shot, fireball) || !this.livingRecipient(shot) || shot.reflected || fireball.reflected
            || !damageSource.is(DamageTypes.PLAYER_ATTACK)
            || !(damageSource.getDirectEntity() instanceof ServerPlayer serverPlayer)
            || damageSource.getEntity() != serverPlayer || !this.ready(serverPlayer)
            || !shot.flight.witnessed(serverPlayer)) return false;
        Vec3 eye = serverPlayer.getEyePosition();
'''+src[end:]
repl('''if (entity.distanceToSqr(fireball.position()) > d * d || !this.clear((Vec3)entity, fireball.position()))''','''if (eye.distanceToSqr(fireball.position()) > d * d || !this.clear(eye, fireball.position()))''')
repl('''        shot.reflectedBy = serverPlayer.getUUID();''','''        shot.reflectedBy = serverPlayer.getUUID();
        shot.flight.reflectedBy(serverPlayer);''')
start=src.index('        UUID uUID = shot.reflected')
end=src.index('\n    }',start)
src=src[:start]+'''        return shot.flight.active(this::ready);'''+src[end:]
repl('''        stand.charge = -1L;
        stand.next = Math.max''','''        stand.charge = -1L;
        stand.locked = null;
        stand.next = Math.max''')
repl('''return !serverPlayer.hasDisconnected() && ServerPlayNetworking.canSend((ServerPlayer)serverPlayer, WaveFourFrame.ID);''','''return !serverPlayer.hasDisconnected() && serverPlayer.connection.hasClientLoaded()
            && ServerPlayNetworking.canSend(serverPlayer, WaveFourFrame.ID);''')
repl('''            if (!bl && this.viewers.containsKey(object.getUUID())) continue;''','''            if (!bl && this.viewers.get(object.getUUID()) == object) continue;''')
repl('''        for (Map.Entry entry : this.viewers.entrySet()) {
            if (linkedHashMap.containsKey(entry.getKey()) || !this.canSend((ServerPlayer)entry.getValue())) continue;
            ServerPlayNetworking.send((ServerPlayer)((ServerPlayer)entry.getValue()), (CustomPacketPayload)this.frame((byte)2));
        }''','''        for (Map.Entry<UUID, ServerPlayer> entry : this.viewers.entrySet()) {
            if (linkedHashMap.get(entry.getKey()) == entry.getValue() || !this.canSend(entry.getValue())) continue;
            ServerPlayNetworking.send(entry.getValue(), this.frame((byte)2));
        }''')
repl('''this.viewers.remove(serverPlayer.getUUID()) != null''','''this.viewers.remove(serverPlayer.getUUID(), serverPlayer)''')
repl('''        long charge = -1L;''','''        long charge = -1L;
        ServerPlayer locked;''')
repl('''        final UUID lockedTarget;''','''        final UUID lockedTarget;
        final WaveFourCommit.Flight<ServerPlayer> flight;''')
repl('''Shot(RiftMobs.Fireball fireball, Stand stand, Vec3 vec3, long l, UUID uUID)''','''Shot(RiftMobs.Fireball fireball, Stand stand, Vec3 vec3, long l, UUID uUID, WaveFourCommit.Flight<ServerPlayer> flight)''')
repl('''            this.lockedTarget = uUID;''','''            this.lockedTarget = uUID;
            this.flight = flight;''')
repl('this.clock, 1, list, list2, list3', 'this.clock, (byte)1, list, list2, list3')
Path('src/me/copimine/fabric/event/WaveFourEncounter.java').write_text(src)
