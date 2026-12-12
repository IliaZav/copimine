"""Sample the production vault descent without loading a server or a world."""
from pathlib import Path
import subprocess

from tests.test_wave_navigation_adapter import extract


def test_vault_front_reaches_all_eight_sectors_then_returns_without_touching_protected_cells(tmp_path):
    root = Path(__file__).resolve().parents[1]
    source = (root / "copimine-end-event/src/me/copimine/endevent/LastSealArenaReveal.java").read_text("utf8")
    probe = tmp_path / "VaultFront.java"
    probe.write_text(r'''
import java.util.function.Predicate;

class VaultFront {
    record Plan(int x, int z, int radius, int floor) {
''' + extract(source.replace("        boolean horizontal(", "    private boolean horizontal("), "boolean horizontal(double px, double pz)") + r'''
    }
    record Square(int maxY) {}
    record Location(World world, double x, double y, double z) {
        double getX(){return x;} double getY(){return y;} double getZ(){return z;}
        int getBlockX(){return (int)Math.floor(x);} int getBlockZ(){return (int)Math.floor(z);}
        Location getBlock(){
            if(!world.isChunkLoaded(getBlockX() >> 4,getBlockZ() >> 4)) throw new AssertionError("chunk load");
            return this;
        }
        boolean isPassable(){return !world.blocked || x<20;}
    }
    enum Particle { DUST, END_ROD }
    int FISSURE_DEPTH, FISSURE_EDGE;
    long owner = 5;
    Plan plan = new Plan(0,0,45,72);
    Square square = new Square(109);
    boolean protects(Location p,long id){return p.world.blocked && p.z>19;}
    class World {
        boolean blocked;
        boolean isChunkLoaded(int x,int z){return !blocked || x>=-1;}
        int count, sectors;
        double maxRadius, maxHeight;
        void spawnParticle(Particle kind,Location p,int n,double... args){
            if(!p.isPassable() || protects(p,owner) || blocked && p.z < -15
                    || !plan.horizontal(p.x,p.z) || p.y<=73 || p.y>=square.maxY()) throw new AssertionError(p);
            count+=n;
            double radius=Math.hypot(p.x-.5,p.z-.5);
            maxRadius=Math.max(radius,maxRadius);
            maxHeight=Math.max(p.y,maxHeight);
            if(radius>=plan.radius()*.9 && p.y<75){
                sectors|=1<<Math.floorMod((int)Math.floor(Math.atan2(p.z-.5,p.x-.5)*4/Math.PI),8);
            }
        }
    }
''' + extract(source, "void outerRupture(") + r'''
    void run(boolean blocked) {
        World w=new World();
        w.blocked=blocked;
        if(blocked) square=new Square(90);
        for(int tick=10;tick<=240;tick+=5){
            w.count=0;
            w.maxRadius=0;
            outerRupture(w,tick,p->blocked && p.z < -15);
            if(w.count>88 || tick==240 && (w.maxRadius>.01 || w.count>4)) throw new AssertionError("particle budget");
            if(tick==215 && (w.maxRadius>=plan.radius()*.85 || w.count==0)) throw new AssertionError("recall");
        }
        if(!blocked && (w.sectors!=255 || w.maxHeight<99)) throw new AssertionError("missing sector or vault");
        if(blocked && w.maxHeight<86) throw new AssertionError("low ceiling");
    }
    public static void main(String[] args){ new VaultFront().run(false); new VaultFront().run(true); }
}
''', "utf8")
    subprocess.run(["javac", "-proc:none", str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "VaultFront"], check=True)
