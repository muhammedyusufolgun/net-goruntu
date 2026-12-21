package com.olgunteknoloji.netgoruntu;
import android.graphics.RectF;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class TemporalTest {
    static final int W=160,H=96, N=12;
    static final TemporalFusion.Area ROI=new TemporalFusion.Area(45,25,115,70);
    static int clamp(int v){return Math.max(16,Math.min(235,v));}
    static int pattern(int x,int y){
        // Smooth, textured scene plus synthetic rectangular strokes (no real identifier).
        double z=115+27*Math.sin(x*.23)+21*Math.cos(y*.31)+20*Math.sin((x+y)*.19);
        if(x>=55&&x<106&&y>=36&&y<60){
            z=170; if((x-55)%13<3||y==40||y==54)z=70;
        }
        return clamp((int)Math.round(z));
    }
    static byte[] frame(int shiftX,int shiftY,long seed,boolean noisy){
        byte[] f=new byte[TemporalFusion.size(W,H)];Random random=new Random(seed);
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int v=pattern(x-shiftX,y-shiftY)+(noisy?random.nextInt(17)-8:0);f[y*W+x]=(byte)clamp(v);
        }
        Arrays.fill(f,W*H,f.length,(byte)128);return f;
    }
    static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static double mse(byte[] a,byte[] b){
        double s=0;int n=0;for(int y=ROI.t;y<ROI.b;y++)for(int x=ROI.l;x<ROI.r;x++){int k=y*W+x,d=(a[k]&255)-(b[k]&255);s+=d*d;n++;}return s/n;
    }
    static byte[] blur(byte[] f){
        byte[] b=f.clone();int[] k={1,2,3,2,1};
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int sum=0;for(int i=-2;i<=2;i++)sum+=k[i+2]*(f[y*W+Math.max(0,Math.min(W-1,x+i))]&255);
            b[y*W+x]=(byte)((sum+4)/9);
        }return b;
    }
    static long tick(int n){return n*1000L+(n%3)*70;}
    static void testFusion()throws Exception{
        List<byte[]> window=new ArrayList<>();for(int i=-2;i<=2;i++)window.add(frame(i*6,i*2,421+i,true));
        byte[] center=window.get(2).clone(),truth=frame(0,0,0,false);
        TemporalFusion.Result res=TemporalFusion.fuse(window,2,W,H,ROI,()->{});
        require(Arrays.equals(center,window.get(2)),"center modified");
        require(Arrays.equals(res.pixels,TemporalFusion.fuse(window,2,W,H,ROI,()->{}).pixels),"non-deterministic");
        double before=mse(center,truth),after=mse(res.pixels,truth);
        System.out.printf(Locale.ROOT,"Motion + noise fixture: %.3f -> %.3f MSE; %s; tiles=%s%n",before,after,res.summary(2),Arrays.toString(res.accepted));
        require(res.used(2)>=3&&after<before*.82,"motion reconstruction did not improve known source");
        for(int y=0;y<H;y++)for(int x=0;x<W;x++)if(x<ROI.l||x>=ROI.r||y<ROI.t||y>=ROI.b)require(res.pixels[y*W+x]==center[y*W+x],"outside ROI changed");
        require(Arrays.equals(Arrays.copyOfRange(center,W*H,center.length),Arrays.copyOfRange(res.pixels,W*H,res.pixels.length)),"chroma modified");
        List<byte[]> blurWindow=new ArrayList<>();
        for(int i=-2;i<=2;i++)blurWindow.add(i==0?blur(truth):frame(i*6,i*2,420+i,false));
        TemporalFusion.Result clearer=TemporalFusion.fuse(blurWindow,2,W,H,ROI,()->{});
        double blurBefore=mse(blurWindow.get(2),truth),blurAfter=mse(clearer.pixels,truth);
        System.out.printf(Locale.ROOT,"Blurred center / clearer neighbors: %.3f -> %.3f MSE; %s%n",blurBefore,blurAfter,clearer.summary(2));
        require(blurAfter<blurBefore*.93,"clearer neighbors did not recover source detail");
        byte[] cut=center.clone();Arrays.fill(cut,0,W*H,(byte)235);
        require(Arrays.equals(center,TemporalFusion.fuse(Arrays.asList(cut,center,cut),1,W,H,ROI,()->{}).pixels),"scene cut leaked");
        byte[] flat=new byte[TemporalFusion.size(W,H)];Arrays.fill(flat,(byte)128);
        require(Arrays.equals(flat,TemporalFusion.fuse(Arrays.asList(flat,flat,flat),1,W,H,ROI,()->{}).pixels),"flat field altered");
        TemporalFusion.Result edge=TemporalFusion.fuse(Arrays.asList(center,window.get(3),window.get(4)),0,W,H,ROI,()->{});
        require(edge.pixels.length==center.length,"boundary window");
        System.out.println("PASS source immutability, ROI/chroma, rejected cut, flat field, edge windows.");
    }
    static void fixture(File dir)throws Exception{
        try(OutputStream o=new BufferedOutputStream(new FileOutputStream(new File(dir,"source.mkv")))){
            TemporalMatroska m=new TemporalMatroska(o,W,H,1,10);
            for(int i=0;i<N;i++)m.frame(tick(i),frame((i-5)*4,0,800+i,true));
        }
        try(DataOutputStream o=new DataOutputStream(new FileOutputStream(new File(dir,"index.bin")))){
            for(int i=0;i<N;i++){double t=tick(i)/10000.0;o.writeDouble(t);o.writeDouble(t);o.writeLong(-1);o.writeBoolean(true);o.writeChar('I');o.writeInt(i);}
        }
    }
    public static void main(String[] args)throws Exception{
        File dir=new File(args[0]);
        if(args.length==3){testFusion();fixture(dir);}
        FfEngine engine=new FfEngine(new File(args[1]),new File(args[2]));FfEngine.Meta meta=new FfEngine.Meta();meta.fps=10;meta.start=0;meta.container="matroska";meta.width=W;meta.height=H;
        RectF area=new RectF(ROI.l/(float)W,ROI.t/(float)H,ROI.r/(float)W,ROI.b/(float)H);
        Recipe r=new Recipe(0,0,0,45,0,false,false,false,0,area,Collections.emptyList(),0,N-1,false,1,TemporalFusion.FLAG);
        require(r.temporalEnabled()&&!r.reference().temporalEnabled(),"temporal reference isolation");
        File source=new File(dir,"source.mkv"),idx=new File(dir,"index.bin"),diag=new File(dir,"engine.log");
        if(args.length>3){
            meta.audio=true;source=new File(dir,"source-audio.mkv");engine.begin();
            engine.temporalTranscode(source,meta,r,false,false,W,H,idx,new File(dir,"audio.mp4"),diag,new File(dir,"audio.tsv"),(f,l)->{});
            System.out.println("PASS temporal video with original audio.");return;
        }
        engine.begin();String summary=engine.temporalFrame(source,meta,r,5,N,W,H,new File(dir,"frame.yuv"),diag);
        engine.temporalPreview(new File(dir,"frame.yuv"),W,H,r.graph(false,false,false),new File(dir,"preview.png"),diag);
        System.out.println("Preview: "+summary);
        Recipe deint=new Recipe(0,0,0,45,0,false,false,true,0,area,Collections.emptyList(),0,N-1,false,1,TemporalFusion.FLAG);
        require(deint.temporalEnabled()&&!deint.reference().deinterlace,"deinterlace disabled fusion or changed reference");
        String ds=engine.temporalFrame(source,meta,deint,5,N,W,H,new File(dir,"deint.yuv"),diag);
        require(summary.equals(ds)&&Arrays.equals(Files.readAllBytes(new File(dir,"frame.yuv").toPath()),Files.readAllBytes(new File(dir,"deint.yuv").toPath())),"progressive source was altered or fusion bypassed");
        engine.temporalTranscode(source,meta,deint,false,true,W,H,idx,new File(dir,"deint.mp4"),diag,new File(dir,"deint.tsv"),(f,l)->{});
        require(Files.readAllLines(new File(dir,"deint.tsv").toPath()).size()==N+1,"deint comparison fusion log missing");
        System.out.println("PASS deinterlace + multi-frame fusion; progressive samples unchanged, independent reference decoder.");

        engine.temporalTranscode(source,meta,r,false,false,W,H,idx,new File(dir,"processed.mp4"),diag,new File(dir,"processed.tsv"),(f,l)->{});
        engine.temporalTranscode(source,meta,r,false,true,W,H,idx,new File(dir,"compare.mp4"),diag,new File(dir,"compare.tsv"),(f,l)->{});
        Recipe sr=new Recipe(0,0,0,80,0,false,false,false,0,area,Collections.emptyList(),0,N-1,false,1,TemporalFusion.FLAG|SuperResolution.FLAG|DetailMode.PLATE|DetailMode.BLUR7).alignCrop(W,H);
        require(sr.superEnabled()&&!sr.reference().superEnabled(),"SR reference isolation");
        String srSummary=engine.temporalFrame(source,meta,sr,5,N,W,H,new File(dir,"sr.yuv"),diag);
        require(Files.size(new File(dir,"sr.yuv").toPath())==TemporalFusion.size(2*W,2*H)&&srSummary.contains("2×:"),"SR grid size");
        engine.temporalPreview(new File(dir,"sr.yuv"),2*W,2*H,sr.graph(false,false,false),new File(dir,"sr-preview.png"),diag);
        engine.temporalTranscode(source,meta,sr,false,false,W,H,idx,new File(dir,"sr.mp4"),diag,new File(dir,"sr.tsv"),(f,l)->{});
        engine.temporalTranscode(source,meta,sr,false,true,W,H,idx,new File(dir,"srcompare.mp4"),diag,new File(dir,"srcompare.tsv"),(f,l)->{});
        System.out.println("PASS SR preview, cropped video and independent geometrically enlarged reference.");
        // The source has VFR timestamps. Fixed fps and slow motion are tested independently.
        engine.temporalTranscode(source,meta,r.withTiming(.5,20),false,false,W,H,idx,new File(dir,"slow.mp4"),diag,new File(dir,"slow.tsv"),(f,l)->{});
        Recipe wide=new Recipe(0,0,0,45,0,false,false,false,0,area,Collections.emptyList(),0,N-1,false,1,TemporalFusion.FLAG|TemporalFusion.WINDOW15);
        String wideSummary=engine.temporalFrame(source,meta,wide,5,N,W,H,new File(dir,"wide.yuv"),diag);
        require(wideSummary.contains("/12 kaynak kare"),"15-frame window did not use all available source candidates: "+wideSummary);
        engine.temporalTranscode(source,meta,wide,false,false,W,H,idx,new File(dir,"wide.mp4"),diag,new File(dir,"wide.tsv"),(f,l)->{});
        List<String> rows=Files.readAllLines(new File(dir,"wide.tsv").toPath());
        require(rows.size()==N+1&&rows.get(6).split("\t")[4].equals("11"),"wide streamed window log incorrect");
        final int[] scanned={0};engine.scanRaw(source,meta,1,9,W,H,(i,data)->{require(i==scanned[0]+1,"scan sequence mismatch");scanned[0]++;return true;},diag,(f,l)->{});
        require(scanned[0]==9,"native scan length");
        final int[] early={0};engine.scanRaw(source,meta,0,N-1,W,H,(i,data)->++early[0]<3,diag,(f,l)->{});
        require(early[0]==3,"early stop scan");
        System.out.println("PASS wide 15-frame stream, native source scan, early tracking stop.");
        System.out.println("PASS Android-shared temporal preview, processed and comparison streaming, retiming.");
    }
}
