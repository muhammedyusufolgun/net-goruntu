package com.olgunteknoloji.netgoruntu;
import java.util.*;
public final class SRTest {
 static final int W=128,H=80,HW=2*W,HH=2*H;
 static final TemporalFusion.Area ROI=new TemporalFusion.Area(30,20,98,60);
 static byte[] truth(){
  byte[] y=new byte[HW*HH];for(int i=0;i<HH;i++)for(int j=0;j<HW;j++){
   double v=115+20*Math.sin(j*.09)+16*Math.cos(i*.13)+12*Math.sin((i+j)*.11);
   if(j>=68&&j<186&&i>=49&&i<108){v=185;if(j%15<4||i%19<4)v=65;}
   y[i*HW+j]=(byte)Math.max(16,Math.min(235,(int)Math.round(v)));
  }return y;
 }
 static byte[] observation(float[] truth,int dx,int dy,int seed){
  byte[] out=new byte[TemporalFusion.size(W,H)];Random rnd=new Random(seed);
  for(int i=0;i<H;i++)for(int j=0;j<W;j++){
   float sum=0;for(int y=0;y<2;y++)for(int x=0;x<2;x++){
    int px=Math.max(0,Math.min(HW-1,j*2+x-dx)),py=Math.max(0,Math.min(HH-1,i*2+y-dy));
    sum+=truth[py*HW+px];
   }
   out[i*W+j]=(byte)Math.round(sum/4+rnd.nextInt(3)-1);
  }Arrays.fill(out,W*H,out.length,(byte)128);return out;
 }
 static double mse(byte[] a,byte[] b){double s=0;int n=0;for(int y=ROI.t*2;y<ROI.b*2;y++)for(int x=ROI.l*2;x<ROI.r*2;x++){
  int j=y*HW+x,d=(a[j]&255)-(b[j]&255);s+=d*d;n++;
 }return s/n;}
 public static void main(String[] args)throws Exception{
  byte[] truth=truth();float[] in=new float[HW*HH],opt=new float[in.length],tmp=new float[in.length];for(int i=0;i<in.length;i++)in[i]=truth[i]&255;
  SuperResolution.blur(in,opt,tmp,HW,HH,100);
  List<byte[]> frames=Arrays.asList(observation(opt,-9,-7,1),observation(opt,-5,2,2),observation(opt,0,0,3),observation(opt,5,-3,4),observation(opt,9,7,5));
  TemporalFusion.Result fused=TemporalFusion.fuse(frames,2,W,H,ROI,()->{});
  TemporalFusion.Result restored=SuperResolution.restore(frames,2,W,H,ROI,fused,100,0,()->{});
  System.out.println("Original 2x MSE "+mse(SuperResolution.upscale(frames.get(2),W,H),truth));
  System.out.println("Fusion 2x MSE "+mse(SuperResolution.upscale(fused.pixels,W,H),truth));
  double baseline=mse(SuperResolution.upscale(fused.pixels,W,H),truth),actual=mse(restored.pixels,truth);
  System.out.println("Restored MSE "+actual+" "+restored.summary(2));
  if(!(actual<baseline*.80&&restored.srTiles>0&&restored.srX>0&&restored.srY>0))throw new AssertionError("fractional phase reconstruction failed");
  byte[] base=SuperResolution.upscale(fused.pixels,W,H);
  for(int y=0;y<HH;y++)for(int x=0;x<HW;x++)if(x<ROI.l*2||x>=ROI.r*2||y<ROI.t*2||y>=ROI.b*2)
      if(base[y*HW+x]!=restored.pixels[y*HW+x])throw new AssertionError("outside ROI changed");
  if(!Arrays.equals(Arrays.copyOfRange(base,HW*HH,base.length),Arrays.copyOfRange(restored.pixels,HW*HH,restored.pixels.length)))throw new AssertionError("chroma reconstruction modified");
  TemporalFusion.Result again=SuperResolution.restore(frames,2,W,H,ROI,fused,100,0,()->{});
  if(!Arrays.equals(again.pixels,restored.pixels))throw new AssertionError("non-deterministic");
  List<byte[]> identical=Arrays.asList(frames.get(2),frames.get(2),frames.get(2),frames.get(2),frames.get(2));
  TemporalFusion.Result same=TemporalFusion.fuse(identical,2,W,H,ROI,()->{});
  TemporalFusion.Result fallback=SuperResolution.restore(identical,2,W,H,ROI,same,100,0,()->{});
  if(fallback.srTiles!=0||!Arrays.equals(fallback.pixels,SuperResolution.upscale(same.pixels,W,H)))throw new AssertionError("no-phase fallback failed");
  System.out.println("PASS no-phase fallback, determinism, outside ROI and chroma isolation; synthetic ground truth only.");
 }
}
