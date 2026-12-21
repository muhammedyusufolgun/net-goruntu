package com.olgunteknoloji.netgoruntu;

import android.graphics.Bitmap;

final class FrameFilters {
    static final class Settings {
        final int brightness, contrast, gamma, sharpness, noise; final boolean mono, stretch;
        Settings(int b,int c,int g,int s,int n,boolean m,boolean t) { brightness=b;contrast=c;gamma=g;sharpness=s;noise=n;mono=m;stretch=t; }
        String description(){return "Parlaklık: "+brightness+"; Kontrast: "+contrast+"; Gama: "+gamma+"; Keskinlik: "+sharpness+"; Gürültü azaltma: "+noise+"; Gri ton: "+mono+"; Histogram germe: "+stretch;}
    }
    static int clamp(float v){return Math.max(0,Math.min(255,Math.round(v)));}
    static int lum(int p){return (77*((p>>16)&255)+150*((p>>8)&255)+29*(p&255))>>8;}
    static Bitmap apply(Bitmap source, Settings s) {
        int ow=source.getWidth(),oh=source.getHeight();
        float scale=Math.min(1f, 2560f/Math.max(ow,oh));
        int w=Math.max(1,Math.round(ow*scale)),h=Math.max(1,Math.round(oh*scale));
        Bitmap input=(w==ow&&h==oh)?source:Bitmap.createScaledBitmap(source,w,h,true);
        if(input.getConfig()==Bitmap.Config.HARDWARE){Bitmap soft=input.copy(Bitmap.Config.ARGB_8888,false);if(input!=source)input.recycle();input=soft;}
        int[] px=new int[w*h]; input.getPixels(px,0,w,0,0,w,h);
        if(input!=source)input.recycle();
        int[] lut=new int[256];
        float contrast= (float)Math.pow(2,s.contrast/100.0); float power=(float)Math.pow(2,-s.gamma/100.0);
        int lo=0,hi=255;
        if(s.stretch){int[] hist=new int[256]; for(int p:px)hist[lum(p)]++; long tail=Math.max(1,px.length/100); int c=0; while(lo<255 && (c+=hist[lo])<tail)lo++; c=0; while(hi>0&&(c+=hist[hi])<tail)hi--; if(hi-lo<15){lo=0;hi=255;}}
        for(int i=0;i<256;i++){float v=Math.max(0,Math.min(1,(i-lo)/(float)(hi-lo))); v=(float)Math.pow(v,power)*255; lut[i]=clamp((v-127.5f)*contrast+127.5f+s.brightness*1.25f);}
        for(int i=0;i<px.length;i++){int p=px[i]; int r=lut[(p>>16)&255],g=lut[(p>>8)&255],b=lut[p&255]; if(s.mono){r=g=b=(77*r+150*g+29*b)>>8;}px[i]=0xff000000|(r<<16)|(g<<8)|b;}
        // Edge-aware local smoothing, followed by a separate unsharp-mask pass.
        // Both are deterministic and use only existing pixel samples.
        if(s.noise>0 && w>2 && h>2){
            int[] out=px.clone();float strength=s.noise/100f;int threshold=16+s.noise/2;
            for(int y=1;y<h-1;y++)for(int x=1;x<w-1;x++){
                int i=y*w+x,p=px[i],pl=lum(p),rs=0,gs=0,bs=0,weight=0;
                for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){
                    int q=px[i+dy*w+dx],delta=Math.abs(lum(q)-pl);int wt=Math.max(0,threshold-delta);if(dx==0&&dy==0)wt*=2;
                    rs+=((q>>16)&255)*wt;gs+=((q>>8)&255)*wt;bs+=(q&255)*wt;weight+=wt;
                }
                int r=(p>>16)&255,g=(p>>8)&255,b=p&255;
                r=clamp(r+strength*(rs/(float)weight-r));g=clamp(g+strength*(gs/(float)weight-g));b=clamp(b+strength*(bs/(float)weight-b));
                out[i]=0xff000000|(r<<16)|(g<<8)|b;
            }px=out;
        }
        if(s.sharpness>0 && w>2 && h>2){
            int[] out=px.clone();float sharp=s.sharpness/65f;
            for(int y=1;y<h-1;y++)for(int x=1;x<w-1;x++){
                int i=y*w+x,p=px[i],r=(p>>16)&255,g=(p>>8)&255,b=p&255,rs=0,gs=0,bs=0;
                for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){int q=px[i+dy*w+dx];rs+=(q>>16)&255;gs+=(q>>8)&255;bs+=q&255;}
                r=clamp(r+sharp*(r-rs/9f));g=clamp(g+sharp*(g-gs/9f));b=clamp(b+sharp*(b-bs/9f));out[i]=0xff000000|(r<<16)|(g<<8)|b;
            }px=out;
        }
        Bitmap result=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); result.setPixels(px,0,w,0,0,w,h);return result;
    }
    static double sharpScore(Bitmap original) {
        int w=original.getWidth(),h=original.getHeight();float sc=Math.min(1f,640f/Math.max(w,h));
        Bitmap b=sc==1?original:Bitmap.createScaledBitmap(original,Math.max(1,Math.round(w*sc)),Math.max(1,Math.round(h*sc)),true);
        w=b.getWidth();h=b.getHeight();int[] p=new int[w*h];b.getPixels(p,0,w,0,0,w,h);if(b!=original)b.recycle();
        if(w<3||h<3)return 0;
        for(int i=0;i<p.length;i++)p[i]=lum(p[i]);
        double edge=0,noise=0;long n=0;
        for(int y=1;y<h-1;y++)for(int x=1;x<w-1;x++){
            int i=y*w+x;
            double gx=(p[i-w+1]+2*p[i+1]+p[i+w+1]-p[i-w-1]-2*p[i-1]-p[i+w-1])/8.0;
            double gy=(p[i+w-1]+2*p[i+w]+p[i+w+1]-p[i-w-1]-2*p[i-w]-p[i-w+1])/8.0;
            double g=Math.sqrt(gx*gx+gy*gy);
            if(g>3)edge+=Math.min(g,80)*Math.min(g,80);
            if(g<10)noise+=Math.abs(4*p[i]-p[i-1]-p[i+1]-p[i-w]-p[i+w])/4.0;
            n++;
        }
        return n==0?0:(edge/n)/(1+noise/n);
    }
}
