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
    final File ffmpeg,ffprobe; final ComputeBackend.Factory gpuFactory;final ComputeBackend.Control computeControl; volatile Process running,auxiliary,referenceDecoder; volatile boolean cancelled;
    static final int RECORD=31; // pts float64, dts float64, byte pos int64, key boolean, pict char, last key int32
    static final class Meta { JSONObject json; double duration=Double.NaN,fps=Double.NaN,start=Double.NaN; int width,height; boolean audio,interlaced; String codec="",container="",force=""; }
    static final class At { final int index,keyIndex; final double pts,dts; final long pos; final boolean key; final char type;
        At(int i,double p,double d,long a,boolean k,char t,int ki){index=i;pts=p;dts=d;pos=a;key=k;type=t;keyIndex=ki;} }
    FfEngine(Context c){this(c,null);}
    FfEngine(Context c,ComputeBackend.Factory factory){this(c,factory,null);}
    FfEngine(Context c,ComputeBackend.Factory factory,ComputeBackend.Control control){gpuFactory=factory;computeControl=control;File d=new File(c.getApplicationInfo().nativeLibraryDir);ffmpeg=new File(d,"libffmpeg.so");ffprobe=new File(d,"libffprobe.so");}
    FfEngine(File ffmpeg,File ffprobe){this(ffmpeg,ffprobe,null);}
    FfEngine(File ffmpeg,File ffprobe,ComputeBackend.Factory factory){this(ffmpeg,ffprobe,factory,null);}
    FfEngine(File ffmpeg,File ffprobe,ComputeBackend.Factory factory,ComputeBackend.Control control){this.ffmpeg=ffmpeg;this.ffprobe=ffprobe;gpuFactory=factory;computeControl=control;}
    void begin(){cancelled=false;} void cancel(){cancelled=true;Process p=running;if(p!=null)p.destroy();Process q=auxiliary;if(q!=null)q.destroy();Process ref=referenceDecoder;if(ref!=null)ref.destroy();}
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
            JSONObject j=new JSONObject(b.toString());Meta m=metaFromJson(j,f);
            if(m.width<=0||m.height<=0)throw new IOException("Video akışı saptanamadı.");
            EvidenceCase.write(metadata,j.toString(2));return m;
        }catch(Exception e){check();start=e;if(force.isEmpty())break;}}
        throw new IOException("Kayıt bu çözümleyici ile açılamadı. Özel/şifreli veya ağır hasarlı kayıt olabilir.",start);
    }
    static Meta metaFromJson(JSONObject j,String f)throws Exception{
        Meta m=new Meta();m.json=j;m.force=f;JSONObject fmt=j.optJSONObject("format");if(fmt!=null){m.container=fmt.optString("format_name");m.duration=num(fmt,"duration");m.start=num(fmt,"start_time");}
            JSONArray streams=j.optJSONArray("streams");if(streams!=null)for(int i=0;i<streams.length();i++){JSONObject s=streams.getJSONObject(i);String kind=s.optString("codec_type");if(kind.equals("audio"))m.audio=true;if(kind.equals("video")&&m.width==0){m.width=s.optInt("width");m.height=s.optInt("height");m.codec=s.optString("codec_name");m.interlaced=Arrays.asList("tt","bb","tb","bt").contains(s.optString("field_order"));m.fps=ratio(s.optString("avg_frame_rate"));if(!Double.isFinite(m.fps)||m.fps<=0)m.fps=ratio(s.optString("r_frame_rate"));if(!Double.isFinite(m.duration))m.duration=num(s,"duration");if(!Double.isFinite(m.start))m.start=num(s,"start_time");}}
        return m;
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
    /** SHA-256 on the RGB24 pixels of every source frame, in decode order.
     * An optional one-time full decode buys verified random access on long clips. */
    static final String FAST_HASH_FILE="source-rgb.sha256";
    static byte[] pixelHash(String line,int expectedSize)throws IOException{
        if(line.startsWith("#")||line.trim().isEmpty())return null;
        String[] f=line.trim().split("\\s*,\\s*");
        if(f.length!=6)throw new IOException("Kare hash kaydı biçimi geçersiz.");
        try{
            if(Integer.parseInt(f[4])!=expectedSize||!f[5].matches("[0-9a-fA-F]{64}"))throw new IOException("Kare boyutu/hash uyuşmuyor.");
            byte[] result=new byte[32];for(int i=0;i<32;i++)result[i]=(byte)Integer.parseInt(f[5].substring(2*i,2*i+2),16);return result;
        }catch(NumberFormatException e){throw new IOException("Kare hash kaydı geçersiz.",e);}
    }
    void buildFrameHashes(File source,Meta m,int total,File dest,File diag,Progress progress)throws Exception{
        long size=(long)m.width*m.height*3;if(size<=0||size>Integer.MAX_VALUE)throw new IOException("Kare boyutu güvenli sınır dışında.");
        File temporary=new File(dest.getParentFile(),dest.getName()+".tmp");
        if(temporary.exists()&&!temporary.delete())throw new IOException("Geçici dizin yenilenemedi.");
        int[] n={0};boolean success=false;
        try{
            ArrayList<String> a=ffInput(source,m.force);
            a.addAll(Arrays.asList("-filter_threads","1","-map","0:v:0","-an","-vf","format=rgb24","-c:v","rawvideo","-pix_fmt","rgb24","-threads","1","-fps_mode","passthrough","-f","framehash","-hash","sha256","pipe:1"));
            try(FileOutputStream out=new FileOutputStream(temporary)){
                run(ffmpeg,a,diag,line->{byte[] bytes=pixelHash(line,(int)size);if(bytes!=null){
                    if(n[0]>=total)throw new IOException("Kaynak kare sayısı değişti.");out.write(bytes);n[0]++;
                    if(n[0]%24==0)progress.update(n[0]/(double)total,"Kaynak kare hashleri • "+n[0]+"/"+total);
                }},false);
                if(n[0]!=total)throw new IOException("Hash dizini kare sayısı uyuşmuyor.");out.getFD().sync();
            }
            check();if(!temporary.renameTo(dest))throw new IOException("Hızlı dizin kaydedilemedi.");
            success=true;progress.update(1,"Kare hash dizini hazır");
        }finally{if(!success)temporary.delete();}
    }
    /** Seek only as an optimization. The decoded RGB24 stream is split to PNG and
     * a SHA-256 framehash output. Every emitted frame must match the independently
     * full-decoded source index, or all fast result files are rejected. */
    boolean verifiedRange(File source,Meta m,File index,File hashes,int lo,int hi,File directory,File diag)throws Exception{
        check();int count=hi-lo+1;
        if(lo<120||!index.isFile()||!hashes.isFile()||hashes.length()!=index.length()/RECORD*32L||index.length()%RECORD!=0||count<1||count>7)return false;
        long size=(long)m.width*m.height*3;if(size<=0||size>Integer.MAX_VALUE)return false;
        At first=frameAt(index,lo),last=frameAt(index,hi);
        if(first.keyIndex<0||first.keyIndex>=lo||!Double.isFinite(first.pts)||!Double.isFinite(last.pts))return false;
        At anchor=frameAt(index,first.keyIndex);
        if(anchor.index>0){At previous=frameAt(index,anchor.index-1);if(previous.keyIndex>=0)anchor=frameAt(index,previous.keyIndex);}
        if(anchor.index<=0||!Double.isFinite(anchor.pts)||anchor.pts<0||anchor.pts>=first.pts)return false;
        double prior=Double.NEGATIVE_INFINITY;
        for(int i=lo;i<=hi;i++){At f=frameAt(index,i);if(!Double.isFinite(f.pts)||f.pts<=prior)return false;prior=f.pts;}
        // The small tolerance accommodates ffprobe's six-decimal timestamp display.
        String lower=String.format(Locale.US,"%.7f",first.pts-.0000006),upper=String.format(Locale.US,"%.7f",last.pts+.0000006);
        ArrayList<String> a=ffInput(source,m.force);
        int input=a.indexOf("-i");a.addAll(input,Arrays.asList("-copyts","-seek_timestamp","1","-ss",String.format(Locale.US,"%.6f",anchor.pts),"-noaccurate_seek"));
        String graph="[0:v:0]select=between(t\\,"+lower+"\\,"+upper+"),format=rgb24,split=2[png][proof]";
        a.addAll(Arrays.asList("-filter_complex_threads","1","-filter_complex",graph,"-map","[png]","-an","-frames:v",Integer.toString(count),"-fps_mode","passthrough","-c:v","png","-pix_fmt","rgb24","-threads","1","-start_number","0","-f","image2",new File(directory,"frame-%03d.png").getAbsolutePath(),
            "-map","[proof]","-an","-frames:v",Integer.toString(count),"-fps_mode","passthrough","-c:v","rawvideo","-pix_fmt","rgb24","-threads","1","-f","framehash","-hash","sha256","pipe:1"));
        boolean valid=false;int[] n={0};
        try(RandomAccessFile expected=new RandomAccessFile(hashes,"r")){
            expected.seek(32L*lo);
            run(ffmpeg,a,diag,line->{byte[] bytes=pixelHash(line,(int)size);if(bytes!=null){
                if(n[0]>=count)throw new IOException("Hızlı erişim fazladan kare üretti.");
                byte[] reference=new byte[32];expected.readFully(reference);
                if(!java.security.MessageDigest.isEqual(reference,bytes))throw new IOException("Hızlı erişim piksel hash uyuşmazlığı.");n[0]++;
            }},false);
            valid=n[0]==count;
            for(int i=0;i<count;i++){File f=new File(directory,String.format(Locale.US,"frame-%03d.png",i));valid&=f.isFile()&&f.length()>0;}
            check();return valid;
        }catch(Exception failure){check();return false;}
        finally{if(!valid)for(int i=0;i<count;i++)new File(directory,String.format(Locale.US,"frame-%03d.png",i)).delete();}
    }
    /** Worker-only, bounded disk cache. Each window is decoded in exact source
     * frame order, never by estimated timestamps. No additional Bitmaps retained. */
    static final class PreviewCache {
        private File owner; private int first=-1,last=-1;
        boolean verifiedNewWindow; int verifiedFirst=-1,verifiedLast=-1;
        static int capacity(int w,int h,long free){
            long perFrame=(long)w*h*4+65536, budget=Math.min(48L<<20,Math.max(0,free-(64L<<20)));
            if(w<=0||h<=0||perFrame<=0)return 1;
            return (int)Math.max(1,Math.min(7,budget/perFrame));
        }
        private void clear(File dir)throws IOException{
            first=last=-1;
            File[] files=dir.listFiles();if(files!=null)for(File f:files)
                if(f.isFile()&&f.getName().matches("frame-[0-9]{3}\\.png")&&!f.delete())throw new IOException("Kare önbelleği yenilenemedi.");
        }
        private File frame(File dir,int offset){return new File(dir,String.format(Locale.US,"frame-%03d.png",offset));}
        File get(FfEngine engine,File source,Meta m,int index,int total,File caseDir,File diag)throws Exception{
            engine.check();verifiedNewWindow=false;if(index<0||index>=total)throw new IOException("Kare aralık dışında.");
            File dir=new File(caseDir,"preview-cache");int count=Math.min(total,capacity(m.width,m.height,caseDir.getUsableSpace()));
            if(!caseDir.equals(owner)){owner=caseDir;first=last=-1;}
            if(index>=first&&index<=last){File hit=frame(dir,index-first);if(hit.isFile()&&hit.length()>0)return hit;}
            boolean proofAvailable=new File(caseDir,FAST_HASH_FILE).isFile();
            if((count>=3||proofAvailable&&caseDir.getUsableSpace()>(64L<<20)+(long)m.width*m.height*4)&&(dir.isDirectory()||dir.mkdir())){
                try{
                    clear(dir);int lo=Math.max(0,Math.min(index-count/2,total-count)),hi=lo+count-1;
                    boolean verified=engine.verifiedRange(source,m,new File(caseDir,"frame-index.bin"),new File(caseDir,FAST_HASH_FILE),lo,hi,dir,diag);
                    if(!verified){clear(dir);engine.extractRange(source,m,lo,hi,"null",dir,diag,(f,l)->{});}
                    long bytes=0;for(int i=0;i<count;i++){File f=frame(dir,i);if(!f.isFile()||f.length()<=0)throw new IOException("Eksik kare");bytes+=f.length();}
                    if(bytes<=48L*1024*1024){first=lo;last=hi;verifiedNewWindow=verified;verifiedFirst=lo;verifiedLast=hi;return frame(dir,index-lo);}
                    clear(dir);
                }catch(Exception error){engine.check();try{clear(dir);}catch(IOException ignored){first=last=-1;}}
            }
            File single=new File(caseDir,"live-original.png");
            if(single.exists()&&!single.delete())throw new IOException("Önizleme yenilenemedi.");
            engine.extract(source,m,index,"null",single,diag);return single;
        }
    }
    /** Use the largest safe window not exceeding the request; never reduce resolution.
     * A temporal operation requires at least three frames of capacity. */
    static int budgetRadius(Recipe r,int size,long heap)throws IOException{
        int requested=r.temporalRadius();long reserve=r.restorationEnabled()?56L*1024*1024:0;
        long budget=(long)(heap*.60);int[] choices={7,4,2,1,0};
        for(int radius:choices)if(radius<=requested&&(requested==0||radius>0)){
            long need=(long)size*(2*radius+1+4+(r.superEnabled()?12:0))+reserve;
            if(need<=budget)return radius;
        }
        throw new IOException("Cihaz belleği bu çözünürlükte güvenli işleme için yetersiz. Çok kare/2× veya gelişmiş kurtarmayı kapatın.");
    }
    int effectiveRadius(Recipe r,int w,int h)throws IOException{return budgetRadius(r,TemporalFusion.size(w,h),Runtime.getRuntime().maxMemory());}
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
    /** Raw decoder pipe owns one bounded configurable frame window, not a disk-backed image sequence. */
    Process launch(List<String> args)throws IOException{
        ArrayList<String> cmd=new ArrayList<>();cmd.add(ffmpeg.getAbsolutePath());cmd.addAll(args);
        ProcessBuilder b=new ProcessBuilder(cmd);b.environment().put("LC_ALL","C");b.environment().put("LANG","C");
        return b.start();
    }
    Thread drain(InputStream src,File diag,boolean record){
        Thread t=new Thread(()->{try(BufferedReader r=new BufferedReader(new InputStreamReader(src,StandardCharsets.UTF_8))){
            if(record){try(FileOutputStream o=new FileOutputStream(diag,true)){String l;while((l=r.readLine())!=null)if(diag.length()<16L*1024*1024)o.write((l+"\n").getBytes(StandardCharsets.UTF_8));}}
            else while(r.readLine()!=null){}
        }catch(Exception ignored){}},"temporal-video-pipe");t.start();return t;
    }
    ArrayList<String> rawArgs(File source,Meta meta,int lo,int hi){return rawArgs(source,meta,lo,hi,false);}
    ArrayList<String> rawArgs(File source,Meta meta,int lo,int hi,boolean deinterlace){return rawArgs(source,meta,lo,hi,deinterlace,null);}
    ArrayList<String> rawArgs(File source,Meta meta,int lo,int hi,boolean deinterlace,TemporalFusion.Area patch){
        ArrayList<String> a=ffInput(source,meta.force);
        String pick=lo==0?"null":"select=between(n\\,"+lo+"\\,"+hi+")";
        // Standardize temporary luma to limited-range I420; no spatial resampling.
        a.addAll(Arrays.asList("-filter_threads","1","-map","0:v:0","-an","-vf",(deinterlace?"bwdif=mode=send_frame:parity=auto:deint=interlaced,":"")+pick+",scale=w=iw:h=ih:out_range=tv,format=yuv420p"+(patch==null?"":",crop="+(patch.r-patch.l)+":"+(patch.b-patch.t)+":"+patch.l+":"+patch.t),
                "-frames:v",Integer.toString(hi-lo+1),"-fps_mode","passthrough","-c:v","rawvideo","-pix_fmt","yuv420p","-threads","1","-f","rawvideo","pipe:1"));
        return a;
    }
    void readRaw(InputStream in,byte[] buf)throws Exception{
        int at=0;while(at<buf.length){check();int n=in.read(buf,at,buf.length-at);if(n<0)throw new EOFException("Çok kare kaynak dizisi eksik.");if(n>0)at+=n;}
    }
    interface RawFrame { boolean accept(int frame,byte[] bytes)throws Exception; }
    void scanRaw(File source,Meta m,int lo,int hi,int w,int h,RawFrame visitor,File diag,Progress progress)throws Exception{
        int size=TemporalFusion.size(w,h);check();
        Process p=launch(rawArgs(source,m,lo,hi,false));running=p;Thread err=drain(p.getErrorStream(),diag,true);
        try(InputStream in=new BufferedInputStream(p.getInputStream(),65536)){
            for(int i=lo;i<=hi;i++){
                check();byte[] frame=new byte[size];readRaw(in,frame);
                if(!visitor.accept(i,frame))return;
                progress.update((i-lo+1.0)/(hi-lo+1),"Kaynak kare taranıyor • "+(i-lo+1)+"/"+(hi-lo+1));
            }
            verifyRawEnd(p,in);
        }finally{if(p.isAlive())p.destroyForcibly();running=null;err.join(1000);}
    }
    void verifyRawEnd(Process p,InputStream in)throws Exception{
        if(in.read()!=-1)throw new IOException("Çok kare kaynak boyutu veya kare sayısı uyuşmuyor.");
        int rc=p.waitFor();check();if(rc!=0)throw new IOException("Çok kare kaynak çözümleme kodu "+rc);
    }
    static TemporalFusion.Area temporalArea(Recipe r,int w,int h){
        if(r.crop==null)return TemporalFusion.Area.full(w,h);
        int x=Math.max(0,Math.min(w-1,Recipe.evenFloor(r.crop.left,w))),y=Math.max(0,Math.min(h-1,Recipe.evenFloor(r.crop.top,h)));
        return new TemporalFusion.Area(x,y,Math.min(w,x+Math.max(2,Recipe.evenFloor(r.crop.width(),w))),Math.min(h,y+Math.max(2,Recipe.evenFloor(r.crop.height(),h))));
    }
    static TemporalFusion.Area localPatch(Recipe r,int w,int h)throws IOException{
        if(!r.localSuperEnabled())return null;
        TemporalFusion.Area patch=SuperResolution.localPatch(w,h,temporalArea(r,w,h));
        if(patch==null)throw new IOException("Seçilen alan 2× yerel çözümleme sınırını aşıyor.");
        return patch;
    }
    static TemporalFusion.Area relativeArea(TemporalFusion.Area roi,TemporalFusion.Area patch){
        return patch==null?roi:new TemporalFusion.Area(roi.l-patch.l,roi.t-patch.t,roi.r-patch.l,roi.b-patch.t);
    }
    int effectiveRadiusForSource(Recipe r,int w,int h)throws IOException{
        TemporalFusion.Area p=localPatch(r,w,h);
        return effectiveRadius(r,p==null?w:p.r-p.l,p==null?h:p.b-p.t);
    }
    static byte[] cropLocal(byte[] pixels,int w,int h,TemporalFusion.Area area,int scale){
        return TargetTrack.crop(pixels,w*scale,h*scale,area.l*scale,area.t*scale,(area.r-area.l)*scale,(area.b-area.t)*scale);
    }
    TemporalFusion.Result reconstruct(List<byte[]> window,int center,int w,int h,TemporalFusion.Area roi,Recipe r,ComputeBackend.Session backend)throws Exception{
        TemporalFusion.Result fused=r.temporalRequested()?TemporalFusion.fuse(window,center,w,h,roi,(r.profiles&TemporalFusion.ADAPTIVE)!=0,this::check):
            new TemporalFusion.Result(window.get(center),new int[window.size()],0,0);
        if(r.superEnabled())fused=SuperResolution.restore(window,center,w,h,roi,fused,r.sharpness,r.noise,r.profiles,this::check);
        if(r.restorationEnabled()){
            int scale=r.sampleScale();
            Restoration.Output o=Restoration.restore(fused.pixels,w*scale,h*scale,roi,r.profiles,scale,r.sharpness,r.noise,this::check,backend);
            fused=new TemporalFusion.Result(o.pixels,fused.accepted,fused.totalTiles,fused.changed,fused.srTiles,fused.srX,fused.srY,fused.scale,o.stats);
        }
        return fused;
    }
    String temporalFrame(File source,Meta meta,Recipe r,int frame,int total,int w,int h,File raw,File diag)throws Exception{
        check();TemporalFusion.Area patch=localPatch(r,w,h),roi=relativeArea(temporalArea(r,w,h),patch);
        int dw=patch==null?w:patch.r-patch.l,dh=patch==null?h:patch.b-patch.t,size=TemporalFusion.size(dw,dh);
        int radius=effectiveRadius(r,dw,dh);
        int lo=Math.max(0,frame-radius),hi=Math.min(total-1,frame+radius);
        Process p=launch(rawArgs(source,meta,lo,hi,r.deinterlace,patch));running=p;Thread err=drain(p.getErrorStream(),diag,true);
        try(ComputeBackend.Session backend=new ComputeBackend.Session(r.computeMode,gpuFactory,computeControl);InputStream input=new BufferedInputStream(p.getInputStream(),65536)){
            List<byte[]> window=new ArrayList<>();
            for(int i=lo;i<=hi;i++){byte[] f=new byte[size];readRaw(input,f);window.add(f);}
            verifyRawEnd(p,input);
            TemporalFusion.Result result=reconstruct(window,frame-lo,dw,dh,roi,r,backend);
            try(FileOutputStream o=new FileOutputStream(raw)){o.write(patch==null?result.pixels:cropLocal(result.pixels,dw,dh,roi,r.sampleScale()));}
            return result.summary(frame-lo)+(patch==null?"":" • 2× yerel alan "+(roi.r-roi.l)+"×"+(roi.b-roi.t)+" px")+(radius<r.temporalRadius()?" • Bellek: "+r.temporalWindow()+"→"+(2*radius+1)+" kare":"");
        }finally{if(p.isAlive())p.destroyForcibly();running=null;err.join(1000);}
    }
    void temporalPreview(File raw,int w,int h,String graph,File output,File diag)throws Exception{
        ArrayList<String>a=new ArrayList<>(Arrays.asList("-hide_banner","-nostdin","-v","warning","-y","-f","rawvideo","-pixel_format","yuv420p","-video_size",w+"x"+h,"-framerate","1","-i",raw.getAbsolutePath(),
                "-filter_threads","1","-map","0:v:0","-an","-vf",graph,"-frames:v","1","-c:v","png","-pix_fmt","rgb24","-threads","1","-f","image2","-update","1",output.getAbsolutePath()));
        run(ffmpeg,a,diag,null,false);if(!output.isFile()||output.length()==0)throw new IOException("Çok kare önizleme oluşturulamadı.");
    }
    int lastTrackValid,lastRestorationAreaFallbackFrames,lastEffectiveTemporalWindow;long lastCpuPasses,lastGpuPasses,lastGpuFull,lastGpuSamples,lastGpuDiscarded;String lastComputeStatus="";
    /** Build deterministic bidirectional coordinates at native resolution.
     * Pre-anchor luma is kept temporarily on disk, not the heap. Never silently
     * use a smaller tracking image or seek to approximately indexed frames. */
    TargetTrack.Point[] trackPlan(File source,Meta meta,Recipe r,int w,int h,int total,File diag,Progress progress)throws Exception{
        int anchor=r.trackAnchor;long prefix=(long)w*h*anchor;
        if(anchor<0||anchor>=total||total>2_000_000)throw new IOException("Takip kare aralığı geçersiz veya cihaz sınırını aşıyor.");
        if(prefix>512L*1024*1024||prefix>diag.getParentFile().getUsableSpace()/2)
            throw new IOException("Geri takip için geçici alan yetersiz. Daha erken bir karede hedef seçin.");
        TargetTrack.Point[] plan=new TargetTrack.Point[total];
        TemporalFusion.Area roi=temporalArea(r,w,h);
        File tmp=File.createTempFile("tracking-luma-",".tmp",diag.getParentFile());
        try(RandomAccessFile disk=new RandomAccessFile(tmp,"rw")){
            final TargetTrack[] forward={null};final byte[][] initial={null};
            scanRaw(source,meta,0,total-1,w,h,(i,raw)->{
                if(i<anchor)disk.write(raw,0,w*h);
                else if(i==anchor){initial[0]=Arrays.copyOf(raw,w*h);forward[0]=new TargetTrack(initial[0],w,h,roi);plan[i]=forward[0].point();}
                else plan[i]=forward[0].advance(raw);
                return true;
            },diag,(f,l)->progress.update(.75*f,"Hedef takip planı • ileri tarama"));
            TargetTrack back=new TargetTrack(initial[0],w,h,roi);byte[] luma=new byte[w*h];
            for(int i=anchor-1;i>=0;i--){
                check();disk.seek((long)i*w*h);disk.readFully(luma);plan[i]=back.advance(luma);
                progress.update(.75+.25*(anchor-i)/(double)Math.max(1,anchor),"Hedef takip planı • geri tarama");
            }
            lastTrackValid=0;for(TargetTrack.Point p:plan)if(p.valid)lastTrackValid++;
            return plan;
        }finally{tmp.delete();}
    }
    List<String> temporalTranscode(File source,Meta meta,Recipe r,boolean presentation,boolean comparison,int w,int h,File idx,File out,File diag,File audit,Progress progress)throws Exception{
        if(r.first!=0)throw new IOException("Çok kare: başlangıç karesi sıfır olmalıdır.");
        check();boolean trackedLocal=r.localSuperEnabled()&&r.trackingEnabled();TemporalFusion.Area patch=trackedLocal?null:localPatch(r,w,h);boolean local=patch!=null;
        int dw=local?patch.r-patch.l:w,dh=local?patch.b-patch.t:h;
        int total=r.last+1,size=TemporalFusion.size(dw,dh);int radius;
        if(trackedLocal){
            TemporalFusion.Area context=localPatch(r,w,h);
            long heap=Runtime.getRuntime().maxMemory(),reserve=(r.restorationEnabled()?56L*1024*1024:0)+20L*TemporalFusion.size(Math.min(w&~1,(temporalArea(r,w,h).r-temporalArea(r,w,h).l)+160),Math.min(h&~1,(temporalArea(r,w,h).b-temporalArea(r,w,h).t)+160));
            radius=-1;for(int n:new int[]{7,4,2,1})if(n<=r.temporalRadius()&&(long)size*(2*n+1+5)+reserve<=heap*.60){radius=n;break;}
            if(radius<0)throw new IOException("Takipli 2× için bellek yetersiz. Hedef takibini kapatıp tek alanı inceleyin.");
        }else radius=effectiveRadius(r,dw,dh);
        lastEffectiveTemporalWindow=2*radius+1;
        if(r.trackingEnabled()&&presentation&&!r.masks.isEmpty())throw new IOException("Hedef takibi ile sunum maskesi birlikte uygulanamaz. Maskeyi kapatın veya takibi kaldırın.");
        lastTrackValid=0;lastRestorationAreaFallbackFrames=0;lastCpuPasses=0;lastGpuPasses=0;lastGpuFull=0;lastGpuSamples=0;lastGpuDiscarded=0;lastComputeStatus="";
        TargetTrack.Point[] track=r.trackingEnabled()?trackPlan(source,meta,r,w,h,total,diag,(f,l)->progress.update(.25*f,l)):null;
        Recipe stream=track==null?r.processingStream():r.forTrackedStream();
        TemporalFusion.Area initialRoi=relativeArea(temporalArea(r,w,h),patch);
        int cropW=track==null&&!local?w:(initialRoi.r-initialRoi.l)&~1,cropH=track==null&&!local?h:(initialRoi.b-initialRoi.t)&~1;
        int scale=r.sampleScale();
        At first=frameAt(idx,0),last=frameAt(idx,total-1);
        double fps=Double.isFinite(meta.fps)&&meta.fps>0?meta.fps:25,step=1/fps;
        boolean known=Double.isFinite(first.pts)&&Double.isFinite(last.pts)&&last.pts>=first.pts;
        double relStart=Double.isFinite(first.pts)&&Double.isFinite(meta.start)?Math.max(0,first.pts-meta.start):0;
        double relEnd=known?relStart+Math.max(step,last.pts-first.pts+step):relStart+total*step;
        String timing=PlaybackTiming.filter(0,total-1,r.frameRate,r.speed,fps,known);
        ArrayList<String> a=new ArrayList<>(Arrays.asList("-hide_banner","-nostdin","-v","warning","-y","-probesize","65536","-analyzeduration","0","-f","matroska","-i","pipe:0",
                "-probesize","67108864","-analyzeduration","67108864","-threads","3","-fflags","+genpts"));
        if(!meta.force.isEmpty())a.addAll(Arrays.asList("-f",meta.force));a.addAll(Arrays.asList("-i",source.getAbsolutePath()));
        if(comparison)a.addAll(Arrays.asList("-filter_complex_threads","1","-filter_complex",stream.temporalComparisonGraph(presentation,timing),"-map","[comparison]"));
        else a.addAll(Arrays.asList("-filter_threads","1","-map","0:v:0","-vf",stream.graph(presentation,true,false)+","+timing));
        a.addAll(PlaybackTiming.videoArgs(r.frameRate,r.speed,fps,known));
        // The raw intermediate retains indexed source PTS rounded to 100 us. Do not
        // let the default H.264 encoder timebase round variable-frame-rate input again.
        if(known&&r.frameRate==0&&r.speed==1){
            a.addAll(Arrays.asList("-enc_time_base","1:10000","-bsf:v","setts=duration=if(eq(NEXT_PTS\\,NOPTS)\\,1/("+Recipe.f(fps)+"*TB)\\,max(1\\,NEXT_PTS-PTS))"));
        }
        a.addAll(Arrays.asList("-c:v","libx264","-bf","0","-preset","veryfast","-crf","16","-pix_fmt","yuv420p","-threads","3"));
        if(meta.audio){a.addAll(Arrays.asList("-map","1:a:0?","-af","atrim=start="+Recipe.f(relStart)+":end="+Recipe.f(relEnd)+",asetpts=PTS-"+Recipe.f(relStart)+"/TB"+PlaybackTiming.audioTempo(PlaybackTiming.audioFactor(r.frameRate,r.speed,fps,known,total,relEnd-relStart)),"-c:a","aac","-b:a","160k"));}else a.add("-an");
        a.addAll(Arrays.asList("-map_metadata","1","-map_chapters","-1","-use_editlist","1","-movflags","+faststart","-nostats","-f","mp4",out.getAbsolutePath()));
        Process decoder=null,encoder=null,refDecoder=null;Thread de=null,ee=null,eo=null,re=null;
        try(ComputeBackend.Session backend=new ComputeBackend.Session(r.computeMode,gpuFactory,computeControl)){
            decoder=launch(rawArgs(source,meta,0,total-1,r.deinterlace,patch));running=decoder;de=drain(decoder.getErrorStream(),diag,true);
            // With field correction, decode an independent untouched reference stream
            // for the left comparison pane. No deinterlaced pixels enter its image.
            if(comparison&&r.deinterlace){refDecoder=launch(rawArgs(source,meta,0,total-1,false,patch));referenceDecoder=refDecoder;re=drain(refDecoder.getErrorStream(),diag,true);}
            encoder=launch(a);auxiliary=encoder;ee=drain(encoder.getErrorStream(),diag,true);eo=drain(encoder.getInputStream(),diag,false);
            try(InputStream input=new BufferedInputStream(decoder.getInputStream(),65536);InputStream refInput=refDecoder==null?null:new BufferedInputStream(refDecoder.getInputStream(),65536);OutputStream output=new BufferedOutputStream(encoder.getOutputStream(),65536);
                BufferedWriter log=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(audit),StandardCharsets.UTF_8))){
                log.write("frame\tpts_100us\tpts_fallback\twindow_first\twindow_last\taccepted_fusion_and_sr_tiles_by_window_frame\tchanged_luma\tsr_tiles\tsr_phase_x_tiles\tsr_phase_y_tiles\ttrack_status\ttrack_x\ttrack_y\ttrack_width\ttrack_height\twiener_regions\trl_regions\trestoration_preserved_regions\trestoration_changed_luma\tcompute_backend\tcpu_passes\tgpu_passes\tgpu_full_checks\tgpu_sample_checks\tgpu_discarded_passes\tgpu_fallback\tgpu_renderer\tcompute_note\tthermal_status\trestoration_requested\trestoration_effective\trestoration_processed_roi_px\trestoration_area_fallback\trequested_window\teffective_window\n");
                TemporalMatroska mux=new TemporalMatroska(output,cropW*scale,cropH*scale,comparison?2:1,fps);
                List<byte[]> window=new ArrayList<>();ArrayDeque<byte[]> pool=new ArrayDeque<>();int base=0,next=0;long prior=-1;
                TemporalFusion.Area roi=initialRoi;byte[] rawReference=refInput==null?null:new byte[size];
                for(int i=0;i<total;i++){
                    check();int lo=Math.max(0,i-radius),hi=Math.min(total-1,i+radius);
                    while(base<lo){pool.add(window.remove(0));base++;}
                    while(next<=hi){byte[] f=pool.poll();if(f==null)f=new byte[size];readRaw(input,f);window.add(f);next++;}
                    int center=i-base;
                    TargetTrack.Point point=track==null?null:track[i];
                    if(point!=null)roi=new TemporalFusion.Area(point.x,point.y,point.x+cropW,point.y+cropH);
                    TemporalFusion.Area dynamicPatch=trackedLocal?SuperResolution.localPatch(w,h,roi):null;
                    TemporalFusion.Area actual=relativeArea(roi,dynamicPatch);
                    int actualW=dynamicPatch==null?dw:dynamicPatch.r-dynamicPatch.l,actualH=dynamicPatch==null?dh:dynamicPatch.b-dynamicPatch.t;
                    List<byte[]> observations=window;
                    if(trackedLocal){
                        if(dynamicPatch==null)throw new IOException("Takipli yerel alan sınırı.");
                        observations=new ArrayList<>(window.size());
                        byte[] central=cropLocal(window.get(center),w,h,dynamicPatch,1);
                        for(int j=0;j<window.size();j++)observations.add(j==center||!track[base+j].valid?central:cropLocal(window.get(j),w,h,dynamicPatch,1));
                    }
                    TemporalFusion.Result result=point!=null&&!point.valid?
                        new TemporalFusion.Result(scale==2?SuperResolution.upscale(observations.get(center),actualW,actualH):observations.get(center),new int[observations.size()],0,0):
                        reconstruct(observations,center,actualW,actualH,actual,r,backend);
                    At at=frameAt(idx,i);boolean fallback=!known||!Double.isFinite(at.pts);
                    long tick=fallback?(prior<0?0:prior+Math.max(1,Math.round(step*TemporalMatroska.TICKS_PER_SECOND))):Math.round((at.pts-first.pts)*TemporalMatroska.TICKS_PER_SECOND);
                    if(tick<=prior||tick<0){tick=prior+Math.max(1,Math.round(step*TemporalMatroska.TICKS_PER_SECOND));fallback=true;}
                    if(refInput!=null)readRaw(refInput,rawReference);
                    byte[] original=rawReference==null?window.get(center):rawReference;
                    if(comparison&&trackedLocal)original=cropLocal(original,w,h,dynamicPatch,1);
                    if(comparison&&r.superEnabled())original=SuperResolution.upscale(original,actualW,actualH);
                    byte[] processed=result.pixels;
                    if(local||trackedLocal){
                        processed=cropLocal(processed,actualW,actualH,actual,scale);
                        if(comparison)original=cropLocal(original,actualW,actualH,actual,scale);
                    }else if(point!=null){
                        processed=TargetTrack.crop(processed,w*scale,h*scale,point.x*scale,point.y*scale,cropW*scale,cropH*scale);
                        if(comparison)original=TargetTrack.crop(original,w*scale,h*scale,point.x*scale,point.y*scale,cropW*scale,cropH*scale);
                    }
                    mux.frame(tick,comparison?new byte[][]{original,processed}:new byte[][]{processed});prior=tick;
                    log.write(i+"\t"+tick+"\t"+fallback+"\t"+lo+"\t"+hi+"\t"+Arrays.toString(result.accepted)+"\t"+result.changed+"\t"+result.srTiles+"\t"+result.srX+"\t"+result.srY+"\t"+(point==null?"off\t-1\t-1\t0\t0":(point.valid?"valid":"held")+"\t"+point.x+"\t"+point.y+"\t"+cropW+"\t"+cropH)+"\t"+(result.restoration==null?"0\t0\t0\t0":result.restoration.wiener+"\t"+result.restoration.rl+"\t"+result.restoration.skipped+"\t"+result.restoration.changed)+"\t"+(result.restoration==null?"—\t0\t0\t0\t0\t0\tfalse\t\t\tBilinmiyor":result.restoration.backendTsv)+"\t"+(result.restoration==null?"—\t—\t0\tfalse":Restoration.label(result.restoration.requestedMode)+"\t"+Restoration.label(result.restoration.effectiveMode)+"\t"+result.restoration.processedPixels+"\t"+result.restoration.areaFallback())+"\t"+r.temporalWindow()+"\t"+lastEffectiveTemporalWindow+"\n");
                    if(result.restoration!=null){if(result.restoration.areaFallback())lastRestorationAreaFallbackFrames++;lastCpuPasses+=backend.cpu.get();lastGpuPasses+=backend.gpu.get();lastGpuFull+=backend.full.get();lastGpuSamples+=backend.sample.get();lastGpuDiscarded+=backend.discarded;lastComputeStatus="GPU "+lastGpuPasses+" / CPU "+lastCpuPasses+" geçiş • Tam "+lastGpuFull+" / Örnek "+lastGpuSamples+" • Termal: "+backend.thermal()+(backend.failed?" • CPU dönüşü: "+backend.reason:backend.reason.isEmpty()?"":" • "+backend.reason);}
                    progress.update((track==null?0:.25)+(track==null?1:.75)*(i+1.0)/total,(track==null?(r.restorationEnabled()?"Bulanıklık gideriliyor":"Çok kare hizalanıyor"):"Takipli kare işleniyor")+" • "+(i+1)+"/"+total);
                }
                verifyRawEnd(decoder,input);if(refInput!=null)verifyRawEnd(refDecoder,refInput);output.flush();
            }
            int rc=encoder.waitFor();check();if(rc!=0||!out.isFile()||out.length()==0)throw new IOException("Çok kare MP4 kodlanamadı ("+rc+").");return a;
        }finally{
            if(decoder!=null&&decoder.isAlive())decoder.destroyForcibly();
            if(encoder!=null&&encoder.isAlive())encoder.destroyForcibly();
            if(refDecoder!=null&&refDecoder.isAlive())refDecoder.destroyForcibly();
            running=null;auxiliary=null;referenceDecoder=null;
            for(Thread t:new Thread[]{de,ee,eo,re})if(t!=null)t.join(1000);
        }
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

