package dev.bilolib.bobmob;

import dev.bilolib.bobmob.BobMob.Actor;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import static dev.bilolib.bobmob.BobMob.*;

import org.bukkit.util.Vector;
import org.bukkit.attribute.Attribute;

final class Life {
    final BobMob b;
    final Actor a;
    final YamlConfiguration c;
    UUID id=UUID.randomUUID();
    Wildlife.Row previous;
    boolean saved,preview,sleep,free,defend,lod,hidden;
    int phaseTick; String activeTune="";
    int food=100,joy=80,bond=50,experience,until,phase=1,expires,seen;
    long grown,breedTime,nanos,frames;
    String skin,initialSkin;
    LivingEntity attacker;
    Interaction box;
    final ItemStack[] bag=new ItemStack[9];
    final Map<UUID,Double> damage=new HashMap<>();
    final Map<UUID,String> damageNames=new HashMap<>();
    final Set<UUID> music=new HashSet<>();
    Life(BobMob b,Actor a,String skin,long grown){
        this.b=b;this.a=a;c=a.spec;this.skin=skin;initialSkin=skin;this.grown=grown;defend=c.getBoolean("protect");
    }
    boolean baby(){return grown>System.currentTimeMillis();}
    int level(){return 1+Math.min(99,experience/100);}
    void save(YamlConfiguration cfg){
        cfg.set("mobLevel",a.mobLevel);cfg.set("skin",skin);cfg.set("grown",grown);cfg.set("breedTime",breedTime);
        cfg.set("foodLevel",food);cfg.set("joy",joy);cfg.set("bond",bond);cfg.set("experience",experience);
        cfg.set("defend",defend);cfg.set("free",free);
        for(int i=0;i<9;i++)if(bag[i]!=null)cfg.set("bag.s"+i,bag[i]);
    }
    void load(YamlConfiguration cfg){
        food=cfg.getInt("foodLevel",100);joy=cfg.getInt("joy",80);bond=cfg.getInt("bond",50);
        experience=cfg.getInt("experience");breedTime=cfg.getLong("breedTime");
        defend=cfg.getBoolean("defend",defend);free=cfg.getBoolean("free");
        for(int i=0;i<9;i++)bag[i]=cfg.getItemStack("bag.s"+i);
    }
    void feed(){
        food=Math.min(100,food+25);joy=Math.min(100,joy+10);bond=Math.min(100,bond+2);
        experience+=5;
    }
    void start(){
        if(c.getInt("boxWidth",0)>0){
            box=a.body.getWorld().spawn(boxPos(a.last),Interaction.class,e->{
                e.setPersistent(false);e.setResponsive(!c.getBoolean("boss")&&a.arena==null);
                e.setInteractionWidth(Math.clamp(c.getInt("boxWidth"),1,160)/10f);
                e.setInteractionHeight(Math.clamp(c.getInt("boxHeight",14),1,160)/10f);
            });
            if(!box.isValid())throw new IllegalStateException("Interaction");
            b.boxes.put(box.getUniqueId(),a);
        }
    }
    Location boxPos(Location l){return l.clone().add(0,Math.clamp(c.getInt("boxY"),-30,30)/10d,0);}
    void syncBox(Location carrier,boolean hide){
        if(box==null||!box.isValid())return;
        Location at=boxPos(carrier);
        if(hide&&box.isVisibleByDefault())box.setVisibleByDefault(false);
        Location current=box.getLocation();
        if(!current.getWorld().equals(at.getWorld())||current.distanceSquared(at)>.000064){
            if(!box.teleport(at))return;
        }
        if(!hide&&!box.isVisibleByDefault())box.setVisibleByDefault(true);
    }
    void clean(){
        if(box!=null){b.boxes.remove(box.getUniqueId());box.remove();}
        for(UUID u:music){var p=Bukkit.getPlayer(u);if(p!=null)p.stopSound(activeTune,SoundCategory.RECORDS);}
        music.clear();
    }
    void hit(EntityDamageEvent e){
        if(!(e instanceof EntityDamageByEntityEvent hit)||e.getFinalDamage()<=0)return;
        Entity source=hit.getDamager();
        if(source instanceof Projectile arrow&&arrow.getShooter() instanceof LivingEntity l)source=l;
        if(source instanceof LivingEntity l&&l!=a.body&&!l.getUniqueId().equals(a.owner)){
            attacker=l;until=b.tick+120;
            if(l instanceof Player p&&a.owner==null&&a.bar!=null){
                damage.merge(p.getUniqueId(),Math.min(e.getFinalDamage(),a.body.getHealth()),Double::sum);
                damageNames.putIfAbsent(p.getUniqueId(),p.getName());
            }
        }
    }
    void boss(){
        if(a.bar==null||preview)return;
        if(a.arena!=null){if(!a.arenaCompanion)arenaBoss();return;}
        int next=a.body.getHealth()<=a.maximum()*.25?3:a.body.getHealth()<=a.maximum()*.6?2:1;
        if(c.getBoolean("phases",true)&&next>phase){
            phase=next;
            a.bar.setColor(phase==2?org.bukkit.boss.BarColor.YELLOW:org.bukkit.boss.BarColor.RED);
            for(Player p:a.bar.getPlayers())p.sendActionBar(Menu.line(b.tr("phaseMsg",b.mobTitle(a.model.id),phase),GOLD));
        }
        String tune=c.getString("music","");activeTune=tune;
        if(!tune.isBlank()){
            var viewers=a.bar.getPlayers();
            for(var p:viewers)if(music.add(p.getUniqueId()))p.playSound(p.getLocation(),tune,SoundCategory.RECORDS,.65f,1);
            music.removeIf(u->{var p=Bukkit.getPlayer(u);if(p!=null&&viewers.contains(p))return false;
                if(p!=null)p.stopSound(tune,SoundCategory.RECORDS);return true;});
        }
    }
    // Non-combat pet/breeding feedback only.
    void effect(Particle type){a.last.getWorld().spawnParticle(type,a.last.clone().add(0,1,0),22,.65,.5,.65,.05);}
    void arenaBoss(){
        var ar=a.arena;if(b.arenas.advanced.paused(a))return;int next=1;
        if(ar.on("phasesEnabled",c.getBoolean("phases",true)))for(int i=2;i<=b.arenas.phaseCount(ar);i++)if(a.body.getHealth()*100/a.maximum()<=b.arenas.threshold(ar,i))next=i;
        if(!ar.phaseStarted){ar.phaseStarted=true;phaseTick=b.tick;b.arenas.phase(a,1);}
        if(next>phase){phase=next;phaseTick=b.tick;b.arenas.phase(a,phase);
            for(Player p:ar.players())p.sendActionBar(Menu.line(b.tr("phaseMsg",b.mobTitle(a.model.id),phase),GOLD));
            int heal=ar.n("phase."+phase+".heal",0,0,50);if(heal>0)a.body.setHealth(Math.min(a.maximum(),a.body.getHealth()+a.maximum()*heal/100d));
        }
        String root="phase."+phase+".";String tune=ar.c.getString(root+"music","inherit");if(tune.equals("inherit"))tune=c.getString("music","");if(tune.equals("mute"))tune="";
        if(!tune.equals(activeTune)){for(UUID u:music){var p=Bukkit.getPlayer(u);if(p!=null&&!activeTune.isBlank())p.stopSound(activeTune,SoundCategory.RECORDS);}music.clear();activeTune=tune;}
        int range=b.arenas.advanced.n(ar,"musicRange",0,0,256);var musicViewers=ar.players().stream().filter(p->range==0||p.getLocation().distanceSquared(a.body.getLocation())<=range*range).toList();if(!tune.isBlank()){for(Player p:musicViewers)if(music.add(p.getUniqueId()))p.playSound(p.getLocation(),tune,SoundCategory.RECORDS,b.arenas.advanced.n(ar,"musicVolume",65,0,100)/100f,1);String track=tune;music.removeIf(u->{var p=Bukkit.getPlayer(u);if(p!=null&&musicViewers.contains(p))return false;if(p!=null)p.stopSound(track,SoundCategory.RECORDS);return true;});}
    }
    boolean valid(LivingEntity l){
        return l!=null&&l.isValid()&&!l.isDead()&&l.getWorld()==a.last.getWorld()&&
            (!(l instanceof Player p)||p.getGameMode()==GameMode.SURVIVAL||p.getGameMode()==GameMode.ADVENTURE);
    }
    void travel(Location target){
        String travel=c.getString("travel","land");
        if(travel.equals("fly")||travel.equals("water")&&a.body.isInWater()){
            Vector dir=target.toVector().subtract(a.last.toVector());
            if(travel.equals("fly"))dir.setY(dir.getY()+1);
            if(dir.lengthSquared()>.25)a.body.setVelocity(dir.normalize().multiply(.18*Math.clamp(c.getDouble("speed",100),0,300)/100));
        }else a.navigate(target,1);
    }
    boolean behavior(){
        if(preview)return true;
        if(grown>0&&!baby()){
            grown=0;a.scale=(float)Math.clamp(c.getDouble("scale",1),.1,5);
            a.body.getAttribute(Attribute.SCALE).setBaseValue(a.scale);a.rendered=false;
            a.switchVisual(b.models.getOrDefault(skin,a.model));
        }
        if(a.owner!=null&&a.staying){if(sleep){a.body.setAware(true);sleep=false;}a.stopPath();return true;}
        int radius=Math.clamp(c.getInt(a.bar==null?"leash":"arena",0),0,128);
        if(radius>0&&a.owner==null&&a.last.distanceSquared(a.anchor)>radius*radius){
            a.body.setTarget(null);travel(a.anchor);
            if(a.bar!=null&&a.anchor.getWorld().isChunkLoaded(a.anchor.getBlockX()>>4,a.anchor.getBlockZ()>>4))a.body.teleport(a.anchor);
            return true;
        }
        boolean wasSleeping=sleep;
        sleep=c.getBoolean("sleepNight")&&a.last.getWorld().getTime()>=13000&&a.last.getWorld().getTime()<23000&&b.tick>=until;
        if(wasSleeping!=sleep)a.body.setAware(!sleep);
        if(sleep){a.stopPath();a.body.setTarget(null);return true;}
        if(b.tick<until&&valid(attacker)){
            var other=b.sourceActor(attacker);
            boolean ally=other!=null&&(c.getStringList("friends").contains(other.model.id)||a.owner!=null&&a.owner.equals(other.owner));
            if(!ally){
                if(c.getBoolean("flee")||a.body.getHealth()*100<a.maximum()*c.getInt("fleeBelow")){
                    Vector away=a.last.toVector().subtract(attacker.getLocation().toVector()).setY(0);
                    if(away.lengthSquared()>.01){
                        var dest=a.last.clone().add(away.normalize().multiply(6));
                        if(dest.getWorld().isChunkLoaded(dest.getBlockX()>>4,dest.getBlockZ()>>4))travel(dest);
                    }
                    return true;
                }
                if(c.getBoolean("retaliate")&&a.body.hasLineOfSight(attacker)){a.engage(attacker);return true;}
            }
        }else attacker=null;
        if(a.owner!=null&&!free)return false;
        if(c.getBoolean("look")&&(b.tick+a.stagger)%20<10){
            var p=a.last.getWorld().getNearbyPlayers(a.last,6,x->x.getGameMode()!=GameMode.SPECTATOR).stream().findFirst().orElse(null);
            if(p!=null)a.body.lookAt(p);
        }
        if(!c.getStringList("enemies").isEmpty()||c.getBoolean("flock")){
            Actor mate=null;
            for(var e:a.last.getWorld().getNearbyLivingEntities(a.last,10)){
                var other=b.actors.get(e.getUniqueId());
                if(other==null||other==a||other.dead||other.owner!=null||other.life.preview||c.getStringList("friends").contains(other.model.id))continue;
                if(c.getStringList("enemies").contains(other.model.id)&&a.body.hasLineOfSight(e)){a.engage(e);return true;}
                if(c.getBoolean("flock")&&other.model==a.model&&other.body.getEntityId()<a.body.getEntityId())mate=other;
            }
            if(mate!=null&&a.last.distanceSquared(mate.last)>16){travel(mate.last);return true;}
        }
        if((free||!c.getString("travel","land").equals("land"))&&b.tick>=seen){
            seen=b.tick+60;
            var r=ThreadLocalRandom.current();
            var dest=a.last.clone().add(r.nextInt(-4,5),r.nextInt(-1,2),r.nextInt(-4,5));
            if(dest.getWorld().isChunkLoaded(dest.getBlockX()>>4,dest.getBlockZ()>>4)&&dest.getBlock().isPassable())travel(dest);
        }
        return free;
    }
}
