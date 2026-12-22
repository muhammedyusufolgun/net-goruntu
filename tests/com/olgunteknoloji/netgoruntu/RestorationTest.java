package com.olgunteknoloji.netgoruntu;
import java.util.*;
import android.graphics.RectF;
import java.io.*;
import java.nio.file.*;

public final class RestorationTest {
    static final int W=160,H=96,N=12;static final TemporalFusion.Area ROI=new TemporalFusion.Area(24,20,136,76);
    static void require(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static byte[] truth(){
        byte[] out=new byte[TemporalFusion.size(W,H)];Arrays.fill(out,0,W*H,(byte)80);Arrays.fill(out,W*H,out.length,(byte)128);
        for(int y=25;y<71;y++)for(int x=29;x<131;x++){
            int v=200;
            // Abstract glyph-like strokes, no identifiers or OCR assumptions.
            if(y>=31&&y<65&&((x-33)%14<4||((y==43||y==55)&&((x-33)%14<10))))v=35;
            out[y*W+x]=(byte)v;
        }return out;
    }
    static byte[] blur(byte[] input,int flags,int sx,boolean noisy)throws Exception{
        Restoration.Plan p=new Restoration.Plan(flags,sx,100,0);
        float[] f=new float[W*H],o=new float[f.length],tmp=new float[f.length];
        for(int i=0;i<f.length;i++)f[i]=(input[i]&255)+1;
        Restoration.convolve(f,o,tmp,W,H,p.psf,p,()->{});
        byte[] dest=input.clone();Random rng=new Random(123);
        for(int i=0;i<o.length;i++)dest[i]=(byte)Restoration.clamp(Math.round(o[i]-1)+(noisy?rng.nextInt(5)-2:0),0,255);
        return dest;
    }
    static double mse(byte[] a,byte[] b){
        double sum=0;int n=0;
        for(int y=ROI.t;y<ROI.b;y++)for(int x=ROI.l;x<ROI.r;x++){int i=y*W+x;double d=(a[i]&255)-(b[i]&255);sum+=d*d;n++;}
        return sum/n;
    }
    static void restoration()throws Exception{
        byte[] original=truth();
        for(int direction:new int[]{DetailMode.HORIZONTAL,DetailMode.VERTICAL,DetailMode.HORIZONTAL|DetailMode.VERTICAL,DetailMode.DIAG_DOWN}){
            int flags=direction|DetailMode.BLUR7;
            byte[] blurred=blur(original,flags,1,true),before=blurred.clone();
            double base=mse(blurred,original);
            for(int mode:new int[]{Restoration.WIENER,Restoration.RL,Restoration.AUTO}){
                Restoration.Output result=Restoration.restore(blurred,W,H,ROI,flags|mode,1,100,4,()->{});
                double after=mse(result.pixels,original);
                System.out.printf(Locale.ROOT,"Restoration %s direction=%d: MSE %.2f -> %.2f, W=%d RL=%d unchanged=%d%n",Restoration.label(mode),direction,base,after,result.stats.wiener,result.stats.rl,result.stats.skipped);
                require(after<base*.97,"not improved "+mode+" direction "+direction);
                require(Arrays.equals(blurred,before),"input mutated");
                if(direction==DetailMode.HORIZONTAL)require(Arrays.equals(result.pixels,Restoration.restore(blurred,W,H,ROI,flags|mode,1,100,4,()->{}).pixels),"nondeterministic");
                for(int y=0;y<H;y++)for(int x=0;x<W;x++)if(x<ROI.l||x>=ROI.r||y<ROI.t||y>=ROI.b)require(result.pixels[y*W+x]==blurred[y*W+x],"outside ROI");
                require(Arrays.equals(Arrays.copyOfRange(blurred,W*H,blurred.length),Arrays.copyOfRange(result.pixels,W*H,result.pixels.length)),"chroma");
            }
        }
        byte[] flat=new byte[TemporalFusion.size(W,H)];Arrays.fill(flat,(byte)80);
        require(Arrays.equals(flat,Restoration.restore(flat,W,H,ROI,Restoration.AUTO|DetailMode.BLUR7,1,100,0,()->{}).pixels),"flat changed");
        require(Restoration.mode(Restoration.cycle(0))==Restoration.AUTO&&Restoration.mode(Restoration.cycle(Restoration.AUTO))==Restoration.WIENER&&Restoration.mode(Restoration.cycle(Restoration.WIENER))==Restoration.RL&&Restoration.mode(Restoration.cycle(Restoration.RL))==0,"mode cycle");
        require(Arrays.equals(original,Restoration.restore(original,W,H,ROI,Restoration.AUTO,1,0,0,()->{}).pixels),"zero strength");
        int bw=640,bh=480;byte[] big=new byte[TemporalFusion.size(bw,bh)];Arrays.fill(big,bw*bh,big.length,(byte)128);
        for(int y=0;y<bh;y++)for(int x=0;x<bw;x++)big[y*bw+x]=(byte)(80+Math.round(45*Math.sin(x*.17)+30*Math.cos(y*.12)));
        Restoration.Output tiled=Restoration.restore(big,bw,bh,TemporalFusion.Area.full(bw,bh),Restoration.AUTO|DetailMode.HORIZONTAL|DetailMode.BLUR5,1,80,4,()->{});
        require(tiled.stats.rl==0&&tiled.stats.wiener>0&&tiled.stats.wiener+tiled.stats.skipped==6,"automatic large ROI CPU policy");
        require(Arrays.equals(tiled.pixels,Restoration.restore(big,bw,bh,TemporalFusion.Area.full(bw,bh),Restoration.WIENER|DetailMode.HORIZONTAL|DetailMode.BLUR5,1,80,4,()->{}).pixels),"parallel tile nondeterminism");
        // Large manual R-L must produce the same deterministic pixels as bounded Wiener.
        Restoration.Output manual=Restoration.restore(big,bw,bh,TemporalFusion.Area.full(bw,bh),Restoration.RL|DetailMode.HORIZONTAL|DetailMode.BLUR5,1,80,4,()->{});
        require(manual.stats.requestedMode==Restoration.RL&&manual.stats.effectiveMode==Restoration.WIENER&&manual.stats.areaFallback()&&manual.stats.processedPixels==307200,"manual area fallback missing");
        require(Arrays.equals(manual.pixels,tiled.pixels)&&manual.stats.summary().contains("→ Wiener"),"manual fallback differs from automatic policy or hidden");
        require(Restoration.effectiveMode(Restoration.RL,300000)==Restoration.RL&&Restoration.effectiveMode(Restoration.RL,300001)==Restoration.WIENER&&Restoration.effectiveMode(Restoration.AUTO,518400)==Restoration.WIENER,"boundary policy");
        int sw=480,sh=270;byte[] source=new byte[TemporalFusion.size(sw,sh)];Arrays.fill(source,sw*sh,source.length,(byte)128);
        for(int y=0;y<sh;y++)for(int x=0;x<sw;x++)source[y*sw+x]=(byte)(110+Math.round(45*Math.sin(x*.18)+25*Math.cos(y*.12)));
        byte[] grid=SuperResolution.upscale(source,sw,sh),unchanged=grid.clone();
        Restoration.Output over=Restoration.restore(grid,sw*2,sh*2,TemporalFusion.Area.full(sw,sh),Restoration.RL|DetailMode.HORIZONTAL|DetailMode.BLUR5,2,80,4,()->{});
        require(over.stats.areaFallback()&&over.stats.processedPixels==518400&&over.stats.rl==0&&over.stats.wiener>0&&over.pixels.length==grid.length,"exact 480x270 2x fallback");
        require(Arrays.equals(grid,unchanged),"2x original overwritten");
        TemporalFusion.Area small=new TemporalFusion.Area(24,20,136,76);
        Restoration.Output smallResult=Restoration.restore(grid,sw*2,sh*2,small,Restoration.RL|DetailMode.HORIZONTAL|DetailMode.BLUR5,2,80,4,()->{});
        require(!smallResult.stats.areaFallback()&&smallResult.stats.effectiveMode==Restoration.RL&&smallResult.stats.processedPixels==25088,"small 2x ROI must retain R-L");
        System.out.println("PASS 480x270 to 960x540 manual Richardson-Lucy area fallback, unchanged original, and small-ROI R-L retention.");
        System.out.println("PASS source immutability, ROI/chroma isolation, deterministic output, flat field, zero strength, bounded parallel CPU and large ROI policy.");
    }
    static Recipe recipe(int flags){return new Recipe(0,0,0,100,4,false,false,false,0,new RectF(ROI.l/(float)W,ROI.t/(float)H,ROI.r/(float)W,ROI.b/(float)H),Collections.emptyList(),0,N-1,false,1,DetailMode.DETAIL|DetailMode.HORIZONTAL|DetailMode.BLUR7|flags);}
    static void video(File dir,File ffmpeg,File ffprobe)throws Exception{
        File src=new File(dir,"restore-source.mkv"),idx=new File(dir,"restore-index.bin"),diag=new File(dir,"restore.log");
        byte[] blurred=blur(truth(),DetailMode.HORIZONTAL|DetailMode.BLUR7,1,true);
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(src))){TemporalMatroska mux=new TemporalMatroska(out,W,H,1,10);for(int i=0;i<N;i++)mux.frame(i*1000L,blurred);}
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(idx))){for(int i=0;i<N;i++){out.writeDouble(i*.1);out.writeDouble(i*.1);out.writeLong(-1);out.writeBoolean(true);out.writeChar('I');out.writeInt(i);}}
        byte[] original=Files.readAllBytes(src.toPath());
        FfEngine e=new FfEngine(ffmpeg,ffprobe);e.begin();FfEngine.Meta m=new FfEngine.Meta();m.fps=10;m.start=0;m.width=W;m.height=H;m.container="matroska";
        for(int flags:new int[]{Restoration.WIENER,Restoration.RL,Restoration.AUTO}){
            String tag=flags==Restoration.WIENER?"wiener":flags==Restoration.RL?"rl":"auto";Recipe r=recipe(flags);
            require(r.restorationEnabled()&&r.rawPipeline()&&!r.temporalRequested()&&!r.reference().restorationEnabled(),"recipe reference/one-frame path");
            require(!r.graph(false,false,false).contains("convolution="),"double inverse active");
            File raw=new File(dir,tag+".yuv");
            String summary=e.temporalFrame(src,m,r,5,N,W,H,raw,diag);
            require(summary.contains("Kurtarma:")&&!Arrays.equals(Files.readAllBytes(raw.toPath()),blurred),"restoration preview graph absent");
            e.temporalPreview(raw,W,H,r.graph(false,false,false),new File(dir,tag+".png"),diag);
            for(boolean comparison:new boolean[]{false,true}){
                String name=tag+(comparison?"-compare":"");
                File audit=new File(dir,name+".tsv");
                e.temporalTranscode(src,m,r,false,comparison,W,H,idx,new File(dir,name+".mp4"),diag,audit,(f,l)->{});
                List<String> rows=Files.readAllLines(audit.toPath());
                require(rows.size()==N+1&&rows.get(0).contains("wiener_regions"),"restoration audit missing");
                for(int i=1;i<rows.size();i++){String[] f=rows.get(i).split("\\t");require(Integer.parseInt(f[15])+Integer.parseInt(f[16])>=1&&Long.parseLong(f[18])>0,"actual method not logged "+rows.get(i));}
            }
        }
        Recipe multi=recipe(Restoration.AUTO|TemporalFusion.FLAG|TemporalFusion.ADAPTIVE|SuperResolution.FLAG).alignCrop(W,H);
        for(boolean comparison:new boolean[]{false,true}){
            String name="auto-multiframe"+(comparison?"-compare":"");
            File audit=new File(dir,name+".tsv");e.temporalTranscode(src,m,multi,false,comparison,W,H,idx,new File(dir,name+".mp4"),diag,audit,(f,l)->{});
            List<String> rows=Files.readAllLines(audit.toPath());require(rows.size()==N+1,"multi log");
            for(int i=1;i<rows.size();i++){String[] f=rows.get(i).split("\t");require(Integer.parseInt(f[15])+Integer.parseInt(f[16])>=1&&Long.parseLong(f[18])>0,"2x + advanced restoration missing");}
        }
        // Exercise strict GPU through the same preview and MP4 path used by Android.
        FfEngine ge=new FfEngine(ffmpeg,ffprobe,()->new ComputeBackend.Device(){
            public String description(){return "exact test device";}
            public int[] axis(int[] a,int[] k,int w,int h,int dx,int dy)throws Exception{return ComputeBackend.cpu(a,k,w,h,dx,dy,()->{});}
            public void close(){}
        },new ComputeBackend.Control(()->0));
        ge.begin();Recipe strict=recipe(Restoration.AUTO).withComputeMode(ComputeBackend.GPU_FULL).withTiming(1,0).alignCrop(W,H);
        require(strict.computeMode==ComputeBackend.GPU_FULL&&strict.withViewport(null).computeMode==ComputeBackend.GPU_FULL&&strict.withHdLimit().computeMode==ComputeBackend.GPU_FULL&&ComputeBackend.validationPolicy(strict.computeMode).contains("every_gpu_pass_full"),"strict recipe lost");
        File strictRaw=new File(dir,"strict.yuv");
        String summary=ge.temporalFrame(src,m,strict,5,N,W,H,strictRaw,diag);
        require(summary.contains("Tam ")&&Arrays.equals(Files.readAllBytes(strictRaw.toPath()),Files.readAllBytes(new File(dir,"auto.yuv").toPath())),"strict preview differs");
        for(boolean comparison:new boolean[]{false,true}){
            String name="strict"+(comparison?"-compare":"");File audit=new File(dir,name+".tsv");
            ge.temporalTranscode(src,m,strict,false,comparison,W,H,idx,new File(dir,name+".mp4"),diag,audit,(f,l)->{});
            require(ge.lastGpuPasses>0&&ge.lastGpuFull==ge.lastGpuPasses&&ge.lastGpuSamples==0&&ge.lastGpuDiscarded==0,"strict export counters");
            List<String> rows=Files.readAllLines(audit.toPath());require(rows.size()==N+1,"strict audit rows");
            for(int i=1;i<rows.size();i++){String[] f=rows.get(i).split("\t");require("GPU".equals(f[19])&&Integer.parseInt(f[21])>0&&f[21].equals(f[22])&&"0".equals(f[23])&&"0".equals(f[24])&&"false".equals(f[25])&&"Normal".equals(f[28]),"strict audit data");}
        }
        System.out.println("PASS strict GPU full checks through preview, processed MP4 and comparison audit.");
        FfEngine hot=new FfEngine(ffmpeg,ffprobe,null,new ComputeBackend.Control(()->4));hot.begin();
        boolean stopped=false;File abort=new File(dir,"thermal-abort.yuv");
        try{hot.temporalFrame(src,m,strict,5,N,W,H,abort,diag);}catch(ComputeBackend.ThermalStop expected){stopped=true;}
        require(stopped&&!abort.exists(),"critical restore wrote output frame");
        System.out.println("PASS critical thermal stop prevents derived frame output.");
        require(Arrays.equals(original,Files.readAllBytes(src.toPath())),"source changed");
        System.out.println("PASS Wiener, Richardson–Lucy and automatic preview, processed MP4 and reference comparison audit.");
    }
    /** End-to-end regression for the reported 480x270, 2x, 15-frame-window R-L configuration.
     * Short fixture exercises the truncated window at clip boundaries, not synthesized frames. */
    static void largeVideo(File dir,File ffmpeg,File ffprobe)throws Exception{
        int w=480,h=270,n=3;byte[] input=new byte[TemporalFusion.size(w,h)];Arrays.fill(input,w*h,input.length,(byte)128);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)input[y*w+x]=(byte)(110+Math.round(45*Math.sin(x*.16)+25*Math.cos(y*.13)));
        File source=new File(dir,"large-rl-source.mkv"),idx=new File(dir,"large-rl-index.bin"),diag=new File(dir,"large-rl.log");
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(source))){TemporalMatroska mux=new TemporalMatroska(out,w,h,1,15);for(int i=0;i<n;i++)mux.frame(i*667L,input);}
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(idx))){for(int i=0;i<n;i++){double ts=i*.0667;out.writeDouble(ts);out.writeDouble(ts);out.writeLong(-1);out.writeBoolean(true);out.writeChar('I');out.writeInt(i);}}
        byte[] before=Files.readAllBytes(source.toPath());FfEngine e=new FfEngine(ffmpeg,ffprobe);e.begin();FfEngine.Meta meta=new FfEngine.Meta();meta.fps=15;meta.start=0;meta.width=w;meta.height=h;meta.container="matroska";
        int flags=Restoration.RL|DetailMode.DETAIL|DetailMode.HORIZONTAL|DetailMode.BLUR5|TemporalFusion.FLAG|TemporalFusion.WINDOW15|SuperResolution.FLAG;
        Recipe r=new Recipe(0,0,0,80,4,false,false,false,0,null,Collections.emptyList(),0,n-1,false,1,flags).withComputeMode(ComputeBackend.CPU);
        require(r.temporalWindow()==15&&r.sampleScale()==2,"reported settings not tested");
        File raw=new File(dir,"large-rl.yuv");
        String summary=e.temporalFrame(source,meta,r,1,n,w,h,raw,diag);
        require(summary.contains("→ Wiener (518400 px")&&raw.length()==TemporalFusion.size(w*2,h*2),"large preview not recovered:"+summary);
        e.temporalPreview(raw,w*2,h*2,r.graph(false,false,false),new File(dir,"large-rl.png"),diag);
        for(boolean compare:new boolean[]{false,true}){
            String name="large-rl"+(compare?"-compare":"");File audit=new File(dir,name+".tsv");
            e.temporalTranscode(source,meta,r,false,compare,w,h,idx,new File(dir,name+".mp4"),diag,audit,(f,l)->{});
            require(e.lastRestorationAreaFallbackFrames==n,"fallback count");
            List<String> rows=Files.readAllLines(audit.toPath());require(rows.size()==n+1&&rows.get(0).contains("restoration_area_fallback"),"fallback audit missing");
            for(int i=1;i<rows.size();i++){String[] fields=rows.get(i).split("\\t",-1);require(fields[29].equals("Richardson–Lucy")&&fields[30].equals("Wiener")&&fields[31].equals("518400")&&fields[32].equals("true")&&fields[16].equals("0"),"incorrect area decision "+rows.get(i));}
        }
        require(Arrays.equals(before,Files.readAllBytes(source.toPath())),"large source changed");
        System.out.println("PASS reported 2x R-L configuration preview, 3-frame filtered MP4, comparison MP4 and per-frame fallback audit.");
    }
    static void performance(File dir,File ffmpeg,File ffprobe)throws Exception{
        File src=new File(dir,"large-rl-source.mkv"),diag=new File(dir,"preview-cache.log");
        FfEngine e=new FfEngine(ffmpeg,ffprobe);e.begin();
        FfEngine.Meta m=new FfEngine.Meta();m.width=480;m.height=270;m.force="";
        FfEngine.PreviewCache cache=new FfEngine.PreviewCache();
        File cached=cache.get(e,src,m,1,3,dir,diag),single=new File(dir,"single.png");
        e.extract(src,m,1,"null",single,diag);
        require(Arrays.equals(Files.readAllBytes(single.toPath()),Files.readAllBytes(cached.toPath())),"exact cached preview differs");
        require(cache.get(e,src,m,2,3,dir,diag).getName().equals("frame-002.png"),"adjacent cached frame missing");
        require(FfEngine.PreviewCache.capacity(3840,2160,100L<<20)==1,"4K cache too large");
        require(FfEngine.PreviewCache.capacity(640,360,32L<<20)==1,"low disk cache not disabled");
        Recipe r=new Recipe(0,0,0,0,0,false,false,false,0,null,Collections.emptyList(),0,9,false,1,TemporalFusion.FLAG|TemporalFusion.WINDOW15);
        int bytes=TemporalFusion.size(1920,1080);
        require(FfEngine.budgetRadius(r,bytes,256L<<20)==7,"normal window changed");
        require(FfEngine.budgetRadius(r,bytes,64L<<20)==2,"low heap did not reduce window");
        boolean stopped=false;try{FfEngine.budgetRadius(r,bytes,24L<<20);}catch(IOException expected){stopped=true;}
        require(stopped,"unsafe memory budget allowed");
        System.out.println("PASS exact frame cache, disk budget and adaptive heap window.");
    }
    static void trackedLocalVideo(File dir,File ffmpeg,File ffprobe)throws Exception{
        int w=1280,h=720,n=4,x=500,y=300,cw=84,ch=66;
        File src=new File(dir,"tracked-local-source.mkv"),idx=new File(dir,"tracked-local-index.bin"),diag=new File(dir,"tracked-local.log");
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(src))){
            TemporalMatroska mux=new TemporalMatroska(out,w,h,1,10);
            for(int frame=0;frame<n;frame++){
                byte[] data=new byte[TemporalFusion.size(w,h)];Arrays.fill(data,0,w*h,(byte)45);Arrays.fill(data,w*h,data.length,(byte)128);
                if(frame<3)for(int j=0;j<ch;j++)for(int i=0;i<cw;i++){
                    int v=(int)(98+31*Math.sin(i*.17+j*.21)+24*Math.cos(i*.33-j*.19)+10*Math.sin(i*.71+j*.53));
                    data[(y+j)*w+x+i+frame*4]=(byte)v;
                }
                mux.frame(frame*1000L,data);
            }
        }
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(idx))){for(int i=0;i<n;i++){out.writeDouble(i*.1);out.writeDouble(i*.1);out.writeLong(-1);out.writeBoolean(true);out.writeChar('I');out.writeInt(i);}}
        byte[] before=Files.readAllBytes(src.toPath());
        FfEngine e=new FfEngine(ffmpeg,ffprobe);e.begin();FfEngine.Meta m=new FfEngine.Meta();m.fps=10;m.start=0;m.width=w;m.height=h;m.container="matroska";
        Recipe r=new Recipe(0,0,0,65,0,false,false,false,0,new RectF((x+4)/(float)w,y/(float)h,(x+4+cw)/(float)w,(y+ch)/(float)h),Collections.emptyList(),0,n-1,false,1,TemporalFusion.FLAG|SuperResolution.FLAG|SuperResolution.LOCAL|Restoration.WIENER|DetailMode.DETAIL|DetailMode.HORIZONTAL|DetailMode.BLUR3).withTracking(1).alignCrop(w,h);
        require(r.localSuperEnabled(),"local SR incompatible with tracking");
        String summary=e.temporalFrame(src,m,r,1,n,w,h,new File(dir,"tracked-local.yuv"),diag);
        require(summary.contains("2× yerel alan"),"tracked preview not local");
        File log=new File(dir,"tracked-local.tsv");
        e.temporalTranscode(src,m,r,false,true,w,h,idx,new File(dir,"tracked-local.mp4"),diag,log,(f,l)->{});
        List<String> lines=Files.readAllLines(log.toPath());
        require(lines.size()==n+1,"tracked-local audit frame count");
        String[] first=lines.get(1).split("\t"),center=lines.get(2).split("\t"),last=lines.get(4).split("\t");
        require(first[10].equals("valid")&&center[10].equals("valid"),"tracking did not verify anchor/neighbour");
        require(last[10].equals("held")&&last[15].equals("0")&&last[16].equals("0"),"tracked loss was restored");
        require(Arrays.equals(before,Files.readAllBytes(src.toPath())),"tracked local source changed");
        System.out.println("PASS moving 1280x720 local tracked preview/export, loss preserves crop and disables restoration.");
    }
    static void localVideo(File dir,File ffmpeg,File ffprobe)throws Exception{
        int w=1280,h=720,n=4,x=500,y=300,cw=84,ch=66;
        TemporalFusion.Area roi=new TemporalFusion.Area(x,y,x+cw,y+ch),patch=SuperResolution.localPatch(w,h,roi);
        require(!SuperResolution.supported(w,h)&&patch!=null&&SuperResolution.supported(patch.r-patch.l,patch.b-patch.t),"high-res local geometry missing");
        byte[] data=new byte[TemporalFusion.size(w,h)];Arrays.fill(data,0,w*h,(byte)68);Arrays.fill(data,w*h,data.length,(byte)128);
        for(int j=y-12;j<y+ch+12;j++)for(int i=x-12;i<x+cw+12;i++)data[j*w+i]=(byte)(115+Math.round(40*Math.sin(i*.35)+22*Math.cos(j*.28)));
        File src=new File(dir,"local-source.mkv"),idx=new File(dir,"local-index.bin"),diag=new File(dir,"local.log");
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(src))){TemporalMatroska mux=new TemporalMatroska(out,w,h,1,10);for(int i=0;i<n;i++)mux.frame(i*1000L,data);}
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(idx))){for(int i=0;i<n;i++){out.writeDouble(i*.1);out.writeDouble(i*.1);out.writeLong(-1);out.writeBoolean(true);out.writeChar('I');out.writeInt(i);}}
        byte[] before=Files.readAllBytes(src.toPath());
        FfEngine e=new FfEngine(ffmpeg,ffprobe);e.begin();FfEngine.Meta m=new FfEngine.Meta();m.fps=10;m.start=0;m.width=w;m.height=h;m.container="matroska";
        Recipe r=new Recipe(0,0,0,75,0,false,false,false,0,new RectF(x/(float)w,y/(float)h,(x+cw)/(float)w,(y+ch)/(float)h),Collections.emptyList(),0,n-1,false,1,TemporalFusion.FLAG|SuperResolution.FLAG|SuperResolution.LOCAL|Restoration.WIENER|DetailMode.DETAIL|DetailMode.HORIZONTAL|DetailMode.BLUR3).alignCrop(w,h);
        require(r.localSuperEnabled()&&r.processingStream().crop==null&&!r.reference().localSuperEnabled(),"local crop was applied twice or reference enhanced");
        File raw=new File(dir,"local.yuv");String summary=e.temporalFrame(src,m,r,1,n,w,h,raw,diag);
        require(raw.length()==TemporalFusion.size(cw*2,ch*2)&&summary.contains("2× yerel alan"),"local preview size/result mismatch "+summary);
        require(summary.contains("yalnız büyütme"),"identical observations must not claim genuine SR");
        e.temporalPreview(raw,cw*2,ch*2,r.processingStream().graph(false,false,false),new File(dir,"local.png"),diag);
        for(boolean compare:new boolean[]{false,true}){
            String name="local"+(compare?"-compare":"");File log=new File(dir,name+".tsv");
            e.temporalTranscode(src,m,r,false,compare,w,h,idx,new File(dir,name+".mp4"),diag,log,(f,l)->{});
            require(Files.readAllLines(log.toPath()).size()==n+1,"local frame audit missing");
        }
        require(Arrays.equals(before,Files.readAllBytes(src.toPath())),"local source changed");
        System.out.println("PASS 1280×720 source / 84×66 selected region / 168×132 processed and comparison / original unchanged.");
    }
    public static void main(String[] args)throws Exception{
        restoration();
        if(args.length==3){video(new File(args[0]),new File(args[1]),new File(args[2]));largeVideo(new File(args[0]),new File(args[1]),new File(args[2]));performance(new File(args[0]),new File(args[1]),new File(args[2]));localVideo(new File(args[0]),new File(args[1]),new File(args[2]));trackedLocalVideo(new File(args[0]),new File(args[1]),new File(args[2]));}
    }
}

