package com.olgunteknoloji.netgoruntu;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** Minimal streaming Matroska muxer for uncompressed I420 samples and exact 100-us PTS. */
final class TemporalMatroska {
    static final long TICKS_PER_SECOND=10000;
    final OutputStream out;final int width,height,bytes,tracks;long last=-1;
    TemporalMatroska(OutputStream out,int w,int h,int tracks,double fps)throws IOException{
        if(tracks<1||tracks>2)throw new IOException("Track count");
        this.out=out;width=w;height=h;bytes=TemporalFusion.size(w,h);this.tracks=tracks;
        out.write(master(0x1a45dfa3,uint(0x4286,1),uint(0x42f7,1),uint(0x42f2,4),uint(0x42f3,8),str(0x4282,"matroska"),uint(0x4287,4),uint(0x4285,2)));
        id(out,0x18538067);out.write(new byte[]{1,-1,-1,-1,-1,-1,-1,-1});
        out.write(master(0x1549a966,uint(0x2ad7b1,100000),str(0x4d80,"Net Goruntu"),str(0x5741,"Net Goruntu")));
        byte[][] entries=new byte[tracks][];
        for(int j=0;j<tracks;j++)entries[j]=master(0xae,uint(0xd7,j+1),uint(0x73c5,j+1),uint(0x83,1),
            str(0x86,"V_UNCOMPRESSED"),uint(0x23e383,Math.max(1,Math.round(1e9/fps))),
            master(0xe0,uint(0xb0,w),uint(0xba,h),element(0x2eb524,new byte[]{'I','4','2','0'})));
        out.write(master(0x1654ae6b,entries));out.flush();
    }
    static int length(long n){int k=1;while(k<8&&(n>>>(k*8))!=0)k++;return k;}
    static void number(OutputStream out,long n,int k)throws IOException{for(int i=k-1;i>=0;i--)out.write((int)(n>>>(i*8))&255);}
    static void id(OutputStream out,long n)throws IOException{number(out,n,length(n));}
    static int vlen(long n){int k=1;while(k<8&&n>=((1L<<(7*k))-1))k++;return k;}
    static void vint(OutputStream out,long n)throws IOException{int k=vlen(n);number(out,n|(1L<<(7*k)),k);}
    static byte[] element(long id,byte[] payload)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();id(b,id);vint(b,payload.length);b.write(payload);return b.toByteArray();}
    static byte[] uint(long id,long n)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();number(b,n,length(n));return element(id,b.toByteArray());}
    static byte[] str(long id,String s)throws IOException{return element(id,s.getBytes(StandardCharsets.UTF_8));}
    static byte[] master(long id,byte[]... children)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();for(byte[] c:children)b.write(c);return element(id,b.toByteArray());}
    void frame(long ticks,byte[]... samples)throws IOException{
        if(ticks<0||ticks<=last||samples.length!=tracks)throw new IOException("Çok kare zaman sırası geçersiz");
        for(byte[] a:samples)if(a.length!=bytes)throw new IOException("Çok kare boyutu geçersiz");
        byte[] ts=uint(0xe7,ticks);long payload=(long)ts.length+tracks*(1L+vlen(bytes+4L)+bytes+4L);
        id(out,0x1f43b675);vint(out,payload);out.write(ts);
        for(int j=0;j<tracks;j++){
            id(out,0xa3);vint(out,bytes+4L);out.write(new byte[]{(byte)(0x81+j),0,0,(byte)0x80});out.write(samples[j]);
        }
        last=ticks;
    }
}
