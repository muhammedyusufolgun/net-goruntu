package com.olgunteknoloji.netgoruntu;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;
public final class SessionCheckpointTest {
 static void require(boolean b,String m){if(!b)throw new AssertionError(m);}
 static void rejected(File file,PublicKey pub)throws Exception{
  boolean fail=false;try{SessionCheckpoint.read(file,pub);}catch(IOException|GeneralSecurityException|SecurityException ex){fail=true;}
  require(fail,"tampered checkpoint accepted");
 }
 public static void main(String[] args)throws Exception{
  File dir=new File(args[0]),dest=new File(dir,"session.chk");KeyPairGenerator gen=KeyPairGenerator.getInstance("EC");gen.initialize(new ECGenParameterSpec("secp256r1"));KeyPair key=gen.generateKeyPair(),other=gen.generateKeyPair();
  byte[] one="case source and frame 123".getBytes(StandardCharsets.UTF_8),two="case source and frame 124".getBytes(StandardCharsets.UTF_8);
  SessionCheckpoint.write(dest,one,key.getPrivate());require(Arrays.equals(one,SessionCheckpoint.read(dest,key.getPublic())),"checkpoint round trip");
  Files.write(new File(dir,"session.chk.tmp").toPath(),new byte[]{1,2,3});require(Arrays.equals(one,SessionCheckpoint.read(dest,key.getPublic())),"incomplete temporary file displaced valid checkpoint");
  SessionCheckpoint.write(dest,two,key.getPrivate());require(Arrays.equals(two,SessionCheckpoint.read(dest,key.getPublic())),"atomic update");
  rejected(dest,other.getPublic());byte[] good=Files.readAllBytes(dest.toPath()),bad=good.clone();bad[12]^=1;Files.write(dest.toPath(),bad);rejected(dest,key.getPublic());
  Files.write(dest.toPath(),Arrays.copyOf(good,good.length-4));rejected(dest,key.getPublic());
  Files.write(dest.toPath(),Arrays.copyOf(good,good.length+1));rejected(dest,key.getPublic());
  String h="a".repeat(64),otherHash="b".repeat(64);
  SessionCheckpoint.Anchor anchor=new SessionCheckpoint.Anchor(2,h);
  anchor.observe(1,otherHash);anchor.observe(2,h);anchor.observe(3,otherHash);anchor.requireSeen();
  boolean shortRejected=false;try{SessionCheckpoint.Anchor a=new SessionCheckpoint.Anchor(2,h);a.observe(1,otherHash);a.requireSeen();}catch(SecurityException ex){shortRejected=true;}
  require(shortRejected,"truncation before last signed anchor accepted");
  boolean mismatchRejected=false;try{new SessionCheckpoint.Anchor(2,h).observe(2,otherHash);}catch(SecurityException ex){mismatchRejected=true;}
  require(mismatchRejected,"modified anchor accepted");
  System.out.println("PASS rolling signed audit anchor: valid suffix, truncated prefix and wrong hash.");
  System.out.println("PASS signed session checkpoint: atomic replacement, partial write resilience, wrong key, modified/truncated/trailing-data rejection.");
 }
}
