package com.olgunteknoloji.netgoruntu;
import android.graphics.RectF;
import java.util.*;
/** Fixture graph, using the actual tuning and recipe shared by Android live preview and MP4. */
public final class TextPlateRecipeTest {
    public static void main(String[] args){
        String mode=args[0];int flags=mode.equals("text")?AutoTune.TEXT:AutoTune.PLATE;
        if(mode.equals("horizontal"))flags|=AutoTune.HORIZONTAL;
        if(mode.equals("vertical"))flags|=AutoTune.VERTICAL;
        if(mode.equals("both"))flags|=AutoTune.HORIZONTAL|AutoTune.VERTICAL;
        RectF roi=new RectF(.2f,.3f,.8f,.7f);
        AutoTune.Values v=AutoTune.combine(new AutoTune.Stats(138,116,160,4,3),flags,0,0,0,0,0);
        Recipe r=new Recipe(v.b,v.c,v.g,v.s,v.n,v.gray,v.norm,v.deint,0,roi,Collections.emptyList(),0,19,false,1,flags);
        String graph=r.graph(false,false,false);
        if(!graph.startsWith("crop=")||!graph.contains("normalize=")||!graph.contains("convolution="))throw new AssertionError(graph);
        if(r.reference().graph(false,false).contains("convolution"))throw new AssertionError("reference enhanced");
        if(mode.equals("compare"))System.out.println(r.comparisonGraph(false,"trim=start_frame=0:end_frame=20,setpts=PTS-STARTPTS"));
        else if(mode.equals("video"))System.out.println(r.graph(false,true)+",trim=start_frame=0:end_frame=20,setpts=PTS-STARTPTS");
        else if(mode.equals("raw"))System.out.println(r.reference().graph(false,false));
        else System.out.println(graph);
    }
}
