package me.copimine.fabric;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import sun.misc.Unsafe;

/** Headless real Screen.tick and Button fields. Never constructs Minecraft, a window or a renderer. */
public final class AlchemyScreenContract {
    private static Unsafe factory;
    private static final List<String> problems=new ArrayList<>();
    private static Field locate(Class<?> cls,String name) throws ReflectiveOperationException {
        Field f=cls.getDeclaredField(name);f.setAccessible(true);return f;
    }
    private static void write(Object o, Class<?> cls, String field,Object value) throws Exception {
        locate(cls,field).set(o,value);
    }
    private static void check(String label, boolean ok){
        System.out.printf("ALCHEMY_SCREEN %s=%s%n",label,ok);
        if(!ok)problems.add(label);
    }
    private static Button button(){return Button.builder(Component.literal("probe"),b->{}).bounds(0,0,20,20).build();}
    private static void timeline() throws Exception {
        var screen=(LabScreen)factory.allocateInstance(LabScreen.class);
        var action=button();var refresh=button();
        write(screen,LabScreen.class,"data",List.of("0","0","1","58","72","0","12","1","58","dummy"));
        write(screen,LabScreen.class,"opened",System.nanoTime()-1_000_000_000L);
        write(screen,LabScreen.class,"sealActions",List.of(action));
        write(screen,LabScreen.class,"refresh",refresh);
        screen.tick();
        check("localTimerDoesNotDisable",action.active);
        check("canRequestServerState",refresh.active);
        write(screen,LabScreen.class,"sent",true);
        write(screen,LabScreen.class,"sentAt",System.nanoTime());
        screen.tick();
        check("awaitingReplyDisablesDuplicate",!action.active&&!refresh.active);
    }
    private static void inventory() throws Exception {
        var screen=(LabScreen)factory.allocateInstance(LabScreen.class);
        var client=(Minecraft)factory.allocateInstance(Minecraft.class);
        var player=(LocalPlayer)factory.allocateInstance(LocalPlayer.class);
        var inventory=new Inventory(player,new EntityEquipment());
        write(player,Player.class,"inventory",inventory);
        client.player=player;
        write(screen,Screen.class,"minecraft",client);
        write(screen,LabScreen.class,"choose",true);
        write(screen,LabScreen.class,"start",button());
        write(screen,LabScreen.class,"sealActions",List.of());
        var slotsField=locate(LabScreen.class,"slots");
        slotsField.set(screen, Map.class.isAssignableFrom(slotsField.getType())?new LinkedHashMap<>():new LinkedHashSet<>());
        var ctor=Class.forName("me.copimine.fabric.LabScreen$Cell").getDeclaredConstructor(LabScreen.class,int.class,int.class,int.class);
        ctor.setAccessible(true);
        var cell=(Button)ctor.newInstance(screen,0,0,0);
        try{write(screen,LabScreen.class,"cells",List.of(cell));}catch(NoSuchFieldException oldDoesNotRefresh){}
        check("emptyCellInitiallyDisabled",!cell.active);
        var ordinary=new ItemStack(Items.STICK,2);
        inventory.setItem(0,ordinary);
        screen.tick();
        check("serverFilledSlotBecomesClickable",cell.active);
        var pick=LabScreen.class.getDeclaredMethod("pick",int.class);pick.setAccessible(true);pick.invoke(screen,0);
        var protectedStack=ordinary.copy();protectedStack.set(DataComponents.LORE,new ItemLore(List.of(Component.literal("keepsake"))));
        inventory.setItem(0,protectedStack);
        screen.tick();
        Object selection=slotsField.get(screen);
        boolean clear=selection instanceof Map<?,?> m?m.isEmpty():((Set<?>)selection).isEmpty();
        check("serverReplacementClearsSelection",clear);
    }
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        Items.STICK.builtInRegistryHolder().bindComponents(DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE,64).build());
        factory=(Unsafe)locate(Unsafe.class,"theUnsafe").get(null);
        timeline();inventory();
        if(!problems.isEmpty())throw new AssertionError("Rejected screen cases: "+problems);
        System.out.println("ALCHEMY_SCREEN_CONTRACT_PASS timerAdvisory=true selectionFollowsInventory=true duplicateGate=true noGui=true");
    }
}
