package com.olgunteknoloji.netgoruntu;
public final class PlaybackTimingTest {
    public static void main(String[] args){
        if(PlaybackTiming.speed(.60)!=.60||PlaybackTiming.speed(.20)!=.20||PlaybackTiming.rate(60)!=60||PlaybackTiming.rate(17)!=0)throw new AssertionError("Speed/rate validation");
        for(double speed:PlaybackTiming.SPEEDS)for(int base:PlaybackTiming.RATES){
            final double sourceFps=10,duration=2;
            String graph=PlaybackTiming.filter(0,19,base,speed,sourceFps,true);
            String audio="atrim=start=0:end=2,asetpts=PTS-STARTPTS"+PlaybackTiming.audioTempo(PlaybackTiming.audioFactor(base,speed,sourceFps,true,20,duration));
            System.out.println(base+"\t"+speed+"\t"+graph+"\t"+String.join("|",PlaybackTiming.videoArgs(base,speed,sourceFps,true))+"\t"+audio);
        }
    }
}
