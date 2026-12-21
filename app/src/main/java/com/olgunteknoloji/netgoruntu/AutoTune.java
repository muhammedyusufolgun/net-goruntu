package com.olgunteknoloji.netgoruntu;

import android.graphics.Bitmap;
import android.graphics.RectF;

/** Deterministic, conservative image-statistics tuning; no recognition or inferred pixels. */
final class AutoTune {
    static final int AUTO=DetailMode.AUTO, DETAIL=DetailMode.DETAIL, SLOW=4, PLATE=DetailMode.PLATE, PERSON=DetailMode.PERSON, VEHICLE=DetailMode.VEHICLE,
            NIGHT=64, CONTRAST=128, DENOISE=256, GRAY=512, NORMALIZE=1024, DEINTERLACE=2048,
            TEXT=DetailMode.TEXT, HORIZONTAL=DetailMode.HORIZONTAL, VERTICAL=DetailMode.VERTICAL;
    static final class Stats {
        final double mean, p05,p95, edge,noise,spreadX,spreadY;final boolean nativeScale;
        Stats(double mean,double p05,double p95,double edge,double noise){this(mean,p05,p95,edge,noise,1.5,1.5,false);}
        Stats(double mean,double p05,double p95,double edge,double noise,double sx,double sy,boolean nativeScale){this.mean=mean;this.p05=p05;this.p95=p95;this.edge=edge;this.noise=noise;spreadX=sx;spreadY=sy;this.nativeScale=nativeScale;}
    }
    static final class Values {
        final int b,c,g,s,n; final boolean gray,norm,deint;
        Values(int b,int c,int g,int s,int n,boolean gray,boolean norm,boolean deint){this.b=b;this.c=c;this.g=g;this.s=s;this.n=n;this.gray=gray;this.norm=norm;this.deint=deint;}
    }
    static int bound(double v,int lo,int hi){return (int)Math.round(Math.max(lo,Math.min(hi,v)));}
    static Stats analyze(Bitmap raw,RectF area) {
        int sw=raw.getWidth(),sh=raw.getHeight();
        int left=0,top=0,right=sw,bottom=sh;
        if(area!=null){left=bound(area.left*sw,0,sw-1);top=bound(area.top*sh,0,sh-1);right=bound(area.right*sw,left+1,sw);bottom=bound(area.bottom*sh,top+1,sh);}
        Bitmap section=(left==0&&top==0&&right==sw&&bottom==sh)?raw:Bitmap.createBitmap(raw,left,top,right-left,bottom-top);
        float scale=Math.min(1f,320f/Math.max(section.getWidth(),section.getHeight()));
        Bitmap sampled=scale==1?section:Bitmap.createScaledBitmap(section,Math.max(1,Math.round(section.getWidth()*scale)),Math.max(1,Math.round(section.getHeight()*scale)),true);
        int w=sampled.getWidth(),h=sampled.getHeight();int[] pixels=new int[w*h],hist=new int[256];sampled.getPixels(pixels,0,w,0,0,w,h);
        if(sampled!=section)sampled.recycle();if(section!=raw)section.recycle();
        double sum=0,grad=0,flatNoise=0;int gradients=0,flat=0;
        for(int i=0;i<pixels.length;i++){int y=FrameFilters.lum(pixels[i]);pixels[i]=y;hist[y]++;sum+=y;}
        for(int y=1;y<h-1;y++)for(int x=1;x<w-1;x++){int i=y*w+x;int g=(Math.abs(pixels[i-1]-pixels[i+1])+Math.abs(pixels[i-w]-pixels[i+w]))/2;grad+=g;gradients++;if(g<18){flatNoise+=Math.abs(4*pixels[i]-pixels[i-1]-pixels[i+1]-pixels[i-w]-pixels[i+w])/4.0;flat++;}}
        int lo=0,hi=255,c=0;int tail=Math.max(1,pixels.length/20);while(lo<255&&(c+=hist[lo])<tail)lo++;c=0;while(hi>0&&(c+=hist[hi])<tail)hi--;
        double x1=0,x2=0,y1=0,y2=0;
        for(int y=2;y<h-2;y++)for(int x=2;x<w-2;x++){int i=y*w+x;x1+=Math.abs(pixels[i+1]-pixels[i-1]);x2+=Math.abs(pixels[i+2]-pixels[i-2]);y1+=Math.abs(pixels[i+w]-pixels[i-w]);y2+=Math.abs(pixels[i+2*w]-pixels[i-2*w]);}
        return new Stats(sum/Math.max(1,pixels.length),lo,hi,grad/Math.max(1,gradients),flatNoise/Math.max(1,flat),
                         x1>100?x2/x1:1.5,y1>100?y2/y1:1.5,scale==1f);
    }
    /** Relative edge-spread cue, not a measurement of the physical PSF. Keep
     * explicit single-axis choices; auto/both picks the dominant axis if evident. */
    static int resolveProfiles(Stats st,int flags){
        if(!DetailMode.active(flags))return flags;
        int direction=flags&(HORIZONTAL|VERTICAL);
        if(direction==0||direction==(HORIZONTAL|VERTICAL)){
            if(st.spreadX-st.spreadY>.055)flags|=DetailMode.MODEL_X;
            else if(st.spreadY-st.spreadX>.055)flags|=DetailMode.MODEL_Y;
        }
        if((flags&DetailMode.BLUR_MASK)==0){
            int axes=DetailMode.axes(flags);
            double max=axes==HORIZONTAL?st.spreadX:axes==VERTICAL?st.spreadY:Math.max(st.spreadX,st.spreadY);
            flags|=st.nativeScale&&st.noise<10&&max>1.82?DetailMode.BLUR7:st.nativeScale&&st.noise<15&&max>1.66?DetailMode.BLUR5:DetailMode.BLUR3;
        }
        return flags;
    }
    static Values combine(Stats st,int flags,int mb,int mc,int mg,int ms,int mn) {
        int b=0,c=0,g=0,s=0,n=0;boolean gray=(flags&GRAY)!=0,norm=(flags&NORMALIZE)!=0;
        if((flags&AUTO)!=0){
            b=bound((115-st.mean)*.28,-20,24);g=bound((120-st.mean)*.45,-22,38);
            c=bound((155-(st.p95-st.p05))*.24,0,28);
            n=bound(st.noise*4.5,0,32);s=bound(77-st.edge*.87-st.noise*1.25,12,74);
            norm|=(st.p95-st.p05)<90&&st.p95-st.p05>18;
        }
        if((flags&AUTO)==0&&(flags&(DETAIL|PLATE|PERSON|VEHICLE|TEXT|HORIZONTAL|VERTICAL))!=0){
            b=bound((115-st.mean)*.18,-12,16);g=bound((120-st.mean)*.3,-15,26);
            c=bound((145-(st.p95-st.p05))*.15,0,18);n=bound(st.noise*3.5,0,28);
        }
        if((flags&DETAIL)!=0){s=Math.max(s,bound(91-st.noise*.85,63,91));n=Math.max(n,10);}
        if((flags&PERSON)!=0){s=Math.max(s,bound(61-st.noise*.75,36,61));n=Math.max(n,22);g=Math.max(g,15);c=Math.max(c,8);}
        if((flags&VEHICLE)!=0){s=Math.max(s,bound(84-st.noise*.8,53,84));c=Math.max(c,20);n=Math.max(n,13);}
        if((flags&NIGHT)!=0){b=Math.max(b,18);g=Math.max(g,34);n=Math.max(n,24);}
        if((flags&CONTRAST)!=0)c=Math.max(c,30);
        if((flags&DENOISE)!=0)n=Math.max(n,43);
        if(DetailMode.active(flags)){
            // Plate/text takes priority. Multiple selected buttons are preferences, not
            // repeated sharpening or cumulative tone clipping. Leave glyph strokes intact.
            double span=Math.max(0,st.p95-st.p05);
            b=bound((126-st.mean)*.055,-7,7);
            c=bound((120-span)*.065,0,8);
            g=bound((126-st.mean)*.10,-10,12);
            if((flags&NIGHT)!=0){b=Math.max(b,6);g=Math.max(g,10);}
            if((flags&CONTRAST)!=0)c=Math.min(11,c+3);
            if(span<12)norm=false;
            s=bound(82-st.noise*1.6,45,82);
            if((flags&DETAIL)!=0)s=Math.min(88,s+6);
            if((flags&PERSON)!=0&&!DetailMode.textual(flags)&&(flags&DETAIL)==0)s=Math.min(s,66);
            if(span<12||st.edge<.5)s=Math.min(s,45);
            n=bound(st.noise*1.5,0,13);
            if((flags&DENOISE)!=0)n=Math.min(18,n+5);
            // Slider offsets remain meaningful but prevent excessive clipping/halo chains.
            return new Values(bound(b+mb,-35,35),bound(c+mc,-45,28),bound(g+mg,-40,40),
                    bound(s+ms,0,100),bound(n+mn,0,32),gray,norm,(flags&DEINTERLACE)!=0);
        }
        return new Values(bound(b+mb,-100,100),bound(c+mc,-100,100),bound(g+mg,-100,100),bound(s+ms,0,100),bound(n+mn,0,100),gray,norm,(flags&DEINTERLACE)!=0);
    }
    static final Stats NEUTRAL=new Stats(115,45,210,20,3);
}
