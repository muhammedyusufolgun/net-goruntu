package com.olgunteknoloji.netgoruntu;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Explicit, bounded HTTPS acquisition. Never executes page code or downloads playlists.
 * The video engine only receives a complete, local, hashed copy. */
final class LinkSource {
    static final long MAX_VIDEO=2L*1024*1024*1024, MAX_PAGE=4L*1024*1024;
    static final int MAX_CHOICES=24;
    static final class PlayerPage extends IOException {final URL url;PlayerPage(URL url){super("YouTube oynatıcı bağlantısı.");this.url=url;}}
    interface Check {void check()throws IOException;}
    interface Connector {HttpURLConnection connect(URL url)throws IOException;}
    interface HostCheck {void check(URL url)throws IOException;}
    static URL address(String text)throws IOException{
        try{
            URI u=new URI(text.trim());
            if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getRawUserInfo()!=null||
                u.getPort()>65535||u.getPort()==0||u.getRawAuthority().indexOf('%')>=0)
                throw new IOException("Geçerli, kimlik bilgisi içermeyen bir HTTPS bağlantısı girin.");
            String raw=u.toASCIIString();int hash=raw.indexOf('#');
            return new URL(hash<0?raw:raw.substring(0,hash));
        }catch(URISyntaxException|IllegalArgumentException e){throw new IOException("Geçerli bir HTTPS bağlantısı girin.");}
    }
    static boolean publicAddress(InetAddress ip){
        if(ip.isAnyLocalAddress()||ip.isLoopbackAddress()||ip.isLinkLocalAddress()||ip.isSiteLocalAddress()||ip.isMulticastAddress())return false;
        byte[] b=ip.getAddress();int x=b[0]&255,y=b[1]&255;
        if(b.length==4)return x!=0&&x!=127&&x<224&&!(x==100&&y>=64&&y<=127)&&!(x==169&&y==254)&&!(x==198&&(y==18||y==19));
        return (x&0xfe)!=0xfc&&!(x==0x20&&y==0x02);
    }
    static void publicHost(URL url)throws IOException{
        String host=url.getHost();if(host.equalsIgnoreCase("localhost")||host.toLowerCase(Locale.ROOT).endsWith(".local"))throw new IOException("Yerel ağ adresleri desteklenmiyor.");
        InetAddress[] addresses;
        try{addresses=InetAddress.getAllByName(host);}catch(UnknownHostException e){throw new IOException("Bağlantının sunucusu bulunamadı.");}
        if(addresses.length==0)throw new IOException("Sunucu adresi bulunamadı.");
        for(InetAddress ip:addresses)if(!publicAddress(ip))throw new IOException("Yerel veya özel ağ adresleri desteklenmiyor.");
    }
    static final class Session implements Closeable {
        final Check check;final Connector connector;final HostCheck hostCheck;
        volatile HttpURLConnection active;volatile boolean cancelled;
        Session(Check check){this(check,url->(HttpURLConnection)url.openConnection(),LinkSource::publicHost);}
        Session(Check check,Connector connector,HostCheck hostCheck){this.check=check;this.connector=connector;this.hostCheck=hostCheck;}
        void verify()throws IOException{check.check();if(cancelled)throw new IOException("İşlem iptal edildi.");}
        Response open(URL initial)throws IOException{
            URL current=initial;Set<String> visited=new HashSet<>();
            for(int redirects=0;redirects<=5;redirects++){
                verify();current=address(current.toExternalForm());if(YoutubeLink.isYoutube(current))throw new PlayerPage(current);if(YoutubeLink.isDelivery(current))throw new IOException("YouTube medya aktarım adresi içe aktarılamaz. Düzenlemek için yetkili kaynak video dosyasını seçin.");hostCheck.check(current);verify();
                if(!visited.add(current.toExternalForm()))throw new IOException("Bağlantıda yönlendirme döngüsü var.");
                HttpURLConnection c=connector.connect(current);active=c;
                try{
                    c.setInstanceFollowRedirects(false);c.setRequestMethod("GET");c.setConnectTimeout(12000);c.setReadTimeout(15000);
                    c.setUseCaches(false);c.setRequestProperty("Accept-Encoding","identity");c.setRequestProperty("Accept","video/*,application/octet-stream,text/html,application/xhtml+xml;q=0.9,*/*;q=0.5");
                    c.setRequestProperty("User-Agent","Net-Goruntu/4.2");verify();
                    int code=c.getResponseCode();verify();
                    if(code==301||code==302||code==303||code==307||code==308){
                        String location=c.getHeaderField("Location");if(location==null||location.isEmpty())throw new IOException("Sunucu geçersiz yönlendirme gönderdi.");
                        current=address(new URL(current,location).toExternalForm());end(c);continue;
                    }
                    if(code!=200)throw new IOException("Sunucu videoyu vermedi (HTTP "+code+"). Giriş veya izin gerekebilir.");
                    String encoding=c.getContentEncoding();
                    String type=mime(c.getContentType());
                    boolean compressed=encoding!=null&&!encoding.equalsIgnoreCase("identity");
                    boolean gzipPage=compressed&&encoding.equalsIgnoreCase("gzip")&&(type.equals("text/html")||type.equals("application/xhtml+xml"));
                    if(compressed&&!gzipPage)throw new IOException("Sunucu sıkıştırılmış medya aktarımı gönderdi; doğrudan video dosyası gerekli.");
                    long size=gzipPage?-1:c.getContentLengthLong();
                    if(size>MAX_VIDEO)throw new IOException("Video bağlantısı 2 GiB indirme sınırını aşıyor.");
                    InputStream body=c.getInputStream();if(gzipPage)body=new java.util.zip.GZIPInputStream(body);
                    PushbackInputStream in=new PushbackInputStream(new BufferedInputStream(body,65536),1024);
                    byte[] prefix=new byte[1024];int count=0;
                    while(count<prefix.length){verify();int n=in.read(prefix,count,prefix.length-count);if(n<0)break;if(n==0)break;count+=n;}
                    if(count>0)in.unread(prefix,0,count);else throw new IOException("Sunucu boş içerik gönderdi.");
                    String begin=new String(prefix,0,count,StandardCharsets.UTF_8).trim().toLowerCase(Locale.ROOT);
                    if(playlist(current,type,begin))throw new IOException("Canlı yayın, HLS/DASH veya oynatma listesi desteklenmiyor; indirilebilir bir video dosyası seçin.");
                    boolean page=type.equals("text/html")||type.equals("application/xhtml+xml")||begin.startsWith("<!doctype html")||begin.startsWith("<html")||begin.startsWith("<head")||begin.startsWith("<video")||begin.startsWith("<body");
                    if(!page&&!isMedia(current,type))throw new IOException("Bu bağlantı indirilebilir bir video veya desteklenen HTML sayfası değil.");
                    if(page&&size>MAX_PAGE)throw new IOException("Video sayfası 4 MiB tarama sınırını aşıyor.");
                    return new Response(this,c,current,in,size,type,page);
                }catch(IOException|RuntimeException e){end(c);verify();if(e instanceof SocketTimeoutException)throw new IOException("Bağlantı zaman aşımına uğradı.");if(e instanceof javax.net.ssl.SSLException)throw new IOException("HTTPS sertifikası veya güvenli bağlantı doğrulanamadı.");if(e instanceof IOException){String m=e.getMessage();if(m!=null&&(m.startsWith("Sunucu")||m.startsWith("Bu bağlantı")||m.startsWith("Video")||m.startsWith("Canlı")||m.startsWith("Geçerli")||m.startsWith("Yerel")))throw (IOException)e;}throw new IOException("Video adresine erişilemedi; bağlantıyı ve internet erişimini kontrol edin.");}
            }
            throw new IOException("Çok fazla yönlendirme.");
        }
        void end(HttpURLConnection c){c.disconnect();if(active==c)active=null;}
        void cancel(){cancelled=true;new Thread(()->{try{close();}catch(RuntimeException ignored){}},"link-cancel").start();}
        public void close(){HttpURLConnection c=active;if(c!=null)end(c);}
    }
    static final class Response implements Closeable {
        final Session session;final HttpURLConnection conn;final URL url;final PushbackInputStream stream;final long size;final String type;final boolean page;boolean closed;
        Response(Session s,HttpURLConnection c,URL url,PushbackInputStream in,long size,String type,boolean page){session=s;conn=c;this.url=url;stream=in;this.size=size;this.type=type;this.page=page;}
        String pageText()throws IOException{
            if(!page)throw new IOException("HTML sayfası değil.");
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[16384];int n;
            while((n=stream.read(b))!=-1){session.verify();if(out.size()+(long)n>MAX_PAGE)throw new IOException("Video sayfası 4 MiB tarama sınırını aşıyor.");out.write(b,0,n);}
            if(size>=0&&out.size()!=size)throw new IOException("Sayfa aktarımı tamamlanamadı.");
            return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }
        public void close(){if(closed)return;closed=true;try{stream.close();}catch(IOException ignored){}finally{session.end(conn);}}
    }
    static String mime(String content){return content==null?"":content.split(";",2)[0].trim().toLowerCase(Locale.ROOT);}
    static boolean mediaPath(URL u){return u.getPath().toLowerCase(Locale.ROOT).matches(".*\\.(vvc|h266|266|av1|obu|mkv|mp4|hevc|h265|265|h264|264|dav|asf|m4v|mjpg|mjpeg|mpg|mpeg|avi|webm|mov|ts|m2ts|flv|3gp)$");}
    static boolean playlist(URL url,String mime,String prefix){
        String p=url.getPath().toLowerCase(Locale.ROOT);
        String text=prefix.replace("\ufeff","").trim();
        return p.endsWith(".m3u8")||p.endsWith(".m3u")||p.endsWith(".mpd")||mime.contains("mpegurl")||mime.contains("dash+xml")||text.startsWith("#extm3u")||text.startsWith("<mpd")||(text.startsWith("<?xml")&&text.contains("<mpd"));
    }
    static boolean isMedia(URL u,String type){return type.startsWith("video/")||type.equals("application/mp4")||type.equals("application/x-matroska")||type.equals("application/octet-stream")||(mediaPath(u)&&(type.isEmpty()||type.startsWith("application/")));}
    static String name(URL url,String type){
        String path=url.getPath();String s=path.substring(path.lastIndexOf('/')+1).replaceAll("[^\\p{L}\\p{N}._-]","_");
        if(s.length()>100)s=s.substring(s.length()-100);
        if(s.isEmpty()||s.equals(".")||s.equals("..")||!mediaPath(url)){
            if(type.equals("video/mp4")||type.equals("application/mp4"))return "link-video.mp4";
            if(type.equals("video/webm"))return "link-video.webm";
            if(type.equals("video/x-matroska")||type.equals("application/x-matroska"))return "link-video.mkv";
            return "link-video";
        }
        return s;
    }
    static String origin(URL u){return u.getProtocol()+"://"+u.getHost()+(u.getPort()<0?"":":"+u.getPort());}
    static final Pattern TAG=Pattern.compile("(?is)<(/?)(video|source|meta|a|base|link|iframe|div|section|article|button)\\b([^>]{0,4096})>");
    static final Pattern ATTR=Pattern.compile("(?is)([a-z_:][-a-z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))");
    static final Pattern ENTITY=Pattern.compile("&(?:amp|quot|apos|lt|gt|#(?:[0-9]{1,7}|x[0-9a-fA-F]{1,6}));");
    static String entities(String s){
        Matcher m=ENTITY.matcher(s);StringBuffer out=new StringBuffer();
        while(m.find()){String token=m.group(),value=token;
            switch(token){case "&amp;":value="&";break;case "&quot;":value="\"";break;case "&apos;":value="'";break;case "&lt;":value="<";break;case "&gt;":value=">";break;
            default:try{boolean hex=token.startsWith("&#x");int cp=Integer.parseInt(token.substring(hex?3:2,token.length()-1),hex?16:10);if(Character.isValidCodePoint(cp)&&cp!=0)value=new String(Character.toChars(cp));}catch(Exception ignored){}}
            m.appendReplacement(out,Matcher.quoteReplacement(value));}
        return m.appendTail(out).toString();
    }
    static Map<String,String> attrs(String s){
        Map<String,String> a=new HashMap<>();Matcher m=ATTR.matcher(s);
        while(m.find()){String v=m.group(2)!=null?m.group(2):m.group(3)!=null?m.group(3):m.group(4);a.putIfAbsent(m.group(1).toLowerCase(Locale.ROOT),entities(v));}return a;
    }
    static URL resolve(URL base,String v){if(v==null||v.trim().isEmpty())return null;try{return address(new URL(base,v.trim()).toExternalForm());}catch(IOException|RuntimeException e){return null;}}
    private static final Pattern JSON_SCRIPT=Pattern.compile("(?is)<script\\b([^>]{0,2048})>(.*?)</script\\s*>");
    private static int stringEnd(String json,int start){for(int i=start+1;i<json.length();i++){char c=json.charAt(i);if(c=='\\')i++;else if(c=='"')return i;}return -1;}
    static String jsonString(String encoded){
        StringBuilder out=new StringBuilder();try{
            for(int i=0;i<encoded.length();i++){char c=encoded.charAt(i);if(c!='\\'){out.append(c);continue;}
                c=encoded.charAt(++i);switch(c){case '"':case '\\':case '/':out.append(c);break;
                    case 'u':out.append((char)Integer.parseInt(encoded.substring(i+1,i+5),16));i+=4;break;
                    default:return null;}}
            return out.toString();
        }catch(RuntimeException e){return null;}
    }
    static void addCandidate(URL page,URL base,String raw,LinkedHashMap<String,URL> result,boolean directOnly){
        if(result.size()>=MAX_CHOICES)return;
        URL u=resolve(base,raw);if(u==null||YoutubeLink.isDelivery(u)||playlist(u,"","")||u.toExternalForm().equals(page.toExternalForm()))return;
        String id=YoutubeLink.videoId(u);if(YoutubeLink.isYoutube(u)&&id==null)return;
        if(directOnly&&id==null&&!mediaPath(u))return;
        result.putIfAbsent(id==null?u.toExternalForm():"youtube:"+id,u);
    }
    static boolean directCandidate(URL u){return u!=null&&!YoutubeLink.isDelivery(u)&&!YoutubeLink.isYoutube(u)&&mediaPath(u)&&!playlist(u,"","");}
    static List<URL> candidates(URL page,String html){
        // Read only public declared media metadata; arbitrary executable scripts are never evaluated.
        String uncommented=html.replaceAll("(?is)<!--.*?(?:-->|$)","");
        String clean=uncommented.replaceAll("(?is)<(?:script|style)\\b[^>]*>.*?(?:</(?:script|style)\\s*>|$)","");
        Matcher m=TAG.matcher(clean);URL base=page;
        while(m.find())if(m.group(1).isEmpty()&&m.group(2).equalsIgnoreCase("base")){URL u=resolve(page,attrs(m.group(3)).get("href"));if(u!=null)base=u;break;}
        m.reset();LinkedHashMap<String,URL> result=new LinkedHashMap<>();boolean video=false;
        while(m.find()&&result.size()<MAX_CHOICES){
            String tag=m.group(2).toLowerCase(Locale.ROOT);boolean closing=!m.group(1).isEmpty();Map<String,String> a=attrs(m.group(3));String source=null;
            if(tag.equals("video")){video=!closing;if(video)source=a.containsKey("src")?a.get("src"):a.get("data-src");}
            else if(!closing&&tag.equals("source")&&(video||mime(a.get("type")).startsWith("video/")))source=a.containsKey("src")?a.get("src"):a.get("data-src");
            else if(!closing&&tag.equals("iframe")){URL u=resolve(base,a.get("src"));if(u!=null&&(YoutubeLink.videoId(u)!=null||mediaPath(u)))source=a.get("src");}
            else if(!closing&&tag.equals("meta")){
                String key=a.get("property");if(key==null)key=a.get("name");
                if("contentUrl".equalsIgnoreCase(a.get("itemprop")))source=a.get("content");
                else if(key!=null&&Arrays.asList("og:video","og:video:url","og:video:secure_url","twitter:player:stream").contains(key.toLowerCase(Locale.ROOT)))source=a.get("content");
            }else if(!closing&&tag.equals("link")&&"contentUrl".equalsIgnoreCase(a.get("itemprop")))source=a.get("href");
            else if(!closing&&tag.equals("a")){URL u=resolve(base,a.get("href"));if(u!=null&&(mediaPath(u)||YoutubeLink.videoId(u)!=null||mime(a.get("type")).startsWith("video/")))source=a.get("href");}
            addCandidate(page,base,source,result,false);
            if(!closing)for(String key:new String[]{"data-video-url","data-video-src","data-mp4","data-video"})addCandidate(page,base,a.get(key),result,true);
        }
        Matcher scripts=JSON_SCRIPT.matcher(uncommented);
        while(scripts.find()&&result.size()<MAX_CHOICES){
            Map<String,String> a=attrs(scripts.group(1));String type=mime(a.get("type")),id=a.get("id");
            boolean schema=type.equals("application/ld+json");
            if(!schema&&!(type.equals("application/json")&&"__NEXT_DATA__".equals(id)))continue;
            String json=scripts.group(2).trim();
            if(!(json.startsWith("{")||json.startsWith("[")))continue;
            // Walk complete string tokens rather than repeating a nested regular expression
            // on untrusted long values. Only declared URL keys are accepted.
            boolean videoObject=schema&&Pattern.compile("\"@type\"\\s*:\\s*(?:\\[\\s*)?\"(?:https?://schema\\.org/)?VideoObject\"").matcher(json).find();
            for(int i=0;i<json.length()&&result.size()<MAX_CHOICES;i++){
                if(json.charAt(i)!='"')continue;
                int end=stringEnd(json,i);if(end<0)break;
                String key=end-i<=40?jsonString(json.substring(i+1,end)):null;i=end;
                if(key==null)continue;key=key.toLowerCase(Locale.ROOT);
                if(!Arrays.asList("contenturl","embedurl","videourl","video_url","videosrc","video_src","mp4url","mp4_url","downloadurl","download_url").contains(key))continue;
                int colon=end+1;while(colon<json.length()&&Character.isWhitespace(json.charAt(colon)))colon++;
                if(colon>=json.length()||json.charAt(colon++)!=':')continue;
                while(colon<json.length()&&Character.isWhitespace(json.charAt(colon)))colon++;
                if(colon>=json.length()||json.charAt(colon)!='"')continue;
                int stop=stringEnd(json,colon);if(stop<0)break;i=stop;
                if(stop-colon<=4096)addCandidate(page,base,jsonString(json.substring(colon+1,stop)),result,!videoObject||!key.equals("contenturl"));
            }
        }
        return new ArrayList<>(result.values());
    }
}
