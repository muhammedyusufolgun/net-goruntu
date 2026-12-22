package com.olgunteknoloji.netgoruntu;

import java.io.*;
import java.security.*;

/** Signed, bounded and atomically replaced local checkpoint. A torn temporary file
 * never becomes the current checkpoint. The trusted public key is provided by the device. */
final class SessionCheckpoint {
    static final int MAGIC=0x4e475331, MAX=1024*1024;
    /** A signed checkpoint must occur at exactly its claimed sequence in the verified chain. */
    static final class Anchor {
        final long sequence;final String hash;boolean seen;
        Anchor(long sequence,String hash){
            if(sequence<1||hash==null||!hash.matches("[a-f0-9]{64}"))throw new SecurityException("Günlük kontrol noktası geçersiz.");
            this.sequence=sequence;this.hash=hash;
        }
        void observe(long n,String value){
            if(n==sequence){if(!hash.equals(value))throw new SecurityException("Günlük kontrol noktası uyuşmuyor.");seen=true;}
        }
        void requireSeen(){if(!seen)throw new SecurityException("İmzalı işlem günlüğü eksik veya kısaltılmış.");}
    }
    static void write(File dest,byte[] payload,PrivateKey key)throws Exception{
        if(payload.length==0||payload.length>MAX)throw new IOException("Oturum boyutu geçersiz.");
        Signature signature=Signature.getInstance("SHA256withECDSA");signature.initSign(key);signature.update(payload);byte[] sig=signature.sign();
        File temp=new File(dest.getParentFile(),dest.getName()+".tmp");
        try{
            try(FileOutputStream out=new FileOutputStream(temp);DataOutputStream data=new DataOutputStream(out)){
                data.writeInt(MAGIC);data.writeInt(payload.length);data.write(payload);data.writeInt(sig.length);data.write(sig);data.flush();out.getFD().sync();
            }
            if(!temp.renameTo(dest))throw new IOException("Oturum kaydı yenilenemedi.");
        }finally{if(temp.exists())temp.delete();}
    }
    static byte[] read(File file,PublicKey key)throws Exception{
        if(!file.isFile()||file.length()>MAX+512)throw new IOException("Oturum kaydı boyutu geçersiz.");
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))){
            if(in.readInt()!=MAGIC)throw new IOException("Oturum biçimi geçersiz.");
            int n=in.readInt();if(n<1||n>MAX)throw new IOException("Oturum yükü geçersiz.");
            byte[] data=new byte[n];in.readFully(data);
            int k=in.readInt();if(k<1||k>256)throw new IOException("Oturum imza boyutu geçersiz.");
            byte[] sig=new byte[k];in.readFully(sig);
            if(in.read()!=-1)throw new IOException("Oturum kaydında fazla veri var.");
            Signature s=Signature.getInstance("SHA256withECDSA");s.initVerify(key);s.update(data);
            if(!s.verify(sig))throw new SecurityException("Oturum imzası doğrulanamadı.");
            return data;
        }
    }
}
