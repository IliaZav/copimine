package me.copimine.client.finalrift;
import java.util.ArrayList;import net.minecraft.world.phys.Vec3;import me.copimine.fabric.finalrift.FractureFrame;
// Geometry section from the original FractureClient.draw; only the level/submit collector is replaced by a frame and a sink.
// Reference class SHA256 a834a1b4dec859f02e69a67ae56c6a2d97cd51070f09602336e567dfe7c439a3
public final class ReplayBeamNative{
 public interface Sink {void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int argb);}
 public static void draw(FractureFrame fractureFrame,FractureFrame prev,double received,double d,Sink sink){int n,n2;Vec3 vec32;
double d2 = Math.clamp((d - received + 1.0) / 2.0, 0.0, 1.0);
        Vec3 vec33 = prev.start().lerp(fractureFrame.start(), d2);
        Vec3 vec34 = prev.end().lerp(fractureFrame.end(), d2);
        Vec3 vec35 = vec34.subtract(vec33);
        double d3 = vec35.length();
        if (d3 < 0.1) {
            return;
        }
        vec35 = vec35.scale(1.0 / d3);
        Vec3 vec36 = new Vec3(Math.cos(fractureFrame.yaw()), 0.0, Math.sin(fractureFrame.yaw()));
        Vec3 vec37 = new Vec3(-Math.sin(fractureFrame.yaw()), 0.0, Math.cos(fractureFrame.yaw()));
        ArrayList<FractureClient.Face> arrayList = new ArrayList<FractureClient.Face>(1400);
        double d4 = (double)fractureFrame.age() + Math.clamp(d - received, 0.0, 4.0);
        double d5 = fractureFrame.kind() == 1 ? FractureClient.ease((d4 - 4.0) / 31.0) : 1.0;
        Vec3 vec38 = vec33.add(vec37.scale(0.06));
        for (n2 = 0; n2 < 5; ++n2) {
            int[] nArray = new int[]{-1, 1};
            n = nArray.length;
            for (int i = 0; i < n; ++i) {
                int n3 = nArray[i];
                FractureClient.rib(arrayList, vec38, vec36, vec37, FractureClient.ease((d5 - 0.058 * (double)n2) / (1.0 - 0.058 * (double)n2)), 0.38 - (double)n2 * 0.174, n3, n2);
            }
        }
        FractureClient.heart(arrayList, vec38.add(vec37.scale(0.25)), vec36, vec37, (0.85 + 0.43 * d5) * (1.0 + 0.16 * Math.pow(0.5 + 0.5 * Math.cos(d4 * 0.34), 12.0) + 0.08 * Math.pow(0.5 + 0.5 * Math.cos(d4 * 0.34 - 1.6), 16.0)), d4);
        
        for (n2 = 0; n2 < 9; ++n2) {
            double d6 = Math.PI * 2 * (double)n2 / 9.0 + d4 * 0.019;
            Vec3 vec39 = vec36.scale(Math.cos(d6)).add(0.0, Math.sin(d6), 0.0);
            Vec3 vec310 = vec38.add(vec39.scale(0.34)).subtract(vec37.scale(0.14));
            vec32 = vec38.add(vec39.scale(0.54 + 0.53 * d5)).add(vec37.scale(0.11));
            Vec3 vec311 = vec38.add(vec39.scale(0.26 + 0.96 * d5)).add(vec37.scale(0.48 + 0.19 * Math.cos(d4 * 0.09 + (double)n2)));
            FractureClient.tube(arrayList, vec310, vec32, 0.115, 0.145, 5, FractureClient.rgb(3152954, 1.0), d6);
            FractureClient.tube(arrayList, vec32, vec311, 0.145, 0.004, 5, FractureClient.rgb(8729684, 1.0), d6);
            FractureClient.tube(arrayList, vec32.add(vec39.scale(0.148)), vec311, 0.034, 0.002, 3, FractureClient.rgb(16729708, 0.8), d6);
        }
        if (fractureFrame.kind() == 2) {
            Vec3 vec312;
            double d7;
            int n4;
            Vec3 vec313;
            double d8;
            Vec3 vec314 = vec35.cross(Math.abs(vec35.y) > 0.92 ? vec36 : new Vec3(0.0, 1.0, 0.0)).normalize();
            Vec3 vec315 = vec35.cross(vec314).normalize();
            Vec3 vec316 = vec33.add(vec35.scale(0.31));
            double d9 = FractureClient.ease((d4 - 39.0) / 5.0);
            int n5 = Math.max(2, Math.min(32, (int)Math.ceil(d3 / 2.0)));
            double d10 = 0.84 + 0.16 * Math.sin(d4 * 0.25);
            for (int i = 0; i < 8; ++i) {
                d8 = (double)i * Math.PI / 4.0 - d4 * 0.043;
                double d11 = d9 * (0.67 + 0.34 * d10 + 0.19 * Math.sin(d4 * 0.31 + 3.0 * d8));
                Vec3 vec317 = FractureClient.plane(vec316, vec314, vec315, d8, 0.38 * d9);
                vec313 = FractureClient.plane(vec316.add(vec35.scale(0.45)), vec314, vec315, d8 + 0.19, d11);
                FractureClient.tube(arrayList, vec317, vec313, 0.064 * d9, 0.047 * d9, 4, FractureClient.rgb(16762874, 0.82), d8);
                FractureClient.tube(arrayList, vec313, FractureClient.plane(vec316.add(vec35.scale(1.48)), vec314, vec315, d8 + 0.45, 0.76 * d11), 0.047 * d9, 0.003, 3, FractureClient.rgb(8642303, 0.74), d8);
            }
            FractureClient.ring(arrayList, vec316, vec314, vec315, (0.44 + 0.16 * d10) * d9, 0.052 * d9, 12, d4 * 0.09, FractureClient.rgb(13008383, 0.78 * d9));
            FractureClient.ring(arrayList, vec316.add(vec35.scale(0.24)), vec314, vec315, (0.24 + 0.1 * d10) * d9, 0.034 * d9, 10, -d4 * 0.14, FractureClient.rgb(0x88EFFF, 0.92 * d9));
            Vec3 vec318 = vec316;
            d8 = 0.2;
            for (n4 = 1; n4 <= n5; ++n4) {
                d7 = (double)n4 / (double)n5;
                vec313 = vec33.lerp(vec34, d7);
                double d12 = 1.02 + 0.32 * Math.sin(d7 * Math.PI) + 0.025 * Math.sin(d7 * 19.0 - d4 * 0.24);
                FractureClient.tube(arrayList, vec318, vec313, d8 * d9, d12 * d9, 10, FractureClient.rgb(7747790, 0.32), 0.13);
                FractureClient.tube(arrayList, vec318, vec313, d8 * 0.59 * d9, d12 * 0.59 * d9, 8, FractureClient.rgb(8811497, 0.62), 0.22);
                FractureClient.tube(arrayList, vec318, vec313, d8 * 0.37 * d9, d12 * 0.37 * d9, 8, FractureClient.rgb(16771837, 1.0), 0.08);
                for (int i = 0; i < 3; ++i) {
                    double d13;
                    double d14;
                    double d15 = i == 2 ? Math.PI * 10 : Math.PI * 6;
                    double d16 = i == 2 ? -0.18 : -0.11;
                    double d17 = d14 = i == 2 ? 1.5707963267948966 : (double)i * Math.PI;
                    double d18 = i == 2 ? 1.12 : (i == 0 ? 0.9 : 0.95);
                    double d19 = ((double)n4 - 1.0) / (double)n5 * d15 + d4 * d16 + d14;
                    double d20 = d7 * d15 + d4 * d16 + d14;
                    Vec3 vec319 = FractureClient.plane(vec318, vec314, vec315, d19, d8 * d18);
                    Vec3 vec320 = FractureClient.plane(vec313, vec314, vec315, d20, d12 * (i == 2 ? 1.12 : 0.95));
                    double d21 = i == 2 ? 0.024 : 0.04;
                    double d22 = d13 = i == 2 ? 0.02 : 0.035;
                    int n6 = i == 0 ? FractureClient.rgb(12748287, 0.77) : (i == 1 ? FractureClient.rgb(10479103, 0.77) : FractureClient.rgb(8319743, 0.88));
                    FractureClient.tube(arrayList, vec319, vec320, d21 * d9, d13 * d9, 3, n6, d7);
                }
                vec318 = vec313;
                d8 = d12;
            }
            for (n4 = 0; n4 < 3; ++n4) {
                d7 = ((d4 * 0.015 + (double)n4 / 3.0) % 1.0 + 1.0) % 1.0;
                double d23 = 0.8 + 0.22 * Math.sin(Math.PI * d7);
                vec312 = vec33.lerp(vec34, d7);
                FractureClient.ring(arrayList, vec312, vec314, vec315, d23, 0.053, 10, 0.0, FractureClient.rgb(11236090, 0.6));
            }
            double d24 = 0.8 + 0.28 * Math.sin(d4 * 0.31);
            FractureClient.ring(arrayList, vec34, vec314, vec315, (0.78 + 0.22 * d24) * d9, 0.058 * d9, 14, -d4 * 0.12, FractureClient.rgb(11564287, 0.8 * d9));
            FractureClient.ring(arrayList, vec34.subtract(vec35.scale(0.18)), vec314, vec315, (0.44 + 0.18 * d24) * d9, 0.04 * d9, 10, d4 * 0.19, FractureClient.rgb(15268351, 0.94 * d9));
            for (int i = 0; i < 6; ++i) {
                double d25 = (double)i * Math.PI / 3.0 + d4 * 0.075;
                vec312 = FractureClient.plane(vec34, vec314, vec315, d25, 0.32 * d9);
                Vec3 vec321 = FractureClient.plane(vec34, vec314, vec315, d25, (1.15 + 0.45 * d24) * d9).subtract(vec35.scale(0.25));
                FractureClient.tube(arrayList, vec312, vec321, 0.036 * d9, 0.01 * d9, 3, FractureClient.rgb(i % 2 == 0 ? 8319743 : 15915263, 0.86 * d9), d25);
            }
        } else {
            double d26 = FractureClient.ease(d4 / 40.0);
            for (n = 0; n < 3; ++n) {
                double d27 = (double)n * 2.094 + d4 * 0.078;
                vec32 = vec33.add(vec36.scale(Math.cos(d27) * (0.83 - 0.39 * d26))).add(0.0, Math.sin(d27) * 0.68, 0.0).add(vec37.scale(0.3));
                FractureClient.tube(arrayList, vec32, vec33.add(vec37.scale(0.37)), 0.032, 0.013, 4, FractureClient.rgb(13737205, 0.38 + 0.45 * d26), d27);
            }
        }
         for(var q:arrayList)sink.quad(q.a(),q.b(),q.c(),q.d(),q.tint());}
}
