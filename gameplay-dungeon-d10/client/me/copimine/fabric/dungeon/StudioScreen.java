package me.copimine.fabric.dungeon;
import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import static me.copimine.client.StoneToolPanel.*;
/** Same in-game visual language as the existing editor; search + native previews, no mock data. */
final class StudioScreen extends Screen {
 private int tab,offset,waveIndex;private boolean modalWaiting;private String search="",area="",mob="zombie";
 private static final String[] TABS={"Зоны","Комнаты","Мобы","Сундук"};
 private int x,y,w,h,split,rx,rw,rowH;private EditBox filter;private String modal="",confirm="";
 private List<EditBox> fields=List.of();private List<String> fieldNames=List.of();private String local="";
 StudioScreen(){super(Component.literal("Редактор маршрутов"));}
 void update(){if(modalWaiting){modalWaiting=false;
   if(d()!=null&&d().notice().startsWith("Ошибка:")){local=d().notice();return;}
   modal="";local="";rebuildWidgets();}else if(modal.isEmpty())rebuildWidgets();}
 private StudioFrame.Data d(){return StudioClient.data;}
 private StudioFrame.Room room(){var d=d();return d==null?null:d.rooms().stream().filter(q->q.id().equals(d.selected())).findFirst().orElse(null);}
 private StudioFrame.Area zone(){return d().areas().stream().filter(q->(q.kind()+"."+q.name()).equals(area)).findFirst().orElse(null);}
 private void send(String s){StudioClient.command(s);}
 private void commandAndClose(String s){onClose();StudioClient.nativeCommand(s);}
 private Button btn(int a,int b,int c,int height,String label,int accent,boolean main,Runnable f){return addRenderableWidget(new ToolButton(font,a,b,c,height,label,accent,main,f));}
 private void action(String name,Runnable task){confirm="";task.run();}
 private static String label(String role){return switch(role){case "zombie"->"Зомби";case "skeleton"->"Скелет";case "spider"->"Паук";case "marksman"->"Заражённый стрелок";case "archmage"->"Архимаг";case "warden"->"Хранитель Энда";default->role;};}
 private List<String> all(){
   if(d()==null)return List.of();
   var q=search.toLowerCase(Locale.ROOT);
   return (switch(tab){
     case 0->d().areas().stream().map(a->a.kind()+"."+a.name()).toList();
     case 1->d().rooms().stream().map(StudioFrame.Room::id).toList();
     case 2->DungeonMobRules.NAMES;default->List.<String>of();
   }).stream().filter(v->v.toLowerCase(Locale.ROOT).contains(q)||tab==2&&label(v).toLowerCase(Locale.ROOT).contains(q)).toList();
 }
 private void rebuild(){rebuildWidgets();}
 private void form(String type,List<String> names,List<String> values){modalWaiting=false;modal=type;fieldNames=names;local="";initial=values;rebuild();}
 private List<String> initial=List.of();
 private List<String> options(int i){
    String n=fieldNames.get(i).toUpperCase(Locale.ROOT);
    if(modal.equals("role"))return List.of("SMALL","OUTER","ENTRY_CORRIDOR","DESTROY_SECTION","SAFE_APPROACH","PROTECTED_ROUTE","VICTORY_ROUTE","NONE");
    if(modal.equals("wave")||modal.equals("replace")){if(i==2)return DungeonMobRules.NAMES;if(i>2)return List.of();}
    String kind=n.startsWith("GATE")?"GATE":n.startsWith("ROOM")?"ROOM":n.startsWith("TRIGGER")?"TRIGGER":n.startsWith("EXIT")?"EXIT":n.startsWith("WAVE")?"WAVE":n.startsWith("SPAWN")?"SPAWN":"";
    if(kind.isEmpty())return List.of();
    var opts=new ArrayList<String>();if(n.contains(" / -"))opts.add("-");
    for(var a:d().areas())if(a.kind().equals(kind)&&a.enabled()!=kind.equals("GATE"))opts.add(a.name());
    return opts;
 }
 private void makeForm(){
   var list=new ArrayList<EditBox>();
   int columns=fieldNames.size()>5?2:1, cw=(w-24)/columns, yy=y+49;
   for(int i=0;i<fieldNames.size();i++){int row=i/columns,col=i%columns;var choices=options(i);var e=new ToolField(font,x+12+col*cw,yy+row*27,cw-8-(choices.isEmpty()?0:22),16,Component.literal(fieldNames.get(i)));
      e.setMaxLength(100);e.setValue(initial.get(i));e.setHint(Component.literal(fieldNames.get(i)));list.add(addRenderableWidget(e));if(!choices.isEmpty())btn(x+12+col*cw+cw-29,yy+row*27,20,16,"›",GOLD,false,()->{int at=choices.indexOf(e.getValue());e.setValue(choices.get(at<0?0:(at+1)%choices.size()));});}
   fields=List.copyOf(list);
   btn(x+12,y+h-26,92,18,"Назад",GOLD,false,()->{modal="";local="";rebuild();});
   btn(x+w-116,y+h-26,104,18,modal.equals("clone")?"Предпросмотр":"Сохранить",GREEN,true,this::submitForm);
 }
 private void submitForm(){
   var a=fields.stream().map(EditBox::getValue).map(String::strip).toList();
   if(modalWaiting)return;
   if(a.stream().anyMatch(v->v.isEmpty()||v.chars().anyMatch(Character::isWhitespace))){local="Заполните поля без пробелов";return;}
   String op=switch(modal){case "new"->"draft";case "rebind"->"rebind";case "reward-at"->"reward-at";case "clone"->"clone-preview";case "wave"->"wave";case "replace"->"wave-replace";case "chest"->"chest-preview";case "role"->"arena-role";case "reward"->"reward";default->"";};
   if(op.isEmpty())return;
   if(modal.equals("reward-at")&&a.getFirst().equals("-")){var selected=room();if(selected!=null){modalWaiting=true;send("reward "+selected.id()+" -");}return;}
   var q=room();String prefix=switch(modal){case "wave","replace","reward","reward-at","rebind"->q==null?"":q.id()+" "+(modal.equals("replace")?waveIndex+" ":"");case "clone"->q==null?"":q.id()+" ";case "role"->zone()==null?"":zone().kind()+" "+zone().name()+" ";default->"";};
   modalWaiting=true;local="Проверка сервером…";send(op+" "+prefix+String.join(" ",a));
 }
 @Override protected void init(){
   x=Math.max(6,(width-Math.min(width-12,450))/2);y=Math.max(5,(height-Math.min(height-10,248))/2);w=width-2*x;h=height-2*y;
   split=Math.max(110,w/3);rx=x+split+10;rw=w-split-20;rowH=17;
   if(d()==null)return;
   if(!modal.isEmpty()){makeForm();return;}
   int tw=(w-20)/4;for(int i=0;i<4;i++){final int k=i;btn(x+10+tw*i,y+26,tw-2,18,TABS[i],GOLD,tab==i,()->{tab=k;search="";offset=0;confirm="";rebuild();});}
   if(tab!=3){
     filter=addRenderableWidget(new ToolField(font,x+10,y+51,split-14,17,Component.literal("Поиск")));filter.setMaxLength(40);filter.setValue(search);filter.setHint(Component.literal("Поиск"));
     filter.setResponder(v->{search=v;offset=0;listRefresh();});
     int count=Math.max(2,(h-111)/rowH);var rows=all();offset=Math.clamp(offset,0,Math.max(0,rows.size()-count));
     for(int i=0;i<count&&offset+i<rows.size();i++){String v=rows.get(offset+i);boolean selected=tab==0?v.equals(area):tab==1?room()!=null&&v.equals(room().id()):v.equals(mob);
       btn(x+10,y+72+i*rowH,split-14,rowH-1,tab==2?label(v):v,tab==2?0xffb59aff:GOLD,selected,()->{
       if(tab==0){area=v;rebuild();}else if(tab==1){send("studio-select "+v);}else{mob=v;rebuild();}});
     }
     btn(x+10,y+h-30,(split-18)/2,16,"‹",GOLD,false,()->{offset=Math.max(0,offset-count);rebuild();});
     btn(x+14+(split-18)/2,y+h-30,(split-18)/2,16,"›",GOLD,false,()->{offset=Math.min(Math.max(0,rows.size()-count),offset+count);rebuild();});
   }
   int bottom=y+h-29,bw=(rw-5)/2;var q=room();
   if(tab==0){
      btn(rx,bottom-60,bw,17,"Проверить маски",GREEN,false,()->send("arena-review"));
      btn(rx+bw+5,bottom-60,bw,17,"Подписать",GOLD,false,()->{if(confirm.equals("arena-sign")){send("arena-sign confirm");confirm="";}else{confirm="arena-sign";local="Сохранит только сертификат масок. Нажмите ещё раз.";}}); 
      var a=zone();if(a!=null){btn(rx,bottom-40,rw,17,"Выделить в мире",GREEN,true,()->StudioClient.view(area));
       btn(rx,bottom-20,rw,17,"Роль зоны арены",GOLD,false,()->form("role",List.of("SMALL / OUTER / ENTRY_CORRIDOR / DESTROY_SECTION / SAFE_APPROACH / PROTECTED_ROUTE / VICTORY_ROUTE"),List.of(a.arenaRole().isEmpty()?"SMALL":a.arenaRole())));}
      btn(rx,bottom,bw,17,"Жезл A/B",GOLD,false,()->commandAndClose("cmdungeon wand"));btn(rx+bw+5,bottom,bw,17,"Редактор зон",GOLD,false,()->commandAndClose("cmdungeon editor"));
   }else if(tab==1){
      btn(rx,y+51,bw,17,"Новая",GREEN,true,()->form("new",List.of("ID плана","ROOM","TRIGGER","GATE вход","EXIT","GATE выход / -","Живых одновременно"),List.of("","","","","","-","4")));
      btn(rx+bw+5,y+51,bw,17,"Показать",GOLD,false,()->StudioClient.view(""));
      if(q!=null){
        btn(rx,y+96,bw,17,"Удалить план",WARN,false,()->{if(confirm.equals("delete")){send("delete-draft "+q.id()+" confirm");confirm="";}else{confirm="delete";local="План удалится. Зоны и блоки останутся. Нажмите ещё раз.";}}).active=!q.published();
        btn(rx+bw+5,y+96,bw,17,"Связи",GOLD,false,()->form("rebind",List.of("ROOM","TRIGGER","GATE вход","EXIT","GATE выход / -","Живых одновременно"),List.of(q.room(),q.trigger(),q.entrance(),q.exit(),q.gate(),""+q.cap()))).active=!q.published();
        int by=bottom-60;btn(rx,by,bw,17,"Валидация",GREEN,false,()->send("validate "+q.id()));btn(rx+bw+5,by,bw,17,q.published()?"Снять":"Опубликовать",q.published()?WARN:GREEN,true,()->{
           if(confirm.equals("publish")){send((q.published()?"unpublish ":"publish ")+q.id());confirm="";}else{confirm="publish";local=q.published()?"Маршрут перестанет запускаться. Нажмите ещё раз.":"Триггер будет запускать бой. Нажмите ещё раз.";}}); 
        btn(rx,by+20,bw,17,"Копия",GOLD,false,()->form("clone",List.of("ID копии","Δ X","Δ Y","Δ Z"),List.of(q.id()+"_copy","32","0","0")));
        btn(rx+bw+5,by+20,bw,17,"Награда",GOLD,false,()->{var ex=d().areas().stream().filter(a->a.kind().equals("EXIT")&&a.name().equals(q.exit())).findFirst().orElse(null);if(ex==null){local="Нет EXIT";return;}form("reward-at",List.of("Loot table ID","X (в EXIT)","Y (в EXIT)","Z (в EXIT)"),List.of(q.reward().isEmpty()?"minecraft:chests/simple_dungeon":q.reward(),""+(q.reward().isEmpty()?ex.x1():q.rewardX()),""+(q.reward().isEmpty()?ex.y1():q.rewardY()),""+(q.reward().isEmpty()?ex.z1():q.rewardZ())));});
        btn(rx,by+40,bw,17,"К волнам",GOLD,false,()->{tab=2;offset=0;search="";rebuild();});
        btn(rx+bw+5,by+40,bw,17,"Отменить копию",WARN,false,()->send("undo-clone")).active=d().undo();
      }
      btn(rx,bottom,rw,17,d().nonce().isEmpty()?"Обновить":"Сохранить копию",GREEN,true,()->{if(d().nonce().isEmpty())send("studio");else send("clone-commit "+d().nonce());});
   }else if(tab==2){
      if(q!=null){
        var wave=q.waves().isEmpty()?null:q.waves().get(Math.clamp(waveIndex,0,q.waves().size()-1));
        int third=(rw-8)/3;
        btn(rx,bottom-60,third,17,"↑",GOLD,false,()->{if(waveIndex>0){send("wave-move "+q.id()+" "+waveIndex+" -1");waveIndex--;}}).active=waveIndex>0&&!q.published();
        btn(rx+third+4,bottom-60,third,17,"↓",GOLD,false,()->{if(waveIndex+1<q.waves().size()){send("wave-move "+q.id()+" "+waveIndex+" 1");waveIndex++;}}).active=waveIndex+1<q.waves().size()&&!q.published();
        btn(rx+2*(third+4),bottom-60,third,17,"Удалить",WARN,false,()->{if(confirm.equals("wave-delete")){send("wave-remove "+q.id()+" "+waveIndex);waveIndex=Math.max(0,waveIndex-1);confirm="";}else{confirm="wave-delete";local="Удалить эту волну? Нажмите ещё раз.";}}).active=wave!=null&&!q.published();
        btn(rx,bottom-40,bw,17,"Добавить",GREEN,true,()->form("wave",List.of("WAVE","SPAWN","Моб","Число","HP (0 = стандарт)","Урон (0 = стандарт)","Скорость (0 = стандарт)"),List.of("","",mob,"1","0","0","0")));
        btn(rx+bw+5,bottom-40,bw,17,"Изменить",GOLD,false,()->{if(wave!=null)form("replace",List.of("WAVE","SPAWN","Моб","Число","HP","Урон","Скорость"),List.of(wave.area(),wave.spawn(),mob,""+wave.count(),""+wave.hp(),""+wave.damage(),""+wave.speed()));}).active=wave!=null;
        btn(rx,bottom-20,bw,17,"‹ Волна",GOLD,false,()->{waveIndex=Math.max(0,waveIndex-1);rebuild();});
        btn(rx+bw+5,bottom-20,bw,17,"Волна ›",GOLD,false,()->{waveIndex=Math.min(Math.max(0,q.waves().size()-1),waveIndex+1);rebuild();});
      }btn(rx,bottom,rw,17,"Силуэты на спавне",GREEN,true,()->StudioClient.view(""));
   }else{
      btn(x+10,bottom,130,17,"Просмотреть по XYZ",GREEN,true,()->form("chest",List.of("X","Y","Z"),List.of("","","")));
      btn(x+145,bottom,105,17,"Сбросить просмотр",GOLD,false,()->send("chest-clear"));btn(x+w-100,bottom,90,17,"Закрыть",GOLD,false,this::onClose);
   }
 }
 // Rebuild after input only on next tick, preserving cursor and text.
 private boolean refreshList;
 private void listRefresh(){refreshList=true;}
 @Override public void tick(){super.tick();if(refreshList){refreshList=false;rebuild();if(filter!=null){setFocused(filter);filter.setFocused(true);filter.moveCursorToEnd(false);}}}
 @Override public void extractRenderState(GuiGraphicsExtractor g){
   g.fill(x-1,y-1,x+w+1,y+h+1,0xff121410);g.fill(x,y,x+w,y+h,IRON);g.fill(x+1,y+1,x+w-1,y+h-1,PLATE);
   g.fill(x+2,y+2,x+w-2,y+22,0xff302d24);g.text(font,"ДАНЖ  /  "+(modal.isEmpty()?"Мастерская":modal.equals("clone")?"Копия комнаты":modal.equals("new")?"Новый маршрут":"Настройка"),x+10,y+8,PAPER);
   if(d()!=null){
    if(!modal.isEmpty()){int cols=fieldNames.size()>5?2:1,cw=(w-24)/cols;
      for(int i=0;i<fields.size();i++){g.text(font,clip(font,fieldNames.get(i),cw-8),x+12+(i%cols)*cw,y+40+(i/cols)*27,MUTED);field(g,fields.get(i));}
    }else{
      if(tab!=3)g.fill(x+split+2,y+49,x+split+3,y+h-34,RULE);
      if(tab!=3&&filter!=null)field(g,filter);
      var q=room();
      if(tab==0){var a=zone();if(a!=null){g.text(font,clip(font,a.kind()+" · "+a.name(),rw),rx,y+53,PAPER);
        g.text(font,a.x1()+", "+a.y1()+", "+a.z1(),rx,y+67,MUTED);g.text(font,a.x2()+", "+a.y2()+", "+a.z2(),rx,y+79,MUTED);
        g.text(font,clip(font,a.arenaRole().isEmpty()?"Роль арены не задана":a.arenaRole(),rw),rx,y+94,GOLD);
       }else g.text(font,"Выберите зону",rx,y+54,MUTED);
      }else if(tab==1){if(q!=null){g.text(font,clip(font,q.id()+" / "+q.waves().size()+" волн",rw),rx,y+74,PAPER);g.text(font,clip(font,q.room()+" → "+q.exit(),rw),rx,y+86,MUTED);}else g.text(font,"Создайте или выберите маршрут",rx,y+74,MUTED);
      }else if(tab==2){g.text(font,clip(font,label(mob),rw),rx,y+52,PAPER);var e=StudioClient.model(mob);if(e!=null)try{
        int ph=Math.max(45,Math.min(88,h-151)),pw=Math.min(rw/2,112);float scale=Math.min(pw/(e.getBbWidth()+.6f),(ph-5)/Math.max(1f,e.getBbHeight()));EntityPortraitWidget.extractEntityInInventoryFollowsMouse(g,rx+rw-pw,y+62,rx+rw-4,y+62+ph,scale,0f,e);
       }catch(RuntimeException ignored){}
       if(q!=null&&!q.waves().isEmpty()){var v=q.waves().get(Math.clamp(waveIndex,0,q.waves().size()-1));g.text(font,clip(font,"Волна "+(waveIndex+1)+"/"+q.waves().size(),rw-62),rx,y+68,GOLD);g.text(font,clip(font,v.mob()+" ×"+v.count(),rw-62),rx,y+81,MUTED);g.text(font,clip(font,v.spawn(),rw-62),rx,y+93,MUTED);}
      }else{
        boolean unresolved=d().chest().startsWith("Таблица: ");g.text(font,clip(font,d().chest().isEmpty()?"Выберите комнату и сундук; только просмотр.":unresolved?d().chest():"Сундук "+d().chest(),w-24),x+10,y+52,MUTED);
        int cell=20,xx=x+12,yy=y+68;
        if(!d().chest().isEmpty()&&!unresolved){
          for(int i=0;i<27;i++)well(g,xx+i%9*cell,yy+i/9*cell,18,18);
          g.text(font,"Фиксированные предметы",xx+190,yy+4,GOLD);
          g.text(font,"Ничего не изымается",xx+190,yy+18,MUTED);
        }else if(unresolved){g.text(font,"Нераспечатанная таблица добычи",x+12,y+75,GOLD);g.text(font,"Реальная добыча не сгенерирована.",x+12,y+91,MUTED);}
        for(var item:d().items()){int i=item.slot(),cx=xx+i%9*cell,cy=yy+i/9*cell;if(cy+16>y+h-34)break;
         var key=Identifier.tryParse(item.id());if(key!=null){var it=BuiltInRegistries.ITEM.getValue(key);if(it!=null){var stack=new ItemStack(it,item.count());g.item(stack,cx+1,cy+1);g.text(font,""+item.count(),cx+8,cy+9,PAPER);
             if(g.mouseX()>=cx&&g.mouseX()<cx+18&&g.mouseY()>=cy&&g.mouseY()<cy+18)g.setTooltipForNextFrame(font,stack,g.mouseX(),g.mouseY());}}}
      }
    }
    String n=local.isEmpty()?d().notice():local;g.text(font,clip(font,n,w-20),x+10,y+h-10,MUTED);
   }
   super.extractRenderState(g);
 }
 public boolean isPauseScreen(){return false;}
}
