package com.olgunteknoloji.netgoruntu;

import java.util.*;

/** Source-only rectangle proposals at native scale. No OCR, generated pixels,
 * or claim that a proposed rectangle is a plate. The operator confirms identity. */
final class PlateSearch {
    static final String MODEL="native_overlapping_text_region_v2";
    static final int TILE=224, STRIDE=152, MAX_TILES=240, LIMIT=6;
    interface Tick {void update(double f)throws Exception;}
    static final class Hit {
        final int l,t,r,b;final double score;
        Hit(int l,int t,int r,int b,double s){this.l=l;this.t=t;this.r=r;this.b=b;score=s;}
        int width(){return r-l;}int height(){return b-t;}
    }
    static List<Integer> origins(int a,int b){
        List<Integer> out=new ArrayList<>();
        int end=Math.max(a,b-TILE);
        for(int x=a;;x+=STRIDE){out.add(Math.min(x,end));if(x>=end)break;}
        return out;
    }
    static double overlap(Hit a,Hit b){
        int i=Math.max(0,Math.min(a.r,b.r)-Math.max(a.l,b.l))*Math.max(0,Math.min(a.b,b.b)-Math.max(a.t,b.t));
        return i/(double)Math.max(1,Math.min(a.width()*a.height(),b.width()*b.height()));
    }
    static void offer(List<Hit> hits,Hit hit){
        for(Hit h:hits)if(overlap(h,hit)>.55&&h.score>=hit.score)return;
        hits.removeIf(h->overlap(h,hit)>.55);
        hits.add(hit);hits.sort(Comparator.comparingDouble((Hit h)->-h.score).thenComparingInt(h->h.t).thenComparingInt(h->h.l));
        if(hits.size()>LIMIT)hits.remove(hits.size()-1);
    }
    static Hit padded(SourceAnalysis.Candidate c,int x,int y,int sw,int sh,int aw,int ah,int w,int h){
        int left=x+(int)Math.floor(c.l*aw/(double)sw),top=y+(int)Math.floor(c.t*ah/(double)sh);
        int right=x+(int)Math.ceil(c.r*aw/(double)sw),bottom=y+(int)Math.ceil(c.b*ah/(double)sh);
        int pad=Math.max(2,Math.min(6,(bottom-top)/5));
        int l=Math.max(0,left-pad)&~1,t=Math.max(0,top-pad)&~1;
        int r=Math.min(w,(right+pad+1)&~1)&~1,b=Math.min(h,(bottom+pad+1)&~1)&~1;
        if(r-l<8||b-t<8)return null;
        return new Hit(l,t,r,b,c.score);
    }
    static List<Hit> find(byte[] y,int w,int h,int l,int t,int r,int b,boolean selected,Tick tick)throws Exception{
        if(w<24||h<12||(long)w*h>y.length||l<0||t<0||r>w||b>h||r-l<24||b-t<12)return Collections.emptyList();
        int aw=r-l,ah=b-t;List<Hit> hits=new ArrayList<>();
        // Coarse pass covers larger candidates and zones outside the bounded native scan.
        double factor=Math.min(1,760.0/Math.max(aw,ah));int sw=Math.max(1,(int)Math.round(aw*factor)),sh=Math.max(1,(int)Math.round(ah*factor));
        byte[] scaled=new byte[sw*sh];
        for(int j=0;j<sh;j++)for(int i=0;i<sw;i++)scaled[j*sw+i]=y[(t+Math.min(ah-1,(int)((j+.5)*ah/sh)))*w+l+Math.min(aw-1,(int)((i+.5)*aw/sw))];
        SourceAnalysis.Candidate first=SourceAnalysis.propose(scaled,sw,sh,!selected);
        if(first!=null){Hit q=padded(first,l,t,sw,sh,aw,ah,w,h);if(q!=null)offer(hits,q);}
        List<Integer> xs=origins(l,r),ys=origins(t,b);int count=xs.size()*ys.size(),take=Math.min(MAX_TILES,count);
        for(int n=0;n<take;n++){
            tick.update(.05+.95*n/Math.max(1,take));
            int k=take==count?n:(int)((long)n*count/take);
            int x=xs.get(k%xs.size()),yy=ys.get(k/xs.size()),tw=Math.min(TILE,r-x),th=Math.min(TILE,b-yy);
            if(tw<24||th<12)continue;
            byte[] nativeTile=new byte[tw*th];for(int j=0;j<th;j++)System.arraycopy(y,(yy+j)*w+x,nativeTile,j*tw,tw);
            SourceAnalysis.Candidate c=SourceAnalysis.propose(nativeTile,tw,th,false);
            if(c!=null){
                Hit q=padded(c,x,yy,tw,th,tw,th,w,h);
                if(q!=null){
                    // Global edge penalty discourages timestamp/overlay boxes at source edge.
                    double edge=Math.min(Math.min(q.l,w-q.r)/(double)w,Math.min(q.t,h-q.b)/(double)h);
                    if(!selected&&edge<.025)q=new Hit(q.l,q.t,q.r,q.b,q.score*.65);
                    offer(hits,q);
                }
            }
        }
        tick.update(1);return hits;
    }
    /** Fit four source boundaries, only when enough sampled positions agree.
     * Coordinates remain a proposal, never an automatic transformation. */
    static double[] edgeLine(byte[] a,int w,int h,boolean vertical,boolean far){
        int length=vertical?h:w,depth=vertical?w:h;
        int start=Math.max(1,length/5),end=Math.min(length-1,length-length/5);
        int low=far?Math.max(1,depth*3/5):1,high=far?depth-1:Math.min(depth-1,Math.max(2,depth*2/5));
        double sx=0,sy=0,sxx=0,sxy=0;int n=0;List<int[]> samples=new ArrayList<>();
        for(int i=start;i<end;i++){
            int pos=-1,best=17;
            for(int j=low;j<high;j++){
                int before=vertical?(a[i*w+j-1]&255):(a[(j-1)*w+i]&255);
                int after=vertical?(a[i*w+j+1]&255):(a[(j+1)*w+i]&255);
                int gradient=(after-before)*(far?-1:1);
                if(gradient>best){best=gradient;pos=j;}
            }
            if(pos>=0){samples.add(new int[]{i,pos});n++;sx+=i;sy+=pos;sxx+=(double)i*i;sxy+=(double)i*pos;}
        }
        if(n<Math.max(5,(end-start)*.70))return null;
        double denom=n*sxx-sx*sx;if(denom<=0)return null;
        double slope=(n*sxy-sx*sy)/denom,offset=(sy-slope*sx)/n;
        if(Math.abs(slope)>.65)return null;
        double tolerance=Math.max(1.5,depth*.055);int aligned=0;
        for(int[] p:samples)if(Math.abs(p[1]-slope*p[0]-offset)<=tolerance)aligned++;
        return aligned>=n*.85?new double[]{slope,offset}:null;
    }
    static float[] cornerProposal(byte[] a,int w,int h){
        if(w<20||h<12||a.length<(long)w*h||w*h>120_000)return null;
        double[] top=edgeLine(a,w,h,false,false),bottom=edgeLine(a,w,h,false,true),left=edgeLine(a,w,h,true,false),right=edgeLine(a,w,h,true,true);
        if(top==null||bottom==null||left==null||right==null)return null;
        float[] pts=new float[8];double[][] ys={top,top,bottom,bottom},xs={left,right,right,left};
        for(int i=0;i<4;i++){double den=1-xs[i][0]*ys[i][0];if(Math.abs(den)<.2)return null;
            double x=(xs[i][0]*ys[i][1]+xs[i][1])/den,y=ys[i][0]*x+ys[i][1];
            pts[2*i]=(float)(x/w);pts[2*i+1]=(float)(y/h);
        }
        return Perspective.valid(pts)?pts:null;
    }
    static String limit(int height,double detail){
        if(height<12)return "Çok az kaynak pikseli; karakter doğrulanamayabilir.";
        if(height<24||detail<15)return "Sınırlı kaynak ayrıntısı; karakterleri tek tek doğrulayın.";
        return "Kaynak ayrıntısı ölçüldü; bu puan plaka okuma doğrulaması değildir.";
    }
}
