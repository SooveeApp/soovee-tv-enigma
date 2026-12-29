package online.soovee.tv;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Collections;

/** Stable rolling source presentation-interval estimate, never display refresh rate. */
final class FrameRateEstimate {
    private final ArrayDeque<Long> times=new ArrayDeque<>();
    private long previous=-1,span;
    synchronized double add(long pts){
        if(previous<0){previous=pts;return 0;}
        long delta=pts-previous;previous=pts;
        if(delta<5000||delta>150000){times.clear();span=0;return 0;}
        times.add(delta);span+=delta;
        while(times.size()>600||span>10_000_000L){span-=times.removeFirst();}
        if(span<5_000_000L||times.size()<80)return 0;
        ArrayList<Long> ordered=new ArrayList<>(times);Collections.sort(ordered);long median=ordered.get(ordered.size()/2);int good=0;
        for(long n:ordered)if(Math.abs(n-median)<=median*.08)good++;
        if(good<ordered.size()*.94)return 0;
        return Math.round(100_000_000.0/median)/100.0;
    }
}
