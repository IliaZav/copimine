package me.copimine.client;

import me.copimine.fabric.ServiceUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** Small client-only surface for the two world-building tools. Coordinates are logical pixels. */
public final class StoneToolPanel {
    public static final int PAPER=0xffffefd3, MUTED=0xffbab8a6, GOLD=0xffefc579, GREEN=0xff8ad9b4, WARN=0xfff39e82;
    public static final int PLATE=0xff252521, INSET=0xff181b18, IRON=0xff514b3d, RULE=0xff42443a;
    private static final int HEADER=0xff302d24;
    private StoneToolPanel(){}
    public record Grid(int left,int top,int width,int height,int step){
        public int row(int i){return top+30+step*i;}
        public int inner(){return width-20;}
        public int near(){return left+10;}
        public int buttonH(){return step-3;}
        public int lineY(int i){return row(i)+(buttonH()-8)/2;}
    }
    public static Grid fit(int w,int h){
        int ww=Math.min(w-12,316),step=Math.clamp((h-38)/8,14,24),hh=34+step*8;
        return new Grid((w-ww)/2,(h-hh)/2,ww,hh,step);
    }
    public record RadiusChange(String command,String title,String detail,boolean risk){ }
    public static String dimCommand(String id,boolean open){
        if(!"nether".equals(id)&&!"end".equals(id))throw new IllegalArgumentException("Invalid dimension control");
        return "cmworld "+id+(open?" close confirm":" open");
    }
    public static RadiusChange radius(String value,int current){
        if(!ServiceUi.amount(value,100_000)||Integer.parseInt(value)<1000)
            return new RadiusChange("","Радиус от 1 000 до 100 000","Введите целое число в блоках.",true);
        int n=Integer.parseInt(value);
        if(n==current)return new RadiusChange("","Такой радиус уже установлен","Введите другое значение.",false);
        boolean risk=n<current;
        return new RadiusChange("cmworld border set "+n+(risk?" confirm":""),
            (risk?"Сузить до ":"Расширить до ")+number(n)+" блоков",
            risk?"Игроков за новой границей вернёт сервер.":"Сервер применит новый радиус.",risk);
    }
    public static String number(long value){
        return String.format(java.util.Locale.ROOT,"%,d",value).replace(',',' ');
    }
    public static String clip(Font font,String text,int max){
        if(max<=font.width("…"))return "";
        return font.width(text)<=max?text:font.plainSubstrByWidth(text,max-font.width("…"))+"…";
    }
    public static void shell(GuiGraphicsExtractor g,Font f,Grid a,String title,String sub,int accent){
        int x=a.left,y=a.top,r=x+a.width,b=y+a.height;
        g.fill(x-1,y-1,r+1,b+1,0xff121410);
        g.fill(x,y,r,b,IRON);
        g.fill(x+1,y+1,r-1,b-1,PLATE);
        g.fill(x+2,y+2,r-2,y+26,HEADER);
        g.fill(x+10,y+25,r-10,y+26,accent);
        for(int rx:new int[]{x+4,r-7})for(int ry:new int[]{y+5,b-8}){
            g.fill(rx,ry,rx+3,ry+3,0xff645445);
            g.fill(rx,ry,rx+1,ry+1,0xff9f895e);
        }
        g.text(f,clip(f,title,a.inner()),x+10,y+5,PAPER);
        g.text(f,clip(f,sub,a.inner()),x+10,y+16,accent);
    }
    public static void well(GuiGraphicsExtractor g,int x,int y,int w,int h){
        g.fill(x,y,x+w,y+h,RULE);
        g.fill(x+1,y+1,x+w-1,y+h-1,INSET);
    }
    public static void field(GuiGraphicsExtractor g,EditBox e){
        int x=e.getX(),y=e.getY(),r=x+e.getWidth(),b=y+e.getHeight();
        g.fill(x-3,y,r+3,b,e.isFocused()?GOLD:IRON);
        g.fill(x-2,y+1,r+2,b-1,INSET);
    }
    public static void tip(Button b,String text){b.setTooltip(Tooltip.create(Component.literal(text)));}
    /** Borderless vanilla text box, with the draw baseline centered in its unchanged hit area. */
    public static final class ToolField extends EditBox {
        public ToolField(Font font,int x,int y,int w,int h,Component label){
            super(font,x,y,w,h,label);
            setBordered(false);
            setTextColor(PAPER);
        }
        @Override public void extractWidgetRenderState(GuiGraphicsExtractor g){
            var pose=g.pose();
            pose.pushMatrix();
            try{
                pose.translate(0,(getHeight()-8)/2);
                super.extractWidgetRenderState(g);
            }finally{pose.popMatrix();}
        }
    }
    public static final class ToolButton extends Button {
        private final Font font;
        private final int accent;
        private final boolean emphatic;
        public ToolButton(Font font,int x,int y,int w,int h,String label,int accent,boolean emphatic,Runnable action){
            super(x,y,w,h,Component.literal(label),b->action.run(),DEFAULT_NARRATION);
            this.font=font;this.accent=accent;this.emphatic=emphatic;
        }
        @Override protected void extractContents(GuiGraphicsExtractor g){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight(),r=x+w,b=y+h;
            boolean hot=active&&(isHovered()||isFocused());
            int edge=hot?accent:active?(emphatic?0xff796449:IRON):0xff35362e;
            int face=hot?0xff3e3a2d:active?(emphatic?0xff393328:0xff302e27):0xff24251f;
            g.fill(x,y,r,b,edge);
            g.fill(x+1,y+1,r-1,b-1,face);
            g.fill(x+2,b-2,r-2,b-1,0xff1d201b);
            if(isFocused()&&active)g.fill(x,y+2,x+2,b-2,accent);
            String text=clip(font,getMessage().getString(),w-6);
            g.text(font,text,x+(w-font.width(text))/2,y+(h-8)/2,active?PAPER:MUTED);
        }
    }
}
