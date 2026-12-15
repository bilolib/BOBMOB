package dev.bilolib.bobmob;

/** Angles in degrees. A round is a simultaneous fan, a burst is a sequence of rounds. */
record ProjectilePattern(int count, int spread, int rounds, int interval, int sweep, int turn) {
    static double offset(int index,int total,int arc){
        return total<=1 ? 0 : arc*(index/(total-1d)-.5);
    }
    double angle(int round,int index,int actualCount){
        return offset(round,rounds,sweep)+offset(index,actualCount,spread);
    }
    int due(int round){return round*interval;}
    int duration(int flight){return due(rounds-1)+flight;}
    double steer(double heading,double desired,int ticks){
        double delta=Math.IEEEremainder(desired-heading,360);
        double cap=turn*(double)ticks;
        return heading+Math.clamp(delta,-cap,cap);
    }
    int available(int freeDisplays,int parts){
        return Math.min(count,Math.max(0,freeDisplays)/Math.max(1,parts));
    }
}
