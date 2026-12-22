package com.olgunteknoloji.netgoruntu;

import java.util.Arrays;
import java.util.Locale;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

/** Bounded, signed integer convolution shared by CPU and GLES 3.1. */
strictfp final class ComputeBackend {
    static final int AUTO=0, CPU=1, GPU=2, GPU_FULL=3, Q=1024, MIN_GPU_PIXELS=16384;
    static String label(int mode){return mode==CPU?"CPU":mode==GPU?"GPU":mode==GPU_FULL?"GPU / Tam kontrol":"Otomatik";}
    static int cycle(int mode){return (mode+1)%4;}
    static String validationPolicy(int mode){
        return mode==CPU?"cpu_only":mode==GPU_FULL?"startup_exact_selftest; every_gpu_pass_full; failed_frame_recomputed_on_cpu":"startup_exact_selftest; first_and_every_16th_pass_full; other_passes_68_samples; failed_frame_recomputed_on_cpu";
    }
    static final int THERMAL_UNKNOWN=-1, THERMAL_SEVERE=3, THERMAL_CRITICAL=4;
    static final long CALIBRATION_TTL_NS=5L*60*1_000_000_000L;
    static String thermalLabel(int status){
        switch(status){case 0:return "Normal";case 1:return "Hafif";case 2:return "Orta";case 3:return "Ciddi";case 4:return "Kritik";case 5:return "Acil";case 6:return "Kapatma";default:return "Bilinmiyor";}
    }
    static final class ThermalStop extends IOException {ThermalStop(int status){super("Cihaz termal durumu "+thermalLabel(status)+". Kurtarma işlemi durduruldu; cihaz soğuduktan sonra yeniden deneyin.");}}
    /** Process-local timing cache. No video data or identifiers are stored. */
    static final class Control {
        private final IntSupplier thermal;private final LongSupplier clock;
        private static final class Entry {
            final String renderer;final int status;final long time;final Measure measure;
            Entry(String renderer,int status,long time,Measure measure){this.renderer=renderer;this.status=status;this.time=time;this.measure=measure;}
        }
        private final HashMap<String,Entry> entries=new HashMap<>();private boolean observed;private int lastStatus=-1;private long generation;
        Control(IntSupplier thermal){this(thermal,System::nanoTime);}
        Control(IntSupplier thermal,LongSupplier clock){this.thermal=thermal;this.clock=clock;}
        synchronized int status(){
            int current=-1;
            try{int v=thermal==null?-1:thermal.getAsInt();if(v>=0&&v<=6)current=v;}catch(RuntimeException|LinkageError ignored){}
            if(!observed||lastStatus!=current){observed=true;lastStatus=current;generation++;entries.clear();}
            return current;
        }
        synchronized long generation(){return generation;}
        synchronized void clear(){entries.clear();}
        int checkCritical()throws ThermalStop{
            int status=status();if(status>=THERMAL_SEVERE)clear();
            if(status>=THERMAL_CRITICAL)throw new ThermalStop(status);return status;
        }
        int checkGpu()throws ThermalStop,Failure{
            int status=checkCritical();if(status>=THERMAL_SEVERE)throw new Failure("Termal durum: "+thermalLabel(status)+"; GPU kapatıldı",false);return status;
        }
        private String key(int size,int taps){return size+":"+taps;}
        synchronized Measure lookup(String renderer,int status,int size,int taps){
            if(status<0||status>=THERMAL_SEVERE)return null;
            String key=key(size,taps);Entry e=entries.get(key);
            if(e==null)return null;
            long age=clock.getAsLong()-e.time;
            if(!e.renderer.equals(renderer)||e.status!=status||age<0||age>=CALIBRATION_TTL_NS){entries.remove(key);return null;}
            return e.measure;
        }
        synchronized boolean remember(String renderer,int initial,int current,Measure m){
            if(renderer.isEmpty()||initial<0||initial>=THERMAL_SEVERE||initial!=current||m.checks!=5||m.cpuNs<=0||m.gpuNs<=0)return false;
            if(entries.size()>=8&&!entries.containsKey(key(m.size,m.taps)))entries.clear();
            entries.put(key(m.size,m.taps),new Entry(renderer,current,clock.getAsLong(),m));return true;
        }
        synchronized boolean rememberDiagnostic(Diagnostic d,int initial,int current,long startGeneration){
            clear();
            if(!d.available||d.rows.size()!=4||initial<0||initial!=current||current>=THERMAL_SEVERE||generation!=startGeneration)return false;
            boolean ok=true;for(Measure m:d.rows)ok&=remember(d.renderer,initial,current,m);
            if(!ok)clear();return ok;
        }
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
        final ArrayList<Measure> rows=new ArrayList<>();String renderer="",reason="";long setupNs=-1;boolean available,calibrated;int thermalBefore=-1,thermalAfter=-1;
        String summary(){
            StringBuilder b=new StringBuilder(available?"GPU doğrulaması: BAŞARILI":"GPU doğrulaması: CPU tercih edilmeli");
            if(!renderer.isEmpty())b.append("\n").append(renderer);
            b.append("\nTermal durum: ").append(thermalLabel(thermalBefore)).append(" → ").append(thermalLabel(thermalAfter));
            if(setupNs>=0)b.append("\nGPU hazırlık ve öz test: ").append(ms(setupNs));
            if(!reason.isEmpty())b.append("\n").append(reason);
            b.append("\n\nMedyan çekirdek süresi (GPU aktarımı dahil):");
            for(Measure m:rows)b.append("\n").append(m.summary());
            b.append("\n\n").append(calibrated?"Ölçüm otomatik seçimde 5 dakika kullanılabilir.":"Ölçüm önbelleğe alınmadı; otomatik seçim yeniden ölçer.").append("\nOtomatik: küçük alanda CPU; diğerlerinde ölçümde GPU süresi CPU’dan en az %15 düşükse GPU seçilir. Bu kısa sentetik test tüm video hızını, termal kararlılığı veya plaka okunabilirliğini garanti etmez.");
            return b.toString();
        }
    }
    private static int[] gpuAxis(Device device,int[] a,int[] k,int w,int h,int dx,int dy,Control control)throws Exception{
        if(control!=null)control.checkGpu();
        int[] out=device.axis(a,k,w,h,dx,dy);
        if(control!=null){
            try{control.checkGpu();}catch(Failure e){throw new Failure(e.getMessage(),true);}
        }
        return out;
    }
    static void selfTest(Device device,TemporalFusion.Check check)throws Exception{selfTest(device,check,null);}
    static void selfTest(Device device,TemporalFusion.Check check,Control control)throws Exception{
        int w=37,h=19;int[] a=fixture(w,h),k=testKernel(31);safe(a,k);
        for(int[] d:DIRECTIONS){
            check.check();int[] out=gpuAxis(device,a,k,w,h,d[0],d[1],control);check.check();
            if(!verify(a,k,w,h,d[0],d[1],out,true,check))throw new Failure("GPU öz test eşleşmedi");
        }
    }
    static Measure measure(Device device,int size,int taps,TemporalFusion.Check check)throws Exception{return measure(device,size,taps,check,null);}
    static Measure measure(Device device,int size,int taps,TemporalFusion.Check check,Control control)throws Exception{
        int[] a=fixture(size,size),k=testKernel(taps);safe(a,k);
        long[] cpuTimes=new long[4],gpuTimes=new long[4];
        // Warmup per backend. Verify warmup too; do not accept a corrupted result.
        int[] expected=cpu(a,k,size,size,1,0,check);
        if(device!=null){check.check();if(!Arrays.equals(expected,gpuAxis(device,a,k,size,size,1,0,control)))throw new Failure("GPU ısınma testi eşleşmedi");}
        // Measure four orientations, alternating CPU/GPU order to reduce warmup bias.
        // Each timed GPU result is compared in full after timing (including transfer).
        for(int i=0;i<DIRECTIONS.length;i++){
            int dx=DIRECTIONS[i][0],dy=DIRECTIONS[i][1];check.check();
            int[] actual=null;long start;
            if(device!=null&&i%2==1){start=System.nanoTime();actual=gpuAxis(device,a,k,size,size,dx,dy,control);gpuTimes[i]=Math.max(1,System.nanoTime()-start);check.check();}
            start=System.nanoTime();expected=cpu(a,k,size,size,dx,dy,check);cpuTimes[i]=Math.max(1,System.nanoTime()-start);
            if(device!=null&&i%2==0){check.check();start=System.nanoTime();actual=gpuAxis(device,a,k,size,size,dx,dy,control);gpuTimes[i]=Math.max(1,System.nanoTime()-start);check.check();}
            if(device!=null&&!Arrays.equals(expected,actual))throw new Failure("GPU ölçüm eşleşmedi: "+size+"×"+size+" / yön "+i);
        }
        return new Measure(size,taps,median(cpuTimes),device==null?-1:median(gpuTimes),device==null?0:5);
    }
    static Diagnostic diagnose(Factory factory,TemporalFusion.Check check,DiagnosticProgress progress)throws Exception{return diagnose(factory,check,progress,null);}
    static Diagnostic diagnose(Factory factory,TemporalFusion.Check check,DiagnosticProgress progress,Control control)throws Exception{
        Diagnostic result=new Diagnostic();Device d=null;
        long initialGeneration=-1;if(control!=null){control.clear();result.thermalBefore=control.checkCritical();initialGeneration=control.generation();}

        try{
            progress.update(0,"GPU desteği denetleniyor");check.check();
            if(factory!=null&&result.thermalBefore<THERMAL_SEVERE){
                long start=System.nanoTime();
                try{d=factory.open();result.renderer=clean(d.description());selfTest(d,check,control);result.setupNs=System.nanoTime()-start;result.available=true;}
                catch(ThermalStop e){throw e;}
                catch(Exception|LinkageError e){check.check();result.reason=clean(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());closeDevice(d);d=null;}
            }else result.reason=result.thermalBefore>=THERMAL_SEVERE?"Termal durum: "+thermalLabel(result.thermalBefore)+"; GPU test edilmedi":"GPU erişimi yok";
            int[] sizes={64,128,256,256},taps={31,31,31,7};
            for(int i=0;i<sizes.length;i++){
                check.check();if(control!=null)control.checkCritical();progress.update((i+1)/5.0,"Cihaz testi "+sizes[i]+"×"+sizes[i]+" • "+taps[i]+" tap");
                try{result.rows.add(measure(d,sizes[i],taps[i],check,control));}
                catch(ThermalStop e){throw e;}
                catch(Exception|LinkageError e){
                    check.check();if(d==null)throw e;
                    result.available=false;result.reason=clean(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());
                    closeDevice(d);d=null;result.rows.add(measure(null,sizes[i],taps[i],check));
                }
            }
            check.check();if(control!=null){result.thermalAfter=control.checkCritical();result.calibrated=control.rememberDiagnostic(result,result.thermalBefore,result.thermalAfter,initialGeneration);}progress.update(1,"Cihaz testi tamamlandı");return result;
        }finally{closeDevice(d);}
    }
    private static void closeDevice(Device d){if(d!=null)try{d.close();}catch(RuntimeException|LinkageError ignored){}}
    static final class Failure extends Exception {final boolean dispatched;Failure(String message){this(message,true);}Failure(String message,boolean dispatched){super(message);this.dispatched=dispatched;}}
    static final class Session implements AutoCloseable {
        final int requested; final Factory factory;final Control control;
        Device device; boolean attempted,failed; String reason="",renderer="";
        int sequence,discarded;final AtomicInteger cpu=new AtomicInteger(),gpu=new AtomicInteger(),full=new AtomicInteger(),sample=new AtomicInteger();
        Session(int requested,Factory factory){this(requested,factory,null);}
        Session(int requested,Factory factory,Control control){this.requested=requested;this.factory=factory;this.control=control;}
        void beginFrame(){cpu.set(0);gpu.set(0);full.set(0);sample.set(0);discarded=0;}
        boolean active(){return device!=null;}
        void prepare(long area,TemporalFusion.Check check)throws Exception{
            int thermal=control==null?THERMAL_UNKNOWN:control.checkCritical();
            if(thermal>=THERMAL_SEVERE&&requested!=CPU){
                if(device!=null){failed=true;close();}
                attempted=true;reason="Termal durum: "+thermalLabel(thermal)+"; CPU seçildi";return;
            }
            if(attempted||requested==CPU)return;
            if(requested==AUTO&&area<MIN_GPU_PIXELS){reason="küçük alan";return;}
            attempted=true;reason="";
            if(factory==null){reason="GPU erişimi yok";return;}
            check.check();
            try{
                device=factory.open();renderer=clean(device.description());
                selfTest(device,check,control);
                if(requested==AUTO){
                    int size=area<65536?128:256;
                    // Do not reuse a stale timing when thermals or driver changed. The real
                    // GLES startup self-test is required on every new context regardless.
                    int current=control==null?THERMAL_UNKNOWN:control.checkGpu();
                    long generation=control==null?-1:control.generation();
                    Measure cached=control==null?null:control.lookup(renderer,current,size,31);
                    Measure m=cached!=null?cached:measure(device,size,31,check,control);
                    if(cached==null&&control!=null){int end=control.checkGpu();if(generation==control.generation())control.remember(renderer,current,end,m);}
                    reason=(cached==null?"Yeni ölçüm • ":"Cihaz ölçümü önbelleği • ")+m.summary();
                    if(!preferGpu(m.cpuNs,m.gpuNs)){reason="CPU seçildi (GPU hız farkı yetersiz) • "+reason;close();}
                }
            }catch(ThermalStop e){close();throw e;}
            catch(Exception|LinkageError e){failed=true;reason=clean(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());if(control!=null)control.clear();close();}
            check.check();
        }
        void fallback(Failure e){discarded=gpu.get()+(e.dispatched?1:0);gpu.set(0);cpu.set(0);full.set(0);sample.set(0);failed=true;reason=clean(e.getMessage());if(control!=null)control.clear();close();}
        int[] axis(int[] a,int[] k,int w,int h,int dx,int dy,TemporalFusion.Check check)throws Exception{
            if(control!=null)control.checkCritical();
            if(device==null){cpu.incrementAndGet();int[] out=cpu(a,k,w,h,dx,dy,check);if(control!=null)control.checkCritical();return out;}
            check.check();int[] out;
            try{out=gpuAxis(device,a,k,w,h,dx,dy,control);}catch(ThermalStop|Failure e){throw e;}catch(Exception|LinkageError e){throw new Failure("GPU işlem hatası: "+clean(e.getMessage()));}
            check.check();boolean exhaustive=(sequence++%16)==0||requested==GPU_FULL;
            if(!verify(a,k,w,h,dx,dy,out,exhaustive,check))throw new Failure("GPU/CPU doğrulama uyuşmazlığı");
            gpu.incrementAndGet();if(exhaustive)full.incrementAndGet();else sample.incrementAndGet();
            return out;
        }
        String actual(){return gpu.get()>0?(cpu.get()>0?"GPU+CPU":"GPU"):cpu.get()>0?"CPU":"—";}
        String thermal(){return control==null?"Bilinmiyor":thermalLabel(control.status());}
        String summary(){return "İşlemci: "+actual()+" • GPU "+gpu+" / CPU "+cpu+" geçiş • Tam "+full+" / Örnek "+sample+" • Termal: "+thermal()+(failed?" • CPU dönüşü: "+reason:reason.isEmpty()?"":" • "+reason);}
        String tsv(){return actual()+"\t"+cpu+"\t"+gpu+"\t"+full+"\t"+sample+"\t"+discarded+"\t"+failed+"\t"+renderer+"\t"+reason+"\t"+thermal();}
        public void close(){closeDevice(device);device=null;}
    }
    static void axis(float[] in,float[] out,int w,int h,float[] kernel,int dx,int dy,TemporalFusion.Check check,Session session)throws Exception{
        check.check();int[] a=quant(in),k=weights(kernel);safe(a,k);
        int[] sums=session==null?cpu(a,k,w,h,dx,dy,check):session.axis(a,k,w,h,dx,dy,check);
        for(int i=0;i<out.length;i++)out[i]=sums[i]*(1f/(Q*Q));
    }
}
