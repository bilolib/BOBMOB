package dev.bilolib.bobmob;

final class BurrowMath {
    static boolean hit(double dx,double dy,double dz,double radius,double height){return dx*dx+dz*dz<=radius*radius&&Math.abs(dy)<=height;}
    static double[] step(double dx,double dz,double max){double len=Math.hypot(dx,dz);return len<=max||len==0?new double[]{dx,dz}:new double[]{dx*max/len,dz*max/len};}
    static double[][] candidates(double dx,double dz,double max){
        double[] direct=step(dx,dz,max);double[][] result=new double[9][2];
        double[] angles={0,30,-30,60,-60,90,-90,120,-120};
        for(int i=0;i<angles.length;i++){double r=Math.toRadians(angles[i]),c=Math.cos(r),s=Math.sin(r);result[i][0]=direct[0]*c-direct[1]*s;result[i][1]=direct[0]*s+direct[1]*c;}
        return result;
    }
    static boolean translated(double x,double z,double nx,double nz){return Math.hypot(nx-x,nz-z)>.001;}
    static int hitTick(int requested,int duration){return Math.max(0,Math.min(requested,Math.max(0,duration-1)));}
    static boolean ready(int tick,int start,int delay){return tick-start>=delay;}
    static boolean surfaceExpired(int tick,int since,int duration){return ready(tick,since,duration);}
    static boolean repeatDive(int tick,int since,int interval,boolean series,int count,int max){return series&&count>0&&count<max&&ready(tick,since,interval);}
    static boolean underground(String state){return state.equals("buried")||state.equals("dive");}
    static boolean mayTranslate(boolean rooted,String state,boolean underground){return !rooted||underground&&state.equals("buried");}
    static boolean emergeReady(boolean rooted,double distance,double dy,int near,int height,boolean timeout,boolean ambush){
        return rooted?Math.abs(dy)<=height&&canEmerge(distance,near,false,ambush):canEmerge(distance,near,timeout,ambush);
    }
    static boolean canEmerge(double distance,int near,boolean timeout,boolean ambush){return distance<=(ambush?.75:near)||timeout;}
    // At least one fully hidden update before the jump, and two ticks before reveal.
    static boolean teleportReady(int elapsed,int wait){return elapsed>=Math.max(2,wait);}
    static boolean revealReady(int tick,int relocatedAt){return relocatedAt>=0&&tick-relocatedAt>=2;}
    static double[][] teleportOffsets(double dx,double dz,int radius,boolean under){
        java.util.ArrayList<double[]> offsets=new java.util.ArrayList<>();
        if(under)offsets.add(new double[]{0,0});
        double angle=Math.hypot(dx,dz)<.001?0:Math.atan2(dz,dx);
        for(int r=radius;r>=1;r=Math.max(0,r-2))for(int i=0;i<8;i++){
            double a=angle+i*Math.PI/4;offsets.add(new double[]{Math.cos(a)*r,Math.sin(a)*r});
        }
        if(radius%2==0)for(int i=0;i<8;i++){double a=angle+i*Math.PI/4;offsets.add(new double[]{Math.cos(a),Math.sin(a)});}
        return offsets.toArray(double[][]::new);
    }
}
