package com.olgunteknoloji.netgoruntu;

public final class AnalysisPresetTest {
    static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        int previous=AutoTune.SLOW|AutoTune.DENOISE|AutoTune.DEINTERLACE|AutoTune.GRAY|AutoTune.VERTICAL|AutoTune.PERSON|DetailMode.BLUR7;
        AnalysisPreset plate=AnalysisPreset.of(AnalysisPreset.PLATE),net=AnalysisPreset.of(AnalysisPreset.SHARPNESS),general=AnalysisPreset.of(AnalysisPreset.ANALYSIS);
        int pf=plate.apply(previous);
        require(pf==(AutoTune.PLATE|AutoTune.DETAIL|TemporalFusion.FLAG|TemporalFusion.ADAPTIVE|Restoration.AUTO|AutoTune.SLOW),"plate must replace rather than accumulate filters");
        require((pf&(AutoTune.HORIZONTAL|AutoTune.VERTICAL|DetailMode.BLUR_MASK|AutoTune.DENOISE|AutoTune.DEINTERLACE))==0,"plate direction and blur adaptive");
        require(plate.matches(pf,plate.b,plate.c,plate.g,plate.s,plate.n),"preset active with separate slow flag");
        require(!plate.matches(pf,plate.b,plate.c,plate.g,plate.s,plate.n+1),"manual slider customization detected");
        require(!plate.matches(pf|AutoTune.GRAY,plate.b,plate.c,plate.g,plate.s,plate.n),"manual filter customization detected");
        int nf=net.apply(pf);
        require(nf==(AutoTune.DETAIL|TemporalFusion.FLAG|TemporalFusion.ADAPTIVE|Restoration.AUTO|AutoTune.SLOW),"sharpness preset removes plate");
        int gf=general.apply(nf);
        require(gf==(AutoTune.AUTO|AutoTune.SLOW),"analysis preset does not force slow multi-frame mode");
        require(AnalysisPreset.clear(gf)==AutoTune.SLOW&&AnalysisPreset.clear(AutoTune.PLATE)==0,"reset preserves playback only");
        require(AnalysisPreset.of(AnalysisPreset.MANUAL)==null&&AnalysisPreset.of(AnalysisPreset.NONE)==null,"manual browsing does not apply recipe");
        for(double noise:new double[]{0,2,5,12,30,80}){
            AutoTune.Stats st=new AutoTune.Stats(135,45,205,8,noise,1.8,1.3,true);
            AutoTune.Values p=AutoTune.combine(st,pf,plate.b,plate.c,plate.g,plate.s,plate.n);
            AutoTune.Values n=AutoTune.combine(st,nf,net.b,net.c,net.g,net.s,net.n);
            require(p.n>=0&&p.n<=8,"plate profile denoising exceeded 8: "+p.n);
            require(n.n>=0&&n.n<=10,"sharpness profile denoising exceeded 10: "+n.n);
            require(!p.deint&&!p.gray&&p.s>=0&&p.s<=100,"plate conservative defaults");
            int direction=DetailMode.axes(AutoTune.resolveProfiles(st,pf));
            require(direction==(noise<=15?AutoTune.HORIZONTAL:AutoTune.HORIZONTAL|AutoTune.VERTICAL),"automatic direction must follow reliable source cues and preserve both axes when noisy");
            require(DetailMode.axes(AutoTune.resolveProfiles(st,pf|AutoTune.VERTICAL))==AutoTune.VERTICAL,"manual direction must remain unchanged");
        }
        System.out.println("PASS goal recipes: mutually exclusive presets, bounded denoising, adaptive direction, manual detection and playback independence.");
    }
}
