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
    static void adaptiveAndTrack()throws Exception{
        List<byte[]> candidates=new ArrayList<>();
        for(int i=-7;i<=7;i++)candidates.add(frame(i*2,0,241+i,true));
        TemporalFusion.Result near=TemporalFusion.fuse(candidates,7,W,H,ROI,true,()->{});
        require(near.used(7)>=3&&near.used(7)<15,"adaptive not limiting reliable local matches");
        byte[] cut=candidates.get(7).clone();Arrays.fill(cut,0,W*H,(byte)235);
        for(int i=5;i<=9;i++)if(i!=7)candidates.set(i,cut.clone());
        TemporalFusion.Result wide=TemporalFusion.fuse(candidates,7,W,H,ROI,true,()->{});
        require(wide.used(7)>=3&&wide.accepted[5]==0&&wide.accepted[9]==0,"adaptive failed to expand or rejected cut");
        List<byte[]> dup=new ArrayList<>();for(int i=0;i<15;i++)dup.add(candidates.get(7).clone());
        require(TemporalFusion.fuse(dup,7,W,H,ROI,true,()->{}).used(7)==1,"duplicate counted as independent");
        TemporalFusion.Area box=new TemporalFusion.Area(46,24,116,68);
        TargetTrack track=new TargetTrack(frame(0,0,11,false),W,H,box);
        for(int i=1;i<=4;i++){
            TargetTrack.Point point=track.advance(frame(i*4,0,11+i,false));
            require(point.valid&&Math.abs(point.x-(46+i*4))<=2,"tracking offset "+i+" "+point.x+" "+point.valid);
        }
        TargetTrack.Point lost=track.advance(cut);
        require(!lost.valid&&!track.advance(frame(20,0,12,false)).valid&&track.point().x==lost.x,"wrong relock");
        byte[] cropped=TargetTrack.crop(frame(0,0,1,false),W,H,46,24,70,44);
        require(cropped.length==TemporalFusion.size(70,44)&&cropped[0]==frame(0,0,1,false)[24*W+46],"track crop samples");
        System.out.println("PASS adaptive nearest window, extended window after rejection, duplicates, moving target, loss/no relock.");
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
        if(args.length==3){testFusion();adaptiveAndTrack();fixture(dir);}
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
        Recipe tracking=r.withTracking(5);
        TargetTrack.Point[] points=engine.trackPlan(source,meta,tracking,W,H,N,diag,(f,l)->{});
        require(points[0].valid&&points[N-1].valid&&Math.abs(points[0].x-(44-20))<=2&&Math.abs(points[N-1].x-(44+24))<=2,
            "bidirectional plan: "+points[0].x+" "+points[0].valid+" / "+points[N-1].x+" "+points[N-1].valid);
        engine.temporalTranscode(source,meta,tracking,false,false,W,H,idx,new File(dir,"tracked.mp4"),diag,new File(dir,"tracked.tsv"),(f,l)->{});
        require(engine.lastTrackValid==N,"tracked stream lost target");
        engine.temporalTranscode(source,meta,tracking,false,true,W,H,idx,new File(dir,"trackedcompare.mp4"),diag,new File(dir,"trackedcompare.tsv"),(f,l)->{});
        engine.temporalTranscode(source,meta,tracking.reference(),false,false,W,H,idx,new File(dir,"trackedreference.mp4"),diag,new File(dir,"trackedreference.tsv"),(f,l)->{});
        List<String> trackedRows=Files.readAllLines(new File(dir,"tracked.tsv").toPath());
        require(trackedRows.size()==N+1&&trackedRows.get(1).split("\t")[10].equals("valid")&&!trackedRows.get(1).split("\t")[11].equals(trackedRows.get(N).split("\t")[11]),"tracking coordinates not logged");
        require(Files.readAllLines(new File(dir,"trackedcompare.tsv").toPath()).equals(trackedRows),"comparison tracking differs");
        // Full export must preserve frames after a cut but stop following the target.
        File cutSource=new File(dir,"cut-source.mkv");
        try(OutputStream o=new BufferedOutputStream(new FileOutputStream(cutSource))){
            TemporalMatroska mux=new TemporalMatroska(o,W,H,1,10);
            for(int i=0;i<N;i++){
                byte[] pixels=frame((i-5)*4,0,800+i,true);
                if(i>=9)Arrays.fill(pixels,0,W*H,(byte)235);
                mux.frame(tick(i),pixels);
            }
        }
        engine.temporalTranscode(cutSource,meta,tracking,false,false,W,H,idx,new File(dir,"trackedlost.mp4"),diag,new File(dir,"trackedlost.tsv"),(f,l)->{});
        List<String> lossRows=Files.readAllLines(new File(dir,"trackedlost.tsv").toPath());
        require(engine.lastTrackValid==9&&lossRows.size()==N+1,"tracked loss did not preserve source count");
        String[] lastValid=lossRows.get(9).split("\t");
        for(int i=10;i<=N;i++){String[] lost=lossRows.get(i).split("\t");
            require(lost[10].equals("held")&&lost[11].equals(lastValid[11])&&lost[6].equals("0")&&lost[7].equals("0"),"loss fallback provenance");
        }
        Recipe advancedTracking=new Recipe(0,0,0,80,4,false,false,false,0,area,Collections.emptyList(),0,N-1,false,1,TemporalFusion.FLAG|Restoration.AUTO|DetailMode.HORIZONTAL|DetailMode.BLUR5).withTracking(5);
        File advancedAudit=new File(dir,"trackedrestored.tsv");
        engine.temporalTranscode(cutSource,meta,advancedTracking,false,false,W,H,idx,new File(dir,"trackedrestored.mp4"),diag,advancedAudit,(f,l)->{});
        List<String> advancedRows=Files.readAllLines(advancedAudit.toPath());
        require(advancedRows.size()==N+1&&engine.lastTrackValid==9,"restored tracking count");
        for(int i=1;i<=N;i++){String[] row=advancedRows.get(i).split("\t");
            int count=Integer.parseInt(row[15])+Integer.parseInt(row[16])+Integer.parseInt(row[17]);
            require(i<=9?count>0:count==0,"advanced restoration unexpectedly applied on held target or missing on valid target");
        }
        System.out.println("PASS actual tracked processed/reference/comparison MP4, aligned crop, held crop after loss, per-frame provenance.");
        System.out.println("PASS Android-shared temporal preview, processed and comparison streaming, retiming.");
    }
}
