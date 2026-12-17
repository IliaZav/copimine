package me.copimine.fabric;

/** The leading edge is shared by the hit test and by the client ribbon. */
public final class GuardianArc {
    public static final int TICKS=44;
    public static final double TAU=Math.PI*2;
    public static double heading(double start,double age){
        return start+TAU*Math.clamp(age/TICKS,0,1);
    }
    public static boolean intersects(double dx,double dz,double height,double start,double reach,int tick){
        double r=Math.hypot(dx,dz);
        if(tick<1 || tick>TICKS || height>.96 || height< -1.6 || r<2.1 || r>reach)return false;
        double middle=heading(start,tick-.5);
        double delta=Math.IEEEremainder(Math.atan2(dz,dx)-middle,TAU);
        return Math.abs(delta)<=Math.PI/TICKS+Math.atan2(.55,r);
    }
    private GuardianArc(){}
}
