package com.olgunteknoloji.netgoruntu;

import java.util.Arrays;
import java.util.List;

/**
 * Non-generative 2x multi-observation luminance reconstruction.
 * Every accepted observation is an actual source pixel with a known local
 * translation. A 2x2 pixel-footprint model and a small separable optical
 * blur are used for forward prediction and residual backprojection.
 * The estimate is bounded by local source luminance and weakly regularized.
 * With insufficient fractional phase diversity, bilinear fused samples are
 * retained. Chroma is only resampled from the center. No recognition model.
 */
final class SuperResolution {
    static final int FLAG=1<<21, LOCAL=1<<30, MAX_SOURCE_PIXELS=500_000;
    static final int LOCAL_PADDING=80,LOCAL_MAX_ROI=120_000;
    static final String MODEL="bounded_multiframe_backprojection_2x_v1";
    static boolean supported(int w,int h){return w>=16&&h>=16&&w%2==0&&h%2==0&&(long)w*h<=MAX_SOURCE_PIXELS;}
    /** Even I420 crop retaining a bounded native-pixel context for registration.
     * Local reconstruction uses a fixed preview region or a verified tracked region. */
    static TemporalFusion.Area localPatch(int w,int h,TemporalFusion.Area roi){
        if(roi==null||w<16||h<16||(roi.l|roi.t|roi.r|roi.b)%2!=0||roi.l<0||roi.t<0||roi.r>w||roi.b>h)return null;
        int rw=roi.r-roi.l,rh=roi.b-roi.t;
        if(rw<4||rh<4||(long)rw*rh>LOCAL_MAX_ROI)return null;
        for(int pad=LOCAL_PADDING;pad>=8;pad-=8){
            int l=Math.max(0,roi.l-pad),t=Math.max(0,roi.t-pad),r=Math.min(w&~1,roi.r+pad),b=Math.min(h&~1,roi.b+pad);
            if(supported(r-l,b-t))return new TemporalFusion.Area(l,t,r,b);
        }
        return null;
    }
    static int clamp(int v,int lo,int hi){return Math.max(lo,Math.min(hi,v));}
    static float clamp(float v,float lo,float hi){return Math.max(lo,Math.min(hi,v));}
    static float get(byte[] src,int off,int w,int h,double x,double y){
        x=Math.max(0,Math.min(w-1,x));y=Math.max(0,Math.min(h-1,y));
        int j=(int)x,i=(int)y,j1=Math.min(w-1,j+1),i1=Math.min(h-1,i+1);
        double fx=x-j,fy=y-i;
        return (float)((1-fy)*((1-fx)*(src[off+i*w+j]&255)+fx*(src[off+i*w+j1]&255))
                +fy*((1-fx)*(src[off+i1*w+j]&255)+fx*(src[off+i1*w+j1]&255)));
    }
    static void plane(byte[] source,int off,int sw,int sh,byte[] out,int dst,int dw,int dh){
        for(int y=0;y<dh;y++)for(int x=0;x<dw;x++)
            out[dst+y*dw+x]=(byte)Math.round(get(source,off,sw,sh,(x+.5)*sw/dw-.5,(y+.5)*sh/dh-.5));
    }
    static byte[] upscale(byte[] source,int w,int h){
        int W=w*2,H=h*2,cw=(w+1)/2,ch=(h+1)/2,sz=cw*ch;
        byte[] out=new byte[TemporalFusion.size(W,H)];
        plane(source,0,w,h,out,0,W,H);
        plane(source,w*h,cw,ch,out,W*H,w,h);
        plane(source,w*h+sz,cw,ch,out,W*H+w*h,w,h);
        return out;
    }
    // Small symmetric optical PSF on the reconstruction grid. The original
    // pixel aperture is accounted for independently by the observation matrix.
    static void blur(float[] src,float[] dest,float[] tmp,int w,int h,int strength){
        blur(src,dest,tmp,w,h,strength,strength);
    }
    static void blur(float[] src,float[] dest,float[] tmp,int w,int h,int strengthX,int strengthY){
        float a=.085f*strengthX/100f,b=.24f*strengthX/100f,c=1-2*a-2*b;
        
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int i=y*w+x;tmp[i]=c*src[i]+b*(src[y*w+Math.max(0,x-1)]+src[y*w+Math.min(w-1,x+1)])+
                    a*(src[y*w+Math.max(0,x-2)]+src[y*w+Math.min(w-1,x+2)]);
        }
        a=.085f*strengthY/100f;b=.24f*strengthY/100f;c=1-2*a-2*b;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int i=y*w+x;dest[i]=c*tmp[i]+b*(tmp[Math.max(0,y-1)*w+x]+tmp[Math.min(h-1,y+1)*w+x])+
                    a*(tmp[Math.max(0,y-2)*w+x]+tmp[Math.min(h-1,y+2)*w+x]);
        }
    }
    static void opticalBlur(float[] src,float[] dest,float[] tmp,int w,int h,int sx,int sy,int diagonal,int strength){
        if(diagonal==0){blur(src,dest,tmp,w,h,sx,sy);return;}
        float a=.085f*strength/100f,b=.24f*strength/100f,c=1-2*a-2*b;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int i=y*w+x;
            dest[i]=c*src[i]+b*(src[clamp(y-diagonal,0,h-1)*w+clamp(x-1,0,w-1)]+src[clamp(y+diagonal,0,h-1)*w+clamp(x+1,0,w-1)])+
                    a*(src[clamp(y-2*diagonal,0,h-1)*w+clamp(x-2,0,w-1)]+src[clamp(y+2*diagonal,0,h-1)*w+clamp(x+2,0,w-1)]);
        }
    }
    static final class Observations {
        final int[] indices;final float[] area,value,weight;int n;
        Observations(int capacity){indices=new int[capacity*9];area=new float[capacity*9];value=new float[capacity];weight=new float[capacity];}
        void add(double x,double y,int w,int h,float v,float confidence){
            int l=(int)Math.floor(x),t=(int)Math.floor(y);
            if(l<0||t<0||l+2>=w||t+2>=h)return;
            int k=n*9; if(n>=value.length)throw new IllegalStateException("Gözlem sınırı");
            for(int j=0;j<3;j++)for(int i=0;i<3;i++){
                double wx=Math.max(0,Math.min(x+2,l+i+1)-Math.max(x,l+i));
                double wy=Math.max(0,Math.min(y+2,t+j+1)-Math.max(y,t+j));
                indices[k]=(t+j)*w+l+i;area[k++]=(float)(wx*wy*.25);
            }
            value[n]=v;weight[n++]=confidence;
        }
        void accumulate(float[] current,float[] grad,float[] coverage,boolean first){
            Arrays.fill(grad,0);
            if(first)Arrays.fill(coverage,0);
            for(int row=0;row<n;row++){
                int k=row*9;float p=0;for(int j=0;j<9;j++)p+=current[indices[k+j]]*area[k+j];
                float residual=clamp(value[row]-p,-30,30)*weight[row];
                for(int j=0;j<9;j++){
                    int i=indices[k+j];float a=area[k+j];grad[i]+=a*residual;
                    if(first)coverage[i]+=a*weight[row];
                }
            }
        }
    }
    static double fraction(double x){return Math.abs(x-Math.rint(x));}
    // Refine with native-pixel samples and quarter-pixel offsets. Match's
    // ambiguity and reverse-consistency checks have already been applied.
    static TemporalFusion.Match refine(byte[] ref,byte[] src,int w,int h,int l,int t,int r,int b,TemporalFusion.Match m){
        double best=TemporalFusion.score(ref,src,w,h,l,t,r,b,1,m.x,m.y),bx=m.x,by=m.y;
        for(int j=-1;j<=1;j++)for(int i=-1;i<=1;i++){
            double dx=m.x+i*.25,dy=m.y+j*.25;
            double c=TemporalFusion.score(ref,src,w,h,l,t,r,b,1,dx,dy);
            if(c<best){best=c;bx=dx;by=dy;}
        }
        return new TemporalFusion.Match(bx,by,best,m.weight);
    }
    static TemporalFusion.Result restore(List<byte[]> frames,int center,int w,int h,TemporalFusion.Area roi,
                      TemporalFusion.Result fused,int strength,int noise,TemporalFusion.Check check)throws Exception{
        return restore(frames,center,w,h,roi,fused,strength,noise,DetailMode.HORIZONTAL|DetailMode.VERTICAL|DetailMode.BLUR7,check);
    }
    static TemporalFusion.Result restore(List<byte[]> frames,int center,int w,int h,TemporalFusion.Area roi,
                      TemporalFusion.Result fused,int strength,int noise,int profiles,TemporalFusion.Check check)throws Exception{
        if(!supported(w,h))throw new IllegalArgumentException("2× örnekleme için kaynak boyutu sınırı");
        int W=2*w,H=2*h;byte[] out=upscale(fused.pixels,w,h);
        if(strength==0||frames.size()<2)return new TemporalFusion.Result(out,fused.accepted,fused.totalTiles,fused.changed,0,0,0,2);
        byte[] ref=frames.get(center);
        int optical=Restoration.enabled(profiles,strength)?0:(int)Math.round(strength*(.65+.0875*(DetailMode.blurSize(profiles)-3)));
        int diagonal=DetailMode.diagonal(profiles),axes=DetailMode.axes(profiles),optX=(axes&DetailMode.HORIZONTAL)!=0?optical:0,optY=(axes&DetailMode.VERTICAL)!=0?optical:0;
        int sxCount=0,syCount=0,restored=0;boolean[] unique=TemporalFusion.unique(frames,center);int[] accepted=fused.accepted.clone();
        int l=clamp(roi.l,0,w-1),t=clamp(roi.t,0,h-1),r=clamp(roi.r,l+1,w),b=clamp(roi.b,t+1,h);
        int tile=Math.max(24,(int)Math.ceil(Math.sqrt((long)(r-l)*(b-t)/144.0)));
        for(int top=t;top<b;top+=tile)for(int left=l;left<r;left+=tile){
            check.check();
            int right=Math.min(r,left+tile),bottom=Math.min(b,top+tile);
            int ml=Math.max(0,left-8),mt=Math.max(0,top-8),mr=Math.min(w,right+8),mb=Math.min(h,bottom+8);
            if(!TemporalFusion.texture(ref,w,ml,mt,mr,mb,Math.max(2,tile/9)))continue;
            TemporalFusion.Match[] matches=TemporalFusion.matching(frames,center,w,h,ml,mt,mr,mb,(profiles&TemporalFusion.ADAPTIVE)!=0,true,unique,check);
            matches[center]=new TemporalFusion.Match(0,0,0,1.25);
            int phaseX=0,phaseY=0,contributors=0;
            for(int i=0;i<frames.size();i++)if(i!=center){
                TemporalFusion.Match m=matches[i];
                if(m==null)continue;
                m=refine(ref,frames.get(i),w,h,ml,mt,mr,mb,m);
                if(!Double.isFinite(m.cost)||m.cost>12){matches[i]=null;continue;}
                matches[i]=m;contributors++;if(fraction(m.x)>=.23)phaseX++;if(fraction(m.y)>=.23)phaseY++;
            }
            // Two accepted neighbors are required. Integer translations alone
            // do not establish any information between the original samples.
            if(contributors<2||Math.max(phaseX,phaseY)<2)continue;
            int pl=Math.max(0,left-4),pt=Math.max(0,top-4),pr=Math.min(w,right+4),pb=Math.min(h,bottom+4);
            int pw=2*(pr-pl),ph=2*(pb-pt),size=pw*ph;
            Observations obs=new Observations((pr-pl+3)*(pb-pt+3)*frames.size());
            int validNeighbors=0,sampleX=0,sampleY=0;boolean[] observed=new boolean[frames.size()];
            for(int i=0;i<matches.length;i++){
                TemporalFusion.Match m=matches[i];if(m==null)continue;
                byte[] src=frames.get(i);int start=obs.n;
                int j0=Math.max(0,(int)Math.ceil(pl+m.x)),j1=Math.min(w-1,(int)Math.floor(pr-1+m.x));
                int k0=Math.max(0,(int)Math.ceil(pt+m.y)),k1=Math.min(h-1,(int)Math.floor(pb-1+m.y));
                for(int y=k0;y<=k1;y++)for(int x=j0;x<=j1;x++){
                    float v=src[y*w+x]&255;
                    double cx=x-m.x,cy=y-m.y,base=get(ref,0,w,h,cx,cy),err=Math.abs(v-base);
                    if(i!=center&&err>24+Math.min(12,noise*.4))continue;
                    obs.add(2*(cx-pl),2*(cy-pt),pw,ph,v,(float)(m.weight/(1+err/30)));
                }
                if(i!=center&&obs.n-start>=Math.max(8,(right-left)*(bottom-top)/4)){
                    observed[i]=true;validNeighbors++;if(fraction(m.x)>=.23)sampleX++;if(fraction(m.y)>=.23)sampleY++;
                }else if(i!=center)obs.n=start;
            }
            if(validNeighbors<2||Math.max(sampleX,sampleY)<2||obs.n<12)continue;
            float[] initial=new float[size],estimate=new float[size],pred=new float[size],tmp=new float[size],grad=new float[size],smooth=new float[size],cov=new float[size],den=new float[size],lo=new float[size],hi=new float[size];
            for(int y=0;y<ph;y++)for(int x=0;x<pw;x++){
                int i=y*pw+x;initial[i]=estimate[i]=out[(2*pt+y)*W+2*pl+x]&255;
                int cx=pl+x/2,cy=pt+y/2,min=255,max=0;
                for(int j=-1;j<=1;j++)for(int k=-1;k<=1;k++){
                    int v=ref[clamp(cy+j,0,h-1)*w+clamp(cx+k,0,w-1)]&255;min=Math.min(min,v);max=Math.max(max,v);
                }
                // Local range cap prevents contrast-only overshoot from being
                // presented as a new character stroke.
                lo[i]=Math.max(0,min-7);hi[i]=Math.min(255,max+7);
            }
            int iterations=(r-l)*(b-t)<=20000?10:6;
            for(int it=0;it<iterations;it++){
                opticalBlur(estimate,pred,tmp,pw,ph,optX,optY,diagonal,optical);
                obs.accumulate(pred,grad,cov,it==0);
                opticalBlur(grad,smooth,tmp,pw,ph,optX,optY,diagonal,optical);
                if(it==0)opticalBlur(cov,den,tmp,pw,ph,optX,optY,diagonal,optical);
                for(int y=1;y<ph-1;y++)for(int x=1;x<pw-1;x++){
                    int i=y*pw+x;if(den[i]<.12f){pred[i]=initial[i];continue;}
                    float reg=.018f+(noise/100f)*.09f;
                    float lap=(estimate[i-1]+estimate[i+1]+estimate[i-pw]+estimate[i+pw])*.25f-estimate[i];
                    float upd=.92f*smooth[i]/den[i]+reg*lap+.018f*(initial[i]-estimate[i]);
                    pred[i]=clamp(estimate[i]+upd,lo[i],hi[i]);
                }
                for(int x=0;x<pw;x++){pred[x]=initial[x];pred[(ph-1)*pw+x]=initial[(ph-1)*pw+x];}
                for(int y=0;y<ph;y++){pred[y*pw]=initial[y*pw];pred[y*pw+pw-1]=initial[y*pw+pw-1];}
                float[] swap=estimate;estimate=pred;pred=swap;
            }
            for(int y=2*top;y<2*bottom;y++)for(int x=2*left;x<2*right;x++){
                int i=(y-2*pt)*pw+x-2*pl,k=y*W+x;
                float feather=Math.min(1,(Math.min(Math.min(x-2*left+1,2*right-x),Math.min(y-2*top+1,2*bottom-y)))/5f);
                out[k]=(byte)Math.round(initial[i]+feather*(estimate[i]-initial[i]));
            }
            restored++;for(int i=0;i<observed.length;i++)if(observed[i])accepted[i]++;if(sampleX>=2)sxCount++;if(sampleY>=2)syCount++;
        }
        return new TemporalFusion.Result(out,accepted,fused.totalTiles,fused.changed,restored,sxCount,syCount,2);
    }
}
