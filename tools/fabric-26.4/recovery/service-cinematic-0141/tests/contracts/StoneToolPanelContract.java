package me.copimine.client;
public final class StoneToolPanelContract {
    private static void ok(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        for(int w:new int[]{256,285,320,427,640,854})for(int h:new int[]{150,160,213,240,360,480}){
            var g=StoneToolPanel.fit(w,h);
            ok(g.left()>=0&&g.top()>=0&&g.left()+g.width()<=w&&g.top()+g.height()<=h);
            ok(g.inner()>=224&&g.buttonH()>=11);
            for(int i=1;i<8;i++)ok(g.row(i-1)+g.buttonH()<g.row(i));
            ok(g.row(7)+g.buttonH()<=g.top()+g.height()-4);
        }
        check("5000",3500,"cmworld border set 5000",false);
        check("1000",3500,"cmworld border set 1000 confirm",true);
        check("100000",60000,"cmworld border set 100000",false);
        for(String v:new String[]{"","700","100001","10000.0","99999999999","-2000","1 000","3500"}){
            ok(StoneToolPanel.radius(v,3500).command().isEmpty());
        }
        ok(StoneToolPanel.dimCommand("nether",true).equals("cmworld nether close confirm"));
        ok(StoneToolPanel.dimCommand("end",false).equals("cmworld end open"));
        System.out.println("STONE_TOOL_PANEL_CONTRACT_PASS grid=36 exactWire=true");
    }
    private static void check(String n,int old,String wire,boolean risk){
        var c=StoneToolPanel.radius(n,old);
        ok(c.command().equals(wire)&&c.risk()==risk);
    }
}
