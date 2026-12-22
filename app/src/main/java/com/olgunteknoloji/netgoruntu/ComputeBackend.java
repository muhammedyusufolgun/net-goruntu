package com.olgunteknoloji.netgoruntu;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

/** Bounded, signed integer convolution shared by CPU and GLES 3.1. */
strictfp final class ComputeBackend {
    static final int AUTO=0, CPU=1, GPU=2, Q=1024, MIN_GPU_PIXELS=16384;
    static String label(int mode){return mode==CPU?"CPU":mode==GPU?"GPU":"Otomatik";}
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
                int w=37,h=19;int[] a=new int[w*h],k=new int[31];
                for(int i=0;i<a.length;i++)a[i]=((i*7919)%120001)-60000;
                for(int i=0;i<k.length;i++)k[i]=(i%5-2)*73;
                safe(a,k);
                for(int[] d:new int[][]{{1,0},{0,1},{1,1},{1,-1}}){
                    int[] out=device.axis(a,k,w,h,d[0],d[1]);
                    if(!verify(a,k,w,h,d[0],d[1],out,true,()->{}))throw new IllegalStateException("GPU öz test eşleşmedi");
                }
                if(requested==AUTO){
                    int bw=256,bh=256;int[] bench=new int[bw*bh];
                    for(int i=0;i<bench.length;i++)bench[i]=((i*7919)%120001)-60000;
                    long start=System.nanoTime();int[] expected=cpu(bench,k,bw,bh,1,0,()->{});long cpuNs=System.nanoTime()-start;
                    device.axis(bench,k,bw,bh,1,0); // warm up shader and transfers
                    start=System.nanoTime();int[] measured=device.axis(bench,k,bw,bh,1,0);long gpuNs=System.nanoTime()-start;
                    if(!Arrays.equals(expected,measured))throw new IllegalStateException("GPU ölçüm eşleşmedi");
                    if(gpuNs>=cpuNs){reason="GPU ölçümde daha hızlı değil";close();}
                }
            }catch(Exception|LinkageError e){failed=true;reason=clean(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());close();}
            check.check();
        }
        void fallback(Failure e){discarded=gpu.get()+1;gpu.set(0);cpu.set(0);full.set(0);sample.set(0);failed=true;reason=clean(e.getMessage());close();}
        int[] axis(int[] a,int[] k,int w,int h,int dx,int dy,TemporalFusion.Check check)throws Exception{
            if(device==null){cpu.incrementAndGet();return cpu(a,k,w,h,dx,dy,check);}
            check.check();int[] out;
            try{out=device.axis(a,k,w,h,dx,dy);}catch(Exception|LinkageError e){throw new Failure("GPU işlem hatası: "+clean(e.getMessage()));}
            check.check();boolean exhaustive=(sequence++%16)==0;
            if(!verify(a,k,w,h,dx,dy,out,exhaustive,check))throw new Failure("GPU/CPU doğrulama uyuşmazlığı");
            gpu.incrementAndGet();if(exhaustive)full.incrementAndGet();else sample.incrementAndGet();
            return out;
        }
        String actual(){return gpu.get()>0?(cpu.get()>0?"GPU+CPU":"GPU"):cpu.get()>0?"CPU":"—";}
        String summary(){return "İşlemci: "+actual()+" • GPU "+gpu+" / CPU "+cpu+" geçiş"+(failed?" • CPU dönüşü: "+reason:reason.isEmpty()?"":" • "+reason);}
        String tsv(){return actual()+"\t"+cpu+"\t"+gpu+"\t"+full+"\t"+sample+"\t"+discarded+"\t"+failed+"\t"+renderer+"\t"+reason;}
        public void close(){if(device!=null){try{device.close();}catch(RuntimeException|LinkageError ignored){}finally{device=null;}}}
    }
    static void axis(float[] in,float[] out,int w,int h,float[] kernel,int dx,int dy,TemporalFusion.Check check,Session session)throws Exception{
        check.check();int[] a=quant(in),k=weights(kernel);safe(a,k);
        int[] sums=session==null?cpu(a,k,w,h,dx,dy,check):session.axis(a,k,w,h,dx,dy,check);
        for(int i=0;i<out.length;i++)out[i]=sums[i]*(1f/(Q*Q));
    }
}
