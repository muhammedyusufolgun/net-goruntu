package com.olgunteknoloji.netgoruntu;

import java.util.Arrays;
import java.util.Locale;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** Bounded, signed integer convolution shared by CPU and GLES 3.1. */
strictfp final class ComputeBackend {
    static final int AUTO=0, CPU=1, GPU=2, GPU_FULL=3, Q=1024, MIN_GPU_PIXELS=16384;
    static String label(int mode){return mode==CPU?"CPU":mode==GPU?"GPU":mode==GPU_FULL?"GPU / Tam kontrol":"Otomatik";}
    static int cycle(int mode){return (mode+1)%4;}
    static String validationPolicy(int mode){
        return mode==CPU?"cpu_only":mode==GPU_FULL?"startup_exact_selftest; every_gpu_pass_full; failed_frame_recomputed_on_cpu":"startup_exact_selftest; first_and_every_16th_pass_full; other_passes_68_samples; failed_frame_recomputed_on_cpu";
    }
    static final String SHADER="#version 310 es\n"
        +"precision highp int;\nlayout(local_size_x=128) in;\n"
        +"layout(std430,binding=0) readonly buffer InData { int src[]; };\n"
        +"layout(std430,binding=1) readonly buffer KernelData { int weights[]; };\n"
        +"layout(std430,binding=2) writeonly buffer OutData { int dst[]; };\n"
        +"uniform int width,height,rad,dx,dy;\n"
        +"void main(){uint q=gl_GlobalInvocationID.x; if(q>=uint(width*height)) return;"
        +"int x=int(q)%width,y=int(q)/width,s=0;"
        +"for(int k=-rad;k<=rad;k++)s+=weights[k+rad]*src[clamp(y+k*dy,0,height-1)*width+clamp(x+k*dx,0,width-1)];"
        +"dst[q]=s;}\n";
    interface Device extends AutoCloseable {
        String description(); int[] axis(int[] values,int[] weights,int w,int h,int dx,int dy)throws Exception;
        void close();
    }
    interface Factory {Device open()throws Exception;}
    static int at(int[] in,int[] k,int w,int h,int dx,int dy,int x,int y){
        int r=k.length/2,s=0;
        if(x>=r&&x<w-r&&y>=r&&y<h-r){
            int step=dx+dy*w,p=y*w+x-r*step;
            for(int i=0;i<k.length;i++,p+=step)s+=in[p]*k[i];
        }else for(int i=-r;i<=r;i++){
            int a=Math.max(0,Math.min(w-1,x+i*dx)),b=Math.max(0,Math.min(h-1,y+i*dy));
            s+=in[b*w+a]*k[i+r];
        }
        return s;
    }
    static int[] cpu(int[] in,int[] k,int w,int h,int dx,int dy,TemporalFusion.Check check)throws Exception{
        int[] out=new int[in.length];
        for(int y=0;y<h;y++){if((y&31)==0)check.check();for(int x=0;x<w;x++)out[y*w+x]=at(in,k,w,h,dx,dy,x,y);}
        return out;
    }
    static int[] quant(float[] a){
        int[] out=new int[a.length];
        for(int i=0;i<a.length;i++){
            if(!Float.isFinite(a[i])||Math.abs(a[i])>1024)throw new IllegalArgumentException("Q10 range");
            out[i]=Math.round(a[i]*Q);
        }
        return out;
    }
    static int[] weights(float[] a){
        int[] k=quant(a);float sum=0;int qsum=0;
        for(int i=0;i<a.length;i++){sum+=a[i];qsum+=k[i];}
        k[k.length/2]+=Math.round(sum*Q)-qsum;return k;
    }
    static void safe(int[] a,int[] k){
        long peak=0,l1=0;for(int v:a)peak=Math.max(peak,Math.abs((long)v));for(int v:k)l1+=Math.abs((long)v);
        if(peak*l1>Integer.MAX_VALUE)throw new IllegalArgumentException("Q10 accumulator range");
    }
    static String clean(String s){if(s==null)return "";String v=s.replaceAll("[\\r\\n\\t]+"," ");return v.substring(0,Math.min(180,v.length()));}
    static boolean verify(int[] input,int[] k,int w,int h,int dx,int dy,int[] out,boolean full,TemporalFusion.Check check)throws Exception{
        if(out==null||out.length!=input.length)return false;
        if(full)return Arrays.equals(cpu(input,k,w,h,dx,dy,check),out);
        int n=input.length;
        // Edges and deterministic distributed samples; not exhaustive verification.
        for(int i=0;i<68;i++){
            int p=i==0?0:i==1?w-1:i==2?n-w:i==3?n-1:(int)((long)(i-4)*(n-1)/63);
            if(out[p]!=at(input,k,w,h,dx,dy,p%w,p/w))return false;
        }
        return true;
    }
    private static final int[][] DIRECTIONS={{1,0},{0,1},{1,1},{1,-1}};
    private static int[] fixture(int w,int h){int[] a=new int[w*h];for(int i=0;i<a.length;i++)a[i]=(int)(((long)i*7919)%120001)-60000;return a;}
    private static int[] testKernel(int taps){int[] k=new int[taps];for(int i=0;i<taps;i++)k[i]=(i%5-2)*73;return k;}
    private static long median(long[] a){long[] copy=a.clone();Arrays.sort(copy);return copy.length%2==0?copy[copy.length/2-1]+(copy[copy.length/2]-copy[copy.length/2-1])/2:copy[copy.length/2];}
    static boolean preferGpu(long cpuNs,long gpuNs){
        // A margin avoids swapping processors on timing jitter.
        return cpuNs>0&&gpuNs>0&&gpuNs<=cpuNs*.85;
    }
    static String ms(long ns){return ns<0?"—":String.format(Locale.US,"%.2f ms",ns/1e6);}
    static final class Measure {
        final int size,taps,checks;final long cpuNs,gpuNs;
        Measure(int size,int taps,long cpuNs,long gpuNs,int checks){this.size=size;this.taps=taps;this.cpuNs=cpuNs;this.gpuNs=gpuNs;this.checks=checks;}
        String summary(){return size+"×"+size+" / "+taps+" tap • CPU "+ms(cpuNs)+" • GPU "+ms(gpuNs)+(gpuNs>0?" • "+String.format(Locale.US,"%.2f×",cpuNs/(double)gpuNs):"")+(checks>0?" • "+checks+" tam eşleşme":"");}
    }
    interface DiagnosticProgress {void update(double fraction,String label);}
    static final class Diagnostic {
        final ArrayList<Measure> rows=new ArrayList<>();String renderer="",reason="";long setupNs=-1;boolean available;
        String summary(){
            StringBuilder b=new StringBuilder(available?"GPU doğrulaması: BAŞARILI":"GPU doğrulaması: CPU tercih edilmeli");
            if(!renderer.isEmpty())b.append("\n").append(renderer);
            if(setupNs>=0)b.append("\nGPU hazırlık ve öz test: ").append(ms(setupNs));
            if(!reason.isEmpty())b.append("\n").append(reason);
            b.append("\n\nMedyan çekirdek süresi (GPU aktarımı dahil):");
            for(Measure m:rows)b.append("\n").append(m.summary());
            b.append("\n\nOtomatik: küçük alanda CPU; diğerlerinde ölçümde GPU süresi CPU’dan en az %15 düşükse GPU seçilir. Bu kısa sentetik test tüm video hızını, termal kararlılığı veya plaka okunabilirliğini garanti etmez.");
            return b.toString();
        }
    }
    static void selfTest(Device device,TemporalFusion.Check check)throws Exception{
        int w=37,h=19;int[] a=fixture(w,h),k=testKernel(31);safe(a,k);
        for(int[] d:DIRECTIONS){
            check.check();int[] out=device.axis(a,k,w,h,d[0],d[1]);check.check();
            if(!verify(a,k,w,h,d[0],d[1],out,true,check))throw new Failure("GPU öz test eşleşmedi");
        }
    }
    static Measure measure(Device device,int size,int taps,TemporalFusion.Check check)throws Exception{
        int[] a=fixture(size,size),k=testKernel(taps);safe(a,k);
        long[] cpuTimes=new long[4],gpuTimes=new long[4];
        // Warmup per backend. Verify warmup too; do not accept a corrupted result.
        int[] expected=cpu(a,k,size,size,1,0,check);
        if(device!=null){check.check();if(!Arrays.equals(expected,device.axis(a,k,size,size,1,0)))throw new Failure("GPU ısınma testi eşleşmedi");}
        // Measure four orientations, alternating CPU/GPU order to reduce warmup bias.
        // Each timed GPU result is compared in full after timing (including transfer).
        for(int i=0;i<DIRECTIONS.length;i++){
            int dx=DIRECTIONS[i][0],dy=DIRECTIONS[i][1];check.check();
            int[] actual=null;long start;
            if(device!=null&&i%2==1){start=System.nanoTime();actual=device.axis(a,k,size,size,dx,dy);gpuTimes[i]=Math.max(1,System.nanoTime()-start);check.check();}
            start=System.nanoTime();expected=cpu(a,k,size,size,dx,dy,check);cpuTimes[i]=Math.max(1,System.nanoTime()-start);
            if(device!=null&&i%2==0){check.check();start=System.nanoTime();actual=device.axis(a,k,size,size,dx,dy);gpuTimes[i]=Math.max(1,System.nanoTime()-start);check.check();}
            if(device!=null&&!Arrays.equals(expected,actual))throw new Failure("GPU ölçüm eşleşmedi: "+size+"×"+size+" / yön "+i);
        }
        return new Measure(size,taps,median(cpuTimes),device==null?-1:median(gpuTimes),device==null?0:5);
    }
    static Diagnostic diagnose(Factory factory,TemporalFusion.Check check,DiagnosticProgress progress)throws Exception{
        Diagnostic result=new Diagnostic();Device d=null;
        try{
            progress.update(0,"GPU desteği denetleniyor");check.check();
            if(factory!=null){
                long start=System.nanoTime();
                try{d=factory.open();result.renderer=clean(d.description());selfTest(d,check);result.setupNs=System.nanoTime()-start;result.available=true;}
                catch(Exception|LinkageError e){check.check();result.reason=clean(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());closeDevice(d);d=null;}
            }else result.reason="GPU erişimi yok";
            int[] sizes={64,128,256,256},taps={31,31,31,7};
            for(int i=0;i<sizes.length;i++){
                check.check();progress.update((i+1)/5.0,"Cihaz testi "+sizes[i]+"×"+sizes[i]+" • "+taps[i]+" tap");
                try{result.rows.add(measure(d,sizes[i],taps[i],check));}
                catch(Exception|LinkageError e){
                    check.check();if(d==null)throw e;
                    result.available=false;result.reason=clean(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());
                    closeDevice(d);d=null;result.rows.add(measure(null,sizes[i],taps[i],check));
                }
            }
            check.check();progress.update(1,"Cihaz testi tamamlandı");return result;
        }finally{closeDevice(d);}
    }
    private static void closeDevice(Device d){if(d!=null)try{d.close();}catch(RuntimeException|LinkageError ignored){}}
    static final class Failure extends Exception {Failure(String message){super(message);}}
    static final class Session implements AutoCloseable {
        final int requested; final Factory factory;
        Device device; boolean attempted,failed; String reason="",renderer="";
        int sequence,discarded;final AtomicInteger cpu=new AtomicInteger(),gpu=new AtomicInteger(),full=new AtomicInteger(),sample=new AtomicInteger();
        Session(int requested,Factory factory){this.requested=requested;this.factory=factory;}
        void beginFrame(){cpu.set(0);gpu.set(0);full.set(0);sample.set(0);discarded=0;}
        boolean active(){return device!=null;}
        void prepare(long area,TemporalFusion.Check check)throws Exception{
            if(attempted||requested==CPU)return;
            if(requested==AUTO&&area<MIN_GPU_PIXELS){reason="küçük alan";return;}
            attempted=true;reason="";
            if(factory==null){reason="GPU erişimi yok";return;}
            check.check();
            try{
                device=factory.open();renderer=clean(device.description());
                selfTest(device,check);
                if(requested==AUTO){
                    int size=area<65536?128:256;
                    Measure m=measure(device,size,31,check);
                    reason=m.summary();
                    if(!preferGpu(m.cpuNs,m.gpuNs)){reason="CPU seçildi (GPU hız farkı yetersiz) • "+reason;close();}
                }
            }catch(Exception|LinkageError e){failed=true;reason=clean(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());close();}
            check.check();
        }
        void fallback(Failure e){discarded=gpu.get()+1;gpu.set(0);cpu.set(0);full.set(0);sample.set(0);failed=true;reason=clean(e.getMessage());close();}
        int[] axis(int[] a,int[] k,int w,int h,int dx,int dy,TemporalFusion.Check check)throws Exception{
            if(device==null){cpu.incrementAndGet();return cpu(a,k,w,h,dx,dy,check);}
            check.check();int[] out;
            try{out=device.axis(a,k,w,h,dx,dy);}catch(Exception|LinkageError e){throw new Failure("GPU işlem hatası: "+clean(e.getMessage()));}
            check.check();boolean exhaustive=(sequence++%16)==0||requested==GPU_FULL;
            if(!verify(a,k,w,h,dx,dy,out,exhaustive,check))throw new Failure("GPU/CPU doğrulama uyuşmazlığı");
            gpu.incrementAndGet();if(exhaustive)full.incrementAndGet();else sample.incrementAndGet();
            return out;
        }
        String actual(){return gpu.get()>0?(cpu.get()>0?"GPU+CPU":"GPU"):cpu.get()>0?"CPU":"—";}
        String summary(){return "İşlemci: "+actual()+" • GPU "+gpu+" / CPU "+cpu+" geçiş • Tam "+full+" / Örnek "+sample+(failed?" • CPU dönüşü: "+reason:reason.isEmpty()?"":" • "+reason);}
        String tsv(){return actual()+"\t"+cpu+"\t"+gpu+"\t"+full+"\t"+sample+"\t"+discarded+"\t"+failed+"\t"+renderer+"\t"+reason;}
        public void close(){closeDevice(device);device=null;}
    }
    static void axis(float[] in,float[] out,int w,int h,float[] kernel,int dx,int dy,TemporalFusion.Check check,Session session)throws Exception{
        check.check();int[] a=quant(in),k=weights(kernel);safe(a,k);
        int[] sums=session==null?cpu(a,k,w,h,dx,dy,check):session.axis(a,k,w,h,dx,dy,check);
        for(int i=0;i<out.length;i++)out[i]=sums[i]*(1f/(Q*Q));
    }
}
