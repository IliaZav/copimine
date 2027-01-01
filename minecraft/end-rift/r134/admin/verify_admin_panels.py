from pathlib import Path
import argparse,re,subprocess,tempfile
base=Path(__file__).resolve().parent
parser=argparse.ArgumentParser(description='Run R134 headless admin-panel source checks.')
parser.add_argument('--jdk',type=lambda s:Path(s).resolve(),required=True)
parser.add_argument('--tree',type=lambda s:Path(s).resolve(),default=base.parents[1])
a=parser.parse_args()
tree=a.tree
jdk=a.jdk/'bin'
old=(tree/'r115/tests/verify_panels115.py').read_text('utf-8')
doubles=old.split('doubles = """',1)[1].split('"""',1)[0]
doubles=doubles.replace('boolean isLeftMouse(){return true;}','boolean isLeftMouse(){return true;} boolean isMouse4(){return false;} boolean isMouse5(){return false;}')
doubles=doubles.replace('record KeyEvent(int key){}','record KeyEvent(int key){boolean hasAltDown(){return false;} boolean hasControlDown(){return false;}}')
doubles=doubles.replace('void clearWidgets(){}','void clearWidgets(){} void setFocused(EditBox e){}')
doubles=doubles.replace('static String nameOf(String id){','static String perkSummary(Object o){return "perk";} static String tripSummary(Object o){return "trip";} static String nameOf(String id){')
doubles=doubles.replace('Map<String, Object> ITEMS','Map<String, Drug> ITEMS').replace('new Object()); ITEMS.put','new Drug()); ITEMS.put').replace('new Object()); }','new Drug()); }').replace('class NarcoticsModule {','class NarcoticsModule { static class Drug { Object type(){return this;} }')
doubles+='\nrecord DeskFrame(int request,String info,String data){}\n'
src='\n'.join([(tree/'r131/client/me/copimine/client/admin/WorkshopScreen.java').read_text('utf-8'),(base/'src/me/copimine/client/admin/AdminHubScreen.java').read_text('utf-8')])
src=re.sub(r'(?m)^(package|import) .*;$','',src)
src=src.replace('public abstract class','abstract class').replace('public final class','final class').replace('net.minecraft.client.Minecraft','Minecraft')
wire=(tree/'r109/src/me/copimine/fabric/admin/AdminHubWire.java').read_text('utf-8')
frames=''.join(re.search('public record '+name+r'\([^)]*\)',wire,re.S).group()+'{}' for name in ['PlayerRow','AppealRow','SyncFrame','ConfirmDimension'])
items=','.join(i+'=new Item()' for i in sorted(set(re.findall(r'Items\.([A-Z_]+)',src))))
oldtrial=old.split('trial = """',1)[1].split('"""',1)[0]
prefix=oldtrial.split(' public static void main(String[] args){',1)[0]
trial=prefix+r'''
 static Object get(Object a,String field)throws Exception {
   var f=a.getClass().getDeclaredField(field);f.setAccessible(true);return f.get(a);
 }
 static void jump(AdminHubScreen a,int tab,int group)throws Exception {
   var m=a.getClass().getDeclaredMethod("jump",int.class,int.class);m.setAccessible(true);m.invoke(a,tab,group);
 }
 static void loadFinance(AdminHubScreen a,AdminHubWire.PlayerRow row)throws Exception{
   var m=a.getClass().getDeclaredMethod("loadFinance",AdminHubWire.PlayerRow.class);m.setAccessible(true);m.invoke(a,row);
 }
 static void require(boolean b,String why){if(!b)throw new AssertionError(why);}
 public static void main(String[] args)throws Exception{
  for(int w:new int[]{320,427,512,854,1366}){
   int h=Math.max(240,w*9/16);
   AdminHubScreen a=new AdminHubScreen(state(0,true));size(a,w,h);
   for(int tab=0;tab<8;tab++){
     int groups=switch(tab){case 2,7->3;case 3,5,6->4;default->1;};
     for(int group=0;group<groups;group++){
       jump(a,tab,group);draw(a);
       require((int)get(a,"tab")==tab && (int)get(a,"group")==group,"tab lost "+tab+"/"+group);
     }
   }
   jump(a,1,0);draw(a);
   var row=state(1,true).players().getFirst();
   var select=a.getClass().getDeclaredMethod("selectPlayer",String.class,boolean.class);
   select.setAccessible(true);select.invoke(a,row.uuid(),false);draw(a);
   var section=a.getClass().getDeclaredMethod("section",int.class);section.setAccessible(true);
   for(int g=0;g<7;g++){section.invoke(a,g);draw(a);}
   jump(a,6,3);draw(a);
   loadFinance(a,null);
   String request=AdminHubClient.sent.removeFirst();
   require(request.startsWith("cmadmin finance "),"finance command missing");
   int id=Integer.parseInt(request.split(" ")[2]);
   a.offerDeskReport(new DeskFrame(id+1,"","wrong"));require((int)get(a,"financeRequest")==id,"stale reply accepted");
   a.offerDeskReport(new DeskFrame(id,"not-this-target","wrong"));require((int)get(a,"financeRequest")==id,"wrong account reply accepted");
   a.offerDeskReport(new DeskFrame(id,"","bank report test"));draw(a);
   require(get(a,"financeReport").toString().contains("bank report test"),"matching report was lost");
   loadFinance(a,row);request=AdminHubClient.sent.removeFirst();
   require(request.endsWith(" Tester"),"account command missing");
   id=Integer.parseInt(request.split(" ")[2]);
   a.offerDeskReport(new DeskFrame(id,"wrong-target","wrong"));require((int)get(a,"financeRequest")==id,"wrong target accepted");
   a.offerDeskReport(new DeskFrame(id,row.uuid(),"private report"));draw(a);
   require(get(a,"financeReport").toString().contains("private report"),"account report lost");
   a.applySync(state(-1,true));draw(a);require((int)get(a,"tab")==6&&(int)get(a,"group")==3,"refresh moved current tab");
   require(AdminHubClient.sent.isEmpty(),"unexpected actions fired");
   System.out.println("ADMIN_SCREEN "+w+"x"+h+" PASS all 8 tabs, 7 player groups, finance correlation");
  }
  System.out.println("ADMIN_PANEL_PASS clientLaunched=false");
 }
}
'''
with tempfile.TemporaryDirectory(prefix='panel-',dir=base) as temp:
 f=Path(temp)/'Trial.java';f.write_text(doubles+'class Items {static Item '+items+';} class AdminHubWire {'+frames+'}\n'+src+trial,'utf-8')
 subprocess.run([str(jdk/'javac'),'-encoding','UTF-8','--release','25',str(f)],check=True)
 subprocess.run([str(jdk/'java'),'-ea','-cp',temp,'Trial'],check=True)


