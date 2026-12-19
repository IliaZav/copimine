"""Guarded source-context graft for CopiMine Fabric phases I–III, never a deployment."""
from pathlib import Path
import argparse
import re

P = Path(__file__).resolve().parent
cli = argparse.ArgumentParser()
cli.add_argument('tree', type=Path)
cli.add_argument('--check', action='store_true')
cli.add_argument('--only-strikes', action='store_true')
arg = cli.parse_args()
base = arg.tree.resolve() / 'tools/fabric-26.4'

def read(name):
    return (base / name).read_text('utf-8')

def sub(txt, pattern, repl, where, flags=0):
    out, n = re.subn(pattern, repl, txt, flags=flags)
    if n != 1:
        raise ValueError(f'{where}: expected one known source hunk, found {n}')
    return out

def end_brace(txt, start):
    # start is the first offset after the opening brace.
    depth = 1
    tokens = r'//[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|[{}]'
    for token in re.finditer(tokens, txt[start:]):
        if token[0] == '{':
            depth += 1
        elif token[0] == '}':
            depth -= 1
            if depth == 0:
                return start + token.end()
    raise ValueError('Unterminated method / case')

def method(txt, name):
    hits = list(re.finditer(r'(?m)^    (?:private |public |protected )?(?:static )?[\w<>.?]+\s+'
                            + re.escape(name) + r'\s*\(([^)]*)\)\s*\{', txt))
    if len(hits) != 1:
        raise ValueError(f'{name}: expected one method, found {len(hits)}')
    h = hits[0]
    params = [x.strip().split()[-1] for x in h[1].split(',')] if h[1].strip() else []
    return h, end_brace(txt,h.end()), params

def change(txt,name,alter):
    h,e,params = method(txt,name)
    return txt[:h.end()] + alter(txt[h.end():e-1],params) + txt[e-1:]

def replace_case(txt, pattern, code, witness, name):
    hits = list(re.finditer(pattern,txt))
    if len(hits) != 1:
        raise ValueError(f'{name}: expected one case, found {len(hits)}')
    h = hits[0]
    e = end_brace(txt,h.end())
    if witness not in txt[h.end():e-1]:
        raise ValueError(f'{name}: old case witness absent')
    tail = '                break;\n' if h['sep']==':' else ''
    return txt[:h.end()]+'\n'+code.rstrip()+'\n'+tail+'            '+txt[e-1:]

strikes = read('src/event/GuardianStrikes.java')
strikes = sub(strikes,r'private (?:java\.util\.)?List<Vec3> shots\s*=\s*(?:java\.util\.)?List\.of\(\);',
              'private java.util.List<GuardianLane> shotLanes = java.util.List.of();\n    private Vec3 beamEnd;',
              'GuardianStrikes lane fields')
strikes = sub(strikes,r'(?m)^([ \t]*)(?:this\.)?shots\s*=\s*(?:java\.util\.)?List\.of\(\);',
              r'\1this.shotLanes = java.util.List.of();\n\1this.beamEnd = null;',
              'GuardianStrikes cast reset')
def early_lock(txt,params):
    boss,cast,arena = params
    prefix = r'}\s*else\s+if\s*\(\s*' + cast + r'\.skill\(\)\s*==\s*(?:GuardianDirector\.Skill\.)?'
    return sub(txt,prefix+r'BEAM\s*\)\s*\{[\s\S]*?(?='+prefix+'FURNACE)',
        f'''}} else if ({cast}.skill() == GuardianDirector.Skill.BEAM) {{
            Vec3 direction = new Vec3({cast}.x(), {cast}.y(), {cast}.z()).subtract(muzzle).normalize();
            Vec3 planned = muzzle.add(direction.scale(Math.min(64.0, {arena}.radius() * 1.5)));
            Vec3 tip = {boss}.level().clip(new net.minecraft.world.level.ClipContext(muzzle, planned,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, {boss})).getLocation();
            GuardianLane warning = GuardianLane.lock(muzzle, direction, tip);
            if (warning != null) {{
                beamEnd = warning.tip();
                service.bossEffect((byte)2, muzzle.x, muzzle.y, muzzle.z, beamEnd.x, beamEnd.y, beamEnd.z,
                        0x9E81F4, {cast}.skill().impact, "guardian_beam_warn");
            }}
        }} else if ({cast}.skill() == GuardianDirector.Skill.CHEST || {cast}.skill() == GuardianDirector.Skill.FAN) {{
            boolean fan = {cast}.skill() == GuardianDirector.Skill.FAN;
            Vec3 center = new Vec3({arena}.x(), {arena}.y(), {arena}.z());
            var lanes = new java.util.ArrayList<GuardianLane>(7);
            for (Vec3 velocity : GuardianProjectilePattern.lock({cast}.skill(), muzzle,
                    new Vec3({cast}.x(), {cast}.y(), {cast}.z()))) {{
                Vec3 end = GuardianProjectilePattern.edge(muzzle, velocity, center, {arena}.radius() + 2);
                Vec3 tip = {boss}.level().clip(new net.minecraft.world.level.ClipContext(muzzle, end,
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE, {boss})).getLocation();
                GuardianLane lane = GuardianLane.lock(muzzle, velocity, tip);
                if (lane == null) continue;
                lanes.add(lane);
                service.bossEffect((byte)2, muzzle.x, muzzle.y, muzzle.z, tip.x, tip.y, tip.z,
                        fan ? 0xCDB2EA : 0xF9B8A0, {cast}.skill().impact, fan ? "guardian_fan_ray" : "guardian_shot_warn");
            }}
            this.shotLanes = java.util.List.copyOf(lanes);
        ''','GuardianStrikes BEAM and ordered warning lanes')
strikes = change(strikes,'lock',early_lock)
strikes = sub(strikes,r'(?m)^    (?:java\.util\.)?List<Vec3> shots\(\)\s*\{\s*return\s+(?:this\.)?shots\s*;\s*\}',
    '''    // Retain the erased old descriptor and element type for isolated baseline comparison.
    java.util.List<Vec3> shots() { return shotLanes.stream().map(GuardianLane::velocity).toList(); }
    java.util.List<GuardianLane> shotLanes() { return shotLanes; }
    Vec3 beamEnd() { return beamEnd; }''','GuardianStrikes locked getters')
outputs = {
    'src/event/GuardianStrikes.java': strikes,
    'src/event/GuardianLane.java': (P/'src/event/GuardianLane.java').read_text('utf-8'),
}
if not arg.only_strikes:
    mobs = read('src/RiftMobs.java')
    mobs = sub(mobs,r'(?m)^([ \t]*)public boolean ([\w]+\s*,\s*)?straight\s*;',
        r'\g<0>\n\1// Transient ceiling of the matching Phase II warning ray. Never saved.\n\1public Vec3 guardianEnd;',
        'Fireball ephemeral endpoint')
    if 'import net.minecraft.world.phys.Vec3;' not in mobs and 'import net.minecraft.world.phys.*;' not in mobs:
        raise ValueError('Fireball Vec3 import not found')
    rift = read('src/event/RiftService.java')
    def tick_body(txt,names):
        projectile, = names
        return sub(txt,r'(?m)^([ \t]*)(?:Vec3|var)\s+\w+\s*=\s*'+projectile+r'\.position\(\)\s*([;,])',
            lambda m:f'{m[1]}if ({projectile}.guardianEnd != null) {{\n{m[1]}    tickGuardianLane({projectile});\n{m[1]}    return;\n{m[1]}}}\n'+m[0],
            'Fireball Phase II route')
    rift = change(rift,'tickFireball',tick_body)
    _, e, _ = method(rift,'tickFireball')
    rift = rift[:e] + '''

    private void tickGuardianLane(RiftMobs.Fireball shot) {
        RiftMobs.Guardian owner = bossEntity();
        if (phase != EventPhase.BOSS_ACTIVE || owner == null || owner.phase() != 1
                || owner.getId() != shot.owner() || owner.level() != shot.level()) {
            shot.discard();
            return;
        }
        Vec3 from = shot.position(), velocity = shot.getDeltaMovement();
        Vec3 to = GuardianLane.step(from, velocity, shot.guardianEnd);
        if (from.distanceToSqr(to) <= 1e-14) {
            shot.discard();
            return;
        }
        // Sweep live terrain and real player bodies in arrival order, with terrain winning ties.
        WaveFourFlight.Contact contact = WaveFourFlight.first(level(), arena, from, to, bossPlayers(), null);
        shot.setPos(contact.at());
        if (contact.kind() == WaveFourFlight.Kind.PLAYER) damage(contact.player(), shot, 8.0);
        if (contact.kind() != WaveFourFlight.Kind.NONE || GuardianLane.finished(to, velocity, shot.guardianEnd)) {
            shot.discard();
        }
    }
''' + rift[e:]
    def combat(txt,names):
        level,boss,cast = names
        txt = replace_case(txt,r'case\s+BEAM\s*(?P<sep>->|:)\s*\{',f'''                if ({cast}.left(tick) != {cast}.skill().ticks - {cast}.skill().impact || strikes.beamEnd() == null) return;
                Vec3 warnedMuzzle = strikes.muzzle();
                // Newly placed cover can shorten, but removed cover cannot extend the ray.
                strikeLine({level}, {boss}, warnedMuzzle, strikes.beamEnd(), 1.45, 14.0, 0xC7B3FF);
                sound(warnedMuzzle.x, warnedMuzzle.y, warnedMuzzle.z, SoundEvents.WARDEN_SONIC_BOOM, 1.4f, .55f);''',
                'strikeLine','early beam release')
        return replace_case(txt,r'case\s+FAN\s*(?:,\s*|:\s*case\s+)CHEST\s*(?P<sep>->|:)\s*\{',f'''                if ({cast}.left(tick) != {cast}.skill().ticks - {cast}.skill().impact || strikes.shotLanes().isEmpty()) return;
                Vec3 warnedMuzzle = strikes.muzzle();
                for (GuardianLane lane : strikes.shotLanes()) {{
                    RiftMobs.Fireball shot = spawn({level}, RiftMobs.FIREBALL, warnedMuzzle.x, warnedMuzzle.y, warnedMuzzle.z);
                    if (shot == null) continue;
                    shot.fire({boss}.getId(), -1, 0);
                    shot.birth = tick;
                    shot.straight = true;
                    shot.guardianEnd = lane.tip();
                    shot.setDeltaMovement(lane.velocity());
                }}
                boolean fan = {cast}.skill() == GuardianDirector.Skill.FAN;
                fx((byte)6, warnedMuzzle.x, warnedMuzzle.y, warnedMuzzle.z, 0.0, 0.0, 0.0,
                        fan ? 0xD5A9F6 : 0xEADDFF, 12, fan ? "guardian_fan_release" : "guardian_chest_release");
                sound(warnedMuzzle.x, warnedMuzzle.y, warnedMuzzle.z, fan ? SoundEvents.ARROW_SHOOT : SoundEvents.WARDEN_SONIC_BOOM,
                        fan ? 1.05f : 1.2f, fan ? .78f : .85f);''','guardian_chest_release','early volley release')
    rift = change(rift,'castBossAbility',combat)
    inferno = read('src/event/InfernoController.java')
    inferno = sub(inferno,r'private (?:InfernoGeometry\.)?Plan plan\s*;',
        'private InfernoGeometry.Plan plan;\n    private InfernoGeometry.PathMap escapes;\n    private boolean escapeChanged;',
        'inferno escape state')
    inferno = sub(inferno,r'(?m)^([ \t]*)(?:this\.)?floorMask\s*=\s*(?:this\.)?plan\.floor\(\);',
        r'\g<0>\n\1escapes = InfernoGeometry.walk(plan.grid(), plan.safe(), false);','inferno keep route tree')
    inferno = change(inferno,'terrainStillSafe',lambda b,n:'\n        if (escapeChanged) return false;'+b)
    def escape_check(body,names,kind):
        world,boss = names[:2]
        grid = re.search(r'(?:InfernoGeometry\.)?Grid\s+(\w+)\s*=\s*(?:this\.)?plan\.grid\(\)',body)
        if not grid:
            raise ValueError(f'{kind}: planned geometry missing')
        cell = re.search(r'int\s+(\w+)\s*=\s*'+grid[1]+r'\.at\(',body)
        if not cell:
            raise ValueError(f'{kind}: exact contact cell missing')
        hit = (r'(?m)^([ \t]*)(?:this\.)?hit\s*\(' if kind=='floorContact' else
               r'(?m)^([ \t]*)if\s*\(\s*(?:this\.)?hit\s*\(')
        return sub(body,hit,lambda m:f'{m[1]}if (!escapeStillOpen({world}, {boss}, {grid[1]}, {cell[1]})) return;\n'+m[0],kind)
    for k in ['floorContact','rareContact']:
        inferno = change(inferno,k,lambda b,n,k=k:escape_check(b,n,k))
    _, e, _ = method(inferno,'terrainStillSafe')
    inferno = inferno[:e] + '''

    private boolean escapeStillOpen(ServerLevel world, Guardian boss, InfernoGeometry.Grid grid, int cell) {
        if (escapeChanged) return false;
        boolean reachable = GuardianEscape.reachable(escapes, cell,
                i -> sameFloor(world, boss, grid, i)
                        && clear(world, grid.cx(i), grid.floor()[i] / 16.0 + .012, grid.cz(i), 1.81, .32),
                (i, j) -> travel(world, grid, i, j));
        // No harm until the next complete plan has been warned for a full 100 ticks.
        if (!reachable) escapeChanged = true;
        return reachable;
    }
''' + inferno[e:]
    inferno = change(inferno,'resetGeometry',lambda b,n:'\n        escapes = null;\n        escapeChanged = false;'+b)
    outputs.update({
        'src/event/RiftService.java': rift,
        'src/RiftMobs.java': mobs,
        'src/event/InfernoController.java': inferno,
        'src/event/GuardianEscape.java': (P/'src/event/GuardianEscape.java').read_text('utf-8'),
    })

# No partial output when any context fails. Tests use the module's actual source-root style.
for name in ['GuardianLaneContractTest.java'] + ([] if arg.only_strikes else ['GuardianEscapeContractTest.java']):
    outputs[name] = (P/'test'/name).read_text('utf-8')
if not arg.check:
    for name,value in outputs.items():
        dest = base/name
        dest.parent.mkdir(parents=True,exist_ok=True)
        dest.write_text(value,encoding='utf-8',newline='\n')
print('Preflight only:' if arg.check else 'Source graft written:', ', '.join(outputs))
