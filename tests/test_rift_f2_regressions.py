from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]
PLUGIN = (ROOT / 'copimine-end-event/src/me/copimine/endevent/CopiMineEndEvent.java').read_text('utf8')


def test_relief_covers_the_exact_closed_gate_in_both_orientations(tmp_path):
    pieces = PLUGIN[PLUGIN.index('        gatePiece(geometry, Material.POLISHED_BLACKSTONE_BRICKS'):
                    PLUGIN.index('        lastGateGeometry = geometry;')]
    methods = PLUGIN[PLUGIN.index('    private void gatePiece('):PLUGIN.index('    private void clearGateModelVisual()')]
    methods = methods[:methods.index('        BlockDisplay piece =')] + '''
        count++;
        double x = alongX ? width*span : thick, z = alongX ? thick : width*span;
        if (corner.y<72 || corner.y+height*g.height()>77.0001) throw new AssertionError("vertical");
        if (alongX ? corner.x<2014 || corner.x+x>2019.0001 || corner.z>=2046 || corner.z+z<=2047
                : corner.z<2046 || corner.z+z>2051.0001 || corner.x>=2014 || corner.x+x<=2015)
            throw new AssertionError("misaligned relief");
    }
''' + methods[methods.index('    private GateVisualGeometry gateVisualGeometry'):]
    probe = '''class GateProbe {
    record GateVisualGeometry(Location origin,int width,int height,int depth){}
    static class EventLayoutState { record Point(int x,int y,int z){} }
    static class World {}
    record Location(World world,double x,double y,double z){
        public Location clone(){return this;}
        Location add(double dx,double dy,double dz){return new Location(world,x+dx,y+dy,z+dz);}
    }
    enum Material { POLISHED_BLACKSTONE_BRICKS,CRYING_OBSIDIAN,OBSIDIAN,CHISELED_DEEPSLATE,
                    POLISHED_BLACKSTONE,GILDED_BLACKSTONE,CHISELED_POLISHED_BLACKSTONE,AMETHYST_BLOCK }
    int count;
    void render(GateVisualGeometry geometry) {
''' + pieces + '''
        if (count!=18) throw new AssertionError("piece count");
    }
''' + methods + '''
    public static void main(String[] args) {
        for(boolean x:new boolean[]{false,true}) for(boolean reverse:new boolean[]{false,true}) {
            var a=new EventLayoutState.Point(2014,76,2046);
            var b=new EventLayoutState.Point(x?2018:2014,72,x?2046:2050);
            var test=new GateProbe();
            test.render(test.gateVisualGeometry(new World(),reverse?b:a,reverse?a:b));
        }
    }
}'''
    path = tmp_path / 'GateProbe.java'
    path.write_text(probe, encoding='utf8')
    subprocess.run(['java', str(path)], check=True)


def test_gate_has_its_own_cold_start_chunks():
    overlay = PLUGIN.split('private void ensureOverlayChunksLoaded(World world)', 1)[1].split('for (String key : requiredChunks)', 1)[0]
    assert 'gate.layersDescending().get(0).blocks()' in overlay
    assert 'requiredChunks.add((cell.x() >> 4) + ":" + (cell.z() >> 4))' in overlay


def test_hail_uses_projectile_hit_handler_and_reserved_children():
    host = PLUGIN[PLUGIN.index('private UUID hailGroup;'):PLUGIN.index('public boolean canLaunchBoneArrow(')]
    assert 'tag(arrow, EVENT_KIND_PROJECTILE, 6,' in host
    assert 'reserveWaveProjectileGroup(group, count, false, true)' in host
    assert 'releaseUnspawnedReservations(hailGroup)' in host
    assert host.index('tagEventArrowVolley(arrow, hailGroup)') < host.index('trackEventArrow(arrow)')


def test_warden_warning_only_has_one_producer():
    body = PLUGIN[PLUGIN.index('state.attackPattern = WARDEN_SLAM_PATTERN;'):
                  PLUGIN.index('private void finishWardenSlam(')]
    assert 'broadcastSpellVisualCue("sphere"' not in body
    assert 'eventTickCounter % 10' in body and 'spawnPatternRing' in body
