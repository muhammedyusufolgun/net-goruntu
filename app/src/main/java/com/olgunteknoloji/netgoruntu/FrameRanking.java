package com.olgunteknoloji.netgoruntu;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Source-only, heuristic quality ordering. The score is not a recognition
 * probability; it cannot establish that any character is readable. */
final class FrameRanking {
    static final String METHOD="native-luma-coherence-v1";
    static final int LIMIT=5, POOL=32, SPACING=3;
    static final class Quality {
        final double score,contrast,noise,clipped,coherence;
        final int samples;
        final long fingerprint;
        Quality(double score,double contrast,double noise,double clipped,double coherence,int samples,long fingerprint){
            this.score=score;this.contrast=contrast;this.noise=noise;this.clipped=clipped;this.coherence=coherence;this.samples=samples;this.fingerprint=fingerprint;
        }
    }
    static int pixel(byte[] a,int k){return a[k]&255;}
    static double support(int a,int b,int c){
        if(a==0)return 0;
        double same=0;
        if(a*b>0)same+=Math.min(1,Math.abs(b)/(double)Math.abs(a));
        if(a*c>0)same+=Math.min(1,Math.abs(c)/(double)Math.abs(a));
        return same*.5;
    }
    static int quantile(int[] histogram,int count,double fraction){
        int goal=Math.max(1,(int)Math.ceil(count*fraction)),sum=0;
        for(int i=0;i<256;i++){sum+=histogram[i];if(sum>=goal)return i;}return 255;
    }
    static Quality measure(byte[] a,int w,int h,int l,int t,int r,int b){
        if(w<1||h<1||(a.length!=(long)w*h&&a.length!=(long)w*h+2L*((w+1)/2)*((h+1)/2))||l<0||t<0||r>w||b>h||r-l<3||b-t<3)return null;
        int step=Math.max(1,(int)Math.ceil(Math.sqrt((r-l)*(double)(b-t)/100000.0)));
        int[] hist=new int[256];int count=0,clipped=0;
        double energy=0,supported=0,noise=0;
        long hash=0xcbf29ce484222325L;
        // Fingerprint of sampled source pixels: duplicate samples are not new evidence.
        for(int j=t;j<b;j+=step)for(int i=l;i<r;i+=step){
            int v=pixel(a,j*w+i);hist[v]++;count++;if(v<=5||v>=250)clipped++;
            hash=(hash^v)*0x100000001b3L;
        }
        int n=0;
        for(int j=t+1;j<b-1;j+=step)for(int i=l+1;i<r-1;i+=step){
            int k=j*w+i,v=pixel(a,k);
            int x=pixel(a,k+1)-pixel(a,k-1),y=pixel(a,k+w)-pixel(a,k-w);
            double sx=support(x,pixel(a,k-w+1)-pixel(a,k-w-1),pixel(a,k+w+1)-pixel(a,k+w-1));
            double sy=support(y,pixel(a,k+w-1)-pixel(a,k-w-1),pixel(a,k+w+1)-pixel(a,k-w+1));
            double ax=Math.min(90,Math.abs(x)*.5),ay=Math.min(90,Math.abs(y)*.5);
            // Parallel gradients reinforce a real edge; isolated gradients are discounted.
            energy+=ax*ax+ay*ay;
            supported+=ax*ax*sx+ay*ay*sy;
            double residual=Math.abs(4*v-pixel(a,k-1)-pixel(a,k+1)-pixel(a,k-w)-pixel(a,k+w))*.25;
            noise+=Math.min(64,residual)*(1-Math.max(sx,sy));n++;
        }
        if(n==0)return null;
        double span=quantile(hist,count,.90)-quantile(hist,count,.10);
        double clip=clipped/(double)count,coherence=energy==0?0:supported/energy;
        double detail=Math.sqrt(supported/n),roughness=noise/n;
        // Bound the scale and do not reward noise or pure clipping. White/black
        // plate strokes can be real, so clipping is a soft, not absolute penalty.
        double score=100*(detail/(detail+15))*(.35+.65*span/(span+35))
                *(.35+.65*coherence)/(1+roughness/6)*(1-.45*clip);
        return new Quality(Math.max(0,Math.min(100,score)),span,roughness,clip*100,coherence*100,count,hash);
    }
    static final class Candidate {
        final int frame,l,t,r,b;
        final Quality q;
        Candidate(int frame,int l,int t,int r,int b,Quality q){this.frame=frame;this.l=l;this.t=t;this.r=r;this.b=b;this.q=q;}
    }
    final int anchor;
    final Comparator<Candidate> order;
    final ArrayList<Candidate> pool=new ArrayList<>();
    FrameRanking(int anchor){
        this.anchor=anchor;
        order=Comparator.<Candidate>comparingDouble(c->-c.q.score)
                .thenComparingLong(c->Math.abs((long)c.frame-anchor)).thenComparingInt(c->c.frame);
    }
    void offer(int frame,byte[] a,int w,int h,int l,int t,int r,int b){
        Quality q=measure(a,w,h,l,t,r,b);
        if(q==null)return;
        Candidate c=new Candidate(frame,l,t,r,b,q);
        // Keep only bounded metadata, never decoded pixels. Suppress sampled
        // duplicates and consecutive frames so the list contains alternatives.
        for(Candidate old:pool)if(conflicts(old,c)&&order.compare(old,c)<=0)return;
        pool.removeIf(old->conflicts(old,c));pool.add(c);pool.sort(order);
        if(pool.size()>POOL)pool.remove(pool.size()-1);
    }
    private boolean conflicts(Candidate a,Candidate b){
        return Math.abs((long)a.frame-b.frame)<SPACING||
            (a.q.fingerprint==b.q.fingerprint&&a.r-a.l==b.r-b.l&&a.b-a.t==b.b-b.t);
    }
    List<Candidate> top(){return new ArrayList<>(pool.subList(0,Math.min(LIMIT,pool.size())));}
}

