package com.olgunteknoloji.netgoruntu;

import java.util.*;

public final class ComputeBackendTest {
    static void require(boolean condition,String msg){if(!condition)throw new AssertionError(msg);}
    static final class Fake implements ComputeBackend.Device {
        final int failAt,failIndex;int calls;boolean closed;
        Fake(int failAt){this(failAt,0);}
        Fake(int failAt,int failIndex){this.failAt=failAt;this.failIndex=failIndex;}
        public String description(){return "test device";}
        public int[] axis(int[] a,int[] k,int w,int h,int dx,int dy)throws Exception{
            int[] out=ComputeBackend.cpu(a,k,w,h,dx,dy,()->{});
            if(++calls==failAt)out[failIndex]++;
            return out;
        }
        public void close(){closed=true;}
    }
    public static void main(String[] args)throws Exception{
        if(args.length>0&&args[0].equals("--shader")){System.out.print(ComputeBackend.SHADER);return;}
        int w=120,h=80;
        byte[] a=new byte[TemporalFusion.size(w,h)];Arrays.fill(a,(byte)128);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)a[y*w+x]=(byte)(40+((x/5+y/8)%2)*95+(x%5)*8);
        byte[] before=a.clone();TemporalFusion.Area roi=TemporalFusion.Area.full(w,h);
        int flags=Restoration.AUTO|DetailMode.HORIZONTAL|DetailMode.BLUR7;
        Restoration.Output baseline=Restoration.restore(a,w,h,roi,flags,1,90,4,()->{});
        final Fake good=new Fake(-1);
        try(ComputeBackend.Session s=new ComputeBackend.Session(ComputeBackend.GPU,()->good)){
            Restoration.Output o=Restoration.restore(a,w,h,roi,flags,1,90,4,()->{},s);
            require(Arrays.equals(baseline.pixels,o.pixels),"GPU output mismatch");
            require(s.gpu.get()>16&&s.full.get()>0&&s.sample.get()>0&&!s.failed,"GPU validation not used");
            require(Arrays.equals(a,before),"source edited");
        }require(good.closed,"GPU not released");
        // Corruption after self-test, including in a sampled pass, must discard the frame's GPU result.
        for(int fail:new int[]{2,5,12}){
            Fake bad=new Fake(fail);
            try(ComputeBackend.Session s=new ComputeBackend.Session(ComputeBackend.GPU,()->bad)){
                Restoration.Output o=Restoration.restore(a,w,h,roi,flags,1,90,4,()->{},s);
                require(Arrays.equals(baseline.pixels,o.pixels),"fallback not bit exact");
                require(s.failed&&bad.closed&&s.cpu.get()>0&&s.gpu.get()==0,"fallback not recorded");
                int calls=bad.calls;Restoration.restore(a,w,h,roi,flags,1,90,4,()->{},s);require(calls==bad.calls,"failed backend reopened");
            }
        }
        for(int mode:new int[]{ComputeBackend.AUTO,ComputeBackend.CPU}){
            try(ComputeBackend.Session s=new ComputeBackend.Session(mode,()->{throw new AssertionError("GPU opened unexpectedly");})){
                Restoration.Output o=Restoration.restore(a,w,h,roi,flags,1,90,4,()->{},s);
                require(s.cpu.get()>0&&Arrays.equals(baseline.pixels,o.pixels),"CPU selection");
            }
        }
        // In strict mode even a corruption outside the 68 sample locations must be detected.
        Fake strict=new Fake(-1);
        try(ComputeBackend.Session s=new ComputeBackend.Session(ComputeBackend.GPU_FULL,()->strict)){
            Restoration.Output o=Restoration.restore(a,w,h,roi,flags,1,90,4,()->{},s);
            require(Arrays.equals(baseline.pixels,o.pixels)&&s.full.get()==s.gpu.get()&&s.sample.get()==0&&s.gpu.get()>16,"strict validation did not check all passes");
        }
        Fake hidden=new Fake(12,17);
        try(ComputeBackend.Session s=new ComputeBackend.Session(ComputeBackend.GPU_FULL,()->hidden)){
            Restoration.Output o=Restoration.restore(a,w,h,roi,flags,1,90,4,()->{},s);
            require(s.failed&&s.discarded>0&&s.gpu.get()==0&&Arrays.equals(baseline.pixels,o.pixels),"strict hidden corruption not recovered");
        }
        require(ComputeBackend.preferGpu(100,85)&&!ComputeBackend.preferGpu(100,86)&&!ComputeBackend.preferGpu(100,0),"auto speed margin");
        require(ComputeBackend.cycle(ComputeBackend.GPU)==ComputeBackend.GPU_FULL&&ComputeBackend.cycle(ComputeBackend.GPU_FULL)==ComputeBackend.AUTO,"backend cycle");
        require(ComputeBackend.validationPolicy(ComputeBackend.GPU_FULL).contains("every_gpu_pass_full"),"recipe policy");
        Fake probe=new Fake(-1);final double[] progress={-1};
        ComputeBackend.Diagnostic d=ComputeBackend.diagnose(()->probe,()->{},(f,l)->{require(f>=progress[0],"progress regressed");progress[0]=f;});
        require(d.available&&d.rows.size()==4&&probe.closed&&progress[0]==1,"diagnostic success");
        for(ComputeBackend.Measure m:d.rows)require(m.checks==5&&m.cpuNs>0&&m.gpuNs>0,"incomplete diagnostic timings");
        Fake probeBad=new Fake(11,17);
        d=ComputeBackend.diagnose(()->probeBad,()->{},(f,l)->{});
        require(!d.available&&probeBad.closed&&d.rows.size()==4&&d.rows.get(0).gpuNs>0&&d.rows.get(1).gpuNs==-1&&d.rows.get(3).gpuNs==-1,"diagnostic failure recovery");
        d=ComputeBackend.diagnose(()->{throw new IllegalStateException("unsupported");},()->{},(f,l)->{});
        require(!d.available&&d.rows.size()==4&&d.reason.contains("unsupported"),"unsupported GPU diagnostic");
        Fake cancelling=new Fake(-1);final boolean[] cancel={false};boolean stopped=false;
        try{ComputeBackend.diagnose(()->cancelling,()->{if(cancel[0])throw new java.io.IOException("cancel");},(f,l)->{if(f>=.2)cancel[0]=true;});}
        catch(java.io.IOException e){stopped=true;}require(stopped&&cancelling.closed,"cancelled diagnostic leaked GPU");
        System.out.println("PASS full-pixel validation, hidden corruption fallback, 15% auto margin, diagnostic success/unsupported/mismatch/cancellation");
        // Device calibration is reusable only within the same driver/observed thermal state and TTL.
        final int[] thermal={0};final long[] time={10000};
        ComputeBackend.Control control=new ComputeBackend.Control(()->thermal[0],()->time[0]);
        Fake calibratedDevice=new Fake(-1);
        ComputeBackend.Diagnostic calibrated=ComputeBackend.diagnose(()->calibratedDevice,()->{},(f,l)->{},control);
        require(calibrated.calibrated&&calibrated.thermalBefore==0&&calibrated.thermalAfter==0&&control.lookup("test device",0,128,31)!=null,"diagnostic cache not seeded");
        require(control.lookup("test device",0,256,7)!=null,"diagnostic short kernel measurement lost");
        // Deterministic policy inputs, not invented device speed measurements.
        control.remember("test device",0,0,new ComputeBackend.Measure(128,31,1000,500,5));
        Fake reuse=new Fake(-1);
        try(ComputeBackend.Session session=new ComputeBackend.Session(ComputeBackend.AUTO,()->reuse,control)){
            session.prepare(16384,()->{});
            require(session.active()&&reuse.calls==4&&session.reason.contains("önbelleği"),"cached automatic GPU decision or startup selftest");
        }
        control.remember("test device",0,0,new ComputeBackend.Measure(128,31,1000,950,5));
        Fake reuseCpu=new Fake(-1);
        try(ComputeBackend.Session session=new ComputeBackend.Session(ComputeBackend.AUTO,()->reuseCpu,control)){
            session.prepare(16384,()->{});
            require(!session.active()&&reuseCpu.calls==4&&reuseCpu.closed&&session.reason.contains("CPU seçildi"),"cached CPU decision");
        }
        require(control.lookup("other renderer",0,128,31)==null,"renderer mismatch reused");
        control.remember("test device",0,0,new ComputeBackend.Measure(128,31,1000,500,5));
        time[0]+=ComputeBackend.CALIBRATION_TTL_NS;
        require(control.lookup("test device",0,128,31)==null,"expired cache reused");
        control.remember("test device",0,0,new ComputeBackend.Measure(128,31,1000,500,5));
        thermal[0]=1;control.status();thermal[0]=0;control.status();
        require(control.lookup("test device",0,128,31)==null,"transient observed thermal change did not invalidate cache");
        thermal[0]=-1;control.status();require(!control.remember("test device",-1,-1,new ComputeBackend.Measure(128,31,1000,500,5)),"unknown thermal cached");
        // Severe heat before GPU initialization: never open the GPU.
        thermal[0]=3;
        try(ComputeBackend.Session session=new ComputeBackend.Session(ComputeBackend.GPU_FULL,()->{throw new AssertionError("hot GPU opened");},control)){
            Restoration.Output o=Restoration.restore(a,w,h,roi,flags,1,90,4,()->{},session);
            require(session.cpu.get()>0&&session.gpu.get()==0&&Arrays.equals(baseline.pixels,o.pixels)&&session.reason.contains("Termal"),"severe thermal CPU path");
        }
        thermal[0]=0;
        final int[] gpuCalls={0};final boolean[] closed={false};
        ComputeBackend.Factory heat=()->new ComputeBackend.Device(){
            public String description(){return "test device";}
            public int[] axis(int[] v,int[] k,int x,int y,int dx,int dy)throws Exception{
                int[] out=ComputeBackend.cpu(v,k,x,y,dx,dy,()->{});
                if(++gpuCalls[0]==12)thermal[0]=3;return out;
            }
            public void close(){closed[0]=true;}
        };
        try(ComputeBackend.Session session=new ComputeBackend.Session(ComputeBackend.GPU_FULL,heat,control)){
            Restoration.Output o=Restoration.restore(a,w,h,roi,flags,1,90,4,()->{},session);
            require(closed[0]&&session.failed&&session.discarded>0&&session.gpu.get()==0&&Arrays.equals(baseline.pixels,o.pixels),"mid-frame thermal fallback");
        }
        thermal[0]=4;boolean critical=false;
        try(ComputeBackend.Session session=new ComputeBackend.Session(ComputeBackend.CPU,null,control)){
            Restoration.restore(a,w,h,roi,flags,1,90,4,()->{},session);
        }catch(ComputeBackend.ThermalStop e){critical=true;}
        require(critical&&Arrays.equals(a,before),"critical heat did not abort cleanly");
        critical=false;try{ComputeBackend.diagnose(()->{throw new AssertionError("critical GPU opened");},()->{},(f,l)->{},control);}catch(ComputeBackend.ThermalStop e){critical=true;}
        require(critical,"critical diagnostic did not stop");
        System.out.println("PASS calibration lifetime, renderer and thermal invalidation, mandatory startup selftest, hot GPU refusal, mid-frame CPU retry, critical abort");
        boolean bound=false;try{ComputeBackend.safe(new int[]{Integer.MAX_VALUE},new int[]{2});}catch(IllegalArgumentException e){bound=true;}require(bound,"overflow guard");
        System.out.println("PASS exact CPU/GPU test backend, signed Q10, init/dispatch verification, full-frame CPU retry, resource release, CPU/Auto selection");
    }
}
