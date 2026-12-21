package com.olgunteknoloji.netgoruntu;
import android.graphics.RectF;
import java.util.*;
/** Fixture graph, using the actual tuning and recipe shared by Android live preview and MP4. */
public final class TextPlateRecipeTest {
    public static void main(String[] args)throws Exception{
        String mode=args[0];int flags=mode.equals("text")?AutoTune.TEXT:AutoTune.PLATE;
        if(mode.equals("detail"))flags=AutoTune.DETAIL;
        if(mode.equals("auto"))flags=AutoTune.AUTO;
        if(mode.startsWith("tile")){
            int f=AutoTune.DETAIL|DetailMode.BLUR7;
            if(mode.equals("tileH"))f|=AutoTune.HORIZONTAL;
            if(mode.equals("tileV"))f|=AutoTune.VERTICAL;
            Recipe t=new Recipe(0,0,0,88,4,false,false,false,0,null,Collections.singletonList(new RectF(.3f,.3f,.9f,.9f)),0,0,false,1,f);
            String normal=t.graph(false,false),masked=t.graph(true,false);
            if(normal.contains("drawbox")||!masked.contains("drawbox")||!normal.contains("0mode=square")||!t.reference().graph(false,false).equals("null"))throw new AssertionError("Mask isolation / square convolution");
            System.out.println(mode.equals("tileMask")?masked:normal);return;
        }
        if(mode.equals("horizontal"))flags|=AutoTune.HORIZONTAL;
        if(mode.equals("vertical"))flags|=AutoTune.VERTICAL;
        if(mode.equals("both"))flags|=AutoTune.HORIZONTAL|AutoTune.VERTICAL;
        if(mode.equals("horizontal5"))flags|=AutoTune.HORIZONTAL|DetailMode.BLUR5;
        if(mode.equals("horizontal7"))flags|=AutoTune.HORIZONTAL|DetailMode.BLUR7;
        if(mode.equals("all")||mode.equals("allvideo")||mode.equals("all5"))flags|=AutoTune.AUTO|AutoTune.DETAIL|AutoTune.PERSON|AutoTune.VEHICLE|AutoTune.TEXT|AutoTune.HORIZONTAL|AutoTune.VERTICAL|AutoTune.CONTRAST|AutoTune.DENOISE|AutoTune.NORMALIZE|AutoTune.DEINTERLACE;
        if(mode.equals("all5"))flags|=DetailMode.BLUR5;
        RectF roi=new RectF(.2f,.3f,.8f,.7f);
        AutoTune.Stats stats=new AutoTune.Stats(138,116,160,4,3,1.70,1.60,true);
        if(args.length>1){
            byte[] pgm=java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(args[1]));int at=0,lines=0;
            while(lines<3&&at<pgm.length){if(pgm[at++]=='\n')lines++;}
            int[] pixel=new int[160*80];for(int i=0;i<pixel.length;i++){int y=pgm[at+i]&255;pixel[i]=0xff000000|(y<<16)|(y<<8)|y;}
            android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(160,80,android.graphics.Bitmap.Config.ARGB_8888);
            b.setPixels(pixel,0,160,0,0,160,80);stats=AutoTune.analyze(b,roi);
        }
        if(DetailMode.axes(AutoTune.resolveProfiles(new AutoTune.Stats(115,20,220,5,2,1.35,1.90,true),AutoTune.HORIZONTAL|AutoTune.VERTICAL))!=(AutoTune.HORIZONTAL|AutoTune.VERTICAL))throw new AssertionError("both axes must remain selected");
        AutoTune.Values v=AutoTune.combine(stats,flags,0,0,0,0,0);
        if((mode.equals("all")||mode.equals("all5"))&&(v.s>88||v.c>11||v.n>18||v.g>12))throw new AssertionError("Profile stacking not bounded");
        for(int f:new int[]{AutoTune.PLATE,AutoTune.PLATE|AutoTune.HORIZONTAL,AutoTune.PLATE|AutoTune.VERTICAL,AutoTune.PLATE|DetailMode.BLUR5,AutoTune.PLATE|DetailMode.BLUR7}){
            int[] taps=DetailMode.quantized(f,80,10);int sum=0;for(int tap:taps)sum+=tap;
            if(sum!=DetailMode.UNIT)throw new AssertionError("DC gain");
        }
        Recipe r=new Recipe(v.b,v.c,v.g,v.s,v.n,v.gray,v.norm,v.deint,0,roi,Collections.emptyList(),0,19,false,1,AutoTune.resolveProfiles(stats,flags));
        String graph=r.graph(false,false,false);
        if(!graph.startsWith("crop=")||(DetailMode.textual(flags)&&!graph.contains("normalize="))||!graph.contains("0mode=square")||graph.contains("0mode=column")||graph.contains("0mode=row"))throw new AssertionError(graph);
        if(r.reference().graph(false,false).contains("convolution"))throw new AssertionError("reference enhanced");
        if(mode.equals("compare"))System.out.println(r.comparisonGraph(false,"trim=start_frame=0:end_frame=20,setpts=PTS-STARTPTS"));
        else if(mode.equals("video")||mode.equals("allvideo"))System.out.println(r.graph(false,true)+",trim=start_frame=0:end_frame=20,setpts=PTS-STARTPTS");
        else if(mode.equals("raw"))System.out.println(r.reference().graph(false,false));
        else System.out.println(graph);
    }
}
