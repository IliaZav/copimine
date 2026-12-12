import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Draw the siege armour and creature directly in the 128-square model UV layout. */
public class ForgeRamAtlas {
    static final BufferedImage skin = new BufferedImage(128,128,BufferedImage.TYPE_INT_ARGB);
    static final int SHADOW=0x100e1b, HIDE=0x39263f, STEEL=0x544565, EDGE=0x99809c,
            GOLD=0xd69356, BONE=0xf7deab, EMBER=0xff633b, RIFT=0xe68cff;
    static int noise(int x,int y) {
        int n=x*3947+y*8233+0x9e3779b9;
        n=(n^(n>>>16))*0x45d9f3b;
        return (n^(n>>>16)) & 15;
    }
    static void dot(int x,int y,int c,int shade) {
        int pixel=0xff000000;
        for(int i=0;i<24;i+=8) pixel|=Math.clamp(((c>>i)&255)+shade,0,255)<<i;
        skin.setRGB(x,y,pixel);
    }
    static void panel(int u,int v,int w,int h,int base) {
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int grain=noise(x+u,y+v)-8+noise((x+u)/3,(y+v)/3)-7;
            int edge=Math.min(Math.min(x,w-1-x),Math.min(y,h-1-y));
            int tone=grain+9-18*y/h;
            int color=base;
            if(base==STEEL) {
                if(edge==0)color=x==0||y==0?EDGE:SHADOW;
                else if(edge==1)color=0x2a2136;
                else if(Math.abs(x-w/2)+Math.abs(y-h/2)==Math.min(w,h)/3)color=RIFT;
                if((x==1||x==w-2)&&(y==1||y==h-2))color=GOLD;
            } else if(base==HIDE){
                if((y+x/3)%9==2)tone+=9;
                if((y+x/3)%9==3)tone-=9;
                if(x==0||x==w-1)tone-=8;
            }
            dot(x+u,y+v,color,tone);
        }
    }
    static void box(int u,int v,int w,int h,int d,int base){
        panel(u+d,v,w,d,base);panel(u+d+w,v,w,d,base);
        panel(u,v+d,d,h,base);panel(u+d,v+d,w,h,base);
        panel(u+d+w,v+d,d,h,base);panel(u+2*d+w,v+d,w,h,base);
    }
    public static void main(String[] args)throws Exception{
        box(0,0,4,8,4,0xb68765);
        box(0,0,16,20,16,HIDE);
        box(64,0,8,37,8,HIDE);box(96,0,8,37,8,HIDE);
        box(0,36,16,3,16,0x23182e);
        box(0,55,14,16,20,HIDE);
        box(0,73,24,16,18,HIDE);
        panel(0,75,68,16,HIDE); panel(68,78,5,10,HIDE);
        box(0,91,24,12,18,HIDE);
        box(74,55,4,14,4,0xdab991);
        panel(16,0,16,16,HIDE);panel(32,36,16,16,HIDE);panel(86,73,20,18,0x2f2537);panel(68,91,56,10,HIDE);
        for(int k=0;k<2;k++){
            int u=64+32*k;
            for(int y:new int[]{15,29,39})panel(u,y,32,4,STEEL);
            for(int i=0;i<24;i++){
                int x=u+10+Math.abs(i%10-5);
                dot(x,9+i,i%7==0?RIFT:0x935477,0);
            }
        }
        // Split bronze visor, inset hot eyes, and luminous fault lines on the cheeks.
        for(int side:new int[]{-1,1}){
            int mid=side<0?23:24;
            for(int i=0;i<8;i++){
                int x=mid+side*i;
                int brow=25-i/3;
                for(int y=17;y<brow;y++)dot(x,y,STEEL,noise(x,y)-14);
                dot(x,brow-1,GOLD,0);dot(x,brow,SHADOW,0);
                if(i>0&&i<7)for(int y=26;y<=29;y++)dot(x,y,SHADOW,0);
                if(i>=2&&i<=5){
                    dot(x,28,EMBER,0);dot(x,27, i==3||i==4?0xfff5dc:0xffae5c,0);
                    dot(x,29,0x7d302b,0);
                }
                if(i==0||i==7)for(int y=16;y<33;y++)dot(x,y,0x997361,noise(x,y)-10);
                if(i==1||i==6)dot(x,32,BONE,0);
            }
            for(int y=17;y<34;y++){
                int x=mid+side*(12+Math.abs(y%9-4)/2);
                dot(x,y,0x8d456e,0);dot(x+side,y,y%5==1?BONE:RIFT,-25);
            }
        }
        for(int y=0;y<5;y++)for(int x=-2;x<=2;x++)
            if(Math.abs(x)+Math.abs(y-2)<=2)dot(23+x,18+y, x==0&&y==2?BONE:RIFT,0);
        for(int x=0;x<64;x++)for(int y:new int[]{79,87,111,118})
            dot(x,y,x%8==2?GOLD:0x796078,noise(x,y)-7);
        panel(110,48,14,12,STEEL);panel(96,118,9,2,STEEL);panel(0,121,60,1,0x21172c);
        box(92,48,3,11,6,STEEL);box(110,48,3,6,6,STEEL);
        box(62,104,3,13,10,STEEL);box(88,104,2,13,2,0xa36b4d);
        box(96,104,11,12,2,STEEL);
        for(int y=0;y<10;y++){
            int dx=Math.abs(5-y)/2;
            for(int x:new int[]{66,79,103})for(int sign:new int[]{1,-1})
                dot(x+dx*sign,(x==103?107:115)+y,dx==0?BONE:EMBER,0);
        }
        for(String target:args)ImageIO.write(skin,"png",Path.of(target).toFile());
    }
}
