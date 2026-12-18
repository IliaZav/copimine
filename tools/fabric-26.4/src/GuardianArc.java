package me.copimine.fabric;

/** The leading edge is shared by the hit test and by the client ribbon. */
public final class GuardianArc {
    public static final int WARNING=45,TICKS=44,RECOVERY=20;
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
    /** The temporary model follows the damaging edge, not its own timer. */
    public static double shape(double age){
        if(age<WARNING)return smooth((age-24)/(WARNING-24));
        if(age<WARNING+TICKS)return 1;
        return 1-smooth((age-WARNING-TICKS)/RECOVERY);
    }
    private static double smooth(double value){double x=Math.clamp(value,0,1);return x*x*(3-2*x);}
    private GuardianArc(){}
}
