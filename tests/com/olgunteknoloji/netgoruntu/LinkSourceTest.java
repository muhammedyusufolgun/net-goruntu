package com.olgunteknoloji.netgoruntu;

import com.sun.net.httpserver.HttpsServer;
import com.sun.net.httpserver.HttpsConfigurator;
import javax.net.ssl.*;
import java.security.KeyStore;
import com.sun.net.httpserver.HttpExchange;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

public final class LinkSourceTest {
    static void require(boolean b,String message){if(!b)throw new AssertionError(message);}
    static void rejected(IO action,String message)throws Exception{
        try{action.run();throw new AssertionError("Not rejected: "+message);}catch(IOException expected){}
    }
    interface IO{void run()throws Exception;}
    static void send(HttpExchange x,String type,byte[] body)throws IOException{
        x.getResponseHeaders().set("Content-Type",type);x.sendResponseHeaders(200,body.length);try(OutputStream out=x.getResponseBody()){out.write(body);}
    }
    public static void main(String[] args)throws Exception{
        byte[] video=Files.readAllBytes(Paths.get(args[0]));String page="<html><head><meta content='/media.mp4?x=1&amp;y=2' property='og:video'></head><body>"+
            "<video controls><source src='/media.mp4?x=1&amp;y=2' type='video/mp4'><source src='/second.mp4'></video>"+
            "<a href='http://insecure.test/no.mp4'>bad</a><a href='/live.m3u8'>stream</a><script>var f=\"<video src='/fake.mp4'>\";</script></body></html>";
        KeyStore keys=KeyStore.getInstance("PKCS12");char[] pass="fixturepass".toCharArray();
        try(InputStream in=Files.newInputStream(Paths.get(args[2]))){keys.load(in,pass);}
        KeyManagerFactory km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(keys,pass);
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(keys);
        SSLContext tls=SSLContext.getInstance("TLS");tls.init(km.getKeyManagers(),tm.getTrustManagers(),null);
        HttpsServer server=HttpsServer.create(new InetSocketAddress("127.0.0.1",0),0);server.setHttpsConfigurator(new HttpsConfigurator(tls));
        // Test-only certificate trust. Normal hostname verification is retained.
        HttpsURLConnection.setDefaultSSLSocketFactory(tls.getSocketFactory());
        server.createContext("/page",x->send(x,"text/html; charset=utf-8",page.getBytes(StandardCharsets.UTF_8)));
        server.createContext("/media.mp4",x->send(x,"video/mp4",video));
        server.createContext("/second.mp4",x->send(x,"application/octet-stream",video));
        server.createContext("/redirect",x->{x.getResponseHeaders().set("Location","/page");x.sendResponseHeaders(302,-1);x.close();});
        server.createContext("/badredirect",x->{x.getResponseHeaders().set("Location","http://insecure.test/no.mp4");x.sendResponseHeaders(302,-1);x.close();});
        server.createContext("/private",x->{x.getResponseHeaders().set("Location","https://127.0.0.1/video.mp4");x.sendResponseHeaders(302,-1);x.close();});
        server.createContext("/playlist",x->send(x,"application/octet-stream","#EXTM3U\nhttps://example.test/media.mp4".getBytes(StandardCharsets.UTF_8)));
        server.createContext("/large",x->{x.getResponseHeaders().set("Content-Type","video/mp4");x.sendResponseHeaders(200,LinkSource.MAX_VIDEO+1);x.close();});
        server.createContext("/ytredirect",x->{x.getResponseHeaders().set("Location","https://youtube.com/shorts/AbCdeFGhI-1?is=fixture_share");x.sendResponseHeaders(302,-1);x.close();});
        server.start();int port=server.getAddress().getPort();
        // Actual local HTTPS transport with test-only routing. Production uses
        // the default HTTPS connection, public DNS validation and system TLS trust.
        LinkSource.Connector transport=u->(HttpURLConnection)new URL("https://127.0.0.1:"+port+u.getFile()).openConnection();
        LinkSource.HostCheck host=u->{require("https".equals(u.getProtocol()),"HTTPS guarded");if(!u.getHost().equals("example.test"))throw new IOException("Blocked host");};
        try{
            rejected(()->LinkSource.address("http://example.test/media.mp4"),"cleartext");
            rejected(()->LinkSource.address("file:///etc/passwd"),"file scheme");
            rejected(()->LinkSource.address("https://user:pass@example.test/media.mp4"),"credentials");
            require(!LinkSource.publicAddress(InetAddress.getByName("127.0.0.1"))&&!LinkSource.publicAddress(InetAddress.getByName("192.168.1.2"))&&!LinkSource.publicAddress(InetAddress.getByName("100.64.1.1"))&&!LinkSource.publicAddress(InetAddress.getByName("fc00::1")),"local/private");
            List<URL> candidates;
            try(LinkSource.Session session=new LinkSource.Session(()->{},transport,host);LinkSource.Response r=session.open(LinkSource.address("https://example.test/redirect"))){
                require(r.page,"page response");candidates=LinkSource.candidates(r.url,r.pageText());
            }
            require(candidates.size()==2&&candidates.get(0).getQuery().equals("x=1&y=2")&&candidates.get(1).getPath().equals("/second.mp4"),"ordered media links / escaped params / script excluded");
            List<URL> declared=LinkSource.candidates(LinkSource.address("https://example.test/article?reels=1"),
                "<html><script type='application/ld+json'>{\"@type\":\"VideoObject\",\"contentUrl\":\"https:\\/\\/example.test\\/media.mp4?x=1\\u0026y=2\"}</script>"+
                "<script id='__NEXT_DATA__' type='application/json'>{\"props\":{\"pageProps\":{\"videoUrl\":\"/second.mp4\"}}}</script>"+
                "<div data-video-url='/third.mp4'></div><script>var o={\"videoUrl\":\"https://example.test/evil.mp4\"}</script>"+
                "<script type='application/ld+json'>{\"videoUrl\":\"https://fake.googlevideo.com/file.mp4\",\"downloadUrl\":\"/stream.m3u8\"}</script></html>");
            require(declared.size()==3,"declared metadata, lazy video attributes and filtering: "+declared);
            require(declared.stream().anyMatch(u->"x=1&y=2".equals(u.getQuery())),"JSON escaped URL");
            require(declared.stream().anyMatch(u->u.getPath().equals("/second.mp4")),"Next JSON direct video");
            require(declared.stream().anyMatch(u->u.getPath().equals("/third.mp4")),"lazy media attribute");
            require(LinkSource.directCandidate(LinkSource.address("https://example.test/clip.mp4?source=public")),"direct page media");
            require(!LinkSource.directCandidate(LinkSource.address("https://example.test/clip.m3u8"))&&!LinkSource.directCandidate(LinkSource.address("https://r1.googlevideo.com/clip.mp4"))&&!LinkSource.directCandidate(LinkSource.address("https://youtube.com/shorts/AbCdeFGhI-1")),"protected delivery or playlist excluded");
            try(LinkSource.Session session=new LinkSource.Session(()->{},transport,host);LinkSource.Response r=session.open(declared.stream().filter(u->u.getPath().equals("/media.mp4")).findFirst().get())){
                require(!r.page&&r.size==video.length,"whole video size");
                byte[] fetched=r.stream.readAllBytes();
                require(Arrays.equals(MessageDigest.getInstance("SHA-256").digest(video),MessageDigest.getInstance("SHA-256").digest(fetched)),"download byte equality");
                Files.write(Paths.get(args[1]),fetched);
            }
            try(LinkSource.Session session=new LinkSource.Session(()->{},transport,host)){
                for(String bad:new String[]{"badredirect","private","playlist","large"})rejected(()->{try(LinkSource.Response ignored=session.open(LinkSource.address("https://example.test/"+bad))){}},bad);
                try{session.open(LinkSource.address("https://example.test/ytredirect"));throw new AssertionError("Missing YouTube redirect route");}
                catch(LinkSource.PlayerPage p){require("AbCdeFGhI-1".equals(YoutubeLink.videoId(p.url)),"redirected YouTube ID");}
                session.cancel();rejected(()->session.open(candidates.get(0)),"cancelled");
            }
            System.out.println("PASS link-page selection, real HTTPS fixture payload byte equality, redirect controls, private/cleartext/playlist/oversize rejection and cancellation.");
        }finally{server.stop(0);}
    }
}
