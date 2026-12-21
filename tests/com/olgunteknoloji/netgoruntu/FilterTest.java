package com.olgunteknoloji.netgoruntu;
import android.graphics.Bitmap;
import java.util.Arrays;
final class FilterTest {
 static Bitmap bitmap(int[] pixels,int w,int h){Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);b.setPixels(pixels,0,w,0,0,w,h);return b;}
 static int[] pixels(Bitmap b){int[] p=new int[b.getWidth()*b.getHeight()];b.getPixels(p,0,b.getWidth(),0,0,b.getWidth(),b.getHeight());return p;}
 static FrameFilters.Settings s(int b,int c,int g,int sh,int n,boolean m,boolean t){return new FrameFilters.Settings(b,c,g,sh,n,m,t);}
 static int gray(int v){return 0xff000000|(v<<16)|(v<<8)|v;}
 static int level(int p){return p&255;}
 static void check(boolean v,String m){if(!v)throw new AssertionError(m);System.out.println("PASS: "+m);}
 public static void main(String[] args){int[] raw={gray(10),gray(20),gray(30),gray(40),gray(120),gray(60),gray(70),gray(80),gray(90)};Bitmap a=bitmap(raw,3,3);
  check(Arrays.equals(raw,pixels(FrameFilters.apply(a,s(0,0,0,0,0,false,false)))),"neutral processing preserves input values");
  check(Arrays.equals(raw,pixels(a)),"source pixels unchanged");
  check(level(pixels(FrameFilters.apply(a,s(20,0,0,0,0,false,false)))[0])>10,"brightness increases dark values");
  check(level(pixels(FrameFilters.apply(a,s(0,0,50,0,0,false,false)))[0])>10,"gamma lifts dark values");
  Bitmap color=bitmap(new int[]{0xffef1234},1,1);int p=pixels(FrameFilters.apply(color,s(0,0,0,0,0,true,false)))[0];check(((p>>16)&255)==((p>>8)&255)&&((p>>8)&255)==(p&255),"grayscale equal channels");
  int[] noise={gray(100),gray(100),gray(100),gray(100),gray(135),gray(100),gray(100),gray(100),gray(100)};Bitmap noisy=bitmap(noise,3,3);
  check(level(pixels(FrameFilters.apply(noisy,s(0,0,0,0,100,false,false)))[4])<135,"noise reduction diminishes local spike");
  check(level(pixels(FrameFilters.apply(noisy,s(0,0,0,100,0,false,false)))[4])>135,"sharpening enhances local edge");
  int[] flat=new int[25];Arrays.fill(flat,gray(100));int[] edge=flat.clone();edge[12]=gray(180);check(FrameFilters.sharpScore(bitmap(edge,5,5))>FrameFilters.sharpScore(bitmap(flat,5,5)),"relative sharpness scores edges");
  check(pixels(FrameFilters.apply(a,s(100,100,100,100,100,false,true))).length==9,"extreme settings maintain valid dimensions");
  System.out.println("9/9 checks passed");
 }
}
