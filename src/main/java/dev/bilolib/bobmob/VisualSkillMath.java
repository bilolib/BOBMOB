package dev.bilolib.bobmob;
/** Pure timing and collision calculations shared by visual casts and offline tests. */
final class VisualSkillMath {
    static int descentTicks(double height,int speed){return Math.max(2,(int)Math.ceil(height*20/speed));}
    static double jumpY(int elapsed,int rise,int hold,int descent,double height){if(elapsed<rise)return height*Math.sin(Math.PI/2*Math.max(0,elapsed)/rise);if(elapsed<rise+hold)return height;return height*Math.max(0,1-(elapsed-rise-hold)/(double)descent);}
    static int meteorImpact(int duration,int index,int count){return Math.min(duration,Math.max(4,duration/2+index*Math.max(1,duration/(2*Math.max(1,count)))));}
    static int reachedSpikes(double progress,int count){return Math.clamp((int)Math.floor(progress*count+1e-8),0,count);}
    static boolean beamHit(double along,double perpendicularSquared,double length,double width){return along>=0&&along<=length&&perpendicularSquared<=width*width/4;}
    static boolean dashHit(double along,double perpendicularSquared,double previous,double distance,double radius){
        double offset=along-Math.clamp(along,previous,distance);
        return perpendicularSquared+offset*offset<=radius*radius;
    }
    /** First contact of a swept horizontal hit circle, or +infinity for a miss. */
    static double sweptEntry(double along,double perpendicularSquared,double previous,double distance,double radius){
        double remaining=radius*radius-perpendicularSquared;
        if(remaining<0)return Double.POSITIVE_INFINITY;
        double half=Math.sqrt(remaining),entry=Math.max(previous,along-half);
        return entry<=Math.min(distance,along+half)?entry:Double.POSITIVE_INFINITY;
    }
    static boolean contactReady(int tick,Integer last,int interval){return last==null||tick-last>=interval;}
    static boolean recentMelee(int tick,int hitTick,boolean targetAvailable){return targetAvailable&&tick>=hitTick&&tick-hitTick<=10;}
    /** Moving tornadoes finish at the chosen distance; zero speed uses the stationary duration. */
    static int tornadoDuration(int speed,int range,int stationaryTicks){return speed<=0?stationaryTicks:Math.max(2,(int)Math.ceil(range*20d/speed));}
    /** All area diameters are full widths, not radii. */
    static double radius(double diameter){return Math.max(0,diameter)/2d;}
    static boolean withinArea(double horizontalSquared,double diameter){double r=radius(diameter);return horizontalSquared<=r*r;}
    static boolean waveHit(double distance,double previous,double current,double width){return distance>=Math.max(0,previous-width/2d)&&distance<=current+width/2d;}
    static double groundScale(double base,double progress,boolean expands){return base*(expands?Math.max(.01,Math.min(1,progress)):1);}
    static int movingDuration(int speed,int range,int stationaryTicks){return tornadoDuration(speed,range,stationaryTicks);}
    static double travel(double speed,int ticks,double range){return Math.min(range,Math.max(0,speed*ticks/20d));}
}
