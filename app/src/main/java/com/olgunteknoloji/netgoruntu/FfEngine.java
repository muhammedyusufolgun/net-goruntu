package com.olgunteknoloji.netgoruntu;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Offline FFmpeg 8.0.1 command-line engine, using immutable local source files. */
final class FfEngine {
    interface Lines { void line(String line) throws Exception; }
    interface Progress { void update(double fraction,String label); }
    final File ffmpeg,ffprobe; volatile Process running; volatile boolean cancelled;
    static final int RECORD=31; // pts float64, dts float64, byte pos int64, key boolean, pict char, last key int32
    static final class Meta { JSONObject json; double duration=Double.NaN,fps=Double.NaN,start=Double.NaN; int width,height; boolean audio,interlaced; String codec="",container="",force=""; }
    static final class At { final int index,keyIndex; final double pts,dts; final long pos; final boolean key; final char type;
        At(int i,double p,double d,long a,boolean k,char t,int ki){index=i;pts=p;dts=d;pos=a;key=k;type=t;keyIndex=ki;} }
    FfEngine(Context c){File d=new File(c.getApplicationInfo().nativeLibraryDir);ffmpeg=new File(d,"libffmpeg.so");ffprobe=new File(d,"libffprobe.so");}
    void begin(){cancelled=false;} void cancel(){cancelled=true;Process p=running;if(p!=null)p.destroy();}
    void check()throws IOException{if(cancelled||Thread.currentThread().isInterrupted())throw new IOException("İşlem iptal edildi.");}
    int run(File executable,List<String> args,File diagnostic,Lines stdout,boolean allowPartial)throws Exception {
        check();if(!executable.isFile()||!executable.canExecute())throw new IOException("Bu cihaz mimarisi için video motoru bulunamadı.");
        ArrayList<String> command=new ArrayList<>();command.add(executable.getAbsolutePath());command.addAll(args);
        ProcessBuilder builder=new ProcessBuilder(command);builder.environment().put("LC_ALL","C");builder.environment().put("LANG","C");
        Process p=builder.start();running=p;
        Thread err=new Thread(()->{try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getErrorStream(),StandardCharsets.UTF_8));FileOutputStream o=new FileOutputStream(diagnostic,true)){String l;long max=16L*1024*1024;while((l=r.readLine())!=null){if(diagnostic.length()<max){o.write((l+"\n").getBytes(StandardCharsets.UTF_8));}}}catch(Exception ignored){}},"ffmpeg-diagnostics");err.start();
        int rc;
        try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream(),StandardCharsets.UTF_8))){String l;while((l=r.readLine())!=null){check();if(stdout!=null)stdout.line(l);}rc=p.waitFor();}
        finally{if(p.isAlive())p.destroyForcibly();running=null;err.join(3000);}
        check();if(rc!=0&&!allowPartial)throw new IOException(executable.getName()+" çıkış kodu "+rc+". Motor uyarıları inceleme kaydında.");if(rc!=0){try(FileOutputStream o=new FileOutputStream(diagnostic,true)){o.write(("\nPARTIAL PROCESS EXIT: "+rc+"\n").getBytes(StandardCharsets.UTF_8));}}return rc;
    }
    static double numeric(String value){try{return Double.parseDouble(value);}catch(Exception e){return Double.NaN;}}
    static double num(JSONObject j,String key){return numeric(j.optString(key,""));}
    static double ratio(String s){String[] p=s.split("/");if(p.length==2){double den=numeric(p[1]);return den==0?Double.NaN:numeric(p[0])/den;}return numeric(s);}
    static String forced(String name){String n=name.toLowerCase(Locale.ROOT);if(n.endsWith(".vvc")||n.endsWith(".h266")||n.endsWith(".266"))return "vvc";if(n.endsWith(".h265")||n.endsWith(".265")||n.endsWith(".hevc"))return "hevc";if(n.endsWith(".h264")||n.endsWith(".264"))return "h264";if(n.endsWith(".av1")||n.endsWith(".obu"))return "obu";if(n.endsWith(".dav"))return "dhav";if(n.endsWith(".mjpg")||n.endsWith(".mjpeg"))return "mjpeg";return "";}
    ArrayList<String> input(File f,String force){ArrayList<String> a=new ArrayList<>(Arrays.asList("-probesize","67108864","-analyzeduration","67108864"));if(!force.isEmpty())a.addAll(Arrays.asList("-f",force));a.add(f.getAbsolutePath());return a;}
    ArrayList<String> ffInput(File f,String force){ArrayList<String> a=new ArrayList<>(Arrays.asList("-hide_banner","-nostdin","-v","warning","-y","-probesize","67108864","-analyzeduration","67108864","-threads","3","-fflags","+genpts"));if(!force.isEmpty())a.addAll(Arrays.asList("-f",force));a.addAll(Arrays.asList("-i",f.getAbsolutePath()));return a;}
    void version(File out,File diagnostic)throws Exception {StringBuilder b=new StringBuilder();run(ffmpeg,Arrays.asList("-version"),diagnostic,l->b.append(l).append('\n'),false);EvidenceCase.write(out,b.toString());}
    Meta probe(File file,String original,File metadata,File diagnostic)throws Exception {
        Exception start=null;String force=forced(original);
        for(String f:new String[]{"",force}){if(start!=null&&f.isEmpty())break;try{
            StringBuilder b=new StringBuilder();ArrayList<String>a=new ArrayList<>(Arrays.asList("-v","warning","-show_format","-show_streams","-show_chapters","-show_programs","-of","json"));a.addAll(input(file,f));
            run(ffprobe,a,diagnostic,l->{if(b.length()<24_000_000)b.append(l).append('\n');else throw new IOException("Metadata sınırı aşıldı.");},true);
            JSONObject j=new JSONObject(b.toString());Meta m=new Meta();m.json=j;m.force=f;JSONObject fmt=j.optJSONObject("format");if(fmt!=null){m.container=fmt.optString("format_name");m.duration=num(fmt,"duration");m.start=num(fmt,"start_time");}
            JSONArray streams=j.optJSONArray("streams");if(streams!=null)for(int i=0;i<streams.length();i++){JSONObject s=streams.getJSONObject(i);String kind=s.optString("codec_type");if(kind.equals("audio"))m.audio=true;if(kind.equals("video")&&m.width==0){m.width=s.optInt("width");m.height=s.optInt("height");m.codec=s.optString("codec_name");m.interlaced=Arrays.asList("tt","bb","tb","bt").contains(s.optString("field_order"));m.fps=ratio(s.optString("avg_frame_rate"));if(!Double.isFinite(m.fps)||m.fps<=0)m.fps=ratio(s.optString("r_frame_rate"));if(!Double.isFinite(m.duration))m.duration=num(s,"duration");if(!Double.isFinite(m.start))m.start=num(s,"start_time");}}
            if(m.width<=0||m.height<=0)throw new IOException("Video akışı saptanamadı.");
            EvidenceCase.write(metadata,j.toString(2));return m;
        }catch(Exception e){check();start=e;if(force.isEmpty())break;}}
        throw new IOException("Kayıt bu çözümleyici ile açılamadı. Özel/şifreli veya ağır hasarlı kayıt olabilir.",start);
    }
    int index(File file,Meta m,File binary,File text,File diag,Progress progress)throws Exception {
        final int[] count={0},lastKey={-1};final double[] first={Double.NaN},last={Double.NaN};
        try(RandomAccessFile idx=new RandomAccessFile(binary,"rw");BufferedWriter t=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(text),StandardCharsets.UTF_8))){
            idx.setLength(0);t.write("index\tbest_effort_pts_seconds\tpkt_dts_seconds\tpacket_pos\tkeyframe\tpicture_type\tpreceding_key_index\n");
            ArrayList<String> a=new ArrayList<>(Arrays.asList("-v","warning","-select_streams","v:0","-show_frames","-show_entries","frame=key_frame,best_effort_timestamp_time,pts_time,pkt_dts_time,pkt_pos,pict_type","-of","compact=p=0:nk=0"));a.addAll(input(file,m.force));
            run(ffprobe,a,diag,line->{if(!line.contains("key_frame="))return;Map<String,String> kv=new HashMap<>();for(String v:line.split("\\|")){int k=v.indexOf('=');if(k>0)kv.put(v.substring(0,k),v.substring(k+1));}
                boolean key="1".equals(kv.get("key_frame"));double pts=numeric(kv.get("best_effort_timestamp_time")),dts=numeric(kv.get("pkt_dts_time"));if(!Double.isFinite(pts))pts=numeric(kv.get("pts_time"));long pos;try{pos=Long.parseLong(kv.get("pkt_pos"));}catch(Exception e){pos=-1;}String typ=kv.get("pict_type");char pict=typ==null||typ.isEmpty()?'?':typ.charAt(0);
                int n=count[0]++;if(key)lastKey[0]=n;idx.writeDouble(pts);idx.writeDouble(dts);idx.writeLong(pos);idx.writeBoolean(key);idx.writeChar(pict);idx.writeInt(lastKey[0]);
                t.write(n+"\t"+pts+"\t"+dts+"\t"+pos+"\t"+key+"\t"+pict+"\t"+lastKey[0]+"\n");if(Double.isFinite(pts)){if(!Double.isFinite(first[0]))first[0]=pts;last[0]=pts;}
                if(n%24==0){double fr=Double.isFinite(m.duration)&&m.duration>0&&Double.isFinite(first[0])&&Double.isFinite(pts)?Math.max(0,Math.min(.99,(pts-first[0])/m.duration)):-1;progress.update(fr,(n+1)+" kare indekslendi");}
            },true);
        }
        if(count[0]==0)throw new IOException("Çözülebilir video karesi bulunamadı.");
        if(!Double.isFinite(m.duration)&&Double.isFinite(first[0])&&Double.isFinite(last[0]))m.duration=Math.max(0,last[0]-first[0])+(Double.isFinite(m.fps)&&m.fps>0?1/m.fps:0);
        return count[0];
    }
    static At frameAt(File bin,int n)throws IOException {try(RandomAccessFile f=new RandomAccessFile(bin,"r")){f.seek((long)n*RECORD);return new At(n,f.readDouble(),f.readDouble(),f.readLong(),f.readBoolean(),f.readChar(),f.readInt());}}
    void extract(File source,Meta meta,int index,String graph,File out,File diag)throws Exception {
        ArrayList<String>a=ffInput(source,meta.force);String select="select=eq(n\\,"+index+")";String vf=graph==null||graph.equals("null")?select:graph+","+select;
        a.addAll(Arrays.asList("-map","0:v:0","-an","-vf",vf,"-frames:v","1","-fps_mode","passthrough","-c:v","png","-pix_fmt","rgb24","-threads","1","-f","image2","-update","1",out.getAbsolutePath()));run(ffmpeg,a,diag,null,false);
        if(!out.isFile()||out.length()==0)throw new IOException("Kare çözülemedi.");
    }
    /** Decode the candidate window once, retaining the original frame order.
     * The optional graph crops/scales only the temporary search images. */
    void extractRange(File source,Meta meta,int lo,int hi,String graph,File directory,File diag,Progress progress)throws Exception{
        ArrayList<String> a=ffInput(source,meta.force);int count=hi-lo+1;
        String select="select=between(n\\,"+lo+"\\,"+hi+")";
        a.addAll(Arrays.asList("-filter_threads","2","-map","0:v:0","-an","-vf",select+","+graph,
                "-frames:v",Integer.toString(count),"-fps_mode","passthrough","-c:v","png","-pix_fmt","rgb24","-threads","1",
                "-start_number","0","-progress","pipe:1","-nostats","-f","image2",new File(directory,"frame-%03d.png").getAbsolutePath()));
        run(ffmpeg,a,diag,l->{if(l.startsWith("frame=")){double n=numeric(l.substring(6).trim());if(Double.isFinite(n))progress.update(Math.min(1,n/count),"Yakın kaynak kareler çözülüyor");}},false);
        for(int i=0;i<count;i++)if(!new File(directory,String.format(Locale.US,"frame-%03d.png",i)).isFile())throw new IOException("Yakın kare dizisi eksik.");
    }
    void preview(File png,String graph,File output,File diag)throws Exception {
        if(output.exists()&&!output.delete())throw new IOException("Önizleme dosyası yenilenemedi.");
        ArrayList<String> a=ffInput(png,"image2");
        a.addAll(Arrays.asList("-filter_threads","1","-map","0:v:0","-an","-vf",graph,"-frames:v","1","-c:v","png","-pix_fmt","rgb24","-threads","1","-f","image2","-update","1",output.getAbsolutePath()));
        run(ffmpeg,a,diag,null,false);
        if(!output.isFile()||output.length()==0)throw new IOException("Önizleme oluşturulamadı.");
    }
    List<String> transcode(File source,Meta meta,Recipe recipe,boolean presentation,boolean comparison,File idx,File out,File diag,Progress progress)throws Exception {
        ArrayList<String>a=ffInput(source,meta.force);int first=recipe.first,last=recipe.last;At start=frameAt(idx,first),end=frameAt(idx,last);
        double nominalFps=Double.isFinite(meta.fps)&&meta.fps>0?meta.fps:25;double endStep=1/nominalFps;
        double relStart=Double.isFinite(start.pts)&&Double.isFinite(meta.start)?Math.max(0,start.pts-meta.start):(Double.isFinite(start.pts)?Math.max(0,start.pts):first/nominalFps);
        double relEnd=Double.isFinite(end.pts)&&Double.isFinite(meta.start)?Math.max(relStart+endStep,end.pts-meta.start+endStep):(Double.isFinite(end.pts)?Math.max(relStart+endStep,end.pts+endStep):(last+1)/nominalFps);
        long totalFrames=(long)last-first+1;
        boolean ptsKnown=Double.isFinite(start.pts)&&Double.isFinite(end.pts);String timing=PlaybackTiming.filter(first,last,recipe.frameRate,recipe.speed,nominalFps,ptsKnown);
        if(comparison)a.addAll(Arrays.asList("-filter_complex_threads","1","-filter_complex",recipe.comparisonGraph(presentation,timing),"-map","[comparison]"));
        else a.addAll(Arrays.asList("-filter_threads","1","-map","0:v:0","-vf",recipe.graph(presentation,true)+","+timing));
        a.addAll(PlaybackTiming.videoArgs(recipe.frameRate,recipe.speed,nominalFps,ptsKnown));
        a.addAll(Arrays.asList("-c:v","libx264","-bf","0","-preset","veryfast","-crf","16","-pix_fmt","yuv420p","-threads","3"));
        if(meta.audio){a.addAll(Arrays.asList("-map","0:a:0?","-af","atrim=start="+Recipe.f(relStart)+":end="+Recipe.f(relEnd)+",asetpts=PTS-"+Recipe.f(relStart)+"/TB"+PlaybackTiming.audioTempo(PlaybackTiming.audioFactor(recipe.frameRate,recipe.speed,nominalFps,ptsKnown,totalFrames,relEnd-relStart)),"-c:a","aac","-b:a","160k"));}else a.add("-an");
        a.addAll(Arrays.asList("-map_metadata","0","-map_chapters","-1","-use_editlist","0","-movflags","+faststart","-progress","pipe:1","-nostats","-f","mp4",out.getAbsolutePath()));
        run(ffmpeg,a,diag,l->{if(l.startsWith("frame=")){double v=numeric(l.substring(6).trim());if(Double.isFinite(v))progress.update(Math.min(.99,v/Math.max(1,totalFrames)),"MP4 kodlanıyor • "+Math.round(v)+"/"+totalFrames+" kare");}},false);
        if(out.length()==0)throw new IOException("MP4 oluşturulamadı.");return a;
    }
    /** Verify decoded video frames and persist detailed metadata; returns the verified frame count. */
    int verifyOutput(File output,int requiredFrames,File json,File diag,Progress progress)throws Exception {
        StringBuilder probe=new StringBuilder();ArrayList<String> args=new ArrayList<>(Arrays.asList("-v","warning","-count_frames","-show_streams","-show_format","-of","json",output.getAbsolutePath()));
        progress.update(-1,"MP4 yeniden çözülerek kare sayısı doğrulanıyor");
        run(ffprobe,args,diag,l->probe.append(l).append('\n'),false);
        JSONObject j=new JSONObject(probe.toString());JSONArray streams=j.getJSONArray("streams");JSONObject v=null,a=null;
        for(int i=0;i<streams.length();i++){JSONObject stream=streams.getJSONObject(i);if("video".equals(stream.optString("codec_type"))&&v==null)v=stream;if("audio".equals(stream.optString("codec_type"))&&a==null)a=stream;}
        if(v==null||!"h264".equals(v.optString("codec_name")))throw new IOException("MP4 çıktı doğrulanamadı: H.264 video bulunamadı.");
        int actual=v.optInt("nb_read_frames",-1);if(actual!=requiredFrames)throw new IOException("MP4 kare doğrulaması başarısız: beklenen "+requiredFrames+", çözülen "+actual+". Çıktı aktarılmadı.");
        JSONObject summary=new JSONObject().put("expected_video_frames",requiredFrames).put("decoded_video_frames",actual).put("video_codec",v.optString("codec_name")).put("audio_codec",a==null?"none":a.optString("codec_name")).put("sync_limit","Only stream timestamp alignment has been checked; real-world audio/video content must be reviewed.");
        if(a!=null){double vs=num(v,"start_time"),as=num(a,"start_time"),vd=num(v,"duration"),ad=num(a,"duration");if(Double.isFinite(vs)&&Double.isFinite(as))summary.put("audio_minus_video_start_seconds",as-vs);if(Double.isFinite(vd)&&Double.isFinite(ad))summary.put("audio_minus_video_duration_seconds",ad-vd);if(Double.isFinite(vs)&&Double.isFinite(as)&&Math.abs(vs-as)>.1||Double.isFinite(vd)&&Double.isFinite(ad)&&Math.abs(vd-ad)>.1)summary.put("sync_timing_warning",true);else summary.put("sync_timing_warning",false);}
        j.put("netgoruntu_verification",summary);EvidenceCase.write(json,j.toString(2));return actual;
    }

}
