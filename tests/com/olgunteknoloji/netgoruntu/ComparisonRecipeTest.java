package com.olgunteknoloji.netgoruntu;

import android.graphics.RectF;
import java.util.*;

/** Executes the actual application graph builder against host FFmpeg fixtures. */
public final class ComparisonRecipeTest {
    public static void main(String[] args){
        boolean slow=args.length>0&&args[0].equals("slow");
        Recipe selected=new Recipe(17,35,12,60,10,slow,false,slow,slow?90:0,
                slow?new RectF(.125f,.125f,.875f,.875f):null,
                slow?Collections.singletonList(new RectF(.2f,.2f,.4f,.4f)):Collections.emptyList(),0,19,false,slow?.5:1,3);
        Recipe raw=selected.reference();
        if(raw.brightness!=0||raw.sharpness!=0||raw.noise!=0||raw.gray||raw.deinterlace||!raw.masks.isEmpty()||raw.speed!=selected.speed||raw.rotation!=selected.rotation)throw new AssertionError("Reference must omit enhancements and masks while preserving geometry/speed");
        String timing="trim=start_frame=0:end_frame=20,setpts=(PTS-STARTPTS)/"+Recipe.f(selected.speed);
        System.out.println(selected.comparisonGraph(slow,timing));
    }
}
