package me.copimine.client;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import me.copimine.fabric.SiegeBatteryWarning;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Optional proof image: project the actual emitted client-side mesh, without claiming a play screenshot. */
public final class SiegeTellMeshPreview {
    record Face(List<SiegeTellMeshContract.Vertex> points,double depth){}
    private static void panel(StringBuilder svg,boolean cannon,int center){
        int color=cannon?SiegeBatteryWarning.CANNON_COLOR:SiegeBatteryWarning.MORTAR_COLOR;
        var points=SiegeTellMeshContract.capture(Direction.UP,color,2,true,Vec3.ZERO,Vec3.ZERO);
        var faces=new ArrayList<Face>();
        for(int i=0;i<points.size();i+=4){
            var p=points.subList(i,i+4);
            faces.add(new Face(p,p.stream().mapToDouble(pt->pt.pos().x+pt.pos().z+pt.pos().y).sum()));
        }
        faces.sort(Comparator.comparingDouble(Face::depth));
        for(var f:faces){
            int shade=f.points().getFirst().color();
            svg.append("<polygon points=\"");
            for(var pt:f.points()){
                Vec3 p=pt.pos();
                svg.append(String.format(Locale.ROOT,"%.3f,%.3f ",center+(p.x-p.z)*43,228+(p.x+p.z)*16-p.y*69));
            }
            svg.append(String.format(Locale.ROOT,"\" fill=\"#%06x\" fill-opacity=\"%.3f\"/>%n",shade&0xFFFFFF,((shade>>>24)&255)/255d));
        }
    }
    public static void main(String[] args)throws Exception{
        StringBuilder svg=new StringBuilder("""
            <svg xmlns="http://www.w3.org/2000/svg" width="880" height="460" viewBox="0 0 880 460">
              <rect width="880" height="460" fill="#151718"/>
              <rect x="22" y="91" width="403" height="290" rx="8" fill="#252320" stroke="#42382e"/>
              <rect x="455" y="91" width="403" height="290" rx="8" fill="#252320" stroke="#42382e"/>
              <text x="24" y="43" font-family="sans-serif" font-size="25" fill="#e2d4bd">CopiMine · Волна VI</text>
              <text x="25" y="67" font-family="sans-serif" font-size="15" fill="#ada69a">Предупреждения перед попаданием · проекция игровых мешей</text>
              <text x="45" y="128" font-family="sans-serif" font-size="19" fill="#e5c69c">Мортира</text>
              <text x="478" y="128" font-family="sans-serif" font-size="19" fill="#db9c7d">Пушка</text>
              <text x="44" y="350" font-family="sans-serif" font-size="14" fill="#bdb3a5">Низкий сколотый обод и шесть выступов</text>
              <text x="477" y="350" font-family="sans-serif" font-size="14" fill="#bdb3a5">Четыре приподнятых направляющих</text>
              <text x="25" y="419" font-family="sans-serif" font-size="14" fill="#9f9b94">Оба обода совпадают с радиусом попадания: 3 блока. Это не скриншот из игры.</text>
            """);
        panel(svg,false,222);panel(svg,true,656);svg.append("</svg>\n");
        Files.writeString(Path.of(args[0]),svg);
    }
}
