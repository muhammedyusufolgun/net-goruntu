package com.olgunteknoloji.netgoruntu;

import java.net.URL;
import java.util.List;
import java.io.IOException;

public final class YoutubeLinkTest {
    static final String ID="AbCdeFGhI-1";
    static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        String[] supported={
            "https://youtube.com/shorts/"+ID+"?is=fixture_share",
            "https://www.youtube.com/shorts/"+ID+"?si=other",
            "https://m.youtube.com/watch?v="+ID+"&t=10",
            "https://www.youtube.com/watch?feature=share&v="+ID,
            "https://youtu.be/"+ID+"?si=share",
            "https://www.youtube.com/embed/"+ID,
            "https://www.youtube-nocookie.com/embed/"+ID,
            "https://www.youtube.com/live/"+ID
        };
        for(String raw:supported){
            URL u=LinkSource.address(raw);require(ID.equals(YoutubeLink.videoId(u)),"recognize "+raw);
            try(LinkSource.Session session=new LinkSource.Session(()->{},ignored->{throw new AssertionError("No media fetch for YouTube");},ignored->{throw new AssertionError("No DNS lookup for YouTube");})){
                try{session.open(u);throw new AssertionError("Expected player route");}
                catch(LinkSource.PlayerPage routed){require(ID.equals(YoutubeLink.videoId(routed.url)),"same video id");}
            }
        }
        require(YoutubeLink.embed(ID).equals("https://www.youtube.com/embed/"+ID+"?playsinline=1"),"official embedded player");
        require(YoutubeLink.watch(ID).equals("https://www.youtube.com/watch?v="+ID),"official watch fallback");
        String[] rejected={
            "https://youtube.com.evil.example/shorts/"+ID,
            "https://notyoutube.com/watch?v="+ID,
            "https://youtu.be.evil.example/"+ID,
            "https://www.youtube.com/channel/"+ID,
            "https://www.youtube.com/shorts/short",
            "https://www.youtube.com/watch?v="+ID+"&v=abcdefghijk",
            "https://www.youtube.com/shorts/"+ID+"/extra",
            "https://www.youtube.com:8443/watch?v="+ID,
            "http://www.youtube.com/watch?v="+ID,
            "https://name@www.youtube.com/watch?v="+ID
        };
        for(String raw:rejected)require(YoutubeLink.videoId(new URL(raw))==null,"reject "+raw);
        try(LinkSource.Session session=new LinkSource.Session(()->{},ignored->{throw new AssertionError("Delivery route fetched");},ignored->{throw new AssertionError("Delivery host resolved");})){
            try{session.open(new URL("https://rr1---sn-example.googlevideo.com/videoplayback"));throw new AssertionError("Delivery media should be rejected");}
            catch(IOException expected){require(expected.getMessage().contains("YouTube"),"delivery explanation");}
        }
        String html="<html><iframe src='https://www.youtube.com/embed/"+ID+"'></iframe>"+
            "<meta property='og:video' content='https://youtu.be/"+ID+"'>"+
            "<iframe src='https://unknown.example/embed/"+ID+"'></iframe>"+
            "<source type='video/mp4' src='https://rr1.googlevideo.com/video.mp4'>"+
            "<video src='/local.mp4'></video></html>";
        List<URL> candidates=LinkSource.candidates(new URL("https://example.test/page"),html);
        require(candidates.size()==2&&ID.equals(YoutubeLink.videoId(candidates.get(0)))&&candidates.get(1).getPath().equals("/local.mp4"),"recognized player, deduplicated and direct file retained");
        System.out.println("PASS Shorts link, watch/share/embed/live URL parsing, official player-only route, redirect host validation, YouTube delivery rejection and mixed-page discovery.");
    }
}
