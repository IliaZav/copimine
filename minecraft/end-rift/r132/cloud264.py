"""Build the dedicated-server Fabric 26.4 port of Incendo Cloud from MIT source."""
from pathlib import Path
import hashlib,io,json,os,subprocess,sys,tempfile,zipfile

work,lab,jdk=map(lambda p:Path(p).resolve(),sys.argv[1:])
pins={
    'cloud17.jar':'89394225731613f432bcf5ff771e05f984d97b096457f0ab5a50e9c01648c69c',
    'cloud-fabric-src.jar':'71d4f81f6b71eabdea22803557d94868c2250f6c9570e8872350d7a96f6a4e7a',
    'cloud-minecraft-modded-common-src.jar':'25ad83b051eb78cad2765f6c1a0d45d01dc029dbbacdb3acfa85f6458da0dc17',
    'api.jar':'b509448ac506d607319f182537f0b35d71007582ec741832a1f111e5b5b70b38',
    'checker.jar':'508c83c62c344f6f7ee28f47b88a8797d6116d043bfd1ca0576c828dd1df2880',
    'perms.jar':'e38d88d97e6eb4e17fa5b14b16d5a9757fb857b43ade434d7e4699eb053a09a4'
}
for name,digest in pins.items():
    if hashlib.sha256((work/name).read_bytes()).hexdigest()!=digest:raise ValueError(name)
version='2.0.0-beta.17.copimine.1'
def port(text):
    if 'class FabricCommandRegistrationHandler' in text:
        text=text[:text.index('    static class Client<')]+text[text.index('    static class Server<'):]
        text=text.replace('    static class Server<', """
    @SuppressWarnings({"rawtypes","unchecked"})
    private static CommandNode<CommandSourceStack> adapt(CommandNode<CommandSourceStack> node) {
        var check = net.fabricmc.fabric.api.permission.v1.PermissionPredicates.custom(context -> {
            var source = context.get(net.fabricmc.fabric.api.permission.v1.PermissionContext.COMMAND_SOURCE_STACK);
            return source != null && node.canUse(source);
        }, false);
        CommandNode<CommandSourceStack> copy;
        if (node instanceof com.mojang.brigadier.tree.ArgumentCommandNode<CommandSourceStack, ?> arg) {
            com.mojang.brigadier.arguments.ArgumentType<?> type = switch (arg.getType()) {
                case com.mojang.brigadier.arguments.StringArgumentType s -> switch (s.getType()) {
                    case SINGLE_WORD -> net.minecraft.commands.arguments.StringArgument.word();
                    case QUOTABLE_PHRASE -> net.minecraft.commands.arguments.StringArgument.string();
                    case GREEDY_PHRASE -> net.minecraft.commands.arguments.StringArgument.greedyString();
                };
                case com.mojang.brigadier.arguments.IntegerArgumentType i ->
                    net.minecraft.commands.arguments.IntegerArgument.integer(i.getMinimum(), i.getMaximum());
                default -> arg.getType();
            };
            var builder = Commands.argument(arg.getName(),type);
            builder.requires((java.util.function.Predicate) check);
            if (arg.getCommand() != null) builder.executes(arg.getCommand());
            if (arg.getRedirect() != null) builder.forward(arg.getRedirect(),arg.getRedirectModifier(),arg.isFork());
            copy = builder.build();
        } else {
            copy = node.createBuilder().requires((java.util.function.Predicate) check).build();
        }
        for (var child : node.getChildren()) copy.addChild(adapt(child));
        return copy;
    }

    static class Server<""").replace('dispatcher.addChild(baseNode);',
        'var ported = adapt(baseNode); dispatcher.addChild(ported);').replace(
        'dispatcher.addChild(buildRedirect(alias, baseNode));',
        'dispatcher.addChild(adapt(buildRedirect(alias, ported)));')
        text='\n'.join(l for l in text.splitlines() if not l.startswith(('import net.fabricmc.fabric.api.client.','import net.minecraft.client.')))
    if 'class ModdedPredicatePermissions' in text:
        text=text[:text.index('    public static final class Client {')]+'}'
    if 'class TeamParser' in text:
        begin=text.index('        final ClientPacketListener')
        text=text[:begin]+'        throw new UnsupportedOperationException("Dedicated server only");'+text[text.index('\n    }',begin):]
    text='\n'.join(l for l in text.splitlines() if not l.startswith('import net.minecraft.client.'))
    return (text.replace('!side.includeDedicated','side == Commands.CommandSelection.INTEGRATED')
        .replace('!side.includeIntegrated','side == Commands.CommandSelection.DEDICATED')
        .replace('ResourceKeyArgument.key(', 'ResourceArgument.resource(')
        .replace('ResourceKeyArgument;', 'ResourceArgument;')
        .replace('ParticleArgument::particle','ignored -> ParticleArgument.particle()')
        .replace('BlockPredicateArgument::blockPredicate','ignored -> BlockPredicateArgument.blockPredicate()')
        .replace('ItemArgument::item','ignored -> ItemArgument.item()')
        .replace('TimeArgument.time()','TimeArgument.time(0)')
        .replace('new Vec2Argument(centerIntegers)','Vec2Argument.vec2(centerIntegers)')
        .replace('SharedSuggestionProvider','CommandSourceStack')
        .replace('reverseMapped.registryAccess()','reverseMapped.getServer().registryAccess()')
        .replace('.getAllTeams()', '.getServer().getScoreboard().getTeamNames()')
        .replace('!(nativeSource instanceof CommandSourceStack commandSourceStack)', 'nativeSource == null')
        .replace('resultFunction.apply(commandSourceStack)', 'resultFunction.apply(nativeSource)'))

def package(original,classes,prefix,license_text,child=None):
    buf=io.BytesIO()
    with zipfile.ZipFile(buf,'w',zipfile.ZIP_DEFLATED) as out:
        for name in original.namelist():
            if name in ('org/incendo/cloud/fabric/FabricClientCommandManager.class',
                        'org/incendo/cloud/fabric/FabricCommandRegistrationHandler$Client.class'):continue
            if (classes/name).is_file():continue
            data=original.read(name)
            if name=='fabric.mod.json':
                m=json.loads(data)
                m.update(version=version,environment='server')
                m.setdefault('depends',{})['minecraft']='26.4'
                if child is not None:
                    m['depends']['fabric-permission-api-v1']='>=2.0.6'
                data=json.dumps(m).encode()
            if child is not None and name.startswith('META-INF/jars/cloud-minecraft-modded-common-'):
                data=child
            if name.endswith('.class') and b'SharedSuggestionProvider' in data: raise ValueError(name)
            out.writestr(zipfile.ZipInfo(name),data,zipfile.ZIP_DEFLATED)
        for f in sorted((classes/'org/incendo/cloud'/prefix).rglob('*.class')):
            out.writestr(zipfile.ZipInfo(f.relative_to(classes).as_posix()),f.read_bytes(),zipfile.ZIP_DEFLATED)
        out.writestr(zipfile.ZipInfo('LICENSE-Incendo.txt'),license_text)
    return buf.getvalue()

with tempfile.TemporaryDirectory(dir=work) as tmp:
    root=Path(tmp)
    sources=[]
    classes=root/'out'
    cp=[work/n for n in pins if 'src' not in n]
    cloud=zipfile.ZipFile(work/'cloud17.jar')
    for jar in cloud.namelist():
        if jar.endswith('.jar'):
            lib=root/Path(jar).name
            lib.write_bytes(cloud.read(jar))
            cp.append(lib)
            if 'modded-common' in jar: common=zipfile.ZipFile(io.BytesIO(lib.read_bytes()))
    cp.extend(p for folder in ('versions','libraries','api') for p in (lab/folder).rglob('*.jar'))
    for component in ('cloud-minecraft-modded-common','cloud-fabric'):
        with zipfile.ZipFile(work/(component+'-src.jar')) as z:
            for n in z.namelist():
                if not n.endswith('.java'):continue
                t=z.read(n).decode()
                if 'SharedSuggestionProvider' not in t and not n.endswith(('ModdedParserMappings.java','TeamParser.java','FabricServerCommandManager.java')):continue
                license_text=t[:t.index('package org.')].replace('// ','').replace('//\n','\n')
                src=root/Path(n).name
                src.write_text(port(t),'utf8')
                sources.append(src)
    subprocess.run([str(jdk/'javac'),'-J-Xmx384m','--release','25','-proc:none','-encoding','UTF-8',
                    '-cp',os.pathsep.join(map(str,cp)),'-d',str(classes),*map(str,sources)],check=True)
    child=package(common,classes,'minecraft',license_text)
    data=package(cloud,classes,'fabric',license_text,child)
    (work/'CopiMine-Cloud-26.4.jar').write_bytes(data)
    print(hashlib.sha256(data).hexdigest())
