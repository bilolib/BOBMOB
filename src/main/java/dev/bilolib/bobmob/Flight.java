package dev.bilolib.bobmob;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.util.Vector;
import org.bukkit.configuration.file.YamlConfiguration;
import dev.bilolib.bobmob.BobMob.Actor;

/** Opt-in arena boss flight; one controller per actor, no persistent runtime state. */
final class Flight {
    static final String ROOT="flight.";
    static final List<String> MODES=List.of("hover","orbit","zigzag","land");
    final Actor a; final BobMob b;
    int forcedUntil, lastStep=-1; boolean airborne, landing, initialized, takingOff;
    double orbitAngle;
    String motion="hover";
    Flight(BobMob b,Actor a){this.b=b;this.a=a;}
    static boolean enabled(Actor a){return a!=null&&a.arena!=null&&!a.arenaAdd&&a.spec.getBoolean("boss")&&a.spec.getBoolean(ROOT+"enabled");}
    static boolean inAir(Actor a){return enabled(a)&&a.flight!=null&&a.flight.airborne;}
    static boolean flag(Actor a,String key,boolean def){return a.spec.getBoolean(ROOT+key,def);}
    static int n(YamlConfiguration c,String key,int def,int min,int max){return Math.clamp(c.getInt(ROOT+key,def),min,max);}
    int n(String key,int def,int min,int max){return n(a.spec,key,def,min,max);}
    String mode(){String base=a.spec.getString(ROOT+"mode","orbit");String phase=a.spec.getString(ROOT+"phase."+a.life.phase,"inherit");return MODES.contains(phase)?phase:base;}
    static boolean skillAllowed(Actor a,String type){
        if(!enabled(a)||a.flight==null)return true;
        if(a.flight.landing)return false;
        if(!inAir(a))return true;
        return switch(type){case "projectile","laser","tornado"->flag(a,"ranged",true);case "leap"->flag(a,"dive",true);case "slam"->flag(a,"slam",true);case "melee"->flag(a,"melee",false);case "meteor"->flag(a,"bombard",true);default->false;};
    }
    void damaged(){int ticks=n("fallTicks",0,0,200);if(!airborne||ticks==0)return;forcedUntil=b.tick+ticks;landing=true;b.arenas.advanced.interrupt(a);a.pendingTarget=null;}
    static boolean point(Arenas.Arena arena,Location q){return VisualSkills.loaded(q)&&arena.inside(q)&&q.getBlock().isPassable();}
    static boolean clear(Actor a,Location q){
        double half=Math.max(.25,a.body.getWidth()/2),h=Math.max(.5,a.body.getHeight());
        // Check all occupied block columns, including large scaled bodies.
        for(int x=(int)Math.floor(q.getX()-half);x<=Math.floor(q.getX()+half);x++)
            for(int z=(int)Math.floor(q.getZ()-half);z<=Math.floor(q.getZ()+half);z++)
                for(int y=q.getBlockY();y<=Math.floor(q.getY()+h-.001);y++){
                    Location p=new Location(q.getWorld(),x,y,z);if(!point(a.arena,p))return false;
                }
        return true;
    }
    static boolean sweep(Actor a,Location from,Location to){Vector delta=to.toVector().subtract(from.toVector());int count=Math.max(1,(int)Math.ceil(delta.length()*5));for(int i=1;i<=count;i++)if(!clear(a,from.clone().add(delta.clone().multiply(i/(double)count))))return false;return true;}
    static Location floor(Actor a,Location pos){
        Location q=pos.clone();q.setY(q.getBlockY());
        for(int i=0;i<=64;i++,q.subtract(0,1,0)){
            if(!VisualSkills.loaded(q)||!a.arena.inside(q))return null;
            Location below=q.clone().subtract(0,1,0);
            if(VisualSkills.loaded(below)&&below.getBlock().getType().isSolid()&&clear(a,q))return q;
        }return null;
    }
    boolean move(Location here,Location next){if(!sweep(a,here,next)||!a.body.teleport(next))return false;a.body.setVelocity(new Vector());a.body.setFallDistance(0);return true;}
    boolean heightSafe(Location here,Location next,int min,int max){
        Location support=floor(a,next);if(support==null)return false;
        double height=next.getY()-support.getY();
        Location oldSupport=floor(a,here);double old=oldSupport==null?height:here.getY()-oldSupport.getY();
        // Permit recovery towards the band, not a move that increases the violation.
        if(height>max+.01&&height>=old-.001)return false;
        if(height<min-.01&&!takingOff&&height<=old+.001)return false;
        return true;
    }
    /** Returns true while controlling movement, false for regular ground combat. */
    boolean tick(){
        var here=a.body.getLocation();
        if(!initialized){initialized=true;a.body.setGravity(true);}
        int hp=(int)Math.ceil(100*a.body.getHealth()/a.maximum());
        boolean want=FlightMath.wantsAir(mode(),hp,n("landBelow",0,0,100),b.tick,forcedUntil);
        var adv=b.arenas.advanced;
        if(adv.visual.busy(a)&&adv.visual.controlsBody(a))return true;
        if(!want&&!airborne&&!landing){a.body.setGravity(true);return false;}
        if(!want&&airborne)landing=true;
        if(want&&!landing&&!airborne){airborne=true;takingOff=true;a.pendingTarget=null;a.stopPath();a.body.setGravity(false);}
        if(!airborne&&!landing)return false;
        a.stopPath();a.body.setGravity(false);a.body.setVelocity(new Vector());a.body.setFallDistance(0);
        if(lastStep>=0&&b.tick-lastStep<2)return true;lastStep=b.tick;
        if(landing){
            motion="land";Location floor=floor(a,here);
            if(floor==null){Location spawn=a.arena.spawn();if(spawn!=null){Vector delta=spawn.toVector().subtract(here.toVector()).setY(0);if(delta.lengthSquared()>.001){double len=Math.min(delta.length(),n("horizontalSpeed",5,1,16)/10d);move(here,here.clone().add(delta.normalize().multiply(len)));}}return true;}
            double dy=floor.getY()-here.getY();
            if(Math.abs(dy)<.08){airborne=false;landing=false;takingOff=false;a.body.setGravity(true);forcedUntil=Math.max(forcedUntil,b.tick+20);return false;}
            Location next=here.clone().add(0,FlightMath.step(dy,n("verticalSpeed",4,1,16)/10d),0);move(here,next);return true;
        }
        var players=a.arena.players();
        boolean casting=a.skills!=null&&a.skills.cast!=null||adv.visual.busy(a);
        if(players.isEmpty()||adv.paused(a)||b.tick<a.stunnedUntil||flag(a,"holdCast",true)&&casting||adv.visual.locked(a)){motion="hover";return true;}
        String targetMode=a.arena.c.getString("target","nearest");
        Player target=players.stream().min(Comparator.comparingDouble(p->switch(targetMode){case "highest_damage"->-a.life.damage.getOrDefault(p.getUniqueId(),0d);case "lowest_health"->p.getHealth();default->p.getLocation().distanceSquared(here);})).orElse(null);
        if(target==null)return true;
        Location targetPos=target.getLocation();
        double dx=targetPos.getX()-here.getX(),dz=targetPos.getZ()-here.getZ();
        int min=n("minHeight",4,1,32),max=n("maxHeight",8,1,48);
        double height=(min+max)*.5;
        // Heights are measured above ground, not absolute world Y.
        Location ground=floor(a,here);if(ground==null){motion="hover";return true;}
        orbitAngle+=.08;double[] offset=FlightMath.offset(mode(),orbitAngle,n("radius",6,2,24),dx,dz);
        Location goal=targetPos.clone().add(offset[0],height,offset[1]);
        if(mode().equals("hover")&&Math.hypot(dx,dz)<n("radius",6,2,24)){goal.setX(here.getX());goal.setZ(here.getZ());}
        goal.setY(Math.clamp(goal.getY(),ground.getY()+min,ground.getY()+max));
        if(flag(a,"melee",false)&&a.body.hasLineOfSight(target)&&b.tick>=a.nextStrike){goal=targetPos.clone().add(0,min,0);goal.setY(Math.clamp(goal.getY(),ground.getY()+min,ground.getY()+max));}
        Vector flat=goal.toVector().subtract(here.toVector()).setY(0);double speed=n("horizontalSpeed",5,1,16)/10d;
        if(flat.length()>speed)flat.normalize().multiply(speed);
        double dy=FlightMath.step(goal.getY()-here.getY(),n("verticalSpeed",4,1,16)/10d);
        Location next=here.clone().add(flat).add(0,dy,0);Vector facing=targetPos.toVector().subtract(here.toVector());if(facing.lengthSquared()>.0001)next.setYaw(here.clone().setDirection(facing).getYaw());
        if(!heightSafe(here,next,min,max)||!move(here,next)){
            boolean moved=false;for(Vector detour:List.of(new Vector(0,Math.min(n("verticalSpeed",4,1,16)/10d,Math.abs(dy)+.2),0),new Vector(flat.getZ(),0,-flat.getX()),new Vector(-flat.getZ(),0,flat.getX()))) {
                Location alternate=here.clone().add(detour);if(heightSafe(here,alternate,min,max)&&move(here,alternate)){moved=true;break;}}
            if(!moved){motion="hover";return true;}
        }
        motion=takingOff?"takeoff":flat.lengthSquared()>.002?"fly":Math.abs(dy)>.05?"wings":"hover";
        if(takingOff&&here.getY()>=ground.getY()+min-.25)takingOff=false;
        if(flag(a,"melee",false)&&a.body.getLocation().distanceSquared(targetPos)<=Math.pow(a.meleeReach(target),2)&&a.body.hasLineOfSight(target)&&!casting)a.engage(target);
        return true;
    }
    String clip(){String chosen=a.spec.getString(ROOT+"clip."+motion,motion);if(a.visual.clips.containsKey(chosen))return chosen;String wings=a.spec.getString(ROOT+"clip.wings","wings");if(a.visual.clips.containsKey(wings))return wings;String fly=a.spec.getString(ROOT+"clip.fly","fly");return a.visual.clips.containsKey(fly)?fly:"idle";}
    static String diveClip(Actor a){return a.spec.getString(ROOT+"clip.dive","dive");}
}
