package com.olgunteknoloji.netgoruntu;
import java.io.*;
import java.nio.file.Files;
import java.util.Arrays;
public final class FastSeekTest {
 static void require(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static void main(String[] args)throws Exception {
  File dir=new File(args[0]),ff=new File(args[1]),fp=new File(args[2]);
  File source=new File(dir,"long.mp4"),diag=new File(dir,"seek.log"),idx=new File(dir,"frame-index.bin"),tsv=new File(dir,"frames.tsv"),hashes=new File(dir,FfEngine.FAST_HASH_FILE);
  FfEngine e=new FfEngine(ff,fp);e.begin();
  FfEngine.Meta m=new FfEngine.Meta();m.width=320;m.height=180;m.fps=15;m.duration=16;m.codec="h264";m.container="mov,mp4";
  int total=e.index(source,m,idx,tsv,diag,(f,l)->{});
  require(total==240,"unexpected index count");
  e.buildFrameHashes(source,m,total,hashes,diag,(f,l)->{});
  require(hashes.length()==32L*total,"wrong proof index size");
  File window=new File(dir,"window");require(window.mkdir(),"window");
  require(e.verifiedRange(source,m,idx,hashes,186,192,window,diag),"verified seek rejected valid B-frame source");
  for(int i=0;i<7;i++){
   File direct=new File(dir,"direct.png");e.extract(source,m,186+i,"null",direct,diag);
   require(Arrays.equals(Files.readAllBytes(direct.toPath()),Files.readAllBytes(new File(window,String.format(java.util.Locale.US,"frame-%03d.png",i)).toPath())),"pixel PNG mismatch "+i);
  }
  try(RandomAccessFile f=new RandomAccessFile(hashes,"rw")){f.seek(32L*189);int v=f.read();f.seek(32L*189);f.write(v^1);}
  require(!e.verifiedRange(source,m,idx,hashes,186,192,window,diag),"tampered source hash accepted");
  require(window.listFiles().length==0,"unverified fast output retained");
  FfEngine.PreviewCache cache=new FfEngine.PreviewCache();
  File result=cache.get(e,source,m,189,total,dir,diag),direct=new File(dir,"direct-fallback.png");
  e.extract(source,m,189,"null",direct,diag);
  require(Arrays.equals(Files.readAllBytes(result.toPath()),Files.readAllBytes(direct.toPath())),"ordinal fallback mismatch");
  System.out.println("PASS verified random seek with all 7 exact source frames, digest tampering rejection and exact ordinal fallback.");
 }
}
