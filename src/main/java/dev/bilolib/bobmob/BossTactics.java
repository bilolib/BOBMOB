package dev.bilolib.bobmob;

/** Geometry shared by skill selection, windup checks and the last check before takeoff. */
final class BossTactics {
    static final double CLOSE=4;
    static boolean near(double flatSquared,double dy){
        return flatSquared<=CLOSE*CLOSE&&Math.abs(dy)<=3;
    }
    static boolean closeSkill(String type){
        return type.equals("melee")||type.equals("slam")||type.equals("shockwave");
    }
    static boolean fits(String type,boolean closeThreat,double flatSquared,double dy,
                        int activation,int range,int height,double radius,int travel,int speed){
        double squared=flatSquared+dy*dy;
        if(activation>0&&squared>activation*(double)activation)return false;
        if(type.equals("meteor"))return !closeThreat;
        if(Math.abs(dy-(type.equals("projectile")?.9:0))>height)return false;
        boolean near=near(flatSquared,dy);
        if(type.equals("slam"))return near&&flatSquared<=radius*radius;
        if(type.equals("melee"))return near&&flatSquared<=range*range;
        if(type.equals("shockwave"))return (!closeThreat||near)&&flatSquared<=range*range;
        if(closeThreat)return false;
        if(type.equals("laser"))return squared<=range*range;
        double reach=switch(type){
            case "tornado" -> speed==0?radius:travel;
            case "leap" -> Math.min(range,16);
            case "projectile","dash" -> speed==0?radius:range;
            case "spikes" -> range;
            default -> -1;
        };
        return reach>=0&&flatSquared<=reach*reach;
    }
}
