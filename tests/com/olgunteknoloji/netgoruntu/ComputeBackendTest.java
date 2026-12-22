package com.olgunteknoloji.netgoruntu;

import java.util.*;

public final class ComputeBackendTest {
    static void require(boolean condition,String msg){if(!condition)throw new AssertionError(msg);}
    static final class Fake implements ComputeBackend.Device {
        final int failAt;int calls;boolean closed;
        Fake(int failAt){this.failAt=failAt;}
        public String description(){return "test device";}
        public int[] axis(int[] a,int[] k,int w,int h,int dx,int dy)throws Exception{
            int[] out=ComputeBackend.cpu(a,k,w,h,dx,dy,()->{});
            if(++calls==failAt)out[0]++;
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
        boolean bound=false;try{ComputeBackend.safe(new int[]{Integer.MAX_VALUE},new int[]{2});}catch(IllegalArgumentException e){bound=true;}require(bound,"overflow guard");
        System.out.println("PASS exact CPU/GPU test backend, signed Q10, init/dispatch verification, full-frame CPU retry, resource release, CPU/Auto selection");
    }
}
