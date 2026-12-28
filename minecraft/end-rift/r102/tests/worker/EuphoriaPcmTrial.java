package me.copimine.client;
import java.util.Arrays;
/** Synthetic signed PCM only; no human voice or assets. */
public final class EuphoriaPcmTrial {
    public static void main(String[] args) {
        short[] all = new short[65536]; for (int i=0;i<all.length;i++) all[i]=(short)(i-32768);
        short[] modified=EuphoriaTimbre.process(all); int changed=0, peakError=0;
        for (int i=0;i<all.length;i++) {
            if (i>0 && modified[i]<modified[i-1]) throw new AssertionError("foldback/clipping");
            if (Math.abs(modified[i])>1.101*Math.abs((int)all[i])+1 || (all[i]==0 && modified[i]!=0)) throw new AssertionError("lift bound");
            if (all[i]!=modified[i]) changed++; peakError=Math.max(peakError,Math.abs((int)modified[i]-all[i]));
        }
        if (changed<60000||modified[0]!=Short.MIN_VALUE||modified[65535]!=Short.MAX_VALUE) throw new AssertionError("invalid endpoints");
        short[] signal=new short[2305]; for(int i=0;i<signal.length;i++)signal[i]=(short)(10200*Math.sin(i*.039)+2300*Math.sin(i*.07));
        short[] one=EuphoriaTimbre.process(signal); double dry=0,wet=0; for(int i=0;i<one.length;i++){dry+=(long)signal[i]*signal[i];wet+=(long)one[i]*one[i];}
        var a=EuphoriaTimbre.process(Arrays.copyOfRange(signal,0,731)); var b=EuphoriaTimbre.process(Arrays.copyOfRange(signal,731,signal.length));
        for(int i=0;i<one.length;i++) if(one[i]!=(i<731?a[i]:b[i-731])) throw new AssertionError("boundary pop");
        if(!Arrays.equals(new short[960],EuphoriaTimbre.process(new short[960])))throw new AssertionError("voice tail");
        System.out.printf("EUPHORIA_PCM samples=65536 changed=%d maxDelta=%d syntheticSpeechRmsRatio=%.4f split=identical silence=exact%n",changed,peakError,Math.sqrt(wet/dry));
    }
}
