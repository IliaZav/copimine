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
import net.minecraft.client.Minecraft;
import static me.copimine.client.StoneToolPanel.*;
/** Same in-game visual language as the existing editor; search + native previews, no mock data. */
final class StudioScreen extends Screen {
 private DoorAudio.Profile audioDraft;private DoorAudio.Phase audioPhase=DoorAudio.Phase.OPEN;private int audioOffset;private DoorPreviewAudio.Sample previewSound;
 private StudioFrame.DoorView doorDraft;private long previewStarted;private boolean frameVisible=true,closeFirst;private int viewAngle,hoverCard=-1;private long hoverStart;private final long[] returnStart=new long[6];private final double[] returnFrom=new double[6],lastClosed=new double[6];private final List<Button> motionButtons=new ArrayList<>();private Button wallCycle;private String assignKind="ROOM";private List<String> relatedFilter=List.of();
 private int tab,offset,waveIndex,rewardIndex,mobEntryIndex,inspectOffset;private boolean catalogueZones=true,plan3d=true;private String flagInline="",flagColor="JADE",flagKind="ROOM",flagRole="NONE";private List<EditBox> flagFields=List.of();private List<String> flagInitial=List.of();private int catalogScroll;private final ZoneViewer viewer=new ZoneViewer(),miniViewer=new ZoneViewer();private boolean modalWaiting;private String search="",area="",mob="zombie";
 private static final String[] TABS={"Зоны","Комнаты","Мобы","Награды","Сундук"};
 private final String[] tabSearch={"","","","",""};private final int[] tabOffsets=new int[5];
 private String mainPreviewRequest="",inspectBack="flag-workspace";private boolean openPreviewFull;private int guidePage;
 private int x,y,w,h,split,rx,rw,rowH;private EditBox filter;private String modal="",confirm="";
 private List<EditBox> fields=List.of();private List<String> fieldNames=List.of();private String local="";
 StudioScreen(){super(Component.literal("Редактор маршрутов"));
    var data=d();if(data!=null){
      if(data.inspect()!=null||data.flags()!=null&&!data.flags().active().isEmpty()){modal="flag-workspace";catalogueZones=data.inspect()!=null;}
      else if(data.pending()!=null)modal=data.pending().role().equals("UNASSIGNED")&&data.survey()!=null&&data.survey().chooseKind()?"assign-kind":"survey";
      else if(data.focusChoices()!=null&&data.focusChoices().size()>1)modal="focus-pick";
      else if(data.focusArea()!=null&&!data.focusArea().isEmpty()){area=data.focusArea();search=area;tab=0;}
    }
 }
 private static final List<String> KINDS=List.of("ROOM","GATE","CORRIDOR","EXIT","SPAWN","TRIGGER","WAVE","REGION","ENTRANCE","SECRET","CHECKPOINT","CAMERA","MUSIC");
 private static String kindName(String key){return switch(key){case "ROOM"->"Комната";case "GATE"->"Дверь / ворота";case "CORRIDOR"->"Коридор";case "EXIT"->"Выход / награда";case "SPAWN"->"Спавн мобов";case "TRIGGER"->"Триггер";case "WAVE"->"Волна";case "REGION"->"Область / арена";case "ENTRANCE"->"Вход";case "SECRET"->"Секрет";case "CHECKPOINT"->"Точка сохранения";case "CAMERA"->"Камера";case "MUSIC"->"Музыка";default->key;};}
 private static String areaLabel(String key){int i=key.indexOf('.');return i<1?key:kindName(key.substring(0,i))+" · "+key.substring(i+1);}
 private void mainTab(int k){tabSearch[tab]=search;tabOffsets[tab]=offset;tab=k;search=tabSearch[k];offset=tabOffsets[k];confirm="";relatedFilter=List.of();rebuild();}
 private boolean selectedInspection(){return d()!=null&&d().inspect()!=null&&d().inspect().key().equals(area);}
 private void requestMainPreview(boolean full){if(zone()==null)return;mainPreviewRequest=area;openPreviewFull=full;local="Получаю снимок выбранной зоны…";send("flag-inspect "+area);}
 private void openDetailed(String back){inspectBack=back;modal="flag-inspect";viewer.reset();rebuild();}
 private void returnDetailed(){modal=inspectBack;rebuild();}
 private void assignment(String kind){assignKind=kind;form("assign-area",List.of("Имя: "+kindName(kind),"Роль арены / NONE"),List.of("","NONE"));}
 private boolean created(StudioFrame.DoorView q){return q!=null&&Set.of("GENERATED","WALL_DOOR").contains(q.type());}
 private void openAudio(){stopAudio();var q=door();if(q==null)return;audioDraft=DoorAudio.normalized(q.audio());audioPhase=DoorAudio.Phase.OPEN;audioOffset=0;modal="door-sounds";local="";rebuild();}
 private void stopAudio(){if(previewSound!=null){DoorPreviewAudio.cancel(previewSound);previewSound=null;}}
 @Override public void removed(){stopAudio();super.removed();}
 private void chooseAudio(String key){stopAudio();audioDraft=audioDraft.choose(audioPhase,key);local="Выбрано: "+DoorAudio.label(key);rebuild();}
 private void adjustAudio(boolean pitch,int step){stopAudio();float v=audioDraft.volume(),p=audioDraft.pitch();if(pitch)p=Math.clamp(Math.round((p+step*.1f)*10)/10f,.5f,1.5f);else v=Math.clamp(Math.round((v+step*.1f)*10)/10f,.1f,1.5f);audioDraft=new DoorAudio.Profile(audioDraft.open(),audioDraft.close(),audioDraft.appear(),v,p);rebuild();}
 private void previewAudio(){stopAudio();try{var q=door();var spec=gateSpec(gateZone(),q,q.style());var ev=DoorAudio.resolve(spec,WorkshopRules.positions(gateZone(),spec).getFirst(),audioPhase,audioDraft);if(ev==null){local="Выбран режим без звука";return;}previewSound=DoorPreviewAudio.create(ev,audioDraft.volume(),audioDraft.pitch());var result=Minecraft.getInstance().getSoundManager().play(previewSound);local="Прослушивание: "+DoorAudio.label(audioDraft.choice(audioPhase));if(Boolean.getBoolean("copimine.test.dungeonProgression"))System.out.println("D13_NATIVE_PREVIEW_PLAY id="+ev.location()+" result="+result+" volume="+audioDraft.volume()+" pitch="+audioDraft.pitch());}catch(RuntimeException e){local="Не удалось воспроизвести выбранный звук";}}
 private String phaseLabel(DoorAudio.Phase p){return switch(p){case OPEN->"Открытие";case CLOSE->"Закрытие";case APPEAR->"Появление";};}
 private void buildAudio(){var q=door();if(q==null||audioDraft==null)return;int left=Math.min(186,(w-30)/3),lx=x+12,cx=lx+left+8,cw=x+w-12-cx;
   boolean compact=h<270;int k=0;for(var phase:DoorAudio.Phase.values()){btn(lx,y+(compact?44:52)+k++*(compact?18:22),left-3,compact?16:19,phaseLabel(phase),GOLD,audioPhase==phase,()->{stopAudio();audioPhase=phase;audioOffset=0;rebuild();}).active=phase!=DoorAudio.Phase.APPEAR||created(q);}
   btn(lx,y+(compact?106:137),26,18,"−",GOLD,false,()->adjustAudio(false,-1));btn(lx+left-29,y+(compact?106:137),26,18,"+",GOLD,false,()->adjustAudio(false,1));
   btn(lx,y+(compact?136:174),26,18,"−",GOLD,false,()->adjustAudio(true,-1));btn(lx+left-29,y+(compact?136:174),26,18,"+",GOLD,false,()->adjustAudio(true,1));
   if(compact){btn(lx,y+157,(left-6)/2,17,"▶ Play",GREEN,true,this::previewAudio);btn(lx+left/2,y+157,(left-6)/2,17,"■ Стоп",WARN,false,()->{stopAudio();local="Прослушивание остановлено";});}else{btn(lx,y+202,left-3,20,"Прослушать ▶",GREEN,true,this::previewAudio);btn(lx,y+227,left-3,19,"Стоп ■",WARN,false,()->{stopAudio();local="Прослушивание остановлено";});}
   int count=Math.max(4,(h-98)/18);audioOffset=Math.clamp(audioOffset,0,Math.max(0,DoorAudio.CHOICES.size()-count));
   for(int i=0;i<count&&audioOffset+i<DoorAudio.CHOICES.size();i++){var item=DoorAudio.CHOICES.get(audioOffset+i);boolean selected=item.key().equals(audioDraft.choice(audioPhase));btn(cx,y+50+i*18,cw,17,item.label(),selected?GREEN:GOLD,selected,()->chooseAudio(item.key()));}
   btn(cx,y+h-47,42,16,"‹",GOLD,false,()->{audioOffset=Math.max(0,audioOffset-count);rebuild();});btn(cx+46,y+h-47,42,16,"›",GOLD,false,()->{audioOffset=Math.min(Math.max(0,DoorAudio.CHOICES.size()-count),audioOffset+count);rebuild();});
   btn(lx,y+h-26,92,18,"Назад",GOLD,false,()->{stopAudio();modal="";audioDraft=null;rebuild();});
   btn(x+w-116,y+h-26,104,18,"Сохранить",GREEN,true,()->{stopAudio();modalWaiting=true;send("door-sound "+q.name()+" "+audioDraft.open()+" "+audioDraft.close()+" "+audioDraft.appear()+" "+audioDraft.volume()+" "+audioDraft.pitch());});
 }
 private void renderAudio(GuiGraphicsExtractor g){var q=door();if(q==null||audioDraft==null)return;int left=Math.min(186,(w-30)/3),lx=x+12,cx=lx+left+8,cw=x+w-12-cx;g.text(font,clip(font,q.name()+" · Звуки двери",w-24),lx,y+28,GOLD);g.fill(lx+left,y+44,lx+left+1,y+h-55,RULE);
   boolean compact=h<270;g.text(font,"Громкость",lx,y+(compact?95:124),MUTED);g.centeredText(font,String.format(Locale.ROOT,"%.0f%%",audioDraft.volume()*100),lx+left/2,y+(compact?111:142),PAPER);
   g.text(font,"Высота тона",lx,y+(compact?125:161),MUTED);g.centeredText(font,String.format(Locale.ROOT,"×%.1f",audioDraft.pitch()),lx+left/2,y+(compact?141:179),PAPER);
   g.text(font,clip(font,phaseLabel(audioPhase)+": "+DoorAudio.label(audioDraft.choice(audioPhase)),cw),cx,y+35,GOLD);
   g.text(font,"12 CC0 · ванильные варианты",cx+93,y+h-43,MUTED);
   if(!compact&&previewSound!=null&&Minecraft.getInstance().getSoundManager().isActive(previewSound))g.text(font,"Играет…",lx,y+250,GREEN);
 }
 private void surveyWorld(){if(modalWaiting)return;modalWaiting=true;local="Проверка сервером…";send("survey-world");}
 private String grid(StudioFrame.Grid g){return g==null?"не отмечено":g.x()+"  "+g.y()+"  "+g.z();}
 private void buildSurvey(){
   var p=d().pending();var s=d().survey();if(p==null||s==null)return;
   boolean anchor=p.role().equals("REWARD_ANCHOR"),named=!p.role().equals("UNASSIGNED");int half=(w-30)/2,controlY=h<218?81:92,pointY=h<218?102:120;
   if(anchor){btn(x+12,y+controlY,w-24,18,"Взять текущую позицию",GREEN,true,()->send("survey-self POINT"));btn(x+12,y+controlY+21,half,18,"Блок по взгляду",GOLD,false,()->send("survey-look POINT"));btn(x+18+half,y+controlY+21,half,18,"Ячейка у грани",GOLD,false,()->send("survey-look FACE"));}
   else{
     btn(x+12,y+controlY,half,h<218?17:20,"Моя позиция → A",GREEN,true,()->send("survey-self A"));
     btn(x+18+half,y+controlY,half,h<218?17:20,"Моя позиция → B",GREEN,true,()->send("survey-self B"));
     btn(x+12,y+controlY+21,half,18,"Блок по взгляду → A",GOLD,false,()->send("survey-look A"));btn(x+18+half,y+controlY+21,half,18,"Блок по взгляду → B",GOLD,false,()->send("survey-look B"));
     btn(x+12,y+controlY+42,w-24,17,"Одна точка → A и B",GOLD,false,()->send("survey-self POINT"));
   }
   boolean complete=anchor?s.anchor()!=null:s.a()!=null&&s.b()!=null;
   var save=btn(x+12,y+h-54,w-24,21,anchor?"Сохранить позицию":named?"Сохранить A/B":"Назначить тип",GREEN,true,()->{
     if(anchor||named)send("create-area confirm");else{modal="assign-kind";local="";rebuild();}
   });save.active=complete;
   btn(x+12,y+h-26,half,18,"Разметка в мире",GOLD,false,this::surveyWorld);
   btn(x+18+half,y+h-26,half,18,"Отменить выделение",WARN,false,()->send("cancel-area"));
 }
 private void renderSurvey(GuiGraphicsExtractor g){
   var p=d().pending();var s=d().survey();if(p==null||s==null)return;
   boolean anchor=p.role().equals("REWARD_ANCHOR");int half=(w-30)/2;
   g.text(font,clip(font,(anchor?"Якорь сундука · "+p.name():p.role().equals("UNASSIGNED")?"Новая область · разметка":kindName(p.kind())+" · "+p.name())+" · Пауза",w-24),x+12,y+28,GOLD);
   g.text(font,clip(font,"Мир: "+d().dimension()+"   XYZ: "+grid(s.current()),w-24),x+12,y+42,PAPER);
   if(anchor){well(g,x+12,y+56,w-24,30);g.text(font,"Якорь (точная ячейка)",x+18,y+61,MUTED);g.text(font,grid(s.anchor()),x+18,y+74,s.anchor()==null?MUTED:GREEN);}
   else{well(g,x+12,y+56,half,30);well(g,x+18+half,y+56,half,30);g.text(font,"A · первая точка",x+18,y+61,MUTED);g.text(font,"B · вторая точка",x+24+half,y+61,MUTED);g.text(font,grid(s.a()),x+18,y+74,s.a()==null?MUTED:GREEN);g.text(font,grid(s.b()),x+24+half,y+74,s.b()==null?MUTED:GREEN);}
   int hint=y+(anchor?136:169);if(h>=244){g.text(font,clip(font,"Координаты ног, без смещения. ЛКМ A / ПКМ B / Shift: воздух.",w-24),x+12,hint,MUTED);
   g.text(font,clip(font,"В мире: ПКМ в воздухе или "+StudioClient.surveyKeyName()+" — меню. Esc: пауза.",w-24),x+12,hint+12,MUTED);}
 }
 private int flagLeft(){return Math.max(128,Math.min(190,(w-24)/3));}
 private void showFlagInline(String mode,List<String> values){flagInline=mode;flagInitial=List.copyOf(values);local="";rebuild();}
 private void preserveFlagFields(){if(!flagFields.isEmpty())flagInitial=flagFields.stream().map(EditBox::getValue).toList();}
 private void cycleKind(){preserveFlagFields();var opts=List.of("ROOM","REGION","CORRIDOR","SPAWN","WAVE","TRIGGER","EXIT");flagKind=opts.get((opts.indexOf(flagKind)+1)%opts.size());rebuild();}
 private void cycleRole(){preserveFlagFields();var opts=List.of("NONE","SMALL","OUTER","ENTRY_CORRIDOR","DESTROY_SECTION","SAFE_APPROACH","PROTECTED_ROUTE","VICTORY_ROUTE");flagRole=opts.get((opts.indexOf(flagRole)+1)%opts.size());rebuild();}
 private void flagField(int X,int Y,int W,String value,String hint,List<EditBox> list){var e=new ToolField(font,X,Y,W,18,Component.literal(hint));e.setMaxLength(40);e.setValue(value);e.setHint(Component.literal(hint));list.add(addRenderableWidget(e));}
 private void buildFlagWorkspace(){
    int left=flagLeft(),lx=x+12,rx=x+left+12,rw=x+w-12-rx;var f=d().flags();var groups=f==null||f.summaries()==null?List.<StudioFrame.GroupSummary>of():f.summaries();var zs=d().polygons()==null?List.<StudioFrame.ZoneShape>of():d().polygons();var q=d().inspect();var draft=f==null?null:f.draft();
    int half=(left-18)/2;btn(lx,y+42,half,18,"Зоны",GREEN,catalogueZones,()->{catalogueZones=true;catalogScroll=0;flagInline="";rebuild();});btn(lx+half+4,y+42,half,18,"Группы",GOLD,!catalogueZones,()->{catalogueZones=false;catalogScroll=0;flagInline="";rebuild();});
    int count=Math.max(3,(h-126)/24),size=catalogueZones?zs.size():groups.size();catalogScroll=Math.clamp(catalogScroll,0,Math.max(0,size-count));for(int i=0;i<count&&i+catalogScroll<size;i++){int row=y+66+i*24;
       if(catalogueZones){var z=zs.get(i+catalogScroll);btn(lx,row,left-16,22,z.key(),0xff000000|PolygonZones.color(z.shape().color()),q!=null&&q.key().equals(z.key()),()->{flagInline="";send("flag-inspect "+z.key());});}
       else{var a=groups.get(i+catalogScroll);btn(lx,row,left-16,22,a.name()+" · "+a.layers()+" эт.",0xff000000|PolygonZones.color(a.color()),draft!=null&&draft.name().equals(a.name()),()->{flagInline="";send("flag-open "+a.name());});}}
    btn(lx,y+h-66,left-16,18,"+ Новая группа",GREEN,true,()->{flagColor="JADE";showFlagInline("new",List.of(""));});
    btn(lx,y+h-45,left-16,18,"Общая группа",GOLD,false,()->{catalogueZones=false;send("flag-open universal");});
    btn(lx,y+h-24,left-16,18,"В мастерскую",GOLD,false,()->{modal="";flagInline="";rebuild();});
    if(!flagInline.isEmpty()){
       int fy=y+h-112,bw=(rw-6)/2;var values=flagInitial;var fields=new ArrayList<EditBox>();
       switch(flagInline){case "new"->{flagField(rx,fy,rw,values.getFirst(),"Имя новой группы",fields);btn(rx,fy+24,rw,18,"Цвет: "+PolygonZones.colorName(flagColor),0xff000000|PolygonZones.color(flagColor),false,()->{preserveFlagFields();flagColor=PolygonZones.PALETTE.get((PolygonZones.PALETTE.indexOf(flagColor)+1)%PolygonZones.PALETTE.size());rebuild();});}
        case "range"->{flagField(rx,fy,bw,values.get(0),"Нижняя Y",fields);flagField(rx+bw+6,fy,bw,values.get(1),"Верхняя Y",fields);}
        case "assign"->{flagField(rx,fy,rw,values.getFirst(),"Имя зоны",fields);btn(rx,fy+24,bw,18,kindName(flagKind),GOLD,false,this::cycleKind);btn(rx+bw+6,fy+24,bw,18,flagRole.equals("NONE")?"Без роли":flagRole,GOLD,false,this::cycleRole);}
        case "copy"->{int quarter=(rw-12)/4;flagField(rx,fy,rw,values.getFirst(),"Имя копии",fields);for(int i=1;i<4;i++)flagField(rx+(i-1)*(quarter+4),fy+24,quarter,values.get(i),"Δ "+"XYZ".charAt(i-1),fields);}
       }
       flagFields=List.copyOf(fields);btn(rx,y+h-26,bw,18,"Отмена",WARN,false,()->{flagInline="";rebuild();});btn(rx+bw+6,y+h-26,bw,18,"Сохранить",GREEN,true,()->{var v=flagFields.stream().map(EditBox::getValue).map(String::strip).toList();if(v.stream().anyMatch(a->a.isBlank()||a.chars().anyMatch(Character::isWhitespace))){local="Заполните поля";return;}String command=switch(flagInline){case "new"->"flag-new "+v.getFirst()+" "+flagColor;case "range"->"flag-range "+String.join(" ",v);case "assign"->"flag-assign "+flagKind+" "+v.getFirst()+" "+flagRole;default->"flag-copy "+String.join(" ",v);};send(command);});return;
    }
    flagFields=List.of();
    if(q!=null){
      btn(rx,y+h-66,rw,20,"Подробный просмотр · 3D",GREEN,true,()->openDetailed("flag-workspace"));
      int bw=(rw-6)/2;btn(rx,y+h-40,bw,19,"Править контур",GOLD,false,()->send("flag-edit "+q.key()));btn(rx+bw+6,y+h-40,bw,19,"Обновить снимок",GOLD,false,()->send("flag-inspect "+q.key()));return;
    }
    if(draft==null)return;
    var l=draft.layers().get(f.layer());int bw=(rw-6)/2,third=(rw-8)/3,fy=y+h-117,sw=(rw-10)/6;
    for(int i=0;i<PolygonZones.PALETTE.size();i++){String c=PolygonZones.PALETTE.get(i);btn(rx+i*(sw+2),fy,sw,16,PolygonZones.colorName(c),0xff000000|PolygonZones.color(c),c.equals(draft.color()),()->send("flag-color "+c));}
    btn(rx,fy+19,third,17,"‹ Этаж "+Math.max(1,f.layer()),GOLD,false,()->send("flag-layer "+(f.layer()-1))).active=f.layer()>0;
    btn(rx+third+4,fy+19,third,17,"+ Этаж",GOLD,false,()->send("flag-add-layer")).active=draft.layers().size()<PolygonZones.MAX_LAYERS;
    btn(rx+2*(third+4),fy+19,third,17,"Этаж "+(f.layer()+2)+" ›",GOLD,false,()->send("flag-layer "+(f.layer()+1))).active=f.layer()+1<draft.layers().size();
    btn(rx,fy+38,third,17,"Низ: моя Y",GOLD,false,()->send("flag-height LOW"));btn(rx+third+4,fy+38,third,17,"Верх: моя Y",GOLD,false,()->send("flag-height HIGH"));
    btn(rx+2*(third+4),fy+38,third,17,"Диапазон Y",GOLD,false,()->showFlagInline("range",List.of(l.low()==null?"0":""+l.low(),l.high()==null?"0":""+l.high())));
    btn(rx,fy+57,bw,18,"Взять флажок",GREEN,true,()->send("give-flag"));
    btn(rx+bw+6,fy+57,bw,18,"Назначить зону",GREEN,true,()->{String target=f.target();flagKind=target==null||target.isEmpty()?"ROOM":target.split("\\.")[0];flagRole=target==null||target.isEmpty()?"NONE":d().areas().stream().filter(a->(a.kind()+"."+a.name()).equals(target)).map(StudioFrame.Area::arenaRole).filter(v->!v.isEmpty()).findFirst().orElse("NONE");showFlagInline("assign",List.of(target==null||target.isEmpty()?draft.name():target.substring(target.indexOf('.')+1)));}).active=f.issue().isEmpty();
    btn(rx,fy+78,third,17,"Отменить",WARN,false,()->send("flag-undo"));
    btn(rx+third+4,fy+78,third,17,"Копия",GOLD,false,()->showFlagInline("copy",List.of(draft.name()+"_copy","0","0","0")));
    btn(rx+2*(third+4),fy+78,third,17,"Убрать этаж",WARN,false,()->{if(confirm.equals("floor-remove"))send("flag-remove-layer confirm");else{confirm="floor-remove";local="Повторите для удаления этажа";}}).active=draft.layers().size()>1;
    btn(rx,y+h-20,bw,15,"Группа сохранена",GOLD,false,()->{send("flag-close");catalogueZones=false;});btn(rx+bw+6,y+h-20,bw,15,"Удалить группу",WARN,false,()->{if(confirm.equals("group-delete"))send("flag-delete confirm");else{confirm="group-delete";local="Повторите: зоны останутся";}});
 }
 private void renderFlagWorkspace(GuiGraphicsExtractor g){
   int left=flagLeft(),rx=x+left+12,rw=x+w-12-rx;g.fill(x+left+4,y+38,x+left+5,y+h-7,RULE);var f=d().flags();var q=d().inspect();var draft=f==null?null:f.draft();
   g.text(font,catalogueZones?"СОХРАНЁННЫЕ ЗОНЫ":"ГРУППЫ ФЛАЖКОВ",x+12,y+29,MUTED);
   if(q!=null){g.text(font,clip(font,q.key()+" · "+q.shape().layers().size()+" этажей · "+PolygonZones.colorName(q.shape().color()),rw),rx,y+29,PAPER);miniViewer.draw(g,font,rx,y+43,rw,h-119,q.shape(),q,true);g.text(font,clip(font,"Блоки "+q.blocks().size()+" · метки "+q.marks().size()+" · "+(q.truncated()?"снимок ограничен":"видимые блоки"),rw),rx,y+h-77,MUTED);return;}
   if(draft==null){well(g,rx,y+43,rw,h-119);g.text(font,"Выберите зону или создайте группу",rx+12,y+60,MUTED);if(!flagInline.isEmpty())g.text(font,"Новая группа · имя и цвет",rx,y+h-124,GOLD);return;}
   var l=draft.layers().get(f.layer());g.text(font,clip(font,draft.name()+" · этаж "+(f.layer()+1)+"/"+draft.layers().size()+" · "+l.flags().size()+"/20 · "+PolygonZones.colorName(draft.color()),rw),rx,y+29,PAPER);
   miniViewer.draw(g,font,rx,y+43,rw,h-183,draft,null,true);
   g.text(font,clip(font,f.issue().isEmpty()?"✓ Контур замкнут":f.issue(),rw),rx,y+h-136,f.issue().isEmpty()?GREEN:WARN);
   g.text(font,clip(font,"Y "+(l.low()==null?"—":l.low())+" … "+(l.high()==null?"—":l.high()),rw),rx,y+h-125,MUTED);
   if(!flagInline.isEmpty())g.text(font,switch(flagInline){case "new"->"Новая группа";case "range"->"Диапазон Y";case "assign"->"Назначение зоны";default->"Копирование со сдвигом";},rx,y+h-124,GOLD);
 }
 @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event,boolean doubled){if(d()!=null&&d().inspect()!=null&&event.isLeftMouse()&&miniViewer.inside(event.x(),event.y())&&(modal.equals("flag-workspace")||modal.isEmpty()&&tab==0&&h>=300&&selectedInspection())){openDetailed(modal);return true;}return super.mouseClicked(event,doubled);}
 private void buildFlagGroups(){var f=d().flags();var groups=f==null||f.summaries()==null?List.<StudioFrame.GroupSummary>of():f.summaries();var zones=d().polygons()==null?List.<StudioFrame.ZoneShape>of():d().polygons();int size=catalogueZones?zones.size():groups.size(),rows=Math.max(3,(h-106)/23);offset=Math.clamp(offset,0,Math.max(0,size-rows));
   int half=(w-30)/2;btn(x+12,y+46,half,20,"Сохранённые зоны",GREEN,catalogueZones,()->{catalogueZones=true;offset=0;rebuild();});
   btn(x+18+half,y+46,half,20,"Группы / черновики",GOLD,!catalogueZones,()->{catalogueZones=false;offset=0;rebuild();});
   for(int i=0;i<rows&&i+offset<size;i++){int yy=y+71+i*23;if(catalogueZones){var z=zones.get(i+offset);int n=z.shape().layers().stream().mapToInt(l->l.flags().size()).sum();btn(x+12,yy,w-24,20,z.key()+"  ·  этажей "+z.shape().layers().size()+"  ·  "+n+" флагов  ·  "+PolygonZones.colorName(z.shape().color()),0xff000000|PolygonZones.color(z.shape().color()),false,()->send("flag-inspect "+z.key()));}
       else{var q=groups.get(i+offset);btn(x+12,yy,w-24,20,q.name()+" · "+q.layers()+" эт. · "+q.flags()+" флагов · "+PolygonZones.colorName(q.color()),0xff000000|PolygonZones.color(q.color()),false,()->send("flag-open "+q.name()));}}
   btn(x+12,y+h-26,92,18,"Назад",GOLD,false,()->{modal="";rebuild();});btn(x+108,y+h-26,35,18,"‹",GOLD,false,()->{offset=Math.max(0,offset-rows);rebuild();});btn(x+147,y+h-26,35,18,"›",GOLD,false,()->{offset=Math.min(Math.max(0,size-rows),offset+rows);rebuild();});
   btn(x+w-223,y+h-26,98,18,"Общая группа",GREEN,false,()->send("flag-open universal"));btn(x+w-120,y+h-26,108,18,"+ Новая группа",GOLD,true,()->form("flag-new",List.of("Имя группы","Цвет"),List.of("","JADE")));
 }
 private void buildInspector(){var q=d().inspect();if(q==null){modal="flag-groups";buildFlagGroups();return;}int panel=Math.min(194,Math.max(110,w/3)),rx=x+w-panel;
   btn(x+12,y+h-26,76,18,"Назад",GOLD,false,this::returnDetailed);
   btn(x+94,y+h-26,88,18,viewer.rotating()?"Вращение ✓":"Вращение —",GOLD,false,()->{viewer.rotation();rebuild();});
   btn(x+188,y+h-26,76,18,viewer.blocks()?"Блоки ✓":"Контур",GOLD,false,()->{viewer.toggleBlocks();rebuild();});
   btn(x+270,y+h-26,64,18,"Сброс",GOLD,false,()->{viewer.reset();rebuild();});
   btn(rx+5,y+h-26,panel-17,18,q.key().contains(".poly_")?"Править контур":"Показать в мире",GREEN,true,()->{if(q.key().contains(".poly_"))send("flag-edit "+q.key());else StudioClient.view(q.key());});
   int arrow=(panel-20)/2;btn(rx+5,y+69,arrow,17,"Срез Y −",GOLD,false,()->{viewer.slice(-1);rebuild();});btn(rx+10+arrow,y+69,arrow,17,"Срез Y +",GOLD,false,()->{viewer.slice(1);rebuild();});
   int count=Math.max(2,(h-145)/23);inspectOffset=Math.clamp(inspectOffset,0,Math.max(0,q.marks().size()-count));for(int i=0;i<count&&i+inspectOffset<q.marks().size();i++){var m=q.marks().get(i+inspectOffset);btn(rx+25,y+93+i*23,panel-37,20,m.label(),GOLD,false,()->viewer.focus(m));}
   btn(rx+5,y+h-49,arrow,17,"‹",GOLD,false,()->{inspectOffset=Math.max(0,inspectOffset-count);rebuild();});btn(rx+10+arrow,y+h-49,arrow,17,"›",GOLD,false,()->{inspectOffset=Math.min(Math.max(0,q.marks().size()-count),inspectOffset+count);rebuild();});
 }
 private void renderInspector(GuiGraphicsExtractor g){var q=d().inspect();if(q==null)return;int panel=Math.min(194,Math.max(110,w/3)),rx=x+w-panel;
   g.text(font,clip(font,q.key()+" · "+q.shape().layers().size()+" этажей",w-24),x+12,y+28,GOLD);
   viewer.draw(g,font,x+12,y+43,w-panel-20,h-99,q.shape(),q,false);
   g.text(font,"СНИМОК / ОБЪЕКТЫ",rx+5,y+32,MUTED);g.text(font,"Блоки "+q.blocks().size()+" · чанки "+q.loadedChunks()+"/"+q.totalChunks(),rx+5,y+45,PAPER);g.text(font,"Срез "+(viewer.slice()==Integer.MAX_VALUE?"весь":viewer.slice()),rx+5,y+57,GOLD);
   int count=Math.max(2,(h-145)/23);for(int i=0;i<count&&i+inspectOffset<q.marks().size();i++){var m=q.marks().get(i+inspectOffset);var item=BuiltInRegistries.ITEM.getValue(Identifier.parse(m.icon()));if(item!=null)g.item(new ItemStack(item),rx+5,y+95+i*23);}
   g.text(font,clip(font,"ЛКМ вращение · ПКМ сдвиг · колёсико масштаб · WASD/QE полёт",w-panel-24),x+12,y+h-49,MUTED);
   if(q.truncated())g.text(font,"Снимок ограничен; метки точные",rx+5,y+h-66,WARN);
 }
 @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event,double dx,double dy){if(modal.equals("flag-inspect")&&viewer.inside(event.x(),event.y())){viewer.speed(dx,dy,event.isRightMouse());return true;}return super.mouseDragged(event,dx,dy);}
 @Override public boolean mouseScrolled(double x,double y,double dx,double dy){if(modal.equals("flag-inspect")&&viewer.inside(x,y)){viewer.wheel(dy);return true;}if(modal.equals("flag-workspace")&&x<this.x+flagLeft()){catalogScroll=Math.max(0,catalogScroll+(dy<0?1:-1));rebuild();return true;}return super.mouseScrolled(x,y,dx,dy);}
 @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent e){if(modal.equals("guide")&&e.key()==256){modal="";rebuild();return true;}if(modal.equals("flag-inspect")){if(e.key()==256){returnDetailed();return true;}switch(e.key()){case 87->viewer.move(1,0,0);case 83->viewer.move(-1,0,0);case 65->viewer.move(0,-1,0);case 68->viewer.move(0,1,0);case 81->viewer.move(0,0,-1);case 69->viewer.move(0,0,1);case 82->viewer.reset();default->{return super.keyPressed(e);}}return true;}return super.keyPressed(e);}
 private void buildFlagEditor(){var f=d().flags();if(f==null||f.draft()==null){modal="flag-groups";buildFlagGroups();return;}var g=f.draft();var l=g.layers().get(f.layer());btn(x+w-111,y+26,99,18,"Каталог",GOLD,false,()->{catalogueZones=true;modal="flag-workspace";catalogueZones=true;catalogScroll=0;rebuild();});int left=w>=480?(int)((w-24)*.57):w-24,bw=(left-6)/2,base=y+72,step=h<240?17:23,btnH=h<240?15:20;
   btn(x+12,base,bw,btnH,"‹ Этаж "+Math.max(1,f.layer()),GOLD,false,()->send("flag-layer "+(f.layer()-1))).active=f.layer()>0;
   btn(x+18+bw,base,bw,btnH,"Этаж "+(f.layer()+2)+" ›",GOLD,false,()->send("flag-layer "+(f.layer()+1))).active=f.layer()+1<g.layers().size();
   btn(x+12,base+step,bw,btnH,"+ Этаж",GOLD,false,()->send("flag-add-layer")).active=g.layers().size()<PolygonZones.MAX_LAYERS;
   btn(x+18+bw,base+step,bw,btnH,"Удалить этаж",WARN,false,()->{if(confirm.equals("floor-remove"))send("flag-remove-layer confirm");else{confirm="floor-remove";local="Нажмите ещё раз для удаления этажа";}}).active=g.layers().size()>1;
   btn(x+12,base+2*step,bw,btnH,"Моя высота → низ",GREEN,false,()->send("flag-height LOW"));
   btn(x+18+bw,base+2*step,bw,btnH,"Моя высота → верх",GREEN,false,()->send("flag-height HIGH"));
   btn(x+12,base+3*step,bw,btnH,"Указать диапазон Y",GOLD,false,()->form("flag-range",List.of("Нижняя Y","Верхняя Y"),List.of(l.low()==null?"0":""+l.low(),l.high()==null?"0":""+l.high())));
   btn(x+18+bw,base+3*step,bw,btnH,"Копия группы",GOLD,false,()->form("flag-copy",List.of("Имя копии","Δ X","Δ Y","Δ Z"),List.of(g.name()+"_copy","0","0","0")));
   if(h>=275){btn(x+12,base+4*step,bw,btnH,"+ По взгляду",GREEN,false,()->send("flag-mark ADD"));btn(x+18+bw,base+4*step,bw,btnH,"− По взгляду",WARN,false,()->send("flag-mark REMOVE"));}
   if(h>=307){btn(x+12,base+5*step,bw,btnH,"В мир — жезл",GOLD,false,()->send("flag-world"));btn(x+18+bw,base+5*step,bw,btnH,"Удалить группу",WARN,false,()->{if(confirm.equals("group-delete"))send("flag-delete confirm");else{confirm="group-delete";local="Удалятся флажки, сохранённые зоны останутся. Нажмите ещё раз.";}});}
   btn(x+12,y+h-50,bw,20,"Взять флажок",GREEN,true,()->send("give-flag"));
   btn(x+18+bw,y+h-50,bw,20,"Назначить зону",GREEN,true,()->form("flag-assign",List.of("Назначение","Имя зоны","Роль арены"),List.of(f.target()==null||f.target().isEmpty()?"ROOM":f.target().split("\\.")[0],f.target()==null||f.target().isEmpty()?g.name():f.target().substring(f.target().indexOf('.')+1),f.target()==null||f.target().isEmpty()?"NONE":d().areas().stream().filter(a->(a.kind()+"."+a.name()).equals(f.target())).map(StudioFrame.Area::arenaRole).filter(v->!v.isEmpty()).findFirst().orElse("NONE")))).active=f.issue().isEmpty();
   btn(x+12,y+h-26,bw,18,"Сохранить группу / назад",GOLD,false,()->send("flag-close"));btn(x+18+bw,y+h-26,bw,18,"Отменить последнее",WARN,false,()->send("flag-undo"));if(w>=480){int mx=x+18+left,mw=x+w-12-mx;btn(mx,y+h-50,mw,20,"Цвет: "+PolygonZones.colorName(g.color()),0xff000000|PolygonZones.color(g.color()),false,()->form("flag-color",List.of("Цвет группы"),List.of(g.color())));btn(mx,y+h-26,mw,18,plan3d?"3D / XZ":"XZ / 3D",GOLD,false,()->{plan3d=!plan3d;rebuild();});}
 }
 private void renderFlags(GuiGraphicsExtractor g){var f=d().flags();if(modal.equals("flag-groups")){g.text(font,"Контуры  /  черновики групп",x+12,y+29,GOLD);return;}if(f==null||f.draft()==null)return;var gr=f.draft();var l=gr.layers().get(f.layer());
    g.text(font,"Группа: "+gr.name()+" · этаж "+(f.layer()+1)+" / "+gr.layers().size(),x+12,y+29,GOLD);
    g.text(font,"Флажки "+l.flags().size()+" / 20 · вершины "+l.points().size()+" · Y: "+(l.low()==null?"—":l.low())+" … "+(l.high()==null?"—":l.high()),x+12,y+43,PAPER);
    g.text(font,clip(font,f.issue().isEmpty()?"✓ Контур замкнут и готов":f.issue(),w-24),x+12,y+57,f.issue().isEmpty()?GREEN:WARN);
    if(w>=480){int left=(int)((w-24)*.57),mx=x+18+left,my=y+72,mw=x+w-12-mx,mh=Math.min(170,h-140);if(plan3d&&!gr.issue().isEmpty())flagPlan(g,l,mx,my,mw,mh);else if(plan3d)miniViewer.draw(g,font,mx,my,mw,mh,gr,null,true);else flagPlan(g,l,mx,my,mw,mh);}
    if(h>=275)g.text(font,"Флажок: ПКМ поставить · Shift+ПКМ / ЛКМ снять · K меню.",x+12,y+h-73,MUTED);
 }
 private static void sketchLine(GuiGraphicsExtractor g,int X,int Y,int x2,int y2,int c){int dx=Math.abs(x2-X),dy=-Math.abs(y2-Y),sx=X<x2?1:-1,sy=Y<y2?1:-1,e=dx+dy;while(true){g.fill(X,Y,X+2,Y+2,c);if(X==x2&&Y==y2)break;int e2=2*e;if(e2>=dy){e+=dy;X+=sx;}if(e2<=dx){e+=dx;Y+=sy;}}}
 private void flagPlan(GuiGraphicsExtractor g,PolygonZones.Layer l,int x,int y,int w,int h){
    well(g,x,y,w,h);g.text(font,"ПЛАН ЭТАЖА · XZ",x+7,y+6,MUTED);var p=l.points();if(p.isEmpty()){g.text(font,"Поставьте первый флажок",x+7,y+28,MUTED);return;}
    int minX=p.stream().mapToInt(PolygonZones.Point::x).min().orElse(0),maxX=p.stream().mapToInt(PolygonZones.Point::x).max().orElse(0),minZ=p.stream().mapToInt(PolygonZones.Point::z).min().orElse(0),maxZ=p.stream().mapToInt(PolygonZones.Point::z).max().orElse(0);
    double scale=Math.min((w-24.)/Math.max(1,maxX-minX+1),(h-42.)/Math.max(1,maxZ-minZ+1));scale=Math.max(1.0e-9,scale);
    int ox=x+12+(int)((w-24-(maxX-minX)*scale)/2),oz=y+19+(int)((h-34-(maxZ-minZ)*scale)/2);
    boolean valid=l.geometryIssue().isEmpty();int ink=valid?0xff9bc8b1:0xffe6af79;
    if(valid){var filled=new PolygonZones.Layer(l.flags(),0,0);int pw=(int)Math.round((maxX-minX)*scale),ph=(int)Math.round((maxZ-minZ)*scale);for(int px=0;px<=pw;px++)for(int py=0;py<=ph;py++){int xx=minX+(int)Math.round(px/scale),zz=minZ+(int)Math.round(py/scale);if(filled.contains(p,xx,0,zz))g.fill(ox+px,oz+py,ox+px+1,oz+py+1,0x443b9580);}}
    for(int i=0;i<p.size();i++){var a=p.get(i);int ax=ox+(int)Math.round((a.x()-minX)*scale),az=oz+(int)Math.round((a.z()-minZ)*scale);if(i+1<p.size()||valid){var b=p.get((i+1)%p.size());sketchLine(g,ax,az,ox+(int)Math.round((b.x()-minX)*scale),oz+(int)Math.round((b.z()-minZ)*scale),ink);}g.fill(ax-2,az-2,ax+3,az+3,0xffe9cf9c);g.text(font,""+(i+1),ax+4,az-4,PAPER);}
 }
 private void previewModal(){previewStarted=System.nanoTime();hoverCard=-1;Arrays.fill(returnStart,0);modal="door-preview";if(zone()!=null)send("door-frame "+zone().name());rebuild();}

 private StudioFrame.DoorView activeDoor(){return doorDraft==null?door():doorDraft;}
 private boolean hinge(StudioFrame.DoorView q){return q!=null&&(q.type().equals("NATIVE")||created(q));}
 private List<String> linked(StudioFrame.Area a){if(a==null)return List.of();return d().rooms().stream().filter(q->switch(a.kind()){case "ROOM"->q.room().equals(a.name());case "TRIGGER"->q.trigger().equals(a.name());case "GATE"->q.entrance().equals(a.name())||q.gate().equals(a.name());case "EXIT"->q.exit().equals(a.name());case "WAVE"->q.waves().stream().anyMatch(w->w.area().equals(a.name()));case "SPAWN"->q.waves().stream().anyMatch(w->w.spawn().equals(a.name()));default->false;}).map(StudioFrame.Room::id).toList();}
 private void linkedAction(StudioFrame.Area a){var linked=linked(a);if(linked.isEmpty())return;
    if(linked.size()!=1||room()==null||!room().id().equals(linked.getFirst())){tab=1;relatedFilter=linked;search="";offset=0;if(linked.size()==1)send("studio-select "+linked.getFirst());rebuild();return;}
    if(a.kind().equals("TRIGGER")){var q=trigger();form("trigger-config",List.of("Условие запуска","Задержка (тики)"),List.of(q.mode(),""+q.ticks()));return;}
    if(a.kind().equals("EXIT")){tab=3;rewardIndex=0;}
    else if(a.kind().equals("WAVE")||a.kind().equals("SPAWN")){tab=2;var q=room();for(int i=0;i<q.waves().size();i++)if(q.waves().get(i).area().equals(a.name())||q.waves().get(i).spawn().equals(a.name())){waveIndex=i;mob=q.waves().get(i).mob();break;}}
    else{tab=1;relatedFilter=linked;}
    search="";offset=0;rebuild();
 }
 boolean flagWorkspace(){return modal.equals("flag-workspace")||modal.equals("flag-inspect");}
 void acceptOpenSnapshot(){
    var v=d();if(v==null)return;
    if(v.notice().startsWith("Ошибка:")){modalWaiting=false;mainPreviewRequest="";local=v.notice();return;}
    if(v.inspect()!=null && v.inspect().key().equals(mainPreviewRequest) && area.equals(mainPreviewRequest)){
       mainPreviewRequest="";local="";
       if(openPreviewFull){openPreviewFull=false;openDetailed("");}else{modal="";tab=0;miniViewer.reset();rebuild();}
       return;
    }
    if(v.inspect()!=null&&!mainPreviewRequest.isEmpty()&&!v.inspect().key().equals(mainPreviewRequest))return;
    if(v.pending()!=null){modal=v.pending().role().equals("UNASSIGNED")&&v.survey()!=null&&v.survey().chooseKind()?"assign-kind":"survey";modalWaiting=false;local="";rebuild();return;}
    if(v.focusChoices()!=null&&v.focusChoices().size()>1){modal="focus-pick";rebuild();return;}
    if(modal.equals("survey")||modal.equals("assign-kind")||modal.equals("assign-area")){modal="";modalWaiting=false;local="";tab=0;rebuild();return;}
    if(modal.equals("focus-pick")&&v.focusArea()!=null&&!v.focusArea().isEmpty()){modal="";tab=0;area=v.focusArea();search="";local="";rebuild();return;}
    if(flagWorkspace()||v.flags()!=null&&!v.flags().active().isEmpty()||v.inspect()!=null){
       if(!flagWorkspace())modal="flag-workspace";
       acceptFlagSnapshot();return;
    }
    update();
 }
 void acceptFlagSnapshot(){if(d().notice().startsWith("Ошибка:")){local=d().notice();return;}if(d().inspect()!=null)catalogueZones=true;else if(d().flags()!=null&&d().flags().draft()!=null)catalogueZones=false;flagInline="";local="";if(modal.equals("flag-inspect")&&d().inspect()==null)modal="flag-workspace";rebuildWidgets();}
 void update(){if(flagWorkspace()){acceptFlagSnapshot();return;}if(modal.equals("survey")&&d()!=null&&d().pending()==null){modal="";local="";rebuildWidgets();return;}if(modalWaiting){modalWaiting=false;
   if(d()!=null&&d().notice().startsWith("Ошибка:")){local=d().notice();return;}
   modal="";local="";rebuildWidgets();}else if(modal.isEmpty())rebuildWidgets();}
 private StudioFrame.Data d(){return StudioClient.data;}
 private StudioFrame.Room room(){var d=d();return d==null?null:d.rooms().stream().filter(q->q.id().equals(d.selected())).findFirst().orElse(null);}
 private StudioFrame.DoorView door(){var a=zone();return a==null?null:d().doors().stream().filter(q->q.name().equals(a.name())).findFirst().orElse(null);}
 private StudioFrame.TriggerView trigger(){var q=room();return q==null?null:d().triggers().stream().filter(t->t.plan().equals(q.id())).findFirst().orElse(new StudioFrame.TriggerView(q.id(),"ENTRY",0));}
 private StudioFrame.PrizeView prize(){var q=room();return q==null?null:d().prizes().stream().filter(t->t.plan().equals(q.id())).findFirst().orElse(null);}
 private boolean mobLoot(){var p=prize();return p!=null&&p.mode().equals("MOB_LOOT");}
 private List<StudioFrame.MobLootView> lootRules(){var q=room();return q==null?List.of():d().mobLoot().stream().filter(v->v.plan().equals(q.id())).toList();}
 private StudioFrame.MobLootView lootRule(){var l=lootRules();return l.isEmpty()?null:l.get(Math.clamp(rewardIndex,0,l.size()-1));}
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
     case 1->d().rooms().stream().map(StudioFrame.Room::id).filter(v->relatedFilter.isEmpty()||relatedFilter.contains(v)).toList();
     case 2->DungeonMobRules.NAMES;case 3->{var p=prize();yield p==null?List.<String>of():mobLoot()?java.util.stream.IntStream.range(0,lootRules().size()).mapToObj(i->i+" · "+lootRules().get(i).scope()+" "+lootRules().get(i).target()).toList():java.util.stream.IntStream.range(0,p.choices().size()).mapToObj(i->i+" · "+p.choices().get(i).item()).toList();}default->List.<String>of();
   }).stream().filter(v->v.toLowerCase(Locale.ROOT).contains(q)||tab==2&&label(v).toLowerCase(Locale.ROOT).contains(q)||tab==0&&areaLabel(v).toLowerCase(Locale.ROOT).contains(q)).toList();
 }
 private void rebuild(){rebuildWidgets();}
 private void form(String type,List<String> names,List<String> values){modalWaiting=false;modal=type;fieldNames=names;local="";initial=values;rebuild();}
 private List<String> initial=List.of();
 private List<String> options(int i){
    String n=fieldNames.get(i).toUpperCase(Locale.ROOT);
    if(modal.equals("begin-area")){if(i==0)return KINDS;if(i==2)return List.of("NONE","SMALL","OUTER","ENTRY_CORRIDOR","SAFE_APPROACH","VICTORY_ROUTE","PROTECTED_ROUTE","DESTROY_SECTION");}
    if(modal.equals("assign-area")&&i==1)return List.of("NONE","SMALL","OUTER","ENTRY_CORRIDOR","SAFE_APPROACH","VICTORY_ROUTE","PROTECTED_ROUTE","DESTROY_SECTION");
    if(modal.equals("door-config")){if(i==0)return List.of("SLIDE","SPLIT","CENTER","CASCADE","CURTAIN","INSTANT");if(i==1)return List.of("UP","DOWN","LEFT","RIGHT");if(i==2)return WorkshopRules.APPEAR;if(i==4)return List.of("CLEAR","WAVE","INTERACT","SIGNAL","DELAY");if(i==7)return List.of(activeDoor().type());if(i==6)return triggerNames();}
    if(modal.equals("door-authored")){if(i==0)return List.of("SLIDE","SPLIT","CENTER","CASCADE","CURTAIN","INSTANT");if(i==1)return List.of("UP","DOWN","LEFT","RIGHT");if(i==3)return List.of("CLEAR","WAVE","INTERACT","SIGNAL","DELAY");if(i==5)return triggerNames();}
    if(modal.equals("door-existing")){if(i==0)return List.of("CLEAR","WAVE","INTERACT","SIGNAL","DELAY");if(i==2)return triggerNames();}
    if(modal.equals("door-generated")){if(i==0)return WorkshopRules.DOOR_MATERIALS;if(i==1){var a=zone();return a.x2()>a.x1()?List.of("NORTH","SOUTH"):a.z2()>a.z1()?List.of("EAST","WEST"):List.of("NORTH","SOUTH","EAST","WEST");}if(i==2)return List.of("START","CLEAR","WAVE","INTERACT","SIGNAL","DELAY");if(i==4||i==8)return triggerNames();if(i==6)return List.of("CLEAR","WAVE","INTERACT","SIGNAL","DELAY");}
    if(modal.equals("trigger-config")&&i==0)return List.of("ENTRY","INTERACT","SIGNAL","DELAY");
    if(modal.equals("reward-profile")){if(i==0)return List.of("TABLE","FIXED","WEIGHTED","MOB_LOOT");if(i==1)return List.of("INVENTORY","AT_EXIT","CHEST_ON_CLEAR","CHEST_ON_WAVE","CHEST_ON_KILLS","CHEST_ON_TIME","EXISTING_CHEST");if(i==9)return List.of("INSTANT","FADE","ASCEND");}
    if(modal.equals("mob-loot-config")){if(i==0)return List.of("TEMPLATE","WAVE","INSTANCE");if(i==1){var q=room();var a=new ArrayList<String>(DungeonMobRules.NAMES);if(q!=null)for(int j=0;j<q.waves().size();j++){a.add(""+(j+1));for(int k=1;k<=q.waves().get(j).count();k++)a.add((j+1)+":"+k);}return a;}if(i==2)return List.of("FIXED","CHANCE","WEIGHTED");}
    if(modal.equals("role"))return List.of("SMALL","OUTER","ENTRY_CORRIDOR","DESTROY_SECTION","SAFE_APPROACH","PROTECTED_ROUTE","VICTORY_ROUTE","NONE");
    if(modal.equals("flag-new")&&i==1||modal.equals("flag-color")&&i==0)return PolygonZones.PALETTE;
    if(modal.equals("flag-assign")){if(i==0)return List.of("ROOM","REGION","CORRIDOR","SPAWN","WAVE","TRIGGER","EXIT");if(i==2)return List.of("NONE","SMALL","OUTER","ENTRY_CORRIDOR","DESTROY_SECTION","SAFE_APPROACH","PROTECTED_ROUTE","VICTORY_ROUTE");}
    if(modal.equals("wave-cadence")&&i==0)return List.of("FLOW","INTERVAL","KILLS");
    if(modal.equals("wave")||modal.equals("replace")){if(i==2)return DungeonMobRules.NAMES;if(i>2)return List.of();}
    String kind=n.startsWith("GATE")?"GATE":n.startsWith("ROOM")?"ROOM":n.startsWith("TRIGGER")?"TRIGGER":n.startsWith("EXIT")?"EXIT":n.startsWith("WAVE")?"WAVE":n.startsWith("SPAWN")?"SPAWN":"";
    if(kind.isEmpty())return List.of();
    var opts=new ArrayList<String>();if(n.contains(" / -"))opts.add("-");
    for(var a:d().areas())if(a.kind().equals(kind)&&a.enabled()!=kind.equals("GATE"))opts.add(a.name());
    return opts;
 }
 private List<String> triggerNames(){var names=new ArrayList<String>();names.add("-");d().areas().stream().filter(a->a.kind().equals("TRIGGER")).map(StudioFrame.Area::name).forEach(names::add);return names;}
 private boolean doorFormActive(){return Set.of("door-config","door-existing","door-generated","door-authored").contains(modal);}
 private void makeForm(){
   var list=new ArrayList<EditBox>();
   int columns=fieldNames.size()>5?2:1, cw=(w-24)/columns, yy=y+49;
   for(int i=0;i<fieldNames.size();i++){int row=i/columns,col=i%columns;var choices=options(i);boolean itemPicker=(modal.equals("reward-entry")||modal.equals("mob-loot-add"))&&i==0;var e=new ToolField(font,x+12+col*cw,yy+row*27,cw-8-(choices.isEmpty()&&!itemPicker?0:22),16,Component.literal(fieldNames.get(i)));
      e.setMaxLength(100);e.setValue(initial.get(i));e.setHint(Component.literal(fieldNames.get(i)));list.add(addRenderableWidget(e));if(!choices.isEmpty()||itemPicker)btn(x+12+col*cw+cw-29,yy+row*27,20,16,"›",GOLD,false,()->{
        var opts=itemPicker?BuiltInRegistries.ITEM.keySet().stream().map(Object::toString).filter(k->k.contains(e.getValue().strip())||e.getValue().isBlank()).sorted().limit(1024).toList():choices;
        if(itemPicker&&opts.size()<=1){var all=BuiltInRegistries.ITEM.keySet().stream().map(Object::toString).sorted().toList();int at=all.indexOf(e.getValue());if(at>=0)e.setValue(all.get((at+1)%all.size()));else if(!opts.isEmpty())e.setValue(opts.getFirst());}
        else if(!opts.isEmpty()){int at=opts.indexOf(e.getValue());e.setValue(opts.get(at<0?0:(at+1)%opts.size()));}
      });}
   fields=List.copyOf(list);
   btn(x+12,y+h-26,92,18,"Назад",GOLD,false,()->{modal=modal.equals("assign-area")?"assign-kind":modal.equals("flag-open")?"flag-groups":modal.startsWith("flag-")?"flag-editor":"";local="";rebuild();});
   if(doorFormActive())btn(x+w/2-55,y+h-26,110,18,"3D предпросмотр",GOLD,false,this::localDoorPreview);
   btn(x+w-116,y+h-26,104,18,modal.equals("clone")?"Предпросмотр":"Сохранить",GREEN,true,this::submitForm);
 }
 private void submitForm(){
   var a=new ArrayList<>(fields.stream().map(EditBox::getValue).map(String::strip).toList());
   if(modalWaiting)return;
   if(a.stream().anyMatch(v->v.isEmpty()||v.chars().anyMatch(Character::isWhitespace))){local="Заполните поля без пробелов";return;}
   if(doorFormActive()){try{var q=draftDoorForm();modalWaiting=true;local="Проверка сервером…";send("door-config "+q.name()+" "+q.style()+" "+q.direction()+" "+q.appearance()+" "+q.ticks()+" "+q.condition()+" "+q.value()+" "+q.trigger()+" "+q.type()+(created(q)?" "+q.appearWhen()+" "+q.appearValue()+" "+q.appearTrigger()+" "+q.appearDelay():""));return;}catch(RuntimeException ex){local=ex.getMessage()==null?"Проверьте параметры":ex.getMessage();return;}}
   String op=switch(modal){case "flag-open"->"flag-open";case "flag-new"->"flag-new";case "flag-color"->"flag-color";case "flag-range"->"flag-range";case "flag-copy"->"flag-copy";case "flag-assign"->"flag-assign";case "wave-cadence"->"wave-cadence";case "begin-area"->"begin-area";case "assign-area"->"assign-area";case "door-config"->"door-config";case "trigger-config"->"trigger-config";case "reward-profile"->"reward-profile";case "reward-entry"->"reward-entry";case "mob-loot-config"->"mob-loot-config";case "mob-loot-add"->"mob-loot-add";case "new"->"draft";case "rebind"->"rebind";case "reward-at"->"reward-at";case "clone"->"clone-preview";case "wave"->"wave";case "replace"->"wave-replace";case "chest"->"chest-preview";case "role"->"arena-role";case "reward"->"reward";default->"";};
   if(op.isEmpty())return;
   if(modal.equals("reward-at")&&a.getFirst().equals("-")){var selected=room();if(selected!=null){modalWaiting=true;send("reward "+selected.id()+" -");}return;}
   var q=room();String prefix=switch(modal){case "wave-cadence"->q==null?"":q.id()+" "+waveIndex+" ";case "assign-area"->assignKind+" ";case "wave","replace","reward","reward-at","rebind","trigger-config","reward-profile","reward-entry","mob-loot-config"->q==null?"":q.id()+" "+(modal.equals("replace")?waveIndex+" ":"");case "mob-loot-add"->q==null||lootRule()==null?"":q.id()+" "+lootRule().scope()+" "+lootRule().target()+" ";case "clone"->q==null?"":q.id()+" ";case "door-config"->zone()==null?"":zone().name()+" ";case "role"->zone()==null?"":zone().kind()+" "+zone().name()+" ";default->"";};
   if(modal.equals("mob-loot-add"))try{var bp=new java.math.BigDecimal(a.get(3)).movePointRight(2).intValueExact();if(bp<0||bp>10000)throw new ArithmeticException();a.set(3,""+bp);}catch(RuntimeException invalid){local="Шанс: от 0 до 100%, до 2 знаков";return;}
   if(modal.equals("reward-profile")&&!a.get(0).equals("TABLE"))a.set(6,"-");
   modalWaiting=true;local="Проверка сервером…";send(op+" "+prefix+String.join(" ",a));
 }
 @Override protected void init(){
   boolean gallery=Set.of("door-preview","door-type","gate-shape","assign-kind","door-sounds","flag-editor","flag-groups","flag-inspect","flag-workspace").contains(modal);x=Math.max(6,(width-Math.min(width-12,gallery||modal.isEmpty()||modal.equals("guide")?700:490))/2);y=Math.max(5,(height-Math.min(height-10,gallery||modal.isEmpty()||modal.equals("guide")?376:248))/2);w=width-2*x;h=height-2*y;
   split=Math.max(110,w/3);rx=x+split+10;rw=w-split-20;rowH=17;
   if(d()==null)return;
   if(modal.equals("survey")){buildSurvey();return;}
   if(modal.equals("flag-workspace")){buildFlagWorkspace();return;}
   if(modal.equals("flag-groups")){buildFlagGroups();return;}
   if(modal.equals("flag-inspect")){buildInspector();return;}
   if(modal.equals("flag-editor")){buildFlagEditor();return;}
   if(modal.equals("door-sounds")){buildAudio();return;}
   if(modal.equals("assign-kind")){
      int cw=(w-24)/3,ch=Math.max(23,(h-83)/5);for(int i=0;i<KINDS.size();i++){String k=KINDS.get(i);int xx=x+12+(i%3)*cw,yy=y+49+(i/3)*ch;btn(xx,yy,cw-6,ch-5,kindName(k),GOLD,false,()->assignment(k));}
      btn(x+12,y+h-26,130,18,"Продолжить выделение",GOLD,false,this::surveyWorld);btn(x+w/2-55,y+h-26,110,18,"Точки A/B",GREEN,false,()->send("survey-menu"));btn(x+w-120,y+h-26,108,18,"Отменить",WARN,false,()->{modal="";send("cancel-area");rebuild();});return;
   }
   if(modal.equals("focus-pick")){
      var rows=d().focusChoices();int count=Math.max(2,(h-80)/23);offset=Math.clamp(offset,0,Math.max(0,rows.size()-count));
      for(int i=0;i<count&&offset+i<rows.size();i++){String key=rows.get(offset+i);var a=d().areas().stream().filter(v->(v.kind()+"."+v.name()).equals(key)).findFirst().orElse(null);
         String detail=a==null?key:key+"  ·  "+(a.x2()-a.x1()+1)+"×"+(a.y2()-a.y1()+1)+"×"+(a.z2()-a.z1()+1);
         btn(x+12,y+46+i*23,w-24,20,detail,GOLD,false,()->send("focus-select "+key));
      }btn(x+12,y+h-26,72,18,"‹",GOLD,false,()->{offset=Math.max(0,offset-count);rebuild();});btn(x+88,y+h-26,72,18,"›",GOLD,false,()->{offset=Math.min(Math.max(0,rows.size()-count),offset+count);rebuild();});btn(x+w-104,y+h-26,92,18,"Закрыть",WARN,false,this::onClose);return;
   }
   if(modal.equals("gate-shape")){
      var choices=shapeChoices();int cols=choices.size()<=4?2:3,cw=(w-24)/cols,ch=Math.max(65,(h-70)/2);
      for(int i=0;i<choices.size();i++){String shape=choices.get(i);var q=shapeOption(shape);int xx=x+12+(i%cols)*cw,yy=y+42+(i/cols)*ch;btn(xx,yy+ch-18,cw-6,16,GateShapes.label(shape),q!=null?GREEN:MUTED,false,()->doorForm(q)).active=q!=null;}
      btn(x+12,y+h-26,92,18,"Назад",GOLD,false,()->{modal="";doorDraft=null;rebuild();});return;
   }
   if(modal.equals("door-type")){
      var types=List.of("BLOCK","GRATE","NATIVE","GENERATED","WALL_DOOR");int cw=(w-24)/3,ch=Math.max(65,(h-62)/2);
      for(int i=0;i<types.size();i++){String type=types.get(i);var q=typedDoor(type);int xx=x+12+(i%3)*cw,yy=y+34+(i/3)*ch;btn(xx,yy+ch-18,cw-6,16,typeName(q==null?type:q.type()),q!=null?GREEN:MUTED,false,()->doorForm(q)).active=q!=null;}
      btn(x+12,y+h-26,92,18,"Назад",GOLD,false,()->{modal="";doorDraft=null;rebuild();});btn(x+w-146,y+h-26,134,18,"Формы решётки",GOLD,false,()->{modal="gate-shape";rebuild();});return;
   }
   if(modal.equals("door-preview")){motionButtons.clear();wallCycle=null;btn(x+12,y+h-26,92,18,"Назад",GOLD,false,()->{modal="";doorDraft=null;rebuild();});var q=activeDoor();if(q!=null){
      if(!hinge(q)){var styles=doorStyles(q);int cw=(w-24)/3,ch=Math.max(63,(h-69)/2);
        for(int i=0;i<styles.size();i++){String st=styles.get(i);int xx=x+12+(i%3)*cw,yy=y+40+(i/3)*ch;motionButtons.add(btn(xx,yy+ch-18,cw-6,16,styleName(st),st.equals(q.style())?GREEN:GOLD,st.equals(q.style()),()->doorForm(q,st)));}
        btn(x+w-120,y+24,108,14,closeFirst?"Сначала закрыть":"Сначала открыть",GOLD,false,()->{closeFirst=!closeFirst;hoverCard=-1;Arrays.fill(returnStart,0);rebuild();});
      }else if(created(q)){int cw=(w-24)/2,ch=(h-99)/2;wallCycle=btn(x+12+cw+7,y+43+ch+ch-17,cw-20,13,"Наведи / фокус: цикл",GOLD,false,()->{hoverStart=System.nanoTime();});}
      btn(x+w-116,y+h-26,104,18,"Настроить",GREEN,true,()->doorForm(q));
      int mid=Math.max(42,Math.min(88,(w-240)/2));btn(x+110,y+h-26,mid,18,frameVisible?"Стена ✓":"Стена —",GOLD,false,()->{frameVisible=!frameVisible;rebuild();});
      btn(x+115+mid,y+h-26,mid,18,"Ракурс ›",GOLD,false,()->{viewAngle=(viewAngle+1)%4;});
   }return;}if(!modal.isEmpty()){makeForm();return;}
   int tw=(w-20)/TABS.length;for(int i=0;i<TABS.length;i++){final int k=i;btn(x+10+tw*i,y+26,tw-2,18,TABS[i],GOLD,tab==i,()->mainTab(k));}
   if(tab!=4){
     filter=addRenderableWidget(new ToolField(font,x+10,y+51,split-14,17,Component.literal("Поиск")));filter.setMaxLength(40);filter.setValue(search);filter.setHint(Component.literal("Поиск"));
     filter.setResponder(v->{search=v;offset=0;listRefresh();});
     int count=Math.max(2,(h-111)/rowH);var rows=all();offset=Math.clamp(offset,0,Math.max(0,rows.size()-count));
     for(int i=0;i<count&&offset+i<rows.size();i++){String v=rows.get(offset+i);boolean selected=tab==0?v.equals(area):tab==1?room()!=null&&v.equals(room().id()):tab==2?v.equals(mob):v.startsWith(rewardIndex+" · ");
       btn(x+10,y+72+i*rowH,split-14,rowH-1,tab==2?label(v):tab==0?areaLabel(v):v,tab==2?0xffb59aff:GOLD,selected,()->{
       if(tab==0){area=v;doorDraft=null;rebuild();if(zone()!=null&&zone().kind().equals("GATE"))send("door-frame "+zone().name());if(h>=300)requestMainPreview(false);}else if(tab==1){send("studio-select "+v);}else if(tab==2){mob=v;rebuild();}else{rewardIndex=Integer.parseInt(v.substring(0,v.indexOf(" · ")));mobEntryIndex=0;rebuild();}});
     }
     btn(x+10,y+h-30,(split-18)/2,16,"‹",GOLD,false,()->{offset=Math.max(0,offset-count);rebuild();});
     btn(x+14+(split-18)/2,y+h-30,(split-18)/2,16,"›",GOLD,false,()->{offset=Math.min(Math.max(0,rows.size()-count),offset+count);rebuild();});
   }
   int bottom=y+h-29,bw=(rw-5)/2;var q=room();
   if(tab==0){
      var a=zone();var pending=d().pending();
      if(pending!=null){
        btn(rx,bottom-60,rw,17,pending.role().equals("REWARD_ANCHOR")?"Сохранить позицию":pending.role().equals("UNASSIGNED")?"Назначить тип":"Сохранить A/B",GREEN,true,()->{if(pending.role().equals("UNASSIGNED")){modal="assign-kind";rebuild();}else send("create-area confirm");});
        btn(rx,bottom-40,rw,17,"Точки A/B и режим жезла",GOLD,false,()->send("survey-menu"));
        btn(rx,bottom-20,rw,17,"Отменить выделение",WARN,false,()->send("cancel-area"));
      }else{
        btn(rx,y+51,bw,17,"Новая зона → A/B",GREEN,true,()->send("begin-survey"));btn(rx+bw+5,y+51,bw,17,"Контур / флажки",GOLD,false,()->{modal="flag-workspace";catalogueZones=true;catalogScroll=0;rebuild();});
        if(a==null||!a.kind().equals("GATE")){btn(rx,bottom-60,bw,17,"Проверить маски",GREEN,false,()->send("arena-review"));
        btn(rx+bw+5,bottom-60,bw,17,a!=null&&a.name().startsWith("poly_")?"Править контур":"Подписать",GOLD,false,()->{if(a!=null&&a.name().startsWith("poly_")){send("flag-edit "+a.kind()+"."+a.name());return;}if(confirm.equals("arena-sign")){send("arena-sign confirm");confirm="";}else{confirm="arena-sign";local="Сохранит только сертификат масок. Нажмите ещё раз.";}});}
        if(a!=null){btn(rx,bottom-40,bw,17,"Выделить",GREEN,false,()->{if(a.name().startsWith("poly_"))send("flag-inspect "+a.kind()+"."+a.name());else StudioClient.view(area);});
           btn(rx+bw+5,bottom-40,bw,17,"Роль",GOLD,false,()->form("role",List.of("Роль арены"),List.of(a.arenaRole().isEmpty()?"SMALL":a.arenaRole())));
           if(a.kind().equals("GATE")&&door()!=null){
             btn(rx,bottom-60,bw,17,"Тип двери",GREEN,true,()->{doorDraft=null;modal="door-type";send("door-frame "+a.name());rebuild();});
             btn(rx+bw+5,bottom-60,bw,17,"Настроить",GOLD,false,()->doorForm(door()));
             btn(rx,bottom-20,bw,17,hinge(door())?"3D вид двери":"3D анимации",GREEN,false,()->{doorDraft=null;previewModal();});btn(rx+bw+5,bottom-20,bw,17,"Звук двери",GOLD,false,this::openAudio);
           }else if(!linked(a).isEmpty())btn(rx,bottom-20,rw,17,switch(a.kind()){case "TRIGGER"->"Настроить триггер";case "EXIT"->"Настроить награду / выход";case "WAVE","SPAWN"->"Настроить мобов";default->"Настроить маршрут";},GREEN,true,()->linkedAction(a));
           else if(a.kind().equals("ROOM"))btn(rx,bottom-20,rw,17,"Создать маршрут для комнаты",GREEN,true,()->form("new",List.of("ID плана","ROOM","TRIGGER","GATE вход","EXIT","GATE выход / -","Живых одновременно"),List.of(a.name()+"_route",a.name(),"","","","-","4")));
           else if(Set.of("TRIGGER","EXIT","WAVE","SPAWN").contains(a.kind()))btn(rx,bottom-20,rw,17,"Связать с маршрутом",GOLD,false,()->{tab=1;search="";relatedFilter=List.of();offset=0;rebuild();});
        }
      }
      btn(rx,bottom,bw,17,"Выдать жезл",GOLD,false,()->send("give-wand"));btn(rx+bw+5,bottom,bw,17,"Расширенный редактор",GOLD,false,()->commandAndClose("cmdungeon editor"));
   }else if(tab==1){
      btn(rx,y+51,bw,17,"Новая",GREEN,true,()->form("new",List.of("ID плана","ROOM","TRIGGER","GATE вход","EXIT","GATE выход / -","Живых одновременно"),List.of("","","","","","-","4")));
      btn(rx+bw+5,y+51,bw,17,q!=null&&q.published()&&trigger().mode().equals("SIGNAL")?"Сигнал":q!=null&&q.published()?"Вход / тест":"Показать",GOLD,false,()->{if(q!=null&&q.published()&&trigger().mode().equals("SIGNAL"))send("trigger-signal "+q.id());else StudioClient.view(q!=null&&q.published()?"TRIGGER."+q.trigger():"");});
      if(q!=null){
        btn(rx,y+115,rw,17,Boolean.FALSE.equals(q.closeEntrance())?"Вход открыт в бою":"Закрывать вход на бой",Boolean.FALSE.equals(q.closeEntrance())?GOLD:GREEN,false,()->send("room-close "+q.id()+" "+(Boolean.FALSE.equals(q.closeEntrance())?"ON":"OFF"))).active=!q.published();
        btn(rx,y+96,bw,17,"Удалить план",WARN,false,()->{if(confirm.equals("delete")){send("delete-draft "+q.id()+" confirm");confirm="";}else{confirm="delete";local="План удалится. Зоны и блоки останутся. Нажмите ещё раз.";}}).active=!q.published();
        btn(rx+bw+5,y+96,bw,17,"Связи",GOLD,false,()->form("rebind",List.of("ROOM","TRIGGER","GATE вход","EXIT","GATE выход / -","Живых одновременно"),List.of(q.room(),q.trigger(),q.entrance(),q.exit(),q.gate(),""+q.cap()))).active=!q.published();
        int by=bottom-60;btn(rx,by,bw,17,"Валидация",GREEN,false,()->send("validate "+q.id()));btn(rx+bw+5,by,bw,17,q.published()?"Снять":"Опубликовать",q.published()?WARN:GREEN,true,()->{
           if(confirm.equals("publish")){send((q.published()?"unpublish ":"publish ")+q.id());confirm="";}else{confirm="publish";local=q.published()?"Маршрут перестанет запускаться. Нажмите ещё раз.":"Триггер будет запускать бой. Нажмите ещё раз.";}}); 
        btn(rx,by+20,bw,17,"Копия",GOLD,false,()->form("clone",List.of("ID копии","Δ X","Δ Y","Δ Z"),List.of(q.id()+"_copy","32","0","0")));
        btn(rx+bw+5,by+20,bw,17,"Триггер",GOLD,false,()->{var v=trigger();form("trigger-config",List.of("Условие ENTRY / INTERACT / SIGNAL / DELAY","Задержка (тики)"),List.of(v.mode(),""+v.ticks()));});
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
      }btn(rx,bottom,bw,17,"Силуэты",GREEN,true,()->StudioClient.view(""));btn(rx+bw+5,bottom,bw,17,"Ритм спавна",GOLD,false,()->{if(q!=null&&!q.waves().isEmpty()){var a=q.waves().get(Math.clamp(waveIndex,0,q.waves().size()-1));form("wave-cadence",List.of("FLOW / INTERVAL / KILLS","Интервал (тики)","Убийств на партию","Первая задержка (тики)"),List.of(a.cadence()==null?"FLOW":a.cadence(),""+Math.max(5,a.interval()),""+Math.max(1,a.batch()),""+a.initialDelay()));}}).active=q!=null&&!q.published()&&!q.waves().isEmpty();
   }else if(tab==3){
      if(q!=null){
        var pr=prize();btn(rx,bottom-60,bw,17,"Профиль награды",GREEN,true,()->prizeForm(q,pr)).active=!q.published();
        btn(rx+bw+5,bottom-60,bw,17,"Якорь → жезл",GOLD,false,()->send("begin-anchor-survey "+q.id())).active=pr!=null&&!q.published();
        if(mobLoot()){
          var rule=lootRule();btn(rx,bottom-40,bw,17,"Правило / новое",GOLD,false,()->mobRuleForm(rule)).active=!q.published();
          btn(rx+bw+5,bottom-40,bw,17,"Добавить лут",GREEN,true,()->form("mob-loot-add",List.of("Предмет ID (поиск)","Минимум","Максимум","Шанс % (CHANCE)","Вес (WEIGHTED)"),List.of("minecraft:golden_apple","1","1","100","100"))).active=rule!=null&&!q.published();
          int third=(rw-8)/3;btn(rx,bottom-20,third,17,"‹ Предмет",GOLD,false,()->{mobEntryIndex=Math.max(0,mobEntryIndex-1);rebuild();}).active=rule!=null&&mobEntryIndex>0;
          btn(rx+third+4,bottom-20,third,17,"Предмет ›",GOLD,false,()->{mobEntryIndex=Math.min(Math.max(0,rule.choices().size()-1),mobEntryIndex+1);rebuild();}).active=rule!=null&&mobEntryIndex+1<rule.choices().size();
          btn(rx+2*(third+4),bottom-20,third,17,"Удалить",WARN,false,()->{if(confirm.equals("mob-delete")){send("mob-loot-remove "+q.id()+" "+rule.scope()+" "+rule.target()+" "+mobEntryIndex);mobEntryIndex=Math.max(0,mobEntryIndex-1);confirm="";}else{confirm="mob-delete";local="Подтвердите удаление предмета.";}}).active=rule!=null&&!rule.choices().isEmpty()&&!q.published();
        }else{
        btn(rx,bottom-40,rw,17,"Добавить предмет",GOLD,false,()->form("reward-entry",List.of("Item ID (поиск)","Минимум","Максимум","Вес"),List.of("minecraft:golden_apple","1","1","100"))).active=pr!=null&&!pr.mode().equals("TABLE")&&!q.published();
        btn(rx,bottom-20,rw,17,"Удалить выбранный",WARN,false,()->{if(confirm.equals("prize-remove")){send("reward-remove "+q.id()+" "+rewardIndex);rewardIndex=Math.max(0,rewardIndex-1);confirm="";}else{confirm="prize-remove";local="Подтвердите удаление записи.";}}).active=pr!=null&&!pr.choices().isEmpty()&&!q.published();}
        btn(rx,bottom,bw,17,"Показать сундук",GOLD,false,()->StudioClient.view("reward")).active=pr!=null;
        btn(rx+bw+5,bottom,bw,17,"Выбрать комнату",GOLD,false,()->{tab=1;search="";offset=0;rebuild();});
      }else btn(rx,bottom,rw,17,"Выбрать комнату",GOLD,false,()->{tab=1;search="";offset=0;rebuild();});
   }else{
      btn(x+10,bottom,130,17,"Просмотреть по XYZ",GREEN,true,()->form("chest",List.of("X","Y","Z"),List.of("","","")));
      btn(x+145,bottom,105,17,"Сбросить просмотр",GOLD,false,()->send("chest-clear"));btn(x+w-100,bottom,90,17,"Закрыть",GOLD,false,this::onClose);
   }
 }
 private List<String> doorStyles(StudioFrame.DoorView q){return List.of("SLIDE","SPLIT","CENTER","CASCADE","CURTAIN","INSTANT");}
 private static String styleName(String v){return switch(v){case "SLIDE"->"Сдвиг";case "SPLIT"->"От краёв";case "CENTER"->"Из центра";case "CASCADE"->"Каскад";case "CURTAIN"->"Занавес";case "INSTANT"->"Сразу";default->v;};}
 private static String typeName(String v){return switch(v){case "BLOCK"->"Блочные ворота";case "GRATE"->"Железная решётка";case "AUTHORED_BLOCK"->"Построенные ворота";case "AUTHORED_GRATE"->"Построенная решётка";case "NATIVE"->"Существующая дверь";case "GENERATED"->"Новая обычная дверь";case "WALL_DOOR"->"Дверь из стены";default->GateShapes.shaped(v)?GateShapes.label(GateShapes.shape(v))+(v.startsWith("AUTHORED_")?" · построенная":" · решётка"):v;};}
 private DungeonLayout.Area gateZone(){var a=zone();if(a==null)throw new IllegalArgumentException("Выберите область");var b=new me.copimine.dungeon.domain.Cuboid(a.x1(),a.y1(),a.z1(),a.x2(),a.y2(),a.z2());return new DungeonLayout.Area(a.name(),d().dimension(),DungeonLayout.Kind.GATE,b,a.enabled());}
 private StudioFrame.DoorView typedDoor(String type){
   var q=door();var a=zone();if(q==null||a==null)return null;
   try{String dir=WorkshopRules.DIRS.contains(q.direction())?q.direction():"UP",app=WorkshopRules.APPEAR.contains(q.appearance())?q.appearance():"RUNE",style=doorStyles(q).contains(q.style())?q.style():"SLIDE";Map<Long,String> states=Map.of(),wall=Map.of();String appear="START";
      if(type.equals("GRATE")&&q.fittedShape()!=null&&!q.fittedShape().isEmpty())return shapeOption(GateShapes.shape(q.fittedShape()));
      if((type.equals("BLOCK")||type.equals("GRATE"))&&q.detected().equals(type)&&q.observedAuthoredStates()!=null&&!q.observedAuthoredStates().isEmpty()){wall=q.observedAuthoredStates();type="AUTHORED_"+type;}
      if(type.equals("NATIVE")){if(q.observedNativeStates()==null||q.observedNativeStates().isEmpty())return null;states=q.observedNativeStates();style="HINGE";}
      if(type.equals("GENERATED")||type.equals("WALL_DOOR")){if(type.equals("GENERATED")&&!q.detected().equals("AIR")||type.equals("WALL_DOOR")&&(q.observedWallStates()==null||q.observedWallStates().isEmpty()))return null;dir=a.x2()>a.x1()?"NORTH":"EAST";app="OAK_DOOR";style="HINGE";states=WorkshopRules.generatedSigns(gateZone(),app,dir);if(type.equals("WALL_DOOR")){wall=q.observedWallStates();appear="CLEAR";}}
      return new StudioFrame.DoorView(q.name(),style,dir,app,q.ticks(),q.condition(),q.value(),q.trigger(),type,q.detected(),states,q.observedNativeStates(),wall,q.observedWallStates(),appear,0,"-",0,q.frameStates(),q.audio(),q.observedAuthoredStates(),q.fittedShape());
   }catch(RuntimeException ex){return null;}
 }
 private List<String> shapeChoices(){var list=new ArrayList<>(List.of("RECT","STEP","ROUND","POINT"));var q=door();if(q!=null&&"AUTHORED_GRATE_CUSTOM".equals(q.fittedShape()))list.add("CUSTOM");return list;}
 private StudioFrame.DoorView shapeOption(String shape){
   var q=door();if(q==null)return null;
   if(shape.equals("RECT")){if(q.fittedShape()!=null&&!q.fittedShape().isEmpty()||!Set.of("AIR","GRATE").contains(q.detected()))return null;return typedDoor("GRATE");}
   if(q.fittedShape()==null||q.fittedShape().isEmpty()||!GateShapes.shape(q.fittedShape()).equals(shape))return null;
   try{String t=q.fittedShape();var signs=t.startsWith("AUTHORED_")?q.observedAuthoredStates():Map.<Long,String>of();var out=new StudioFrame.DoorView(q.name(),"SLIDE","UP","RUNE",q.ticks(),q.condition(),q.value(),q.trigger(),t,q.detected(),Map.of(),q.observedNativeStates(),signs,q.observedWallStates(),"START",0,"-",0,q.frameStates(),q.audio(),q.observedAuthoredStates(),q.fittedShape());gateSpec(gateZone(),out,out.style());return out;}catch(RuntimeException e){return null;}
 }
 private void doorForm(StudioFrame.DoorView q){doorForm(q,q.style());}
 private void doorForm(StudioFrame.DoorView q,String style){
   if(q==null)return;doorDraft=q;
   if(q.type().startsWith("AUTHORED_")){form("door-authored",List.of("Анимация открытия/закрытия","Направление","Тиков на шаг","Условие открытия","Волна или задержка","Имя TRIGGER или -"),List.of(style,q.direction(),""+q.ticks(),q.condition(),""+q.value(),q.trigger()));return;}
   if(q.type().equals("NATIVE")){form("door-existing",List.of("Условие открытия","Волна или задержка","Имя TRIGGER или -"),List.of(q.condition(),""+q.value(),q.trigger()));return;}
   if(created(q)){form("door-generated",List.of("Материал двери","Куда смотрит дверь","Условие ПОЯВЛЕНИЯ","Волна или тики появления","Триггер появления или -","Пауза появления (тики)","Условие ОТКРЫТИЯ","Волна или тики открытия","Триггер открытия или -"),List.of(q.appearance(),q.direction(),q.appearWhen(),""+q.appearValue(),q.appearTrigger(),""+q.appearDelay(),q.condition(),""+q.value(),q.trigger()));return;}
   form("door-config",List.of("Анимация открытия/закрытия","Направление","RUNE явная / блок под цвет стены","Тиков на шаг","Условие открытия","Волна или задержка","Имя TRIGGER или -","Тип конструкции"),List.of(style,q.direction(),q.appearance(),""+q.ticks(),q.condition(),""+q.value(),q.trigger(),q.type()));
 }
 private StudioFrame.DoorView draftDoorForm(){
   var q=activeDoor();var a=fields.stream().map(EditBox::getValue).map(String::strip).toList();String style=q.style(),dir=q.direction(),app=q.appearance(),cond=q.condition(),trigger=q.trigger();int ticks=q.ticks(),value=q.value();Map<Long,String> states=q.nativeStates();String appear=q.appearWhen(),appearTrigger=q.appearTrigger();int appearValue=q.appearValue(),appearDelay=q.appearDelay();
   if(modal.equals("door-existing")){style="HINGE";cond=a.get(0);value=Integer.parseInt(a.get(1));trigger=a.get(2);}
   else if(modal.equals("door-authored")){style=a.get(0);dir=a.get(1);ticks=Integer.parseInt(a.get(2));cond=a.get(3);value=Integer.parseInt(a.get(4));trigger=a.get(5);}
   else if(modal.equals("door-generated")){style="HINGE";app=a.get(0);dir=a.get(1);appear=a.get(2);appearValue=Integer.parseInt(a.get(3));appearTrigger=a.get(4);appearDelay=Integer.parseInt(a.get(5));cond=a.get(6);value=Integer.parseInt(a.get(7));trigger=a.get(8);states=WorkshopRules.generatedSigns(gateZone(),app,dir);}
   else{style=a.get(0);dir=a.get(1);app=a.get(2);ticks=Integer.parseInt(a.get(3));cond=a.get(4);value=Integer.parseInt(a.get(5));trigger=a.get(6);}
   var result=new StudioFrame.DoorView(q.name(),style,dir,app,ticks,cond,value,trigger,q.type(),q.detected(),states,q.observedNativeStates(),q.wallStates(),q.observedWallStates(),appear,appearValue,appearTrigger,appearDelay,q.frameStates(),q.audio(),q.observedAuthoredStates(),q.fittedShape());
   gateSpec(gateZone(),result,style);return result;
 }
 private void localDoorPreview(){try{doorDraft=draftDoorForm();previewModal();}catch(RuntimeException ex){local=ex.getMessage()==null?"Проверьте параметры":ex.getMessage();}}
 private WorkshopRules.Door gateSpec(DungeonLayout.Area zone,StudioFrame.DoorView q,String style){return new WorkshopRules.Door(q.name(),zone.dimension(),WorkshopRules.geometry(zone),style,q.direction(),q.appearance(),q.ticks(),q.condition(),q.value(),q.trigger(),q.type(),q.nativeStates(),q.wallStates(),q.appearWhen(),q.appearValue(),q.appearTrigger(),q.appearDelay(),DoorAudio.normalized(q.audio()));}
 private void prizeForm(StudioFrame.Room q,StudioFrame.PrizeView p){var ex=d().areas().stream().filter(a->a.kind().equals("EXIT")&&a.name().equals(q.exit())).findFirst().orElse(null);if(ex==null){local="Нет EXIT";return;}
   form("reward-profile",List.of("TABLE / FIXED / WEIGHTED / MOB_LOOT","Способ выдачи / появления","Роллов (1–8)","X в EXIT","Y в EXIT","Z в EXIT","Loot table или -","Порог появления (волна / убийства / тики)","Задержка появления (тики)","Анимация появления"),
     p==null?List.of("TABLE","INVENTORY","1",""+ex.x1(),""+ex.y1(),""+ex.z1(),q.reward().isEmpty()?"minecraft:chests/simple_dungeon":q.reward(),"0","0","FADE"):List.of(p.mode(),p.delivery(),""+p.rolls(),""+p.x(),""+p.y(),""+p.z(),p.table(),""+p.revealWave(),""+p.delay(),p.animation()));}
 private void mobRuleForm(StudioFrame.MobLootView q){form("mob-loot-config",List.of("TEMPLATE / WAVE / INSTANCE","Моб / № волны / волна:моб","FIXED / CHANCE / WEIGHTED","Роллов (WEIGHTED)"),q==null?List.of("TEMPLATE",mob,"FIXED","1"):List.of(q.scope(),q.target(),q.mode(),""+q.rolls()));}
 private Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState> frame(DungeonLayout.Area zone,WorkshopRules.Door spec){
    var live=door();if(!frameVisible||live==null||live.frameStates()==null)return Map.of();
    var out=new LinkedHashMap<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState>();var b=zone.box();
    boolean alongX=b.sizeX()>1||b.sizeZ()==1&&Set.of("NORTH","SOUTH").contains(spec.direction());
    if(b.sizeX()==1&&b.sizeZ()==1&&spec.hinges()){var facing=spec.closed(new net.minecraft.core.BlockPos(b.minX(),b.minY(),b.minZ())).getValue(net.minecraft.world.level.block.DoorBlock.FACING);alongX=facing.getAxis()==net.minecraft.core.Direction.Axis.Z;}
    if(b.sizeX()==1&&b.sizeZ()==1&&!spec.hinges()){
       long x=live.frameStates().keySet().stream().map(net.minecraft.core.BlockPos::of).filter(p->p.getZ()==b.minZ()&&p.getX()!=b.minX()).count();
       long z=live.frameStates().keySet().stream().map(net.minecraft.core.BlockPos::of).filter(p->p.getX()==b.minX()&&p.getZ()!=b.minZ()).count();alongX=x>z;
    }
    for(var e:live.frameStates().entrySet()){var p=net.minecraft.core.BlockPos.of(e.getKey());if(alongX?p.getZ()!=b.minZ():p.getX()!=b.minX())continue;var st=net.minecraft.world.level.block.Block.stateById(e.getValue());if(!st.isAir()&&!WorkshopRules.positions(zone,spec).contains(p))out.put(p,st);}
    return out;
 }
 private Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState> wallWithFrame(WorkshopRules.Door spec,Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState> frame){var m=new LinkedHashMap<>(frame);m.putAll(wallPreview(spec));return m;}
 private void doorTypes(GuiGraphicsExtractor g){
   var a=zone();var q=door();if(a==null||q==null)return;var zone=gateZone();
   g.text(font,clip(font,a.name()+" · обнаружено "+q.detected()+" · выберите конструкцию",w-24),x+12,y+25,GOLD);
   var types=List.of("BLOCK","GRATE","NATIVE","GENERATED","WALL_DOOR");int cw=(w-24)/3,ch=Math.max(65,(h-62)/2);
   for(int i=0;i<types.size();i++){String type=types.get(i);int xx=x+12+(i%3)*cw,yy=y+34+(i/3)*ch;well(g,xx,yy,cw-6,ch-20);
     var option=typedDoor(type);if(option==null){g.text(font,clip(font,type.equals("GENERATED")?"Нужен пустой проём 1×2 или 2×2":type.equals("WALL_DOOR")?"Нужна цельная стена 1×2 или 2×2":"Нет подписанных створок",cw-14),xx+5,yy+19,MUTED);continue;}
     var spec=gateSpec(zone,option,option.style());var fr=frame(zone,spec);if(type.equals("WALL_DOOR"))GateAssemblyPreview.renderActual(g,zone,wallWithFrame(spec,fr),xx+2,yy+2,xx+cw-8,yy+ch-21,!fr.isEmpty(),viewAngle);else GateAssemblyPreview.render(g,zone,spec,new HashSet<>(WorkshopRules.positions(zone,spec)),xx+2,yy+2,xx+cw-8,yy+ch-21,false,fr,viewAngle);
   }
 }
 private void shapeGallery(GuiGraphicsExtractor g){
   var q=door();if(q==null)return;var choices=shapeChoices();int cols=choices.size()<=4?2:3,cw=(w-24)/cols,ch=Math.max(65,(h-70)/2);
   g.text(font,clip(font,"Выберите силуэт · реальные блоки / образцы · арки 5–6 × 5–6",w-24),x+12,y+27,GOLD);
   for(int i=0;i<choices.size();i++){
      String shape=choices.get(i);var option=shapeOption(shape);int xx=x+12+(i%cols)*cw,yy=y+42+(i/cols)*ch;well(g,xx,yy,cw-6,ch-20);
      if(shape.equals("CUSTOM")&&option==null){g.text(font,"Обновите выделение",xx+5,yy+22,MUTED);continue;}
      var zone=option==null?new DungeonLayout.Area("sample",d().dimension(),DungeonLayout.Kind.GATE,new me.copimine.dungeon.domain.Cuboid(0,0,0,4,5,0),false):gateZone();
      WorkshopRules.Door spec=option==null?new WorkshopRules.Door("sample",zone.dimension(),WorkshopRules.geometry(zone),"SLIDE","UP","RUNE",3,"CLEAR",0,"-",shape.equals("RECT")?"GRATE":"GRATE_"+shape,Map.of()):gateSpec(zone,option,option.style());
      var fr=option==null?sampleFrame(zone,spec):frame(zone,spec);
      GateAssemblyPreview.render(g,zone,spec,new HashSet<>(WorkshopRules.positions(zone,spec)),xx+2,yy+1,xx+cw-8,yy+ch-31,false,fr,viewAngle);
      g.text(font,option!=null?"✓ Совпадает с кладкой":"Образец · нужна такая кладка",xx+5,yy+ch-32,option!=null?GOLD:MUTED);
   }
 }
 private Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState> sampleFrame(DungeonLayout.Area zone,WorkshopRules.Door spec){
   var mask=new HashSet<>(WorkshopRules.positions(zone,spec));var out=new LinkedHashMap<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState>();var b=zone.box();for(int y=b.minY()-1;y<=b.maxY()+1;y++)for(int x=b.minX()-1;x<=b.maxX()+1;x++){var p=new net.minecraft.core.BlockPos(x,y,0);if(!mask.contains(p))out.put(p,net.minecraft.world.level.block.Blocks.DEEPSLATE_BRICKS.defaultBlockState());}return out;
 }
 private Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState> wallPreview(WorkshopRules.Door spec){var wall=new LinkedHashMap<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState>();spec.wallStates().forEach((key,value)->wall.put(net.minecraft.core.BlockPos.of(key),WorkshopRules.wallState(value)));return wall;}
 private void doorPreview(GuiGraphicsExtractor g){
   var a=zone();var q=activeDoor();if(a==null||q==null)return;var zone=gateZone();var b=zone.box();
   var actualFrame=frame(zone,gateSpec(zone,q,q.style()));String context=frameVisible?actualFrame.isEmpty()?" · без соседних блоков":" · стена: "+actualFrame.size()+" блоков":" · без стены";
   g.text(font,clip(font,a.name()+" · "+typeName(q.type())+" · "+Math.max(b.sizeX(),b.sizeZ())+"×"+b.sizeY()+context,hinge(q)?w-24:w-138),x+12,y+27,GOLD);
   if(hinge(q)){
      var spec=gateSpec(zone,q,"HINGE");var fr=frame(zone,spec);
      if(created(q)){
         boolean wall=spec.fromWall();int cw=(w-24)/2,ch=(h-99)/2;
         for(int i=0;i<4;i++){int xx=x+12+(i%2)*cw,yy=y+43+(i/2)*ch;well(g,xx,yy,cw-6,ch-4);
           int phase=i;
           if(i==3){boolean over=(g.mouseX()>=xx&&g.mouseX()<xx+cw-6&&g.mouseY()>=yy&&g.mouseY()<yy+ch-4)||wallCycle!=null&&wallCycle.isFocused()&&Minecraft.getInstance().getLastInputType()!=net.minecraft.client.InputType.MOUSE;long now=System.nanoTime();if(over&&hoverCard!=3){hoverCard=3;hoverStart=now;}else if(!over)hoverCard=-1;phase=over?(int)(((now-hoverStart)/50_000_000L)%120)/40:0;}
           if(phase==0){GateAssemblyPreview.renderActual(g,zone,wall?wallWithFrame(spec,fr):fr,xx+4,yy+4,xx+cw-10,yy+ch-18,!fr.isEmpty(),viewAngle);}
           else{boolean open=phase==2;var closed=open?Set.<net.minecraft.core.BlockPos>of():new HashSet<>(WorkshopRules.positions(zone));GateAssemblyPreview.render(g,zone,spec,closed,xx+4,yy+4,xx+cw-10,yy+ch-18,open,fr,viewAngle);}
           String text=phase==0?(wall?"Исходная стена":"Пустой проём"):phase==1?"Дверь появилась":"Открыта";
           g.centeredText(font,i==3?"Цикл · "+text:text,xx+(cw-6)/2,yy+ch-(i==3?29:16),GOLD);
         }
         g.text(font,clip(font,"Появление: "+q.appearWhen()+" "+q.appearValue()+" · пауза "+q.appearDelay()+" т.    Открытие: "+q.condition()+" "+q.value(),w-24),x+12,y+h-48,GOLD);
      }else{
         int cw=(w-24)/2,hh=h-102;for(int i=0;i<2;i++){int xx=x+12+i*cw,yy=y+47;well(g,xx,yy,cw-6,hh);var closed=i==0?new HashSet<>(WorkshopRules.positions(zone,spec)):Set.<net.minecraft.core.BlockPos>of();
           GateAssemblyPreview.render(g,zone,spec,closed,xx+5,yy+7,xx+cw-11,yy+hh-20,i==1,fr,viewAngle);
           g.centeredText(font,i==0?"Закрыта":"Открыта",xx+(cw-6)/2,yy+hh-14,GOLD);
         }
      }
      g.text(font,"Ванильные створки: без дополнительных анимаций.",x+12,y+h-36,MUTED);return;
   }
   int cw=(w-24)/3,ch=Math.max(63,(h-69)/2);var styles=doorStyles(q);long now=System.nanoTime();int hit=-1;
   for(int i=0;i<styles.size();i++){int xx=x+12+(i%3)*cw,yy=y+40+(i/3)*ch;boolean over=g.mouseX()>=xx&&g.mouseX()<xx+cw-6&&g.mouseY()>=yy&&g.mouseY()<yy+ch-2;
      if(over){hit=i;break;}}
   if(hit<0&&Minecraft.getInstance().getLastInputType()!=net.minecraft.client.InputType.MOUSE)for(int i=0;i<motionButtons.size();i++)if(motionButtons.get(i).isFocused()){hit=i;break;}
   if(hit!=hoverCard){if(hoverCard>=0&&hoverCard<styles.size()){returnFrom[hoverCard]=lastClosed[hoverCard];returnStart[hoverCard]=now;}hoverCard=hit;hoverStart=now;if(hit>=0)returnStart[hit]=0;}
   for(int index=0;index<styles.size();index++){
      String st=styles.get(index);int xx=x+12+(index%3)*cw,yy=y+40+(index/3)*ch;well(g,xx,yy,cw-6,ch-20);
      var spec=gateSpec(zone,q,st);var fr=frame(zone,spec);var groups=WorkshopRules.groups(zone,spec);int n=groups.size();double base=closeFirst?0:n,shown=base;
      if(index==hoverCard)shown=GatePreviewMotion.cycle(n,q.ticks(),closeFirst,(now-hoverStart)*1e-9);
      else if(returnStart[index]!=0){double elapsed=(now-returnStart[index])*1e-9;shown=GatePreviewMotion.returnTo(returnFrom[index],base,elapsed);if(elapsed>=.28)returnStart[index]=0;}
      double prev=lastClosed[index];lastClosed[index]=shown;GateAssemblyPreview.renderMotion(g,zone,spec,groups,shown,xx+2,yy+1,xx+cw-8,yy+ch-31,fr,viewAngle);
      if(index==hoverCard){g.fill(xx,yy,xx+cw-6,yy+1,GOLD);g.fill(xx,yy+ch-21,xx+cw-6,yy+ch-20,GOLD);}
      String phase=index!=hoverCard&&returnStart[index]==0?(closeFirst?"Открыта · наведи":"Закрыта · наведи"):shown<.002?"Открыта":shown>n-.002?"Закрыта":shown>=prev?"Закрытие":"Открытие";g.text(font,phase,xx+4,yy+ch-31,index==hoverCard?GOLD:MUTED);
   }
 }
 // Rebuild after input only on next tick, preserving cursor and text.
 private boolean refreshList;
 private void listRefresh(){refreshList=true;}
 @Override public void tick(){super.tick();if(refreshList){refreshList=false;rebuild();if(filter!=null){setFocused(filter);filter.setFocused(true);filter.moveCursorToEnd(false);}}}
 private void renderGuide(GuiGraphicsExtractor g){
   String[][] rows={
    {"1. Разметьте границы","Новая зона → жезл A/B: точка по ногам, по взгляду или кликом в мире.","Для сложного контура выберите Флажки, цвет группы, этаж и высоты."},
    {"2. Назначьте тип и имя","Комната — бой, Вход/Триггер — запуск, GATE — дверь, SPAWN — место мобов.","Выберите зону в списке: границы и 3D снимок видимых блоков."},
    {"3. Настройте комнату","Свяжите ROOM, TRIGGER, GATE, EXIT. При необходимости включите закрытие входа.","В «Мобы» выберите модель, количество, волны, задержку или условие убийств."},
    {"4. Двери и награды","Для ворот выберите тип, анимацию, условия открытия и звук; наведите на превью.","Награда: позиция сундука, состав, фиксированный лут либо шанс."},
    {"5. Проверьте и опубликуйте","В комнате нажмите «Валидация»; затем «Опубликовать» с подтверждением.","В 3D: ЛКМ вращение, ПКМ сдвиг, колесо масштаб, WASD/QE полёт."}
   };
   int yy=y+35;int step=12+Math.max(0,Math.min(8,(h-210)/18));g.text(font,"Шаги "+(guidePage*2+1)+"–"+Math.min(5,guidePage*2+2)+" из 5",x+w-118,y+24,MUTED);
   for(int k=guidePage*2;k<Math.min(rows.length,guidePage*2+2);k++){var row=rows[k];g.text(font,clip(font,row[0],w-24),x+12,yy,GOLD);yy+=step;
     for(int i=1;i<row.length;i++){g.text(font,clip(font,row[i],w-24),x+16,yy,PAPER);yy+=step;}yy+=h>=300?5:1;}
 }
 @Override public void extractRenderState(GuiGraphicsExtractor g){
   g.fill(x-1,y-1,x+w+1,y+h+1,0xff121410);g.fill(x,y,x+w,y+h,IRON);g.fill(x+1,y+1,x+w-1,y+h-1,PLATE);
   g.fill(x+2,y+2,x+w-2,y+22,0xff302d24);g.text(font,"ДАНЖ  /  "+(modal.isEmpty()?"Мастерская":modal.equals("clone")?"Копия комнаты":modal.equals("new")?"Новый маршрут":modal.equals("guide")?"Краткое руководство":modal.equals("survey")?"Жезл разметки":modal.equals("flag-workspace")?"Флажки и зоны":modal.equals("flag-inspect")?"Подробный осмотр":"Настройка"),x+10,y+8,PAPER);
   if(d()!=null){
    if(modal.equals("guide")){renderGuide(g);}else if(modal.equals("survey")){renderSurvey(g);}else if(modal.equals("flag-groups")||modal.equals("flag-editor")){renderFlags(g);}else if(modal.equals("flag-inspect")){renderInspector(g);}else if(modal.equals("flag-workspace")){renderFlagWorkspace(g);}else if(modal.equals("door-sounds")){renderAudio(g);}else if(modal.equals("door-preview")){doorPreview(g);}else if(modal.equals("door-type")){doorTypes(g);}else if(modal.equals("gate-shape")){shapeGallery(g);}else if(modal.equals("assign-kind")){g.text(font,"A/B выделено. Что находится в этой области?",x+12,y+30,GOLD);}else if(modal.equals("focus-pick")){g.text(font,"В точке пересекаются области. Выберите нужную.",x+12,y+30,GOLD);}else if(!modal.isEmpty()){int cols=fieldNames.size()>5?2:1,cw=(w-24)/cols;
      for(int i=0;i<fields.size();i++){g.text(font,clip(font,fieldNames.get(i),cw-8),x+12+(i%cols)*cw,y+40+(i/cols)*27,MUTED);field(g,fields.get(i));}
    }else{
      if(tab!=4)g.fill(x+split+2,y+49,x+split+3,y+h-34,RULE);
      if(tab!=4&&filter!=null)field(g,filter);
      var q=room();
      if(tab==0){var a=zone();if(d().pending()!=null){var p=d().pending();g.text(font,clip(font,p.kind()+" · "+p.name(),rw),rx,y+53,PAPER);g.text(font,p.role().equals("REWARD_ANCHOR")?"Точка сундука: A или B жезлом":"Выделите блоки A и B жезлом",rx,y+70,GOLD);g.text(font,clip(font,"Shift+клик: соседняя пустая ячейка",rw),rx,y+84,MUTED);}
       else if(a!=null){g.text(font,clip(font,areaLabel(area),rw),rx,y+73,PAPER);
        if(h<230){g.text(font,clip(font,a.x1()+","+a.y1()+","+a.z1()+" → "+a.x2()+","+a.y2()+","+a.z2(),rw),rx,y+85,MUTED);
        g.text(font,clip(font,(a.x2()-a.x1()+1)+"×"+(a.y2()-a.y1()+1)+"×"+(a.z2()-a.z1()+1)+" · "+(a.arenaRole().isEmpty()?"Без роли":a.arenaRole()),rw),rx,y+97,GOLD);
        if(door()!=null)g.text(font,clip(font,typeName(door().type())+" · AUTO: "+door().detected(),rw),rx,y+109,GOLD);}
        else{g.text(font,a.x1()+", "+a.y1()+", "+a.z1(),rx,y+85,MUTED);g.text(font,a.x2()+", "+a.y2()+", "+a.z2(),rx,y+97,MUTED);
        g.text(font,clip(font,a.arenaRole().isEmpty()?"Роль арены не задана":a.arenaRole(),rw),rx,y+109,GOLD);
        if(door()!=null)g.text(font,clip(font,"Тип: "+typeName(door().type())+" · AUTO: "+door().detected(),rw),rx,y+133,GOLD);
        g.text(font,(a.x2()-a.x1()+1)+" × "+(a.y2()-a.y1()+1)+" × "+(a.z2()-a.z1()+1)+" блоков",rx,y+121,MUTED);}
         if(h>=300 && selectedInspection()){
          var snapshot=d().inspect();int ph=h-253;
          miniViewer.draw(g,font,rx,y+148,rw,ph,snapshot.shape(),snapshot,true);
          g.text(font,clip(font,"Нажмите 3D для подробного осмотра · "+snapshot.marks().size()+" меток",rw),rx,y+148+ph+3,MUTED);
         }else if(h>=300)g.text(font,clip(font,"Нажмите 3D для снимка выбранной зоны",rw),rx,y+151,MUTED);
        }else{g.text(font,"Выберите зону",rx,y+74,MUTED);
         if(h>=300){g.text(font,clip(font,"1. Новая зона: жезл A/B или флажки",rw),rx,y+98,PAPER);g.text(font,clip(font,"2. Назначьте тип и имя",rw),rx,y+116,PAPER);g.text(font,clip(font,"3. Настройте двери, комнату и мобов",rw),rx,y+134,PAPER);g.text(font,clip(font,"4. Проверьте маршрут и награду",rw),rx,y+152,PAPER);}}
      }else if(tab==1){if(q!=null){g.text(font,clip(font,q.id()+" / "+q.waves().size()+" волн"+(q.published()?" · опубликован":" · черновик"),rw),rx,y+74,PAPER);g.text(font,clip(font,q.room()+" → "+q.exit()+" · "+trigger().mode(),rw),rx,y+86,MUTED);}else g.text(font,"Создайте или выберите маршрут",rx,y+74,MUTED);
      }else if(tab==2){g.text(font,clip(font,label(mob),rw),rx,y+52,PAPER);var e=StudioClient.model(mob);if(e!=null)try{
        int ph=Math.max(45,Math.min(88,h-151)),pw=Math.min(rw/2,112);float scale=Math.min(pw/(e.getBbWidth()+.6f),(ph-5)/Math.max(1f,e.getBbHeight()));EntityPortraitWidget.extractEntityInInventoryFollowsMouse(g,rx+rw-pw,y+62,rx+rw-4,y+62+ph,scale,0f,e);
       }catch(RuntimeException ignored){}
       if(q!=null&&!q.waves().isEmpty()){var v=q.waves().get(Math.clamp(waveIndex,0,q.waves().size()-1));g.text(font,clip(font,"Волна "+(waveIndex+1)+"/"+q.waves().size(),rw-62),rx,y+68,GOLD);g.text(font,clip(font,v.mob()+" ×"+v.count(),rw-62),rx,y+81,MUTED);g.text(font,clip(font,v.spawn(),rw-62),rx,y+93,MUTED);}
      }else if(tab==3){
        var pr=prize();if(pr!=null){g.text(font,pr.mode()+" · "+pr.delivery(),rx,y+54,PAPER);g.text(font,"Якорь: "+pr.x()+", "+pr.y()+", "+pr.z(),rx,y+67,MUTED);
          if(pr.mode().equals("MOB_LOOT")){var rule=lootRule();if(rule!=null){g.text(font,clip(font,rule.scope()+" "+rule.target()+" · "+rule.mode(),rw),rx,y+79,GOLD);
          if(!rule.choices().isEmpty()){var c=rule.choices().get(Math.clamp(mobEntryIndex,0,rule.choices().size()-1));var item=BuiltInRegistries.ITEM.getValue(Identifier.parse(c.item()));if(item!=null)g.item(new ItemStack(item),rx,y+92);g.text(font,clip(font,c.item(),rw-22),rx+22,y+91,PAPER);
          g.text(font,clip(font,c.min()+"–"+c.max()+" · "+(rule.mode().equals("CHANCE")?java.math.BigDecimal.valueOf(c.chance(),2)+"% независимо":rule.mode().equals("WEIGHTED")?"вес "+c.weight():"фиксированно"),rw-22),rx+22,y+103,MUTED);}}
          else g.text(font,"Добавьте правило: тип, волна, экземпляр",rx,y+80,GOLD);}
          else if(pr.mode().equals("TABLE"))g.text(font,clip(font,"Таблица: "+pr.table(),rw),rx,y+82,GOLD);
          else if(!pr.choices().isEmpty()){var it=pr.choices().get(Math.clamp(rewardIndex,0,pr.choices().size()-1));var item=BuiltInRegistries.ITEM.getValue(Identifier.parse(it.item()));if(item!=null){g.item(new ItemStack(item),rx,y+82);g.text(font,clip(font,it.item(),rw-22),rx+22,y+82,GOLD);g.text(font,"Кол-во "+it.min()+"–"+it.max()+" · вес "+it.weight(),rx+22,y+95,MUTED);}}
        if(pr.delivery().startsWith("CHEST")||pr.delivery().equals("EXISTING_CHEST"))g.text(font,clip(font,pr.delivery().equals("CHEST_ON_WAVE")?"После волны "+pr.revealWave()+", лут после финала":pr.delivery().equals("CHEST_ON_KILLS")?"После "+pr.revealWave()+" убийств; лут после финала":pr.delivery().equals("CHEST_ON_TIME")?"Через "+pr.revealWave()+" тиков; лут после финала":pr.delivery().equals("EXISTING_CHEST")?"Существующий: только регистрация":"Сундук после зачистки",rw),rx,y+119,GOLD);
        }else g.text(font,"Выберите профиль доставки и наполнения",rx,y+54,MUTED);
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
