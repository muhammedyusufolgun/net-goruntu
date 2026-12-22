package com.olgunteknoloji.netgoruntu;
import java.util.*;
import android.graphics.RectF;
public final class UpgradeTest {
    static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args)throws Exception{
        if(args.length>0){
            Perspective p=new Perspective(new float[]{.1f,.18f,.88f,.09f,.94f,.88f,.05f,.84f});
            Recipe r=new Recipe(0,0,0,0,0,false,false,false,0,new RectF(.1f,.1f,.9f,.9f),Collections.emptyList(),0,19,false).withPerspective(p);
            require(r.withTiming(.5,20).perspective==p&&r.withHdLimit().perspective==p&&r.alignCrop(160,80).perspective==p,"recipe lost perspective");
            require(r.reference().perspective==null&&!r.reference().graph(false,true).contains("perspective"),"reference warped");
            System.out.println(args[0].equals("compare")?r.comparisonGraph(false,"null"):r.graph(false,true));
            return;
        }
        require(TemporalFusion.window(TemporalFusion.FLAG)==5&&TemporalFusion.window(TemporalFusion.cycle(0))==9&&TemporalFusion.window(TemporalFusion.cycle(TemporalFusion.WINDOW9))==15&&(TemporalFusion.cycle(TemporalFusion.WINDOW15)&TemporalFusion.ADAPTIVE)!=0&&TemporalFusion.window(TemporalFusion.cycle(TemporalFusion.ADAPTIVE))==5,"window cycle");
        for(int d:new int[]{DetailMode.DIAG_DOWN,DetailMode.DIAG_UP}){
            int[] k=DetailMode.quantized(d|DetailMode.BLUR5,90,0);int s=0;
            for(int i=0;i<k.length;i++){s+=k[i];if(d==DetailMode.DIAG_DOWN?i/7!=i%7:i/7+i%7!=6)require(k[i]==0,"off-diagonal weight");}
            require(s==DetailMode.UNIT,"diagonal flat preservation");
        }
        AutoTune.Stats st=new AutoTune.Stats(110,30,210,18,3,1.45,1.48,true,1.92,1.49);
        require(DetailMode.diagonal(AutoTune.resolveProfiles(st,AutoTune.DETAIL))==1,"automatic diagonal cue");
        AutoTune.Stats weak=new AutoTune.Stats(100,99,104,1,1,1.98,1.1,true,1.97,1.1);
        int weakFlags=AutoTune.resolveProfiles(weak,AutoTune.DETAIL);
        require(DetailMode.diagonal(weakFlags)==0&&(weakFlags&DetailMode.BLUR_MASK)==DetailMode.BLUR3,"weak blur evidence not gated");
        require(DetailMode.diagonal(AutoTune.resolveProfiles(st,AutoTune.DETAIL|AutoTune.HORIZONTAL))==0,"manual axis override");
        require(!Perspective.valid(new float[]{0,0,1,1,1,0,0,1})&&!Perspective.valid(new float[]{.4f,.4f,.41f,.4f,.41f,.41f,.4f,.41f}),"invalid warp accepted");
        int w=240,h=130,l=85,t=60,r=161,b=80;byte[] scene=new byte[w*h];Arrays.fill(scene,(byte)65);
        require(SourceAnalysis.propose(scene,w,h)==null,"flat source candidate");
        for(int y=t;y<b;y++)for(int x=l;x<r;x++){boolean stroke=(x-l)%11>=4&&(x-l)%11<=6&&y>=t+4&&y<b-4;scene[y*w+x]=(byte)(stroke?35:222);}
        SourceAnalysis.Candidate c=SourceAnalysis.propose(scene,w,h);
        require(c!=null,"no synthetic text rectangle candidate");
        double intersection=Math.max(0,Math.min(c.r,r)-Math.max(c.l,l))*Math.max(0,Math.min(c.b,b)-Math.max(c.t,t));
        double overlap=intersection/((r-l)*(b-t)+(c.r-c.l)*(c.b-c.t)-intersection);
        require(overlap>.45,"synthetic candidate IoU="+overlap+" bounds "+c.l+","+c.t+","+c.r+","+c.b);
        require(SourceAnalysis.measure(scene,w,h,l,t,r,b).edge>SourceAnalysis.measure(new byte[w*h],w,h,l,t,r,b).edge,"native edge metric");
        int sw=84,sh=66;byte[] dark=new byte[sw*sh];Arrays.fill(dark,(byte)35);
        for(int y=34;y<40;y++)for(int x=28;x<53;x++){boolean stroke=(x-28)%4==2&&y>=35&&y<39;dark[y*sw+x]=(byte)(stroke?48:105);}
        SourceAnalysis.Candidate tiny=SourceAnalysis.propose(dark,sw,sh,false);
        require(tiny!=null&&tiny.l<53&&tiny.r>28&&tiny.t<40&&tiny.b>34,"small dim text candidate absent");
        require(SourceAnalysis.propose(new byte[sw*sh],sw,sh,false)==null,"small flat area false positive");
        // A very small dim rectangular target in a 1080x1920 source, not a real plate.
        int fullW=1080,fullH=1920,px=518,py=1022,pw=32,ph=9;
        byte[] large=new byte[fullW*fullH];Arrays.fill(large,(byte)40);
        for(int j=py;j<py+ph;j++)for(int i=px;i<px+pw;i++)large[j*fullW+i]=(byte)((i-px)%5==2&&j>py&&j<py+ph-1?47:107);
        List<PlateSearch.Hit> proposals=PlateSearch.find(large,fullW,fullH,0,0,fullW,fullH,false,f->{});
        require(proposals.stream().anyMatch(hit->hit.l<=px+4&&hit.r>=px+pw-4&&hit.t<=py+2&&hit.b>=py+ph-2),"native high-res tiny candidate absent");
        require(PlateSearch.find(new byte[1080*1920],1080,1920,0,0,1080,1920,false,f->{}).isEmpty(),"flat scene false positive");
        byte[] box=new byte[100*44];Arrays.fill(box,(byte)40);
        for(int j=7;j<37;j++)for(int i=9;i<91;i++)box[j*100+i]=(byte)170;
        float[] corners=PlateSearch.cornerProposal(box,100,44);
        require(corners!=null&&Perspective.valid(corners)&&Math.abs(corners[0]-.09)<.04&&Math.abs(corners[1]-7/44f)<.07,"native edge corner proposal");
        require(PlateSearch.cornerProposal(new byte[100*44],100,44)==null,"flat source corner hallucination");
        System.out.println("PASS native tiled proposal for 32x9 low-light region in 1080x1920; flat source rejected.");
        System.out.println("PASS low-light 84x66 selected region candidate (synthetic).");
        System.out.println("PASS window cycle, diagonal model, validated four corners, source-only candidate (synthetic IoU "+overlap+"), native quality indicators.");
    }
}

