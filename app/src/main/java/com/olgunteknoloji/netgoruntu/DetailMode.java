package com.olgunteknoloji.netgoruntu;

import java.util.List;

/** Spatial-only, deterministic text/plate processing. No OCR, synthesis or frame blending. */
final class DetailMode {
    static final int PLATE=8,TEXT=4096,HORIZONTAL=8192,VERTICAL=16384;
    static boolean textual(int flags){return (flags&(PLATE|TEXT))!=0;}
    static boolean directional(int flags){return (flags&(HORIZONTAL|VERTICAL))!=0;}
    static boolean active(int flags){return textual(flags)||directional(flags);}

    /** Moderate inverse-like, luma-only kernels. These emphasize surviving edge samples,
     * not a blind estimate of the true motion path or a restoration of missing letters. */
    static void sharpen(List<String> filters,int flags,int strength){
        if(strength<=0)return;
        double s=strength/100.0;
        filters.add("unsharp=7:7:"+Recipe.f(.80*s)+":7:7:0");
        if(textual(flags))filters.add("convolution=0m=0 -1 0 -1 12 -1 0 -1 0:0rdiv=0.125");
        if((flags&HORIZONTAL)!=0)filters.add("convolution=0m=-1 -1 8 -1 -1:0rdiv=0.25:0mode=row");
        if((flags&VERTICAL)!=0)filters.add("convolution=0m=-1 -1 8 -1 -1:0rdiv=0.25:0mode=column");
        filters.add("cas=strength="+Recipe.f(.70*s)+":planes=1");
        filters.add("unsharp=3:3:"+Recipe.f(.70*s)+":3:3:0");
    }
}
