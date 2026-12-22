package com.olgunteknoloji.netgoruntu;

/** Explicit mutually exclusive starting recipes. A profile is a convenience,
 * not a quality score, recognition result or change to the source geometry.
 * Speed is separate from image processing. Offsets are relative to AutoTune.
 */
final class AnalysisPreset {
    static final int NONE=0, SHARPNESS=1, PLATE=2, ANALYSIS=3, MANUAL=4;
    final int goal,flags,b,c,g,s,n;
    private AnalysisPreset(int goal,int flags,int b,int c,int g,int s,int n){
        this.goal=goal;this.flags=flags;this.b=b;this.c=c;this.g=g;this.s=s;this.n=n;
    }
    static final AnalysisPreset NETLIK=new AnalysisPreset(SHARPNESS,AutoTune.DETAIL|TemporalFusion.FLAG|TemporalFusion.ADAPTIVE|Restoration.AUTO,0,0,0,0,-3);
    static final AnalysisPreset PLAKA=new AnalysisPreset(PLATE,AutoTune.PLATE|AutoTune.DETAIL|TemporalFusion.FLAG|TemporalFusion.ADAPTIVE|Restoration.AUTO,0,0,0,0,-5);
    static final AnalysisPreset COZUM=new AnalysisPreset(ANALYSIS,AutoTune.AUTO,0,0,0,0,0);
    static AnalysisPreset of(int goal){
        switch(goal){case SHARPNESS:return NETLIK;case PLATE:return PLAKA;case ANALYSIS:return COZUM;default:return null;}
    }
    int apply(int previousFlags){return (previousFlags&AutoTune.SLOW)|flags;}
    boolean matches(int current,int b,int c,int g,int s,int n){
        return (current&~AutoTune.SLOW)==flags&&this.b==b&&this.c==c&&this.g==g&&this.s==s&&this.n==n;
    }
    static int clear(int current){return current&AutoTune.SLOW;}
}
