from pathlib import Path
import argparse,shutil,difflib
parser=argparse.ArgumentParser(description='Reproduce the original source transformation in a new scratch directory.')
for arg in ('workspace','base','track'):
 parser.add_argument('--'+arg,type=lambda s:Path(s).resolve(),required=True)
a=parser.parse_args()
root=a.workspace
root.mkdir(parents=True,exist_ok=False)
src=root/'src'
orig=root/'original'
base=a.base  # Original R3 admin module source directory.
track=a.track  # Pinned R131 client source directory.
mapping={
 'me/copimine/fabric/admin/DeskServer.java':base/'DeskServer.java',
 'me/copimine/client/DeskReceiver.java':base/'DeskReceiver.java',
 'me/copimine/client/admin/AdminHubScreen.java':track/'me/copimine/client/admin/AdminHubScreen.java'
}
for name,p in mapping.items():
 for dest in (src,orig):
  f=dest/name;f.parent.mkdir(parents=True,exist_ok=True);shutil.copyfile(p,f)
def edit(name,fn):
 p=src/name;s=p.read_text('utf-8');n=fn(s);assert n!=s,name;p.write_text(n,'utf-8')
def once(s,a,b):
 assert s.count(a)==1,(a,s.count(a));return s.replace(a,b)
def deskserver(s):
 s=once(s,'            var legacy=root.getChild("cmadmin").getChild("gui").getCommand();\n','')
 start=s.index('                if(!allowed(src,user))return denied(src);')
 end=s.index('                return 1;\n',start)+len('                return 1;\n')
 s=s[:start]+'                return AdminHubRoute.open(src,0);\n'+s[end:]
 s=once(s,'.then(Commands.literal("classic").executes(ctx->allowed(ctx.getSource(),ctx.getSource().getPlayer())?legacy.run(ctx):denied(ctx.getSource())))','.then(Commands.literal("classic").executes(open))')
 s=once(s,'if(root.getChild("cmadmin").getCommand()!=open || root.getChild("admin").getCommand()!=open)','if(root.getChild("cmadmin").getCommand()!=open || root.getChild("admin").getCommand()!=open\n                || root.getChild("cmadmin").getChild("gui").getCommand()!=open\n                || root.getChild("cmadmin").getChild("classic").getCommand()!=open)')
 return s
edit('me/copimine/fabric/admin/DeskServer.java',deskserver)
p=src/'me/copimine/fabric/admin/AdminHubRoute.java'
p.write_text('''package me.copimine.fabric.admin;

import me.copimine.fabric.auth.AuthModule;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

/** Only explicit, authorized admin opens reach the single unified hub. */
public final class AdminHubRoute {
    private static final PermissionCheck ADMIN = new PermissionCheck.Require(Permissions.COMMANDS_ADMIN);
    private AdminHubRoute() {}
    public static int open(CommandSourceStack src, int tab) {
        if (src == null) return 0;
        ServerPlayer user = src.getPlayer();
        // Keep every check from DeskServer.allowed. Do not fall back to AdminFrame or DeskFrame.
        if (user == null || user.connection == null || user.hasDisconnected()
            || !ADMIN.check(src.permissions()) || !ADMIN.check(user.permissions())
            || src.getServer().getPlayerList().getPlayer(user.getUUID()) != user
            || !AuthModule.isAuthenticated(user) || !AdminHubServer.isAdmin(src.getServer(), user)) {
            src.sendFailure(Component.literal("\\u0412\\u043e\\u0439\\u0434\\u0438\\u0442\\u0435 \\u043f\\u043e\\u0434 \\u0443\\u0447\\u0451\\u0442\\u043d\\u043e\\u0439 \\u0437\\u0430\\u043f\\u0438\\u0441\\u044c\\u044e \\u0430\\u0434\\u043c\\u0438\\u043d\\u0438\\u0441\\u0442\\u0440\\u0430\\u0442\\u043e\\u0440\\u0430."));
            return 0;
        }
        if (!ServerPlayNetworking.canSend(user, AdminHubWire.SyncFrame.ID)) {
            src.sendFailure(Component.literal("\\u041e\\u0431\\u043d\\u043e\\u0432\\u0438\\u0442\\u0435 CopiMine \\u0447\\u0435\\u0440\\u0435\\u0437 \\u043b\\u0430\\u0443\\u043d\\u0447\\u0435\\u0440 \\u0434\\u043b\\u044f \\u043e\\u0442\\u043a\\u0440\\u044b\\u0442\\u0438\\u044f \\u0430\\u0434\\u043c\\u0438\\u043d\\u043a\\u0438."));
            return 0;
        }
        return AdminHubServer.openHub(src, tab) ? 1 : 0;
    }
}
''','utf-8')
def deskreceiver(s):
 s=once(s,'import me.copimine.fabric.admin.DeskFrame;','import me.copimine.fabric.admin.DeskFrame;\nimport me.copimine.client.admin.AdminHubScreen;')
 start=s.index('            var client=ctx.client();')
 end=s.index('        });',start)
 return s[:start]+'''            // request zero was a legacy open packet. Never construct ControlDesk.
            if (frame.request() <= 0) return;
            ctx.client().execute(() -> {
                var client = ctx.client();
                if (client.player == null || client.getConnection() == null || client.gui == null) return;
                if (client.gui.screen() instanceof AdminHubScreen hub) hub.offerDeskReport(frame);
            });
'''+s[end:]
edit('me/copimine/client/DeskReceiver.java',deskreceiver)
def screen(s):
 s=once(s,'import me.copimine.fabric.admin.AdminHubWire;','import me.copimine.fabric.admin.AdminHubWire;\nimport me.copimine.fabric.admin.DeskFrame;')
 s=once(s,'    private int tab, group, ticks;','''    private int tab, group, ticks;
    private long receivedAt = System.nanoTime();
    private static final java.util.concurrent.atomic.AtomicInteger FINANCE_NEXT = new java.util.concurrent.atomic.AtomicInteger();
    private int financeRequest, financeDeadline;
    private String financeTarget = "", financeLabel = "";
    private List<String> financeReport = List.of();''')
 s=once(s,'        super.init();\n        reset();','''        super.init();
        // The large hub may use more space than the shared dungeon-workshop chrome.
        // Leave the separate workshop screens and their layout unchanged.
        w = Math.min(width - 10, 1120);
        h = Math.min(height - 10, 640);
        left = (width - w) / 2;
        top = (height - h) / 2;
        x = left + (w >= 480 ? 124 : 40);
        wide = left + w - 10 - x;
        y = top + 36;
        bottom = top + h - 25;
        reset();''')
 s=once(s,'        super("\\u0423\\u043f\\u0440\\u0430\\u0432\\u043b\\u0435\\u043d\\u0438\\u0435 CopiMine \\u00b7 R131");'.encode().decode('unicode_escape'),'        super("\\u0423\\u043f\\u0440\\u0430\\u0432\\u043b\\u0435\\u043d\\u0438\\u0435 CopiMine");'.encode().decode('unicode_escape'))
 s=once(s,'        data = next;\n','        data = next;\n        receivedAt = System.nanoTime();\n')
 s=once(s,'        if (++ticks % 20 == 0) AdminHubClient.requestRefresh(tab);','''        if (++ticks % 20 == 0) AdminHubClient.requestRefresh(tab);
        if (financeRequest != 0 && ticks > financeDeadline) {
            financeRequest = 0;
            financeReport = List.of("\\u041d\\u0435\\u0442 \\u043e\\u0442\\u0432\\u0435\\u0442\\u0430 \\u0431\\u0430\\u043d\\u043a\\u0430. \\u041f\\u043e\\u0432\\u0442\\u043e\\u0440\\u0438\\u0442\\u0435 \\u0437\\u0430\\u043f\\u0440\\u043e\\u0441.");
        }''')
 mark='    private void open(int id) {'
 s=once(s,mark,'''    /** Same gated server command used by the former desk. Only the matching request is displayed. */
    private void loadFinance(AdminHubWire.PlayerRow row) {
        if (row != null && data.players().stream().noneMatch(p -> p.uuid().equals(row.uuid()) && p.name().equals(row.name()))) {
            showToast(false, "\\u0418\\u0433\\u0440\\u043e\\u043a \\u0432\\u044b\\u0448\\u0435\\u043b. \\u041e\\u0431\\u043d\\u043e\\u0432\\u0438\\u0442\\u0435 \\u0441\\u043f\\u0438\\u0441\\u043e\\u043a."); return;
        }
        if (row != null && !row.name().matches("[A-Za-z0-9_]{1,16}")) return;
        financeRequest = FINANCE_NEXT.updateAndGet(i -> i == Integer.MAX_VALUE ? 1 : i + 1);
        financeTarget = row == null ? "" : row.uuid();
        financeLabel = row == null ? "\\u0421\\u0432\\u043e\\u0434\\u043a\\u0430 \\u0431\\u0430\\u043d\\u043a\\u0430" : row.name();
        financeDeadline = ticks + 240;
        financeReport = List.of("\\u0417\\u0430\\u0433\\u0440\\u0443\\u0436\\u0430\\u0435\\u043c\\u2026");
        scroll = 0;
        command("cmadmin finance " + financeRequest + (row == null ? "" : " " + row.name()));
    }

    public void offerDeskReport(DeskFrame frame) {
        if (frame.request() <= 0 || frame.request() != financeRequest) return;
        if (!frame.info().isEmpty() && !frame.info().equals(financeTarget)) return;
        if (!financeTarget.isEmpty() && data.players().stream().noneMatch(p -> p.uuid().equals(financeTarget))) {
            financeRequest = 0;
            financeReport = List.of("\\u0418\\u0433\\u0440\\u043e\\u043a \\u0432\\u044b\\u0448\\u0435\\u043b; \\u0437\\u0430\\u043f\\u0440\\u043e\\u0441\\u0438\\u0442\\u0435 \\u0434\\u0430\\u043d\\u043d\\u044b\\u0435 \\u0437\\u0430\\u043d\\u043e\\u0432\\u043e.");
            return;
        }
        financeRequest = 0;
        financeReport = frame.data().lines().toList();
        if (tab == 6 && group == 3) scroll = 0;
    }

'''+mark)
 # Existing panel on the Modules tab retains all three sub-tabs, adds private bank report.
 # Match the exact textual labels independent of encoding of shell.
 bank='\\u0411\\u0430\\u043d\\u043a'.encode().decode('unicode_escape')
 label='\\u0413\\u0440\\u0438\\u0444 \\u00b7 \\u041c\\u043e\\u0434\\u0443\\u043b\\u0438'.encode().decode('unicode_escape')
 plu='\\u041f\\u043b\\u0430\\u0433\\u0438\\u043d\\u044b \\u0441\\u0435\\u0440\\u0432\\u0435\\u0440\\u0430'.encode().decode('unicode_escape')
 journal='\\u0416\\u0443\\u0440\\u043d\\u0430\\u043b'.encode().decode('unicode_escape')
 old=f'new String[]{{"{label}", "{plu}", "{journal}"}}'
 assert s.count(old)==2
 s=s.replace(old,f'new String[]{{"{label}", "{plu}", "{journal}", "{bank}"}}')
 s=once(s,f'case 6 -> new String[]{{"{label}", "{plu}", "{journal}", "{bank}"}}[Math.clamp(group, 0, 2)]',f'case 6 -> new String[]{{"{label}", "{plu}", "{journal}", "{bank}"}}[Math.clamp(group, 0, 3)]')
 s=once(s,'    @Override protected String caption() {\n        return switch (tab) {','''    @Override protected String caption() {
        String caption = switch (tab) {''')
 s=once(s,'    private static String diffLabel(String raw) {','''    private static String diffLabel(String raw) {''') if False else s
 i=s.index('    private static String diffLabel(String raw) {')
 # replace final closing of caption()
 before=s[:i];end=before.rfind('        };\n    }')
 assert end!=-1
 before=before[:end]+'''        };
        long age = Math.max(0, (System.nanoTime() - receivedAt) / 1_000_000_000L);
        return age >= 8 ? "\\u0414\\u0430\\u043d\\u043d\\u044b\\u0435 \\u0443\\u0441\\u0442\\u0430\\u0440\\u0435\\u043b\\u0438 (" + age + " \\u0441) \\u00b7 " + caption : caption;
    }'''+before[end+len('        };\n    }'):]
 s=before+s[i:]
 # Compact nav in narrow windows: legal non-overlapping bounds.
 n='''        navBar(!back.isEmpty(), backTip, () -> stepHistory(true),
            !forward.isEmpty(), fwdTip, () -> stepHistory(false),'''
 pos=s.index(n); stop=s.index('        int cols = ',pos)
 oldnav=s[pos:stop]
 s=s[:pos]+'''        if (wide < 350) {
            int b = 24, refresh = 28;
            btn(x, caret, b, 17, "\\u2039", backTip, WHITE, back.isEmpty() ? null : () -> stepHistory(true));
            btn(x + b + 4, caret, b, 17, "\\u203a", fwdTip, WHITE, forward.isEmpty() ? null : () -> stepHistory(false));
            int qx = x + (b + 4) * 2;
            dropdownBtn(qx, caret, Math.max(20, wide - (b + 4) * 2 - refresh - 4), 17, "\\u041f\\u0435\\u0440\\u0435\\u0439\\u0442\\u0438", "\\u0411\\u044b\\u0441\\u0442\\u0440\\u043e\\u0435 \\u043c\\u0435\\u043d\\u044e", GREEN, quickJumpOptions());
            btn(x + wide - refresh, caret, refresh, 17, "\\u21bb", "\\u041e\\u0431\\u043d\\u043e\\u0432\\u0438\\u0442\\u044c", BLUE, () -> AdminHubClient.requestRefresh(tab));
            caret += 22;
        } else {
'''+oldnav.rstrip()+'''
        }

'''+s[stop:]
 # Overiew metrics readable on smaller widths, leave room for action grid at shortest heights.
 s=once(s,'            case 0 -> {\n                metric(0, 4,','            case 0 -> {\n                int metricCols = wide < 450 && bottom - caret >= 126 ? 2 : 4;\n                metric(0, metricCols,')
 s=once(s,'metric(1, 4,','metric(1, metricCols,')
 s=once(s,'                metric(2, 4,','                if (metricCols == 2) caret += 39;\n                metric(2 % metricCols, metricCols,')
 s=once(s,'                metric(3, 4,','                metric(3 % metricCols, metricCols,')
 # Add bank subtab before existing plugin list without dropping prior action paths.
 find='''                } else {
                    String[] ops = {'''
 replacement='''                } else if (group == 3) {
                    cols = 1;
                    int bw = Math.max(48, (wide - 4) / 2);
                    btn(x, caret, bw, 19, "\\u0421\\u0432\\u043e\\u0434\\u043a\\u0430 \\u0431\\u0430\\u043d\\u043a\\u0430", "\\u041f\\u043e\\u043b\\u0443\\u0447\\u0438\\u0442\\u044c \\u043e\\u0431\\u0449\\u0438\\u0439 \\u043e\\u0442\\u0447\\u0451\\u0442", GREEN, () -> loadFinance(null));
                    List<DropOption> accounts = new ArrayList<>();
                    for (var row : data.players()) {
                        accounts.add(DropOption.item(row.name(), false, () -> loadFinance(row)));
                    }
                    dropdownBtn(x + bw + 4, caret, wide - bw - 4, 19, "\\u0421\\u0447\\u0451\\u0442 \\u0438\\u0433\\u0440\\u043e\\u043a\\u0430", "\\u041e\\u0442\\u0447\\u0451\\u0442 \\u043f\\u043e \\u0432\\u044b\\u0431\\u0440\\u0430\\u043d\\u043d\\u043e\\u043c\\u0443 \\u0438\\u0433\\u0440\\u043e\\u043a\\u0443", BLUE, accounts);
                    caret += 23;
                    if (!financeLabel.isEmpty()) info(financeLabel, GREEN);
                    if (financeReport.isEmpty()) info("\\u0412\\u044b\\u0431\\u0435\\u0440\\u0438\\u0442\\u0435 \\u0441\\u0432\\u043e\\u0434\\u043a\\u0443 \\u0438\\u043b\\u0438 \\u0438\\u0433\\u0440\\u043e\\u043a\\u0430.", DIM);
                    for (String line : financeReport) {
                        if (!line.isBlank()) item(line, line, WHITE, () -> showToast(true, line));
                    }
                } else {
                    String[] ops = {'''
 s=once(s,find,replacement)
 return s
edit('me/copimine/client/admin/AdminHubScreen.java',screen)
diff=''
for n in mapping:
 a=(orig/n).read_text('utf-8').splitlines(keepends=True)
 b=(src/n).read_text('utf-8').splitlines(keepends=True)
 diff+=''.join(difflib.unified_diff(a,b,'a/'+n,'b/'+n))
(root/'source-changes.patch').write_text(diff,'utf-8')
print('source patch',len(diff))

