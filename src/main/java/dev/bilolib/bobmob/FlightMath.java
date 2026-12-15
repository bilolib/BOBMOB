package dev.bilolib.bobmob;

/** Pure rules for flight movement and aerial skill range. */
final class FlightMath {
    static boolean wantsAir(String mode,int hp,int landBelow,int tick,int forcedUntil){
        return !mode.equals("land") && tick>=forcedUntil && (landBelow==0||hp>landBelow);
    }
    static double step(double delta,double limit){return Math.clamp(delta,-limit,limit);}
    static double[] offset(String mode,double time,double radius,double dx,double dz){
        if(mode.equals("orbit"))return new double[]{Math.cos(time)*radius,Math.sin(time)*radius};
        if(mode.equals("zigzag")){double length=Math.hypot(dx,dz);if(length<.001)return new double[]{radius,0};return new double[]{-dx/length*radius+dz/length*Math.sin(time*2)*radius*.65,-dz/length*radius-dx/length*Math.sin(time*2)*radius*.65};}
        return new double[]{0,0};
    }
    static boolean projectileFits(double flat,double dy,int activation,int range,int speed,double radius){
        double distance=flat+dy*dy;
        return (activation==0||distance<=activation*(double)activation)&&distance<=Math.pow(speed==0?radius:range,2);
    }
    static boolean diveFits(double flat,double dy,int activation,int range,double radius,boolean slam){
        return dy<=1&& (activation==0||flat+dy*dy<=activation*(double)activation)&&flat<=Math.pow(slam?radius:Math.min(range,16),2);
    }
}
