package com.olgunteknoloji.netgoruntu;

import java.util.concurrent.*;

/**
 * Deterministic luma-only optical deconvolution. Wiener uses a sampled
 * regularized frequency response, tapered finite impulse response, and
 * separable axes. RL uses a symmetric PSF and damped multiplicative
 * iterations. No learned patterns, OCR, or synthesized characters.
 */
strictfp final class Restoration {
    static final int WIENER=1<<28, RL=1<<29, AUTO=WIENER|RL, MASK=AUTO;
    static final String MODEL="bounded_wiener_rl_psf_q10_v3";
    static final int RL_MAX_PIXELS=300_000, TILE=256, FREQ=128;
    // Independent tiles write disjoint output coordinates; fixed bounded CPU workers.
    private static final ExecutorService POOL=Executors.newFixedThreadPool(2,r->{Thread t=new Thread(r,"netgoruntu-wiener");t.setDaemon(true);return t;});
    static int mode(int flags){return flags&MASK;}
    static boolean enabled(int flags,int strength){return mode(flags)!=0&&strength>0;}
    static String label(int flags){int m=mode(flags);return m==AUTO?"Otomatik":m==WIENER?"Wiener":m==RL?"Richardson–Lucy":"Standart";}
    static int cycle(int flags){int m=mode(flags),next=m==0?AUTO:m==AUTO?WIENER:m==WIENER?RL:0;return (flags&~MASK)|next;}
    // Resolve from actual reconstructed ROI dimensions, not source resolution or view zoom.
    static int effectiveMode(int requested,long processedPixels){
        int m=mode(requested);return processedPixels>RL_MAX_PIXELS&&(m==RL||m==AUTO)?WIENER:m;
    }
    static int iterations(int strength){return 4+(int)Math.round(Math.max(0,Math.min(100,strength))*.10);}
    static double lambda(int strength,int noise,boolean two){
        return .012+.040*(1-Math.max(0,Math.min(100,strength))/100.0)+.0015*Math.max(0,noise)+(two?.012:0);
    }
    static final class Stats {
        int wiener,rl,skipped,requestedMode,effectiveMode;long changed,processedPixels;String backendSummary="",backendTsv="—\t0\t0\t0\t0\t0\tfalse\t\t\tBilinmiyor";
        void merge(Stats s){wiener+=s.wiener;rl+=s.rl;skipped+=s.skipped;changed+=s.changed;}
        boolean areaFallback(){return requestedMode!=effectiveMode&&effectiveMode==WIENER;}
        String areaDecision(){return areaFallback()?label(requestedMode)+" → Wiener ("+processedPixels+" px; alan sınırı)":label(effectiveMode);}
        String summary(){return "Kurtarma: "+areaDecision()+" • Wiener "+wiener+" • R–L "+rl+" • Korunan "+skipped+" • "+changed+" luma"+(backendSummary.isEmpty()?"":" • "+backendSummary);}
    }
    static final class Output {final byte[] pixels;final Stats stats;Output(byte[] pixels,Stats stats){this.pixels=pixels;this.stats=stats;}}
    static float clamp(float x,float lo,float hi){return Math.max(lo,Math.min(hi,x));}
    static int clamp(int x,int lo,int hi){return Math.max(lo,Math.min(hi,x));}
    static float[] psf(int width,int scale){
        int radius=(width/2)*scale;
        float[] a=new float[2*radius+1];float sum=0;
        for(int i=-radius;i<=radius;i++){a[i+radius]=width/2+1-Math.abs(i)/(float)scale;sum+=a[i+radius];}
        for(int i=0;i<a.length;i++)a[i]/=sum;
        return a;
    }
    /**
     * H is real because the PSF is symmetric. Sample H/(H²+lambda),
     * normalize at DC, inverse DFT, taper and truncate to 31 taps.
     * Sequential X/Y passes approximate the separable two-axis Wiener inverse.
     */
    static float[] wienerKernel(float[] h,int strength,int noise,boolean two){
        int radius=Math.min(15,Math.max(5,2*(h.length/2)+3));
        double gain=Math.max(0,Math.min(100,strength))/100.,reg=lambda(strength,noise,two);
        double[] response=new double[FREQ];
        for(int f=0;f<FREQ;f++){
            double hv=0,angle=2*StrictMath.PI*f/FREQ;
            for(int k=0;k<h.length;k++)hv+=h[k]*StrictMath.cos(angle*(k-h.length/2));
            response[f]=(1+reg)*hv/(hv*hv+reg);
        }
        float[] out=new float[2*radius+1];double sum=0;
        for(int k=-radius;k<=radius;k++){
            double v=0;
            for(int f=0;f<FREQ;f++)v+=response[f]*StrictMath.cos(2*StrictMath.PI*f*k/FREQ);
            v=v/FREQ*(.5+.5*StrictMath.cos(StrictMath.PI*k/(radius+1)));
            out[radius+k]=(float)v;sum+=out[radius+k];
        }
        if(Math.abs(sum)<.0001)throw new IllegalStateException("Wiener DC");
        double l1=0;
        for(int i=0;i<out.length;i++){out[i]=(float)(gain*out[i]/sum+(i==radius?1-gain:0));l1+=Math.abs(out[i]);}
        double cap=two?2.30:3.20;
        if(l1>cap){double ratio=(cap-1)/(l1-1);for(int i=0;i<out.length;i++)out[i]=(float)(ratio*out[i]+(i==radius?1-ratio:0));}
        float exact=0;for(float value:out)exact+=value;out[radius]+=1-exact;
        return out;
    }
    static final class Plan {
        final int axes,diag,scale,sharp,noise,iterations;final boolean two;
        final float[] psf,inverse;
        Plan(int profiles,int scale,int strength,int noise){
            this.scale=scale;sharp=strength;this.noise=noise;
            axes=DetailMode.axes(profiles);diag=DetailMode.diagonal(profiles);
            two=diag==0&&axes==(DetailMode.HORIZONTAL|DetailMode.VERTICAL);
            psf=psf(DetailMode.blurSize(profiles),scale);inverse=wienerKernel(psf,strength,noise,two);
            iterations=iterations(strength);
        }
    }
    // All work arrays are private; pixels outside the selected ROI and chroma are untouched.
    static void axis(float[] in,float[] out,int w,int h,float[] kernel,int dx,int dy,TemporalFusion.Check check)throws Exception{
        ComputeBackend.axis(in,out,w,h,kernel,dx,dy,check,null);
    }
    static void convolve(float[] in,float[] out,float[] tmp,int w,int h,float[] kernel,Plan p,TemporalFusion.Check check)throws Exception{
        convolve(in,out,tmp,w,h,kernel,p,check,null);
    }
    static void convolve(float[] in,float[] out,float[] tmp,int w,int h,float[] kernel,Plan p,TemporalFusion.Check check,ComputeBackend.Session session)throws Exception{
        if(p.diag!=0)ComputeBackend.axis(in,out,w,h,kernel,1,p.diag,check,session);
        else if(p.two){ComputeBackend.axis(in,tmp,w,h,kernel,1,0,check,session);ComputeBackend.axis(tmp,out,w,h,kernel,0,1,check,session);}
        else if(p.axes==DetailMode.HORIZONTAL)ComputeBackend.axis(in,out,w,h,kernel,1,0,check,session);
        else ComputeBackend.axis(in,out,w,h,kernel,0,1,check,session);
    }
    static final class Patch {
        final int w,h,l,t,cw,ch;final float[] input;
        Patch(byte[] source,int sw,int sh,int x,int y,int cw,int ch,int halo){
            int x0=Math.max(0,x-halo),y0=Math.max(0,y-halo),x1=Math.min(sw,x+cw+halo),y1=Math.min(sh,y+ch+halo);
            w=x1-x0;h=y1-y0;l=x-x0;t=y-y0;this.cw=cw;this.ch=ch;
            input=new float[w*h];
            for(int j=0;j<h;j++)for(int i=0;i<w;i++)input[j*w+i]=(source[(y0+j)*sw+x0+i]&255)+1;
        }
    }
    static void constrain(float[] a,Patch patch,Plan p,TemporalFusion.Check check)throws Exception{
        int w=patch.w,h=patch.h;float[] source=patch.input;
        float bound=22+33*p.sharp/100f,margin=2+5*p.sharp/100f;
        int rad=Math.max(p.scale,p.psf.length/2);
        for(int y=0;y<h;y++){if((y&31)==0)check.check();for(int x=0;x<w;x++){
            int i=y*w+x;float lo=source[i],hi=lo;
            for(int z=0;z<2;z++){int d=z==0?p.scale:rad;
                for(int j=-1;j<=1;j++)for(int k=-1;k<=1;k++)if(k!=0||j!=0){
                    float v=source[clamp(y+j*d,0,h-1)*w+clamp(x+k*d,0,w-1)];lo=Math.min(lo,v);hi=Math.max(hi,v);
                }
            }
            // Flat or nearly flat regions are preserved; limit ringing and changes to a source-supported range.
            float m=hi-lo<=3?0:margin;
            a[i]=hi-lo<=1?source[i]:clamp(a[i],Math.max(1,Math.max(source[i]-bound,lo-m)),Math.min(256,Math.min(source[i]+bound,hi+m)));
        }}
    }
    static float[] wiener(Patch patch,Plan p,TemporalFusion.Check check,ComputeBackend.Session session)throws Exception{
        float[] out=new float[patch.input.length],tmp=new float[out.length];
        convolve(patch.input,out,tmp,patch.w,patch.h,p.inverse,p,check,session);constrain(out,patch,p,check);return out;
    }
    static float[] lucy(Patch patch,Plan p,TemporalFusion.Check check,ComputeBackend.Session session)throws Exception{
        float[] estimate=patch.input.clone(),pred=new float[estimate.length],ratio=new float[estimate.length],correction=new float[estimate.length],tmp=new float[estimate.length];
        final float damp=(float)Math.max(.25,.92-.005*p.noise),blend=.55f+.45f*p.sharp/100f;
        for(int it=0;it<p.iterations;it++){
            check.check();convolve(estimate,pred,tmp,patch.w,patch.h,p.psf,p,check,session);
            for(int i=0;i<ratio.length;i++)ratio[i]=clamp(patch.input[i]/Math.max(1,pred[i]),.68f,1.45f);
            convolve(ratio,correction,tmp,patch.w,patch.h,p.psf,p,check,session);
            for(int i=0;i<estimate.length;i++){
                float next=estimate[i]*(1+damp*(correction[i]-1));
                estimate[i]=clamp(next*.995f+.005f*patch.input[i],1,256);
            }
        }
        for(int i=0;i<estimate.length;i++)estimate[i]=patch.input[i]+blend*(estimate[i]-patch.input[i]);
        constrain(estimate,patch,p,check);return estimate;
    }
    // A model-consistency score, not a recognition probability or an OCR score.
    static double score(Patch patch,Plan p,float[] image,TemporalFusion.Check check,ComputeBackend.Session session)throws Exception{
        float[] pred=new float[image.length],tmp=new float[image.length];convolve(image,pred,tmp,patch.w,patch.h,p.psf,p,check,session);
        double error=0,flat=0;int n=0;
        for(int y=patch.t;y<patch.t+patch.ch;y++)for(int x=patch.l;x<patch.l+patch.cw;x++){
            int i=y*patch.w+x;float v=patch.input[i],d=pred[i]-v;error+=(double)d*d;n++;
            float g=Math.max(Math.abs(v-patch.input[y*patch.w+Math.min(patch.w-1,x+1)]),Math.abs(v-patch.input[Math.min(patch.h-1,y+1)*patch.w+x]));
            if(g<=2){float delta=image[i]-v;flat+=(double)delta*delta;}
        }
        return (error+.04*flat)/Math.max(1,n);
    }
    static boolean suitable(Patch p){
        float min=256,max=0;for(int y=p.t;y<p.t+p.ch;y++)for(int x=p.l;x<p.l+p.cw;x++){float v=p.input[y*p.w+x];min=Math.min(min,v);max=Math.max(max,v);}
        return max-min>=8;
    }
    static void applyPatch(byte[] source,byte[] dest,int w,int h,int x,int y,int cw,int ch,int mode,Plan plan,Stats stats,TemporalFusion.Check check,ComputeBackend.Session session)throws Exception{
        check.check();int halo=mode==WIENER?plan.inverse.length/2+plan.psf.length/2+2:Math.max(24,Math.min(64,plan.psf.length*plan.iterations));
        Patch patch=new Patch(source,w,h,x,y,cw,ch,halo);
        if(!suitable(patch)){stats.skipped++;return;}
        float[] win=null,rl=null;double ws=Double.POSITIVE_INFINITY,rs=Double.POSITIVE_INFINITY,base=score(patch,plan,patch.input,check,session);
        // Near-flat/noiseless patches need no inverse; the projection cannot distinguish useful restoration.
        if(base<.15){stats.skipped++;return;}
        if(mode!=RL){win=wiener(patch,plan,check,session);ws=score(patch,plan,win,check,session);}
        if(mode!=WIENER){rl=lucy(patch,plan,check,session);rs=score(patch,plan,rl,check,session);}
        // Automatic choice prefers the conservative filter for a near tie.
        // Manual modes still refuse a candidate worsening the forward model.
        boolean useRL=rl!=null&&(win==null||rs<ws*.97);
        double selected=useRL?rs:ws;float[] chosen=useRL?rl:win;
        if(chosen==null||!Double.isFinite(selected)||selected>=base*.995){stats.skipped++;return;}
        if(useRL)stats.rl++;else stats.wiener++;
        for(int j=0;j<ch;j++)for(int i=0;i<cw;i++){
            int k=(y+j)*w+x+i;
            int v=clamp(Math.round(chosen[(patch.t+j)*patch.w+patch.l+i]-1),0,255);
            if(v!=(source[k]&255)){dest[k]=(byte)v;stats.changed++;}
        }
    }
    static Output restore(byte[] source,int w,int h,TemporalFusion.Area roi,int flags,int scale,int strength,int noise,TemporalFusion.Check check)throws Exception{
        return restore(source,w,h,roi,flags,scale,strength,noise,check,null);
    }
    static Output restore(byte[] source,int w,int h,TemporalFusion.Area roi,int flags,int scale,int strength,int noise,TemporalFusion.Check check,ComputeBackend.Session session)throws Exception{
        if(session==null)return restoreImpl(source,w,h,roi,flags,scale,strength,noise,check,null);
        session.beginFrame();
        if(enabled(flags,strength))session.prepare((long)(roi.r-roi.l)*(roi.b-roi.t)*scale*scale,check);
        Output result;
        try{result=restoreImpl(source,w,h,roi,flags,scale,strength,noise,check,session);}
        catch(ComputeBackend.Failure e){session.fallback(e);result=restoreImpl(source,w,h,roi,flags,scale,strength,noise,check,session);}
        result.stats.backendSummary=session.summary();result.stats.backendTsv=session.tsv();return result;
    }
    private static Output restoreImpl(byte[] source,int w,int h,TemporalFusion.Area roi,int flags,int scale,int strength,int noise,TemporalFusion.Check check,ComputeBackend.Session session)throws Exception{
        Stats stats=new Stats();int mode=mode(flags);
        if(!enabled(flags,strength))return new Output(source,stats);
        int l=clamp(roi.l*scale,0,w-1),t=clamp(roi.t*scale,0,h-1),r=clamp(roi.r*scale,l+1,w),b=clamp(roi.b*scale,t+1,h);
        long area=(long)(r-l)*(b-t);Plan plan=new Plan(flags,scale,strength,noise);
        // The chosen optical model is preserved in the recipe. A large processed
        // ROI is safely resolved to bounded Wiener in preview, playback and export.
        // Do not trim the image, silently lower sampling, or fail a usable frame.
        stats.requestedMode=mode;stats.processedPixels=area;mode=effectiveMode(mode,area);stats.effectiveMode=mode;
        byte[] dest=source.clone();
        if(mode!=WIENER){applyPatch(source,dest,w,h,l,t,r-l,b-t,mode,plan,stats,check,session);}
        else if(area<=RL_MAX_PIXELS||Runtime.getRuntime().availableProcessors()<2||session!=null&&session.active()){
            for(int y=t;y<b;y+=TILE)for(int x=l;x<r;x+=TILE)
                applyPatch(source,dest,w,h,x,y,Math.min(TILE,r-x),Math.min(TILE,b-y),WIENER,plan,stats,check,session);
        }else{
            // Limit inflight tiles to two. Every task only reads the immutable source.
            Future<Stats> first=null,second=null;
            try{
                for(int y=t;y<b;y+=TILE)for(int x=l;x<r;x+=TILE){
                    check.check();final int tx=x,ty=y,tw=Math.min(TILE,r-x),th=Math.min(TILE,b-y);
                    Future<Stats> f=POOL.submit(()->{Stats local=new Stats();applyPatch(source,dest,w,h,tx,ty,tw,th,WIENER,plan,local,check,session);return local;});
                    if(first==null)first=f;
                    else{second=f;stats.merge(first.get());first=second;second=null;}
                }
                if(first!=null)stats.merge(first.get());
            }catch(ExecutionException e){Throwable cause=e.getCause();if(cause instanceof Exception)throw (Exception)cause;if(cause instanceof Error)throw (Error)cause;throw new IllegalStateException(cause);}
            finally{if(first!=null&&!first.isDone())first.cancel(true);if(second!=null&&!second.isDone())second.cancel(true);}
        }
        return new Output(dest,stats);
    }
}
