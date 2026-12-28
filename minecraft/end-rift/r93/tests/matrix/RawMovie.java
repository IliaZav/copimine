package review;
import java.io.*;import java.nio.*;import java.nio.file.*;import java.util.concurrent.*;
import net.minecraft.client.*;
/** Native rendered frames directly into FFmpeg. Continuous capture with real clock, no offline slideshow, no GUI synthesis. */
final class RawMovie{
 Process proc;OutputStream out;long first,last;int sent;boolean finished;long since(){return first==0?0:(System.nanoTime()-first)/1000000;}
 void capture(Minecraft c){long n=System.nanoTime();if(finished||n-last<80_000_000L)return;last=n;
  Screenshot.takeScreenshot(c.gameRenderer.mainRenderTarget(),im->{try(im){if(finished)return;if(out==null){first=System.nanoTime();var log=Path.of("movie-encode.log");proc=new ProcessBuilder("/usr/bin/ffmpeg","-v","error","-nostdin","-y","-f","rawvideo","-pixel_format","rgba","-video_size",im.getWidth()+"x"+im.getHeight(),"-framerate","12","-use_wallclock_as_timestamps","1","-i","pipe:0","-an","-vf","scale=720:-2","-c:v","libx264","-preset","ultrafast","-crf","23","-threads","2","-pix_fmt","yuv420p","-fps_mode","vfr","-movflags","+faststart","worker-live.mp4").redirectError(log.toFile()).start();out=new BufferedOutputStream(proc.getOutputStream(),1<<19);}
    ByteBuffer b=im.getPixelBytes().duplicate();byte[] raw=new byte[b.remaining()];b.get(raw);out.write(raw);sent++;
    if(sent%150==1)System.out.println("LAB_NATIVE_MOVIE clockMs="+since()+" sample="+sent);
  }catch(IOException e){throw new RuntimeException(e);}});}
 void end(){finished=true;try{if(out!=null){out.close();if(!proc.waitFor(20,TimeUnit.SECONDS)||proc.exitValue()!=0)throw new IOException("FFmpeg");}System.out.println("LAB_NATIVE_MOVIE_END frames="+sent+" clockMs="+since());}catch(Exception e){throw new RuntimeException(e);}}
}
