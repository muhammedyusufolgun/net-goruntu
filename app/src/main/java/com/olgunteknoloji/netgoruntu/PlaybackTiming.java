package com.olgunteknoloji.netgoruntu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Timestamp-only retiming: fixed cadence walks every decoded source frame once. */
final class PlaybackTiming {
    static final double[] SPEEDS={1,.75,.60,.50,.30,.20};
    static final int[] RATES={0,10,15,20,30,40,50,60};
    static String f(double v){return String.format(Locale.US,"%.6f",v);}
    static double speed(double s){for(double v:SPEEDS)if(Math.abs(v-s)<.000001)return v;return 1;}
    static int rate(int fps){for(int v:RATES)if(fps==v)return v;return 0;}
    static String speedLabel(double s){return String.format(Locale.ROOT,"%.2f",s).replace('.',',')+"×";}
    static double effectiveFps(int base,double speed,double nominal){return (base>0?base:nominal)*speed;}
    static boolean constantCadence(int base,boolean ptsKnown){return base>0||!ptsKnown;}
    static String filter(int first,int last,int base,double speed,double nominal,boolean ptsKnown){
        String trim="trim=start_frame="+first+":end_frame="+(last+1)+",";
        if(constantCadence(base,ptsKnown))return trim+"settb=1/60000,setpts=N/("+f(effectiveFps(base,speed,nominal))+"*TB)";
        if(speed!=1)return trim+"settb=1/60000,setpts=(PTS-STARTPTS)/"+f(speed);
        return trim+"setpts=PTS-STARTPTS";
    }
    static List<String> videoArgs(int base,double speed,double nominal,boolean ptsKnown){
        ArrayList<String> a=new ArrayList<>();
        if(constantCadence(base,ptsKnown)){a.add("-r");a.add(f(effectiveFps(base,speed,nominal)));a.add("-fps_mode");a.add("cfr");}
        else{a.add("-fps_mode");a.add("passthrough");if(speed!=1){a.add("-enc_time_base");a.add("1:60000");a.add("-bsf:v");a.add("setts=duration=if(eq(NEXT_PTS\\,NOPTS)\\,1/("+f(nominal*speed)+"*TB)\\,max(1\\,NEXT_PTS-PTS))");}}
        return a;
    }
    /** Audio tempo must follow the selected timeline; chained filters avoid unsupported <0.5 factors. */
    static double audioFactor(int base,double speed,double nominal,boolean ptsKnown,long count,double originalDuration){
        if(constantCadence(base,ptsKnown)&&count>0&&Double.isFinite(originalDuration)&&originalDuration>0)
            return Math.max(.0001,originalDuration*effectiveFps(base,speed,nominal)/count);
        return speed;
    }
    static String audioTempo(double factor){
        if(!Double.isFinite(factor)||factor<=0)return "";
        ArrayList<String> chain=new ArrayList<>();
        while(factor<.5-.00000001){chain.add("atempo=0.500000");factor*=2;}
        while(factor>2+.00000001){chain.add("atempo=2.000000");factor/=2;}
        if(Math.abs(factor-1)>.000001)chain.add("atempo="+f(Math.max(.5,Math.min(2,factor))));
        return chain.isEmpty()?"":","+String.join(",",chain);
    }
}
