package com.olgunteknoloji.netgoruntu;

/** Native-luma quality cues and a conservative rectangular text-region proposer.
 * This does not identify a vehicle, plate or character. */
final class SourceAnalysis {
    static final class Quality {
        final double edge,noise,clipped;
        Quality(double e,double n,double c){edge=e;noise=n;clipped=c;}
        double score(){return edge/(1+noise*noise*.08);}
    }
    static Quality measure(byte[] y,int w,int h,int l,int t,int r,int b){
        l=Math.max(1,l);t=Math.max(1,t);r=Math.min(w-1,r);b=Math.min(h-1,b);
        int step=Math.max(1,(int)Math.ceil(Math.sqrt(Math.max(1,(long)(r-l)*(b-t))/100000.0)));
        double edge=0,noise=0;long n=0,nf=0,clipped=0;
        for(int j=t;j<b;j+=step)for(int i=l;i<r;i+=step){
            int k=j*w+i,v=y[k]&255;
            double gx=((y[k+1]&255)-(y[k-1]&255))*.5,gy=((y[k+w]&255)-(y[k-w]&255))*.5;
            double g=Math.hypot(gx,gy);edge+=Math.min(g,90)*Math.min(g,90);
            if(g<9){noise+=Math.min(32,Math.abs(4*v-(y[k-1]&255)-(y[k+1]&255)-(y[k-w]&255)-(y[k+w]&255))*.25);nf++;}
            if(v<=5||v>=250)clipped++;n++;
        }
        return new Quality(n==0?0:edge/n,nf==0?0:noise/nf,n==0?0:100.0*clipped/n);
    }
    static final class Candidate {
        final int l,t,r,b; final double score;
        Candidate(int l,int t,int r,int b,double score){this.l=l;this.t=t;this.r=r;this.b=b;this.score=score;}
    }
    static long sum(long[] s,int stride,int l,int t,int r,int b){return s[b*stride+r]-s[b*stride+l]-s[t*stride+r]+s[t*stride+l];}
    static double avg(long[] s,int stride,int l,int t,int r,int b){return sum(s,stride,l,t,r,b)/(double)Math.max(1,(r-l)*(b-t));}
    /** Bright rectangular text region heuristic. Uses source only, not OCR.
     * Search is intentionally bounded and may miss a plate or propose an unrelated sign. */
    static Candidate propose(byte[] a,int w,int h){return propose(a,w,h,true);}
    static Candidate propose(byte[] a,int w,int h,boolean penalizeOverlay){
        if(w<24||h<12||w*h>900_000)return null;
        int z=w+1;long[] y=new long[z*(h+1)],e=new long[y.length],v=new long[y.length],q=new long[y.length];
        for(int j=0;j<h;j++){long sy=0,se=0,sv=0,sq=0;for(int i=0;i<w;i++){
            int k=j*w+i,p=a[k]&255,ex=i>0?Math.abs(p-(a[k-1]&255)):0,ey=j>0?Math.abs(p-(a[k-w]&255)):0;
            sy+=p;se+=ex;sv+=ey;sq+=(long)p*p;
            int at=(j+1)*z+i+1;y[at]=y[at-z]+sy;e[at]=e[at-z]+se;v[at]=v[at-z]+sv;q[at]=q[at-z]+sq;
        }}
        Candidate best=null;
        boolean smallSelection=!penalizeOverlay&&Math.max(w,h)<=240;
        for(int hh=smallSelection?4:7;hh<=Math.min(h/3,100);hh=Math.max(hh+1,(int)Math.round(hh*1.38))){
            int pad=Math.max(2,hh/4),step=smallSelection&&hh<=9?1:Math.max(2,hh/4);
            for(double ratio:new double[]{2.2,3.0,4.0,5.0}){
                int ww=(int)Math.round(hh*ratio);if(ww>w*.65)continue;
                for(int top=pad;top+hh+pad<=h;top+=step)for(int left=pad;left+ww+pad<=w;left+=step){
                    int right=left+ww,bottom=top+hh,area=ww*hh;
                    double mean=avg(y,z,left,top,right,bottom);
                    if(mean<(smallSelection?55:112))continue;
                    double outer=(sum(y,z,left-pad,top-pad,right+pad,bottom+pad)-sum(y,z,left,top,right,bottom))/(double)((ww+2*pad)*(hh+2*pad)-area);
                    double outside=mean-outer;
                    if(outside<(smallSelection?12:9))continue;
                    int margin=Math.max(1,hh/6);
                    double gx=avg(e,z,left+margin,top+margin,right-margin,bottom-margin),gy=avg(v,z,left+margin,top+margin,right-margin,bottom-margin);
                    double variance=avg(q,z,left,top,right,bottom)-mean*mean;
                    if(gx<3||variance<(smallSelection?45:100)||(gx<gy*.60&&outside<35))continue;
                    // Reject strong uniform bars and reward text-like interior over surrounding texture.
                    double uniform=Math.sqrt(variance);
                    double[] sides={
                        avg(y,z,left,top,left+margin,bottom)-avg(y,z,left-pad,top,left,bottom),
                        avg(y,z,right-margin,top,right,bottom)-avg(y,z,right,top,right+pad,bottom),
                        avg(y,z,left,top,right,top+margin)-avg(y,z,left,top-pad,right,top),
                        avg(y,z,left,bottom-margin,right,bottom)-avg(y,z,left,bottom,right,bottom+pad)
                    };
                    int borders=0;double boundary=0,minSide=100;
                    for(double side:sides){if(side>7)borders++;boundary+=Math.max(-30,Math.min(60,side));minSide=Math.min(minSide,side);}
                    if(borders<3)continue;
                    double score=(Math.min(100,outside)*.9+Math.min(30,gx)*.55+Math.min(45,uniform)*.32)
                            *Math.max(.72,Math.min(1.05,gx/(gy+3)+.24))+boundary*.24+Math.max(-20,Math.min(55,minSide))*.38+Math.log1p(area)*.8;
                    if(score<21)continue;
                    // Camera overlay text tends to be near an image edge. Penalize,
                    // never erase it from the evidence. User-selected search area bypasses this cue.
                    double edgeDistance=Math.min(Math.min(left,w-right)/(double)w,Math.min(top,h-bottom)/(double)h);
                    if(penalizeOverlay&&edgeDistance<.07)score*=.30+edgeDistance/.07*.70;
                    if(best==null||score>best.score)best=new Candidate(left,top,right,bottom,score);
                }
            }
        }
        return best;
    }
}

