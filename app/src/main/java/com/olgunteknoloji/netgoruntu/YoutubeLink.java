package com.olgunteknoloji.netgoruntu;

import java.net.URL;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only recognizes official YouTube video URLs. Never resolves or extracts media streams. */
final class YoutubeLink {
    private static final Pattern ID=Pattern.compile("[A-Za-z0-9_-]{11}");
    private static String host(URL u){return u.getHost().toLowerCase(Locale.ROOT);}
    private static boolean domain(String host,String suffix){return host.equals(suffix)||host.endsWith("."+suffix);}
    static boolean isYoutube(URL u){String h=host(u);return domain(h,"youtube.com")||h.equals("youtu.be")||h.equals("www.youtu.be")||domain(h,"youtube-nocookie.com");}
    static boolean isDelivery(URL u){return domain(host(u),"googlevideo.com");}
    static boolean validId(String id){return id!=null&&ID.matcher(id).matches();}
    static String videoId(URL u){
        if(!isYoutube(u)||!"https".equalsIgnoreCase(u.getProtocol())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))return null;
        String path=u.getPath(),h=host(u),id=null;
        if(h.equals("youtu.be")||h.equals("www.youtu.be")){
            if(path.matches("/[A-Za-z0-9_-]{11}/?"))id=path.substring(1,12);
        }else if(path.matches("/(?:shorts|embed|live)/[A-Za-z0-9_-]{11}/?")){
            String[] p=path.split("/");id=p[2];
        }else if(path.equals("/watch")||path.equals("/watch/")){
            String q=u.getQuery();if(q!=null)for(String item:q.split("&")){
                if(!item.startsWith("v="))continue;String value=item.substring(2);
                if(id!=null&&!id.equals(value))return null;id=value;
            }
        }
        return validId(id)?id:null;
    }
    static String embed(String id){if(!validId(id))throw new IllegalArgumentException("Geçersiz YouTube video kimliği.");return "https://www.youtube.com/embed/"+id+"?playsinline=1";}
    static String watch(String id){if(!validId(id))throw new IllegalArgumentException("Geçersiz YouTube video kimliği.");return "https://www.youtube.com/watch?v="+id;}
}
