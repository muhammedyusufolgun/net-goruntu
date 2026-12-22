package com.olgunteknoloji.netgoruntu;
import java.util.*;

public final class FrameRankingTest {
    static final int W=96,H=32;
    static void require(boolean b,String s){if(!b)throw new AssertionError(s);}
    static byte[] strokes(){
        byte[] a=new byte[W*H];Arrays.fill(a,(byte)190);
        for(int y=5;y<H-5;y++)for(int x=6;x<W-6;x++)
            if(x%12<3||(y==10||y==20)&&x%12<9)a[y*W+x]=45;
        return a;
    }
    static byte[] blur(byte[] a){
        byte[] b=a.clone();
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int sum=0;for(int j=-4;j<=4;j++)sum+=a[y*W+Math.max(0,Math.min(W-1,x+j))]&255;
            b[y*W+x]=(byte)(sum/9);
        }return b;
    }
    static FrameRanking.Quality q(byte[] a){return FrameRanking.measure(a,W,H,0,0,W,H);}
    public static void main(String[] args){
        byte[] sharp=strokes(),blurry=blur(sharp),flat=new byte[W*H],noise=new byte[W*H],saturated=new byte[W*H];
        Arrays.fill(flat,(byte)120);
        Arrays.fill(saturated,(byte)255);
        Random random=new Random(441);random.nextBytes(noise);
        byte[] input=sharp.clone();
        require(q(sharp).score>q(blurry).score,"blur");require(q(sharp).score>q(noise).score,"noise");
        require(q(flat).score==0&&q(saturated).score==0,"flat or entirely clipped");
        require(q(saturated).clipped==100,"clipping");
        require(q(sharp).coherence>q(noise).coherence,"coherence");
        byte[] enclosing=new byte[(W+8)*(H+8)];
        for(int y=0;y<H;y++)System.arraycopy(sharp,y*W,enclosing,(y+4)*(W+8)+4,W);
        FrameRanking.Quality region=FrameRanking.measure(enclosing,W+8,H+8,4,4,W+4,H+4);
        require(region.score==q(sharp).score,"selected ROI independent from outside");
        Arrays.fill(enclosing,0,4*(W+8),(byte)255);
        require(FrameRanking.measure(enclosing,W+8,H+8,4,4,W+4,H+4).score==region.score,"outside changed");
        require(FrameRanking.measure(sharp,W,H,0,0,2,2)==null,"tiny ROI");
        byte[] packed=new byte[TemporalFusion.size(W,H)];System.arraycopy(sharp,0,packed,0,sharp.length);
        Arrays.fill(packed,W*H,packed.length,(byte)128);
        require(q(packed)!=null&&q(packed).score==q(sharp).score&&q(packed).fingerprint==q(sharp).fingerprint,"decoded I420 must score only luma");
        FrameRanking actual=new FrameRanking(0);actual.offer(0,packed,W,H,0,0,W,H);
        require(actual.top().size()==1,"actual decoded frame must reach candidate list");
        require(q(Arrays.copyOf(packed,packed.length-1))==null,"invalid frame payload");
        FrameRanking rank=new FrameRanking(20);
        rank.offer(0,blurry,W,H,0,0,W,H);
        rank.offer(10,sharp,W,H,0,0,W,H);
        rank.offer(21,sharp,W,H,0,0,W,H);
        rank.offer(22,noise,W,H,0,0,W,H);
        List<FrameRanking.Candidate> result=rank.top();
        require(result.size()==2&&result.get(0).frame==21&&result.get(1).frame==0,"duplicate and adjacent suppression");
        for(int i=0;i<300;i++){
            random.nextBytes(noise);rank.offer(30+i*3,noise,W,H,0,0,W,H);
        }
        require(rank.pool.size()<=FrameRanking.POOL&&rank.top().size()<=FrameRanking.LIMIT,"bounded memory/list");
        require(Arrays.equals(input,sharp),"source must not change");
        System.out.printf(Locale.ROOT,"PASS source ranking: coherent detail %.2f, blur %.2f, random noise %.2f; crop isolation, duplicate suppression and bounded candidate storage.%n",q(sharp).score,q(blurry).score,q(noise).score);
    }
}

