package com.olgunteknoloji.netgoruntu;

import android.content.Context;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.*;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.util.*;
import java.util.zip.*;

/** Private case workspace, byte-for-byte import, hash chained and device-signed audit entries. */
final class EvidenceCase {
    static final String VERSION="5.2.0";
    final Context context; final File dir,source,diagnostic,metadata,indexBin,indexTsv,audit,engineVersion,publicKey;
    final String id,name; String operator; String sha256="",sha512="",head="GENESIS"; long sourceBytes=0; int seq=0;
    static final String SESSION="session.chk",STATE="state.chk",ANCHOR="audit-head.chk",KEY_ALIAS="netgoruntu-evidence-v2";
    final PrivateKey signing; final PublicKey verifying; final String certificatePem;
    EvidenceCase(Context c,String name,String operator,boolean temporary)throws Exception {
        this(c,name,operator,temporary,UUID.randomUUID().toString(),false);
    }
    static File caseDirectory(Context c,String id)throws IOException{
        if(id==null||!id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"))throw new IOException("Oturum kimliği geçersiz.");
        File root=new File(c.getFilesDir(),"cases").getCanonicalFile(),dir=new File(root,id).getCanonicalFile();
        if(!root.equals(dir.getParentFile())||!id.equals(dir.getName()))throw new IOException("Oturum yolu geçersiz.");return dir;
    }
    static KeyStore keys(boolean create)throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(!ks.containsAlias(KEY_ALIAS)){
            if(!create)throw new SecurityException("Oturuma ait cihaz imza anahtarı bulunamadı.");
            KeyPairGenerator gen=KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC,"AndroidKeyStore");
            gen.initialize(new KeyGenParameterSpec.Builder(KEY_ALIAS,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY).setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).build());gen.generateKeyPair();
        }return ks;
    }
    private EvidenceCase(Context c,String name,String operator,boolean temporary,String caseId,boolean reopen)throws Exception {
        context=c;this.name=name;this.operator=operator;id=caseId;dir=temporary?new File(c.getCacheDir(),"cases/"+id):caseDirectory(c,id);
        if(reopen?!dir.isDirectory():!dir.mkdirs())throw new IOException("İnceleme klasörü açılamadı.");
        String suffix=name.lastIndexOf('.')>=0?name.substring(name.lastIndexOf('.')).replaceAll("[^a-zA-Z0-9.]",""):"";if(suffix.length()>16)suffix="";
        source=new File(dir,"source"+suffix);diagnostic=new File(dir,"engine-warnings.log");metadata=new File(dir,"metadata.json");indexBin=new File(dir,"frame-index.bin");indexTsv=new File(dir,"frames.tsv");audit=new File(dir,"audit.jsonl");engineVersion=new File(dir,"engine-version.txt");publicKey=new File(dir,"signing-public.pem");
        KeyStore ks=keys(!reopen);signing=(PrivateKey)ks.getKey(KEY_ALIAS,null);verifying=ks.getCertificate(KEY_ALIAS).getPublicKey();byte[] pub=verifying.getEncoded();
        certificatePem="-----BEGIN PUBLIC KEY-----\n"+Base64.encodeToString(pub,Base64.NO_WRAP).replaceAll("(.{64})","$1\n")+"\n-----END PUBLIC KEY-----\n";
        if(reopen){if(!certificatePem.equals(new String(read(publicKey),StandardCharsets.UTF_8)))throw new SecurityException("Oturum açık anahtarı uyuşmuyor.");}
        else{write(publicKey,certificatePem);append("CASE_CREATED",new JSONObject().put("source_display_name",name).put("clock_authority","device-local; not trusted/TSA"));}
    }
    static final class Recovered {
        final EvidenceCase evidence;final FfEngine.Meta meta;final int frames;final JSONObject settings;
        Recovered(EvidenceCase e,FfEngine.Meta m,int n,JSONObject s){evidence=e;meta=m;frames=n;settings=s;}
    }
    void persistSession(FfEngine.Meta m,int frames,FfEngine engine)throws Exception{
        JSONObject integrity=new JSONObject();
        for(File f:new File[]{metadata,indexBin,indexTsv,engineVersion})integrity.put(f.getName(),digest(f,engine,null));
        JSONObject session=new JSONObject().put("schema","netgoruntu-session-v2").put("case_id",id).put("name",name).put("operator",operator)
            .put("bytes",sourceBytes).put("sha256",sha256).put("sha512",sha512).put("frames",frames).put("force",m.force)
            .put("sequence",seq).put("head",head).put("fixed_files",integrity);
        if(Double.isFinite(m.duration))session.put("duration",m.duration);
        SessionCheckpoint.write(new File(dir,SESSION),session.toString().getBytes(StandardCharsets.UTF_8),signing);
    }
    synchronized void saveSettings(JSONObject settings)throws Exception{
        settings.put("case_id",id).put("audit_sequence",seq).put("audit_head",head);SessionCheckpoint.write(new File(dir,STATE),settings.toString().getBytes(StandardCharsets.UTF_8),signing);
    }
    static void requireSameDigest(JSONObject actual,JSONObject expected,String label)throws Exception {
        if(actual.getLong("bytes")!=expected.getLong("bytes")||!actual.getString("sha256").equals(expected.getString("sha256"))||!actual.getString("sha512").equals(expected.getString("sha512")))throw new SecurityException("Dosya doğrulanamadı: "+label);
    }
    static void requireDigest(File f,JSONObject expected,FfEngine engine)throws Exception{
        requireSameDigest(digest(f,engine,null),expected,f.getName());
    }
    void persistAnchor()throws Exception{
        JSONObject a=new JSONObject().put("schema","netgoruntu-audit-anchor-v1").put("case_id",id).put("sequence",seq).put("head",head);
        SessionCheckpoint.write(new File(dir,ANCHOR),a.toString().getBytes(StandardCharsets.UTF_8),signing);
    }
    SessionCheckpoint.Anchor readAnchor(boolean required)throws Exception{
        File a=new File(dir,ANCHOR);
        if(!a.exists()&&!required)return null;
        JSONObject v=new JSONObject(new String(SessionCheckpoint.read(a,verifying),StandardCharsets.UTF_8));
        if(!"netgoruntu-audit-anchor-v1".equals(v.getString("schema"))||!id.equals(v.getString("case_id")))throw new SecurityException("Günlük kontrol noktası geçersiz.");
        return new SessionCheckpoint.Anchor(v.getLong("sequence"),v.getString("head"));
    }
    JSONObject verifyAudit(JSONObject checkpoint,JSONObject settings,boolean requireAnchor,FfEngine engine)throws Exception{
        SessionCheckpoint.Anchor initial=new SessionCheckpoint.Anchor(checkpoint.getLong("sequence"),checkpoint.getString("head"));
        SessionCheckpoint.Anchor rolling=readAnchor(requireAnchor);
        SessionCheckpoint.Anchor state=settings==null?null:new SessionCheckpoint.Anchor(settings.getLong("audit_sequence"),settings.getString("audit_head"));
        JSONObject fast=null;Signature signature=Signature.getInstance("SHA256withECDSA");
        try(BufferedReader in=new BufferedReader(new InputStreamReader(new FileInputStream(audit),StandardCharsets.UTF_8))){
            String line;while((line=in.readLine())!=null){
                engine.check();if(line.length()>8*1024*1024)throw new IOException("İşlem günlüğü satırı sınırı aşıldı.");
                JSONObject e=new JSONObject(line);String payload=e.getString("payload");byte[] raw=payload.getBytes(StandardCharsets.UTF_8);JSONObject p=new JSONObject(payload);
                String hash=sha("SHA-256",raw);signature.initVerify(verifying);signature.update(raw);
                if(!hash.equals(e.getString("sha256"))||p.getInt("sequence")!=seq+1||!id.equals(p.getString("case_id"))||!head.equals(p.getString("previous_sha256"))||!signature.verify(Base64.decode(e.getString("signature_ecdsa_sha256"),Base64.NO_WRAP)))throw new SecurityException("İmzalı işlem günlüğü doğrulanamadı.");
                seq++;head=hash;initial.observe(seq,head);if(rolling!=null)rolling.observe(seq,head);if(state!=null)state.observe(seq,head);
                if("FAST_INDEX_CREATED".equals(p.optString("event")))fast=p.getJSONObject("details").getJSONObject("digest");
                if("FAST_INDEX_REJECTED".equals(p.optString("event")))fast=null;
            }
        }
        initial.requireSeen();if(rolling!=null)rolling.requireSeen();if(state!=null)state.requireSeen();
        return fast;
    }
    void pruneDerived()throws IOException{
        File[] items=dir.listFiles();if(items==null)return;
        for(File f:items){
            String n=f.getName();
            if(n.equals("preview-cache")||n.equals("live-original.png")||n.equals("live-deinterlace.png")||n.equals("live-processed.png")||n.equals("live-temporal.yuv")||n.startsWith("export-video")||n.startsWith("filtered-video")||n.startsWith("reference-video")||n.startsWith("comparison-video"))MainActivity.removeTree(f);
        }
    }
    static Recovered recover(Context c,String id,FfEngine engine,FfEngine.Progress progress)throws Exception{
        File folder=caseDirectory(c,id);PublicKey pub=keys(false).getCertificate(KEY_ALIAS).getPublicKey();
        JSONObject j=new JSONObject(new String(SessionCheckpoint.read(new File(folder,SESSION),pub),StandardCharsets.UTF_8));
        boolean newSession="netgoruntu-session-v2".equals(j.getString("schema"));
        if((!newSession&&!"netgoruntu-session-v1".equals(j.getString("schema")))||!id.equals(j.getString("case_id")))throw new SecurityException("Oturum kimliği uyuşmuyor.");
        EvidenceCase e=new EvidenceCase(c,j.getString("name"),j.getString("operator"),false,id,true);
        e.sourceBytes=j.getLong("bytes");e.sha256=j.getString("sha256");e.sha512=j.getString("sha512");
        e.verifyOriginal(engine,(f,l)->progress.update(.65*f,"Saklanan kaynak doğrulanıyor"));
        if(e.source.length()!=e.sourceBytes||!e.source.setReadOnly())throw new SecurityException("Kaynak kopyası doğrulanamadı.");
        JSONObject files=j.getJSONObject("fixed_files");
        for(File f:new File[]{e.metadata,e.indexBin,e.indexTsv,e.engineVersion}){engine.check();requireDigest(f,files.getJSONObject(f.getName()),engine);}
        progress.update(.8,"İmzalı işlem zinciri doğrulanıyor");
        JSONObject settings=null;File state=new File(e.dir,STATE);boolean stateRejected=false;
        if(state.isFile())try{
            JSONObject v=new JSONObject(new String(SessionCheckpoint.read(state,e.verifying),StandardCharsets.UTF_8));
            if(!id.equals(v.getString("case_id")))throw new SecurityException("Oturum ayarı kimliği uyuşmuyor.");
            settings=v;
        }catch(Exception ex){stateRejected=true;}
        JSONObject fast=e.verifyAudit(j,settings,newSession,engine);
        if(stateRejected)e.append("SESSION_SETTINGS_REJECTED",new JSONObject().put("reason","state_integrity"));
        // Upgrade successfully verified legacy descriptors; a future missing anchor is a failure.
        if(!newSession){e.persistAnchor();j.put("schema","netgoruntu-session-v2");SessionCheckpoint.write(new File(folder,SESSION),j.toString().getBytes(StandardCharsets.UTF_8),e.signing);}
        int frames=j.getInt("frames");
        if(frames<1||e.indexBin.length()!=(long)frames*FfEngine.RECORD)throw new SecurityException("Kare dizini boyutu uyuşmuyor.");
        File hashFile=new File(e.dir,FfEngine.FAST_HASH_FILE);
        if(hashFile.exists()){
            try{if(fast==null||hashFile.length()!=32L*frames)throw new SecurityException("Hızlı dizin kaydı eksik.");requireDigest(hashFile,fast,engine);}
            catch(Exception ex){engine.check();if(!hashFile.delete())throw new IOException("Doğrulanamayan hızlı dizin kaldırılamadı.");e.append("FAST_INDEX_REJECTED",new JSONObject().put("reason","recovery_integrity"));}}
        FfEngine.Meta m=FfEngine.metaFromJson(new JSONObject(new String(read(e.metadata),StandardCharsets.UTF_8)),j.getString("force"));
        if(j.has("duration"))m.duration=j.getDouble("duration");
        if(m.width<=0||m.height<=0)throw new IOException("Saklanan video bilgisi geçersiz.");
        e.pruneDerived();e.append("SESSION_RECOVERED",new JSONObject().put("verified_source_and_index",true).put("settings_restored",settings!=null));
        progress.update(1,"Oturum doğrulandı");return new Recovered(e,m,frames,settings);
    }
    static String hex(byte[] data){StringBuilder b=new StringBuilder();for(byte x:data)b.append(String.format(Locale.ROOT,"%02x",x&255));return b.toString();}
    static String sha(String alg,byte[] data)throws Exception{return hex(MessageDigest.getInstance(alg).digest(data));}
    static void write(File f,String s)throws IOException{try(FileOutputStream o=new FileOutputStream(f)){o.write(s.getBytes(StandardCharsets.UTF_8));o.getFD().sync();}}
    static byte[] read(File file)throws IOException {try(FileInputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();}}
    String sign(byte[] bytes)throws Exception{Signature s=Signature.getInstance("SHA256withECDSA");s.initSign(signing);s.update(bytes);return Base64.encodeToString(s.sign(),Base64.NO_WRAP);}
    synchronized void append(String event,JSONObject details)throws Exception {
        JSONObject p=new JSONObject().put("sequence",seq+1).put("previous_sha256",head).put("case_id",id).put("event",event).put("operator",operator).put("utc",java.time.Instant.ofEpochMilli(System.currentTimeMillis()).toString()).put("time_zone",java.time.ZoneId.systemDefault().toString()).put("elapsed_realtime_ns",SystemClock.elapsedRealtimeNanos()).put("clock_source","device system clock (not trusted/TSA)").put("device_manufacturer",Build.MANUFACTURER).put("device_model",Build.MODEL).put("android",Build.VERSION.RELEASE).put("sdk_int",Build.VERSION.SDK_INT).put("application_version",VERSION).put("details",details==null?new JSONObject():details);
        String payload=p.toString();byte[] raw=payload.getBytes(StandardCharsets.UTF_8);String hash=sha("SHA-256",raw);JSONObject e=new JSONObject().put("payload",payload).put("sha256",hash).put("signature_ecdsa_sha256",sign(raw));
        try(FileOutputStream out=new FileOutputStream(audit,true)){out.write((e.toString()+"\n").getBytes(StandardCharsets.UTF_8));out.getFD().sync();}seq++;head=hash;persistAnchor();
    }
    void copyImport(Uri uri,long size,FfEngine engine,FfEngine.Progress progress)throws Exception {
        try(InputStream in=context.getContentResolver().openInputStream(uri)){copyImport(in,size==0?-1:size,Long.MAX_VALUE,engine,progress,"Salt okunur çalışma kopyası oluşturuluyor");}
    }
    void copyImport(InputStream in,long size,long limit,FfEngine engine,FfEngine.Progress progress,String label)throws Exception {
        if(in==null)throw new IOException("Kaynak açılamadı.");
        MessageDigest a=MessageDigest.getInstance("SHA-256"),b=MessageDigest.getInstance("SHA-512");
        if(size>limit)throw new IOException("İndirme boyutu veya depolama sınırı aşıldı.");
        if(size>0 && source.getParentFile().getUsableSpace()-32L*1024*1024<size)throw new IOException("Özel çalışma kopyası için yeterli depolama yok.");
        try(FileOutputStream out=new FileOutputStream(source)){byte[] buf=new byte[1024*1024];int n;long tick=0;while((n=in.read(buf))!=-1){engine.check();if(n>limit-sourceBytes)throw new IOException("İndirme boyutu veya depolama sınırı aşıldı.");out.write(buf,0,n);a.update(buf,0,n);b.update(buf,0,n);sourceBytes+=n;if(sourceBytes-tick>=1024*1024){tick=sourceBytes;progress.update(size>0?Math.min(.999,sourceBytes/(double)size):-1,label+" • "+(sourceBytes/(1024*1024))+" MiB");}}out.getFD().sync();}
        if(sourceBytes==0)throw new IOException("Dosya boş.");
        if(size>=0&&size!=sourceBytes)throw new IOException("Kaynak boyutu aktarım sırasında değişti.");
        sha256=hex(a.digest());sha512=hex(b.digest());boolean readonly=source.setReadOnly();if(!readonly)throw new IOException("Çalışma kopyası salt okunur yapılamadı.");
        append("SOURCE_IMPORTED",new JSONObject().put("bytes",sourceBytes).put("sha256",sha256).put("sha512",sha512).put("read_only_copy",readonly).put("original_never_written",true).put("reference_name",name));
    }
    static JSONObject digest(File f,FfEngine engine,FfEngine.Progress progress)throws Exception{MessageDigest a=MessageDigest.getInstance("SHA-256"),b=MessageDigest.getInstance("SHA-512");long count=0;try(InputStream in=new FileInputStream(f)){byte[] q=new byte[1024*1024];int n;while((n=in.read(q))!=-1){if(engine!=null)engine.check();a.update(q,0,n);b.update(q,0,n);count+=n;if(progress!=null)progress.update(f.length()>0?count/(double)f.length():1,"Hash doğrulanıyor");}}return new JSONObject().put("bytes",count).put("sha256",hex(a.digest())).put("sha512",hex(b.digest()));}
    JSONObject verifyOriginal(FfEngine engine,FfEngine.Progress progress)throws Exception{JSONObject hash=digest(source,engine,progress);if(sourceBytes!=hash.getLong("bytes")||!sha256.equals(hash.getString("sha256"))||!sha512.equals(hash.getString("sha512")))throw new SecurityException("Çalışma kopyasının bütünlüğü değişmiş; çıktı durduruldu.");return hash;}
    static JSONObject transfer(Context context,File f,Uri uri,FfEngine engine,FfEngine.Progress progress)throws Exception {
        return transfer(context,f,uri,engine,progress,null);
    }
    static JSONObject transfer(Context context,File f,Uri uri,FfEngine engine,FfEngine.Progress progress,JSONObject prepared)throws Exception {
        JSONObject sourceDigest=digest(f,engine,null);if(prepared!=null)requireSameDigest(sourceDigest,prepared,f.getName());long expected=sourceDigest.getLong("bytes");
        MessageDigest written=MessageDigest.getInstance("SHA-256");long done=0;
        // A SAF provider may choose not to support readback. A mismatch is never success.
        try(InputStream in=new FileInputStream(f);OutputStream out=context.getContentResolver().openOutputStream(uri,"wt")){
            if(out==null)throw new IOException("Hedef dosya açılamadı.");
            byte[] b=new byte[1024*1024];int n;
            while((n=in.read(b))!=-1){engine.check();out.write(b,0,n);written.update(b,0,n);done+=n;progress.update(expected>0?.8*done/expected:.8,"Hedefe kaydediliyor");}
            out.flush();
        }
        if(done!=expected||!sourceDigest.getString("sha256").equals(hex(written.digest())))throw new IOException("Aktarılan veri yerel kaynakla uyuşmuyor.");
        engine.check();boolean checked=false;
        InputStream readback=null;
        try{readback=context.getContentResolver().openInputStream(uri);}catch(SecurityException|FileNotFoundException ignored){}
        if(readback!=null)try(InputStream in=readback){
            MessageDigest a=MessageDigest.getInstance("SHA-256"),b=MessageDigest.getInstance("SHA-512");byte[] buf=new byte[1024*1024];int n;long read=0;
            while((n=in.read(buf))!=-1){engine.check();a.update(buf,0,n);b.update(buf,0,n);read+=n;progress.update(expected>0?.8+.2*Math.min(1,read/(double)expected):1,"Hedef hashleri doğrulanıyor");}
            checked=read==expected&&sourceDigest.getString("sha256").equals(hex(a.digest()))&&sourceDigest.getString("sha512").equals(hex(b.digest()));
            if(!checked)throw new SecurityException("Kaydedilen dosya boyutu veya hash değeri uyuşmuyor.");
        }
        progress.update(1,checked?"Hedef doğrulandı":"Aktarıldı; hedef tekrar okunamadı");
        return sourceDigest.put("destination_readback_sha256_verified",checked).put("destination_readback_sha512_verified",checked).put("destination_bytes_written",done);
    }
    JSONObject copyToUri(File f,Uri uri,FfEngine engine,FfEngine.Progress progress)throws Exception {return transfer(context,f,uri,engine,progress);}
    JSONObject copyToUri(File f,Uri uri,FfEngine engine,FfEngine.Progress progress,JSONObject prepared)throws Exception {return transfer(context,f,uri,engine,progress,prepared);}
    static void zipFile(ZipOutputStream z,File f,String name,FfEngine engine)throws Exception {z.putNextEntry(new ZipEntry(name));try(InputStream in=new FileInputStream(f)){byte[] b=new byte[1024*1024];int n;while((n=in.read(b))!=-1){engine.check();z.write(b,0,n);}}z.closeEntry();}
    static void zipText(ZipOutputStream z,String name,String s)throws IOException{z.putNextEntry(new ZipEntry(name));z.write(s.getBytes(StandardCharsets.UTF_8));z.closeEntry();}
    /** Persist a compact verification record without retaining the source/MP4.
     * The exact signed manifest hashes the audit, metadata and frame log. */
    File verificationReceipt(File mp4,JSONObject exported,JSONObject details,FfEngine engine)throws Exception{
        requireSameDigest(exported,details.getJSONObject("prepared_output_digest"),"MP4");
        File history=new File(context.getFilesDir(),"verification");
        if(!history.isDirectory()&&!history.mkdirs())throw new IOException("Doğrulama klasörü oluşturulamadı.");
        String name="Net-Goruntu-Dogrulama-"+id+"-"+System.currentTimeMillis()+".zip";
        File result=new File(history,name),tmp=new File(history,name+".tmp");
        LinkedHashMap<String,File> files=new LinkedHashMap<>();
        files.put("audit.jsonl",audit);files.put("source-metadata.json",metadata);files.put("frames.tsv",indexTsv);
        files.put("engine-version.txt",engineVersion);files.put("public-key.pem",publicKey);
        File proof=new File(dir,FfEngine.FAST_HASH_FILE);if(proof.isFile())files.put(FfEngine.FAST_HASH_FILE,proof);
        File verified=new File(dir,"export-video-metadata.json");if(verified.isFile())files.put("output-metadata.json",verified);
        File temporal=new File(dir,"export-video-temporal.tsv");
        if(details.has("temporal_log")&&temporal.isFile())files.put("temporal.tsv",temporal);
        JSONObject hashes=new JSONObject();for(Map.Entry<String,File> e:files.entrySet())hashes.put(e.getKey(),digest(e.getValue(),engine,null));
        JSONObject manifest=new JSONObject().put("schema","netgoruntu-verification-v1").put("version",VERSION).put("case_id",id)
                .put("source_reference",new JSONObject().put("name",this.name).put("bytes",sourceBytes).put("sha256",sha256).put("sha512",sha512))
                .put("output",exported).put("output_filename_suggestion",mp4.getName()).put("processing",details).put("files",hashes)
                .put("audit_head_sha256",head).put("audit_entries",seq).put("created_device_utc",java.time.Instant.now().toString())
                .put("limits","Device-signed tamper-evident snapshot, not trusted timestamp or examiner identity. Original and MP4 are external references. H.264/AAC output is lossy. No character prediction or generative AI.");
        String payload=manifest.toString(2);
        try{
            try(FileOutputStream f=new FileOutputStream(tmp);ZipOutputStream z=new ZipOutputStream(f)){
                zipText(z,"manifest.json",payload);zipText(z,"manifest.sig.base64",sign(payload.getBytes(StandardCharsets.UTF_8)));
                for(Map.Entry<String,File> e:files.entrySet())zipFile(z,e.getValue(),e.getKey(),engine);
                zipText(z,"VERIFY.txt","Verify SHA-256/SHA-512 of source reference, MP4 and files; verify SHA256withECDSA signature of exact UTF-8 manifest with public-key.pem. Audit is chained from GENESIS. Local clock is not independent trusted time.\n");
                z.finish();f.getFD().sync();
            }
            if(!tmp.renameTo(result))throw new IOException("Doğrulama kaydı saklanamadı.");return result;
        }finally{if(tmp.exists())tmp.delete();}
    }
    void comparisonPdf(File f,Bitmap original,Bitmap enhanced,Recipe recipe,int frame,String pts,String note)throws Exception{
        PdfDocument pdf=new PdfDocument();PdfDocument.Page page=pdf.startPage(new PdfDocument.PageInfo.Builder(595,842,1).create());Canvas c=page.getCanvas();Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);p.setColor(Color.rgb(15,37,65));p.setTextSize(19);p.setTypeface(Typeface.DEFAULT_BOLD);c.drawText("NET GÖRÜNTÜ | Kare inceleme",32,42,p);p.setTextSize(10);p.setTypeface(Typeface.DEFAULT);c.drawText("Kare "+(frame+1)+"  •  PTS "+pts+"  •  "+VERSION,32,62,p);
        c.drawText("ORİJİNAL ÇÖZÜLEN KARE",32,90,p);c.drawText("İŞLENMİŞ TÜREV",305,90,p);drawFit(c,original,new RectF(32,100,290,306),p);drawFit(c,enhanced,new RectF(305,100,563,306),p);
        p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(13);c.drawText("Filtre reçetesi ve kaynak bütünlüğü",32,338,p);p.setTypeface(Typeface.DEFAULT);p.setTextSize(10);
        String body="Kaynak: "+name+"\nSHA-256: "+sha256+"\nSHA-512: "+sha512+"\nParlaklık: "+recipe.brightness+" • Kontrast: "+recipe.contrast+" • Gama: "+recipe.gamma+"\nKeskinlik: "+recipe.sharpness+" • Gürültü: "+recipe.noise+" • Deinterlace: "+recipe.deinterlace+"\nGri ton: "+recipe.gray+" • Normalize: "+recipe.normalize+" • Döndürme: "+recipe.rotation+"\nOperatör beyanı: "+operator+"\nNot: "+note+"\n\nBu PDF sunum içindir. Hash manifesti, tam reçete, kaynak referansı ve imzalı audit ayrı dosyalardadır. Cihaz saati güvenilir zaman damgası değildir. Görülemeyen ayrıntılar üretilmez. Adli geçerlilik garantisi yoktur.";
        int y=357;for(String line:body.split("\n",-1)){String rest=line;while(rest.length()>0&&y<800){int n=p.breakText(rest,true,530,null);if(n<1)break;c.drawText(rest.substring(0,n),32,y,p);y+=15;rest=rest.substring(n);}if(line.isEmpty())y+=12;}pdf.finishPage(page);try(FileOutputStream o=new FileOutputStream(f)){pdf.writeTo(o);}finally{pdf.close();}
    }
    static void drawFit(Canvas c,Bitmap b,RectF into,Paint p){if(b==null)return;float scale=Math.min(into.width()/b.getWidth(),into.height()/b.getHeight());float w=b.getWidth()*scale,h=b.getHeight()*scale;RectF r=new RectF(into.centerX()-w/2,into.centerY()-h/2,into.centerX()+w/2,into.centerY()+h/2);c.drawBitmap(b,null,r,p);}
    File packageEvidence(File originalFrame,File enhancedFrame,File mp4,Recipe recipe,int frame,FfEngine.At at,FfEngine.Meta meta,boolean presentation,boolean includeSource,String notes,String drift,List<String> argv,File pdf,FfEngine engine,FfEngine.Progress progress)throws Exception {
        JSONObject verified=verifyOriginal(engine,(f,l)->progress.update(.15*f,l));append("EVIDENCE_PACKAGE_SNAPSHOT",new JSONObject().put("frame",frame).put("contains_source",includeSource).put("contains_mp4",mp4!=null).put("presentation_copy",presentation).put("source_hash_reverified",true).put("recipe",recipe.json()));
        LinkedHashMap<String,File> files=new LinkedHashMap<>();files.put("01_source_metadata.json",metadata);files.put("02_frames.tsv",indexTsv);files.put("03_audit.jsonl",audit);files.put("04_engine_version.txt",engineVersion);files.put("05_engine_warnings.log",diagnostic);files.put("06_public_key.pem",publicKey);
        if(originalFrame!=null&&originalFrame.isFile())files.put("07_original_decoded_frame.png",originalFrame);if(enhancedFrame!=null&&enhancedFrame.isFile())files.put(presentation?"08_masked_presentation_frame.png":"08_processed_frame.png",enhancedFrame);if(pdf!=null&&pdf.isFile())files.put("09_comparison.pdf",pdf);if(mp4!=null&&mp4.isFile()){files.put(presentation?"10_masked_presentation.mp4":"10_processed.mp4",mp4);files.put("11_output_metadata.json",new File(dir,"output-metadata.json"));}if(includeSource)files.put("source/"+source.getName(),source);
        JSONObject manifest=new JSONObject().put("schema","netgoruntu-evidence-v2").put("case_id",id).put("app_version",VERSION).put("source_reference",new JSONObject().put("display_name",name).put("bytes",sourceBytes).put("sha256",sha256).put("sha512",sha512).put("included",includeSource).put("internal_copy_reverified",verified)).put("operator_declared",operator).put("environment",new JSONObject().put("device",Build.MANUFACTURER+" "+Build.MODEL).put("os",Build.VERSION.RELEASE).put("time_source","device wall clock; not NTP/GPS verified or qualified timestamp").put("utc",java.time.Instant.now().toString())).put("final_audit_sha256",head).put("audit_entries",seq).put("recipe",recipe.json()).put("selected_frame_index_zero_based",frame).put("presentation_copy",presentation).put("camera_clock_drift_note",drift).put("examiner_notes",notes).put("timeline_source","FFprobe decoded-frame best_effort timestamps; raw streams may infer cadence; not camera/NVR wall time").put("codec",meta.codec).put("container",meta.container).put("format_override",meta.force).put("source_duration_seconds",Double.isFinite(meta.duration)?meta.duration:JSONObject.NULL).put("source_estimated_fps",Double.isFinite(meta.fps)?meta.fps:JSONObject.NULL).put("audio_notice","MP4 H.264/AAC re-encoding is lossy; clip audio uses timestamp range and may differ when source timestamps are damaged; validate A/V sync independently.").put("restrictions","Hash-chain entries and manifest signed with on-device Android Keystore ECDSA; tamper-evident, not immutable or externally timestamped. Key does not establish examiner identity. No generative AI. Not proof of KVKK/CMK compliance or admissibility.");
        if(at!=null)manifest.put("selected_frame_timing",new JSONObject().put("best_effort_pts_seconds",Double.isFinite(at.pts)?at.pts:JSONObject.NULL).put("pkt_dts_seconds",Double.isFinite(at.dts)?at.dts:JSONObject.NULL).put("packet_offset",at.pos).put("key_frame",at.key).put("picture_type",String.valueOf(at.type)).put("preceding_key_index",at.keyIndex));
        JSONArray command=new JSONArray();if(argv!=null)for(String v:argv)command.put(v.replace(dir.getAbsolutePath(),"${CASE_DIR}"));manifest.put("ffmpeg_export_argv",command);
        JSONObject hashes=new JSONObject();int n=0;for(Map.Entry<String,File> e:files.entrySet()){engine.check();if(!e.getValue().isFile())throw new IOException("Delil dosyası eksik: "+e.getKey());hashes.put(e.getKey(),digest(e.getValue(),engine,null));progress.update(.15+.35*(++n/(double)files.size()),"Paket hash listesi oluşturuluyor");}manifest.put("files",hashes);
        String payload=manifest.toString(2);File output=new File(dir,"NetGoruntu_"+id.substring(0,8)+"_delil.zip");
        try(ZipOutputStream z=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(output)))){z.setLevel(Deflater.NO_COMPRESSION);zipText(z,"manifest.json",payload);zipText(z,"manifest.sig.base64",sign(payload.getBytes(StandardCharsets.UTF_8)));int k=0;for(Map.Entry<String,File> e:files.entrySet()){zipFile(z,e.getValue(),e.getKey(),engine);progress.update(.5+.49*(++k/(double)files.size()),"Delil paketi yazılıyor");}zipText(z,"VERIFY.txt","Verify manifest signature with 06_public_key.pem and SHA256withECDSA; manifest.sig.base64 is DER ECDSA signature encoded Base64. Hash every listed file with SHA-256 and SHA-512. Audit entries contain exact UTF-8 payload strings, their SHA-256 and ECDSA signatures; verify previous_sha256 from GENESIS and manifest final_audit_sha256. Device key/time are not independent identity or trusted time.\n");}
        return output;
    }
}

