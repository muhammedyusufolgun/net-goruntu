package com.olgunteknoloji.netgoruntu;

import java.util.List;
import java.util.Arrays;

/**
 * Deterministic, non-generative, motion-compensated temporal reconstruction.
 * Only luma is fused; chroma and all pixels outside the ROI are from the center frame.
 * A contributor is used only when its textured neighborhood matches the center,
 * the reverse match is consistent, and its individual samples pass a residual gate.
 */
final class TemporalFusion {
    static final int FLAG=1<<20, WINDOW9=1<<22, WINDOW15=1<<23, ADAPTIVE=1<<26, RADIUS=2, MAX_RADIUS=7, MAX_PIXELS=12_000_000;
    static final String MODEL="motion_compensated_luma_adaptive_window_v3";
    static int radius(int flags){return (flags&(WINDOW15|ADAPTIVE))!=0?7:(flags&WINDOW9)!=0?4:RADIUS;}
    static int window(int flags){return radius(flags)*2+1;}
    static int cycle(int flags){int base=flags&~(WINDOW9|WINDOW15|ADAPTIVE);return (flags&ADAPTIVE)!=0?base:(flags&WINDOW15)!=0?base|ADAPTIVE:(flags&WINDOW9)!=0?base|WINDOW15:base|WINDOW9;}
    interface Check {void check() throws Exception;}
    static int size(int w,int h){
        long n=(long)w*h;
        if(w<=0||h<=0||n>MAX_PIXELS)throw new IllegalArgumentException("Çok kare: görüntü boyutu mobil güvenlik sınırını aşıyor.");
        return (int)(n+2L*((w+1)/2)*((h+1)/2));
    }
    static final class Area {
        final int l,t,r,b;
        Area(int l,int t,int r,int b){this.l=l;this.t=t;this.r=r;this.b=b;}
        static Area full(int w,int h){return new Area(0,0,w,h);}
    }
    static final class Result {
        final byte[] pixels;final int[] accepted;final int totalTiles;final long changed;final int srTiles,srX,srY,scale;final Restoration.Stats restoration;
        Result(byte[] pixels,int[] accepted,int tiles,long changed){this(pixels,accepted,tiles,changed,0,0,0,1);}
        Result(byte[] pixels,int[] accepted,int tiles,long changed,int srTiles,int srX,int srY,int scale){this(pixels,accepted,tiles,changed,srTiles,srX,srY,scale,null);}
        Result(byte[] pixels,int[] accepted,int tiles,long changed,int srTiles,int srX,int srY,int scale,Restoration.Stats restoration){this.pixels=pixels;this.accepted=accepted;totalTiles=tiles;this.changed=changed;this.srTiles=srTiles;this.srX=srX;this.srY=srY;this.scale=scale;this.restoration=restoration;}
        int used(int center){int n=1;for(int i=0;i<accepted.length;i++)if(i!=center&&accepted[i]>0)n++;return n;}
        String summary(int center){return used(center)+"/"+accepted.length+" kaynak kare • "+changed+" luma örneği"+(scale==2?" • 2×: "+srTiles+" alt piksel bölgesi (↔ "+srX+", ↕ "+srY+")"+(srTiles==0?" • yalnız büyütme":""):"")+(restoration==null?"":" • "+restoration.summary());}
    }
    static final class Match {double x,y,cost,weight;Match(double x,double y,double c,double wt){this.x=x;this.y=y;cost=c;weight=wt;}}
    static int u(byte[] a,int i){return a[i]&255;}
    static double sample(byte[] a,int w,int h,double x,double y){
        int ix=(int)x,iy=(int)y;
        if(ix<0||iy<0||ix>=w||iy>=h||x<0||y<0||x>w-1||y>h-1)return Double.NaN;
        int x2=Math.min(w-1,ix+1),y2=Math.min(h-1,iy+1);
        double fx=x-ix,fy=y-iy;
        return (1-fy)*((1-fx)*u(a,iy*w+ix)+fx*u(a,iy*w+x2))+fy*((1-fx)*u(a,y2*w+ix)+fx*u(a,y2*w+x2));
    }
    // Sample a textured patch, not just a character stroke. Integer candidates use direct reads.
    static double score(byte[] ref,byte[] src,int w,int h,int l,int t,int r,int b,int stride,double dx,double dy){
        if(l+dx<0||t+dy<0||r-1+dx>w-1||b-1+dy>h-1)return Double.POSITIVE_INFINITY;
        int n=0;double sum=0;
        int ix=(int)dx,iy=(int)dy;boolean integral=ix==dx&&iy==dy;
        for(int y=t;y<b;y+=stride)for(int x=l;x<r;x+=stride){
            double val=integral?u(src,(y+iy)*w+x+ix):sample(src,w,h,x+dx,y+dy);
            sum+=Math.min(64,Math.abs(u(ref,y*w+x)-val));n++;
        }
        return n==0?Double.POSITIVE_INFINITY:sum/n;
    }
    static boolean texture(byte[] a,int w,int l,int t,int r,int b,int s){
        double sum=0,sq=0;int n=0;
        for(int y=t;y<b;y+=s)for(int x=l;x<r;x+=s){int v=u(a,y*w+x);sum+=v;sq+=(double)v*v;n++;}
        return n>=9&&sq/n-(sum/n)*(sum/n)>=45;
    }
    static Match match(byte[] ref,byte[] src,int w,int h,int l,int t,int r,int b,int distance){
        int span=Math.max(r-l,b-t),stride=Math.max(2,span/9);
        if(!texture(ref,w,l,t,r,b,stride))return null;
        int radius=Math.min(112,Math.max(16,(int)(w*.085))*Math.max(1,distance));
        int step=radius>60?12:radius>32?8:4;
        double best=Double.POSITIVE_INFINITY,bx=0,by=0,second=Double.POSITIVE_INFINITY;
        // Include zero explicitly, then coarse broad search followed by local refinement.
        best=score(ref,src,w,h,l,t,r,b,stride,0,0);
        // Keep a few well separated alternatives for the ambiguity test.
        double[] cs=new double[1000],xs=new double[1000],ys=new double[1000];int nc=0;
        cs[nc]=best;xs[nc]=0;ys[nc++]=0;
        int bound=(radius/step)*step;
        for(int dy=-bound;dy<=bound;dy+=step)for(int dx=-bound;dx<=bound;dx+=step){
            if(dx==0&&dy==0)continue;
            double c=score(ref,src,w,h,l,t,r,b,stride,dx,dy);
            if(nc<cs.length){cs[nc]=c;xs[nc]=dx;ys[nc++]=dy;}
            if(c<best){best=c;bx=dx;by=dy;}
        }
        if(!Double.isFinite(best))return null;
        // Local integer-to-half-pixel refinement.
        for(double inc=step/2.0;inc>=.5;inc/=2){
            double ox=bx,oy=by;double unit=inc>=1?Math.max(1,Math.round(inc)):0.5;
            for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++){
                double x=ox+i*unit,y=oy+j*unit;
                if(Math.abs(x)>radius||Math.abs(y)>radius)continue;
                double c=score(ref,src,w,h,l,t,r,b,stride,x,y);
                if(c<best){best=c;bx=x;by=y;}
            }
            if(unit==.5)break;
        }
        if(best>17)return null;
        for(int i=0;i<nc;i++)if(Math.hypot(xs[i]-bx,ys[i]-by)>Math.max(3,step*1.5)&&cs[i]<second)second=cs[i];
        if(!(second>best+Math.max(1.15,best*.16)))return null;
        // Reverse consistency: starting at the matched patch, the original center must be
        // a plausible, locally preferred correspondence. Reject occlusions / scene cuts.
        int sx=(int)Math.round(bx),sy=(int)Math.round(by),sl=l+sx,st=t+sy,sr=r+sx,sb=b+sy;
        if(sl<0||st<0||sr>w||sb>h)return null;
        double rx=-sx,ry=-sy,rev=score(src,ref,w,h,sl,st,sr,sb,stride,rx,ry);
        double revBest=rev,revX=rx,revY=ry;
        for(int j=-3;j<=3;j++)for(int i=-3;i<=3;i++){
            double c=score(src,ref,w,h,sl,st,sr,sb,stride,rx+i,ry+j);
            if(c<revBest){revBest=c;revX=rx+i;revY=ry+j;}
        }
        if(rev>19||Math.hypot(revX+bx,revY+by)>2.3)return null;
        double quality=Math.max(.15,1-best/20.0);
        return new Match(bx,by,best,quality/(1+.15*(distance-1)));
    }
    // Reject byte-identical decoded frames as independent temporal evidence.
    static boolean[] unique(List<byte[]> frames,int center){
        boolean[] keep=new boolean[frames.size()];keep[center]=true;
        for(int d=1;d<frames.size();d++)for(int i:new int[]{center-d,center+d}){
            if(i<0||i>=frames.size())continue;
            boolean duplicate=false;
            for(int j=0;j<keep.length;j++)if(keep[j]&&Arrays.equals(frames.get(i),frames.get(j))){duplicate=true;break;}
            keep[i]=!duplicate;
        }
        return keep;
    }
    static Match[] matching(List<byte[]> frames,int center,int w,int h,int l,int t,int r,int b,boolean adaptive,boolean phases,boolean[] unique,Check check)throws Exception{
        Match[] matches=new Match[frames.size()];
        int good=0,px=0,py=0;boolean before=false,after=false;
        for(int d=1;d<=MAX_RADIUS;d++){
            for(int i:new int[]{center-d,center+d}){
                if(i<0||i>=frames.size()||!unique[i])continue;
                check.check();
                Match m=match(frames.get(center),frames.get(i),w,h,l,t,r,b,d);
                if(m==null)continue;
                matches[i]=m;
                if(m.cost<=10){good++;before|=i<center;after|=i>center;
                    if(Math.abs(m.x-Math.rint(m.x))>=.23)px++;
                    if(Math.abs(m.y-Math.rint(m.y))>=.23)py++;
                }
            }
            // Start locally; expand to 9 then 15 on insufficient trustworthy samples
            // or missing fractional offsets for reconstruction. Never count repeated frames.
            if(adaptive&&(d==2||d==4)&&good>=3&&
                (center==0||before)&&(center==frames.size()-1||after)&&
                (!phases||Math.max(px,py)>=2))break;
        }
        return matches;
    }
    static Result fuse(List<byte[]> frames,int center,int w,int h,Area roi,Check check)throws Exception{
        return fuse(frames,center,w,h,roi,false,check);
    }
    static Result fuse(List<byte[]> frames,int center,int w,int h,Area roi,boolean adaptive,Check check)throws Exception{
        int n=size(w,h);
        if(center<0||center>=frames.size()||frames.size()>2*MAX_RADIUS+1)throw new IllegalArgumentException("Geçersiz kare penceresi");
        for(byte[] f:frames)if(f.length!=n)throw new IllegalArgumentException("Geçersiz YUV kare boyutu");
        byte[] original=frames.get(center),out=original.clone();
        int l=Math.max(0,Math.min(w-1,roi.l)),t=Math.max(0,Math.min(h-1,roi.t));
        int r=Math.max(l+1,Math.min(w,roi.r)),b=Math.max(t+1,Math.min(h,roi.b));
        int[] accepted=new int[frames.size()];int total=0;long changed=0;boolean[] unique=unique(frames,center);
        // Bound search cost for large mobile frames. For small selected ROIs use compact tiles.
        int tile=Math.max(24,(int)Math.ceil(Math.sqrt((long)(r-l)*(b-t)/180.0)));
        for(int top=t;top<b;top+=tile)for(int left=l;left<r;left+=tile){
            check.check();total++;
            int right=Math.min(r,left+tile),bottom=Math.min(b,top+tile);
            int pad=Math.max(8,tile/4);
            int pl=Math.max(0,left-pad),pt=Math.max(0,top-pad),pr=Math.min(w,right+pad),pb=Math.min(h,bottom+pad);
            Match[] matches=matching(frames,center,w,h,pl,pt,pr,pb,adaptive,false,unique,check);boolean any=false;
            for(Match m:matches)if(m!=null){any=true;break;}
            if(!any)continue;
            boolean[] used=new boolean[frames.size()];
            double[] detailValue=new double[frames.size()];int[] detailDirection=new int[frames.size()];
            for(int y=top;y<bottom;y++)for(int x=left;x<right;x++){
                int k=y*w+x,base=u(original,k);
                double sum=base*1.25,weight=1.25;
                // Anchor to the center sample and reject dissimilar aligned pixels.
                int gx=x>0&&x<w-1?Math.abs(u(original,k-1)-u(original,k+1)):0;
                int gy=y>0&&y<h-1?Math.abs(u(original,k-w)-u(original,k+w)):0;
                double gate=12+Math.min(12,(gx+gy)*.10);
                Arrays.fill(detailDirection,0);
                for(int i=0;i<matches.length;i++){
                    Match m=matches[i];if(m==null)continue;
                    byte[] source=frames.get(i);double sx=x+m.x,sy=y+m.y;
                    double v=sample(source,w,h,sx,sy),d=Math.abs(v-base);
                    if(!Double.isFinite(v))continue;
                    if(d<gate){
                        double z=1-d/gate,wt=m.weight*z*z;
                        if(wt>=.035){sum+=wt*v;weight+=wt;used[i]=true;}
                    }
                    // If several independently aligned source frames contain the same sharper
                    // sample, check whether a small directional blur reproduces the center.
                    // This permits recovery of actual stroke detail that a strict residual
                    // gate would otherwise discard, without inventing absent characters.
                    if(d>=7&&d<=80&&m.cost<12&&sx>=2&&sx<=w-3&&sy>=2&&sy<=h-3){
                        double ph=(3*v+2*(sample(source,w,h,sx-1,sy)+sample(source,w,h,sx+1,sy))+sample(source,w,h,sx-2,sy)+sample(source,w,h,sx+2,sy))/9;
                        double pv=(3*v+2*(sample(source,w,h,sx,sy-1)+sample(source,w,h,sx,sy+1))+sample(source,w,h,sx,sy-2)+sample(source,w,h,sx,sy+2))/9;
                        double eh=Math.abs(ph-base),ev=Math.abs(pv-base);
                        if(Math.min(eh,ev)<=Math.min(10,d*.55)){
                            detailDirection[i]=eh<=ev?1:2;detailValue[i]=v;
                        }
                    }
                }
                // Feather tile boundaries against the center, avoiding hard seams.
                double feather=Math.min(1.0,(Math.min(Math.min(x-left+1,right-x),Math.min(y-top+1,bottom-y)))/4.0);
                double fused=sum/weight;
                int bestCount=0;double bestValue=fused;
                for(int i=0;i<matches.length;i++)if(detailDirection[i]!=0){
                    int count=0;double values=0;boolean before=false,after=false;
                    for(int j=0;j<matches.length;j++)if(detailDirection[j]==detailDirection[i]&&Math.abs(detailValue[j]-detailValue[i])<=9){
                        count++;values+=detailValue[j];before|=j<center;after|=j>center;
                    }
                    // Two independent samples, preferably straddling the center in an
                    // interior window. Do not accept single-frame high-frequency guesses.
                    boolean bothSides=center>0&&center<frames.size()-1;
                    if(count>=2&&(!bothSides||before&&after)&&count>bestCount){bestCount=count;bestValue=values/count;}
                }
                if(bestCount>=2){
                    fused=.30*fused+.70*bestValue;
                    for(int i=0;i<matches.length;i++)if(detailDirection[i]!=0&&Math.abs(detailValue[i]-bestValue)<=9)used[i]=true;
                }
                int value=(int)Math.round(base+(fused-base)*feather);
                out[k]=(byte)value;if(value!=base)changed++;
            }
            for(int i=0;i<used.length;i++)if(used[i])accepted[i]++;
        }
        return new Result(out,accepted,total,changed);
    }
}
