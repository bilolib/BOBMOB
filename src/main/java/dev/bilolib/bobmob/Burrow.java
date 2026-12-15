package dev.bilolib.bobmob;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.bukkit.potion.*;
import dev.bilolib.bobmob.BobMob.Actor;


final class Burrow {
    static final String ROOT="burrow.";
    static final List<String> MODES=List.of("chase","orbit","ambush","teleport","surface");
    static final List<String> ATTACKS=List.of("bite","quake","poison");
    final BobMob b; final Actor a;
    String state="surface",attack="bite"; int since,lastStep=-1,lastAttack=-100,sequence,bursts,phase=-1,surfaceSince;
    boolean initialized,originalGravity,originalAI,originalCollision,struck,ownHit,empty;
    double angle; UUID target; Location fixedSurface; int lastReport=-1000, blockedSteps, relocatedAt=-1, lastTeleportTry=-1000; String lastReason="";
    Burrow(BobMob b,Actor a){this.b=b;this.a=a;}
    static boolean enabled(Actor a){return a!=null&&a.arena!=null&&!a.arenaAdd&&a.spec.getBoolean("boss")&&a.spec.getBoolean(ROOT+"enabled");}
    static boolean hidden(Actor a){return enabled(a)&&a.burrow!=null&&a.burrow.state.equals("buried")&&(a.burrow.teleportMode()||!a.burrow.flag("visible",false));}
    static double visualDepth(Actor a){return enabled(a)&&a.burrow!=null&&a.burrow.state.equals("buried")&&!a.burrow.teleportMode()?a.burrow.n("depth",2,0,16):0;}
    static boolean immune(Actor a){return enabled(a)&&a.burrow!=null&&BurrowMath.underground(a.burrow.state)&&a.burrow.flag("immune",true);}
    static boolean ownHit(Actor a){return enabled(a)&&a.burrow!=null&&a.burrow.ownHit;}
    static boolean normalSkills(Actor a){return !enabled(a)||a.burrow!=null&&a.burrow.state.equals("surface")&&a.burrow.flag("surfaceSkills",true)&&(a.skills!=null&&a.skills.cast!=null||a.burrow.rooted()||a.burrow.mode().equals("surface")||!a.burrow.eligibleHere(a.body.getLocation())||!BurrowMath.surfaceExpired(a.burrow.b.tick,a.burrow.surfaceSince,a.burrow.n("surfaceTicks",100,0,1200)));}
    static boolean skillAllowed(Actor a,String type){return !enabled(a)||!Set.of("slam","leap","dash","melee").contains(type);}
    int n(String k,int d,int min,int max){return Math.clamp(a.spec.getInt(ROOT+k,d),min,max);}
    boolean flag(String k,boolean d){return a.spec.getBoolean(ROOT+k,d);}
    boolean teleportMode(){return mode().equals("teleport");}
    boolean rooted(){return flag("rooted",false)||teleportMode();}
    String mode(){String p=a.spec.getString(ROOT+"phase."+a.life.phase+".mode","inherit");return MODES.contains(p)?p:a.spec.getString(ROOT+"mode","chase");}
    String pattern(){return a.spec.getString(ROOT+"phase."+a.life.phase+".attacks",a.spec.getString(ROOT+"attacks","bite,quake,poison"));}
    String clip(){String key=state.equals("attack")?attack:state;String d=switch(key){case "buried"->mode().equals("orbit")?"sand_move_circling":"sand_move";case "emerge"->"emergence";case "dive"->"roar_dive";case "bite"->"bite";case "quake"->"earthquake";case "poison"->"poison_spit";default->"emerged_idle";};String c=a.spec.getString(ROOT+"clip."+key,d);return a.visual.clips.containsKey(c)?c:a.visual.clips.containsKey(d)?d:"idle";}
    int duration(){var c=a.visual.clips.get(clip());return c==null?n("fallbackTicks",24,4,200):Math.clamp((int)Math.ceil(c.length*20/a.animationSpeed()),4,600);}
    void report(String reason){
        if(!flag("debug",false))return;
        if(reason.equals(lastReason)&&b.tick-lastReport<100)return;
        if(b.tick-lastReport<20)return;
        lastReason=reason;lastReport=b.tick;
        Location q=a.body.getLocation();
        b.getLogger().info("[Burrow] "+a.model.id+" arena="+a.arena.id+" state="+state+" "+reason+" at="+String.format(Locale.ROOT,"%.2f,%.2f,%.2f",q.getX(),q.getY(),q.getZ()));
    }
    int elapsed(){return Math.max(0,b.tick-since);}
    void change(String next){b.arenas.advanced.interrupt(a);a.pendingTarget=null;String oldState=state;state=next;since=b.tick;blockedSteps=0;relocatedAt=-1;lastTeleportTry=-1000;if(next.equals("surface")&&!oldState.equals("attack"))surfaceSince=b.tick;struck=false;if(rooted())fixedSurface=next.equals("buried")?null:a.body.getLocation().clone();a.start=b.tick;a.end=b.tick;a.stopPath();a.body.setVelocity(new Vector());a.body.setFallDistance(0);a.body.setCollidable(!rooted()&&!BurrowMath.underground(next)&&originalCollision);report(oldState+" -> "+next);}
    void initialize(){if(initialized)return;initialized=true;originalGravity=a.body.hasGravity();originalAI=a.body.hasAI();originalCollision=a.body.isCollidable();a.stopPath();a.body.setTarget(null);a.body.setAI(false);a.body.setGravity(false);if(rooted()){a.body.setCollidable(false);fixedSurface=a.body.getLocation().clone();}since=b.tick;}
    void close(){if(!initialized)return;initialized=false;if(a.body.isValid()&&!a.dead){a.body.setGravity(originalGravity);a.body.setAI(originalAI);a.body.setCollidable(originalCollision);a.body.setFallDistance(0);}}
    boolean terrain(Location q){Location below=q.clone().subtract(0,1,0);if(!VisualSkills.loaded(below)||!below.getBlock().getType().isSolid())return false;String list=a.spec.getString(ROOT+"blocks","*");if(list.equals("*"))return true;String type=below.getBlock().getType().name();return Arrays.asList(list.toUpperCase(Locale.ROOT).split("[, ]+")).contains(type);}
    boolean eligibleHere(Location q){return VisualSkills.loaded(q)&&a.arena.inside(q)&&terrain(q)&&Flight.clear(a,q)&&q.getY()-n("depth",2,0,16)>=q.getWorld().getMinHeight();}
    Location surface(Location wanted,boolean underground){
        int y=wanted.getBlockY();for(int off:new int[]{0,1,-1,2,-2,3,-3}){Location q=wanted.clone();q.setY(y+off);if(!VisualSkills.loaded(q)||!a.arena.inside(q)||!Flight.clear(a,q))continue;Location below=q.clone().subtract(0,1,0);if(!VisualSkills.loaded(below)||!below.getBlock().getType().isSolid())continue;
            if(underground&&!eligibleHere(q))continue;return q;}return null;
    }
    boolean move(Location goal,boolean underground){
        if(!BurrowMath.mayTranslate(rooted(),state,underground))return false;
        Location here=a.body.getLocation();double speed=n("speed",5,1,16)/10d;
        double dx=goal.getX()-here.getX(),dz=goal.getZ()-here.getZ();
        if(Math.hypot(dx,dz)<.03)return false;
        // Probe direct movement first, then bounded angled alternatives around obstacles.
        for(double[] step:BurrowMath.candidates(dx,dz,speed)){
            Location q=here.clone().add(step[0],0,step[1]);Location next=surface(q,underground);
            if(next==null||Math.abs(next.getY()-here.getY())>1.01)continue;
            Location mid=here.clone().add(next.toVector().subtract(here.toVector()).multiply(.5));mid.setY(Math.max(here.getY(),next.getY()));
            if(!Flight.clear(a,mid)||underground&&Math.abs(next.getY()-here.getY())<.1&&!terrain(mid))continue;
            Vector face=goal.toVector().subtract(here.toVector()).setY(0);if(face.lengthSquared()>.001)next.setYaw(here.clone().setDirection(face).getYaw());
            if(a.body.teleport(next)&&BurrowMath.translated(here.getX(),here.getZ(),a.body.getLocation().getX(),a.body.getLocation().getZ())){
                blockedSteps=0;report("moving; target distance="+String.format(Locale.ROOT,"%.1f",Math.hypot(dx,dz)));return true;
            }
        }
        blockedSteps++;report("blocked movement: check allowed floor, arena bounds, obstacles or teleport cancellation (steps="+blockedSteps+")");return false;
    }
    // Teleport only while already hidden. No path through intermediate blocks is needed.
    boolean clearToPlayer(Location from,Player player){
        Location eye=from.clone().add(0,Math.max(.3,a.body.getEyeHeight()),0);
        Vector direction=player.getEyeLocation().toVector().subtract(eye.toVector());
        double length=direction.length();
        return length<.01||eye.getWorld().rayTraceBlocks(eye,direction.normalize(),length,FluidCollisionMode.NEVER,true)==null;
    }
    Location teleportDestination(Player player,Location here){
        Location pos=player.getLocation();boolean under=flag("underPlayer",false);
        int radius=Math.min(n("emergeDistance",3,1,32),n("biteRadius",4,1,16));
        // Leave a block of slack for a moving target during the hidden settling ticks.
        for(double[] offset:BurrowMath.teleportOffsets(here.getX()-pos.getX(),here.getZ()-pos.getZ(),Math.max(1,radius-1),under)){
            Location wanted=pos.clone().add(offset[0],0,offset[1]);
            Location q=surface(wanted,true);
            if(q==null||!BurrowMath.hit(pos.getX()-q.getX(),pos.getY()-q.getY(),pos.getZ()-q.getZ(),radius,n("hitHeight",4,1,32))||!clearToPlayer(q,player))continue;
            Vector face=pos.toVector().subtract(q.toVector()).setY(0);if(face.lengthSquared()>.001)q.setYaw(q.clone().setDirection(face).getYaw());
            return q;
        }
        return null;
    }
    boolean teleportTick(List<Player> players,Player p){
        int wait=n("undergroundTicks",50,0,600);
        if(!BurrowMath.teleportReady(elapsed(),wait))return true;
        Location here=a.body.getLocation();
        if(relocatedAt>=0){
            Player selected=target==null?null:Bukkit.getPlayer(target);
            int near=Math.min(n("emergeDistance",3,1,32),n("biteRadius",4,1,16));
            if(selected!=null&&a.arena.participant(selected)&&eligibleHere(here)&&BurrowMath.hit(selected.getLocation().getX()-here.getX(),selected.getLocation().getY()-here.getY(),selected.getLocation().getZ()-here.getZ(),near,n("hitHeight",4,1,32))&&biteFits(selected,here)){
                if(BurrowMath.revealReady(b.tick,relocatedAt)){face(selected);change("emerge");}
                return true;
            }
            relocatedAt=-1; // player moved or destination changed; find another while still hidden
        }
        if(!flag("follow",true)||b.tick-lastTeleportTry<10)return true;
        lastTeleportTry=b.tick;
        List<Player> ordered=new ArrayList<>();ordered.add(p);
        for(Player other:players)if(other!=p&&ordered.size()<4)ordered.add(other);
        for(Player selected:ordered){
            Location q=teleportDestination(selected,here);
            if(q==null||!a.body.teleport(q))continue;
            a.body.setVelocity(new Vector());a.body.setFallDistance(0);
            target=selected.getUniqueId();relocatedAt=b.tick;report("hidden teleport near player");return true;
        }
        report("hidden teleport waiting: no safe nearby destination");return true;
    }
    // In rooted mode only the buried state may translate the surface carrier.
    void pinSurface(){
        if(!rooted()||state.equals("buried"))return;
        Location here=a.body.getLocation();
        if(fixedSurface==null||!fixedSurface.getWorld().equals(here.getWorld())||!a.arena.inside(fixedSurface)||!Flight.clear(a,fixedSurface)){fixedSurface=here.clone();return;}
        if(here.distanceSquared(fixedSurface)>0.000001){Location pin=fixedSurface.clone();pin.setYaw(here.getYaw());pin.setPitch(here.getPitch());a.body.teleport(pin);}
        a.body.setVelocity(new Vector());
    }
    boolean biteFits(Player p,Location here){Location pos=p.getLocation();return BurrowMath.hit(pos.getX()-here.getX(),pos.getY()-here.getY(),pos.getZ()-here.getZ(),n("biteRadius",4,1,16),n("hitHeight",4,1,32))&&a.body.hasLineOfSight(p);}
    Player choose(List<Player> players){Location here=a.body.getLocation();String mode=a.arena.c.getString("target","nearest");return players.stream().min(Comparator.comparingDouble(p->switch(mode){case "lowest_health"->p.getHealth();case "highest_damage"->-a.life.damage.getOrDefault(p.getUniqueId(),0d);default->p.getLocation().distanceSquared(here);})).orElse(null);}
    void face(Player p){if(p==null)return;Location h=a.body.getLocation();Vector v=p.getLocation().toVector().subtract(h.toVector()).setY(0);if(v.lengthSquared()>.001)a.body.setRotation(h.setDirection(v).getYaw(),0);}
    boolean tick(){initialize();a.stopPath();if(a.body.hasAI())a.body.setAI(false);a.body.setGravity(false);a.body.setVelocity(new Vector());a.body.setFallDistance(0);pinSurface();
        var players=a.arena.players();if(players.isEmpty()||b.arenas.advanced.paused(a)){report(players.isEmpty()?"no survival/adventure participants":"arena paused (spawn/waves)");if(!empty){change("surface");empty=true;}return true;}if(empty){empty=false;phase=-1;since=b.tick;}
        if(phase!=a.life.phase){boolean first=phase<0;phase=a.life.phase;bursts=0;sequence=0;
            // Phase changes must not interrupt a rooted boss's bite or force needless relocation.
            if(first||!rooted()){
                Location here=a.body.getLocation();
                if(!mode().equals("surface")&&eligibleHere(here))change("dive");
                else{change("surface");if(!mode().equals("surface"))report("cannot dive: floor="+here.clone().subtract(0,1,0).getBlock().getType()+" allowed="+a.spec.getString(ROOT+"blocks","*"));}
            }}
        if(b.tick<a.stunnedUntil){if(rooted()&&BurrowMath.underground(state)){since++;return true;}if(!state.equals("surface"))change("surface");since=b.tick;surfaceSince=b.tick;return true;}
        Player p=choose(players);if(p==null)return true;Location here=a.body.getLocation();Location pos=p.getLocation();double distance=Math.hypot(pos.getX()-here.getX(),pos.getZ()-here.getZ());boolean groundOnly=mode().equals("surface");
        // Do not abandon a reachable player just because the arena's target policy picked a distant one.
        if(rooted()&&state.equals("surface")&&!biteFits(p,here)){
            Player reachable=choose(players.stream().filter(v->biteFits(v,here)).toList());
            if(reachable!=null){p=reachable;pos=p.getLocation();distance=Math.hypot(pos.getX()-here.getX(),pos.getZ()-here.getZ());}
        }
        if(groundOnly&&BurrowMath.underground(state)){change(rooted()?"emerge":"surface");return true;}
        if(state.equals("dive")){if(elapsed()>=duration()){if(eligibleHere(here))change("buried");else{change("surface");report("dive cancelled: invalid surface");}}return true;}
        if(state.equals("buried")){
            if(teleportMode())return teleportTick(players,p);
            if(!eligibleHere(here)){report("buried carrier no longer on eligible floor");Location safe=surface(here,false);if(safe!=null)a.body.teleport(safe);else{Location spawn=a.arena.spawn();if(spawn!=null&&Flight.clear(a,spawn))a.body.teleport(spawn);}change("surface");return true;}
            boolean ambush=flag("underPlayer",false)||mode().equals("ambush");int wait=n("undergroundTicks",50,0,600);int max=n("maxUndergroundTicks",180,10,1200);
            boolean time=BurrowMath.ready(b.tick,since,Math.max(wait,max));if(elapsed()>=wait&&BurrowMath.emergeReady(rooted(),distance,pos.getY()-here.getY(),n("emergeDistance",3,1,32),n("hitHeight",4,1,32),time,ambush)&&surface(here,false)!=null){target=p.getUniqueId();face(p);change("emerge");return true;}
            if(lastStep<0||b.tick-lastStep>=2){lastStep=b.tick;if(flag("follow",true)){Location goal=pos.clone();if(mode().equals("orbit")&&elapsed()<wait){angle+=.10;int r=n("orbitRadius",5,1,24);goal.add(Math.cos(angle)*r,0,Math.sin(angle)*r);}move(goal,true);}}return true;}
        if(state.equals("emerge")){int len=duration();if(!struck&&elapsed()>=BurrowMath.hitTick(n("emergeHit",12,0,600),len)){struck=true;area(players,here,n("emergeDamage",12,0,100),n("emergeRadius",4,1,32),false);}if(elapsed()>=len){bursts++;change("surface");}return true;}
        if(state.equals("attack")){int len=duration();if(!struck&&elapsed()>=BurrowMath.hitTick(n(attack+"Hit",12,0,600),len)){struck=true;Player victim=target==null?null:Bukkit.getPlayer(target);if(attack.equals("bite")){if(victim!=null&&a.arena.participant(victim)&&a.body.hasLineOfSight(victim))area(List.of(victim),here,n("biteDamage",16,0,100),n("biteRadius",4,1,16),true);}else if(attack.equals("quake"))area(players,here,n("quakeDamage",12,0,100),n("quakeRadius",8,1,32),false);else poison(players);}
            if(elapsed()>=len&&!b.arenas.advanced.visual.busy(a)){lastAttack=b.tick;change("surface");}return true;}
        if(b.arenas.advanced.visual.busy(a)||a.skills!=null&&a.skills.cast!=null)return true;
        // Surface window is counted from emergence, not extended indefinitely by attacks.
        if(rooted()){
            if(!groundOnly&&flag("follow",true)&&!biteFits(p,here)){
                if(eligibleHere(here)){change("dive");return true;}
                report("cannot relocate: invalid floor="+here.clone().subtract(0,1,0).getBlock().getType()+" allowed="+a.spec.getString(ROOT+"blocks","*"));
            }else if(groundOnly)report("surface-only phase; relocation disabled");
        }else if(!groundOnly&&bursts>0&&BurrowMath.repeatDive(b.tick,surfaceSince,n("attackInterval",25,1,600),flag("series",false),bursts,n("seriesCount",2,1,8))&&eligibleHere(here)){change("dive");return true;}
        if(!rooted()&&!groundOnly&&BurrowMath.surfaceExpired(b.tick,surfaceSince,n("surfaceTicks",100,0,1200))&&eligibleHere(here)){bursts=0;change("dive");return true;}
        if(b.tick-lastAttack>=n("attackInterval",25,1,600)){
            List<String> choices=Arrays.asList(pattern().split(","));for(int i=0;i<choices.size();i++){String next=choices.get(Math.floorMod(sequence++,choices.size())).trim();boolean fits=switch(next){case "bite"->biteFits(p,here);case "quake"->distance<=n("quakeRadius",8,1,32)&&Math.abs(pos.getY()-here.getY())<=n("hitHeight",4,1,32);case "poison"->poisonAim(players)!=null;default->false;};if(fits){attack=next;target=p.getUniqueId();face(p);change("attack");return true;}}}
        if(!rooted()&&flag("follow",true)&&(lastStep<0||b.tick-lastStep>=2)&&distance>n("biteRadius",4,1,16)*.8){lastStep=b.tick;move(pos,false);}return true;
    }
    void area(List<Player> players,Location from,int damage,int radius,boolean sight){if(damage==0)return;for(Player p:players){Location q=p.getLocation();if(!a.arena.participant(p)||!BurrowMath.hit(q.getX()-from.getX(),q.getY()-from.getY(),q.getZ()-from.getZ(),radius,n("hitHeight",4,1,32))||sight&&!a.body.hasLineOfSight(p))continue;double before=p.getHealth()+p.getAbsorptionAmount();boolean old=a.attacking;ownHit=true;a.attacking=true;try{p.damage(damage*b.arenas.damageMultiplier(a),a.body);}finally{ownHit=false;a.attacking=old;}if(!p.isDead()&&p.getHealth()+p.getAbsorptionAmount()<before){double launch=n("launch",65,0,200)/100d;if(launch>0){Vector dir=q.toVector().subtract(from.toVector()).setY(0);if(dir.lengthSquared()>.001)dir.normalize().multiply(.35);p.setVelocity(dir.setY(launch));}}}}
    ArenaAdvanced.Cast poisonAim(List<Player> players){String id=a.spec.getString(ROOT+"poisonSkill","");if(id.isBlank()||a.skills!=null&&a.skills.cooldowns.getOrDefault(id,0)>b.tick||!MobAbilities.selected(a.spec,id)||!b.skillAssets.containsKey(id)||!MobAbilities.type(a.spec,id).equals("projectile")||!MobSkillSettings.conditions(b.arenas.advanced,a,"projectile",id,players.size()))return null;var aim=b.arenas.advanced.new Aim(a,players);var centers=aim.targets("projectile",id,null);return centers.isEmpty()?null:aim.cast("projectile",id,centers,b.tick);}
    void poison(List<Player> players){var c=poisonAim(players);if(c==null)return;var ad=b.arenas.advanced;ad.skills(a).cooldowns.put(c.ability(),b.tick+20*ad.effective(a.spec,"projectile",c.ability(),"cooldown",10,1,120));if(java.util.concurrent.ThreadLocalRandom.current().nextInt(100)<ad.effective(a.spec,"projectile",c.ability(),"chance",100,0,100))ad.visual.start(a.arena,c);}
    static void poisonHit(Actor a,String id,Player p){if(!enabled(a)||!id.equals(a.spec.getString(ROOT+"poisonSkill","")))return;int ticks=a.spec.getInt(ROOT+"poisonTicks",80);if(ticks>0)p.addPotionEffect(new PotionEffect(PotionEffectType.POISON,Math.clamp(ticks,1,600),Math.clamp(a.spec.getInt(ROOT+"poisonLevel",1),1,3)-1,false,false,true));}
}
