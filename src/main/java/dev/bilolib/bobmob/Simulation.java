package dev.bilolib.bobmob;

import dev.bilolib.bobmob.BobMob.Actor;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.configuration.file.YamlConfiguration;
import static dev.bilolib.bobmob.BobMob.*;

final class Simulation {
    final BobMob b;
    Simulation(BobMob b){this.b=b;}
    static int clamp(YamlConfiguration c,String key,int def,int max){return Math.clamp(c.getInt(key,def),0,max);}
    String variant(Model m,YamlConfiguration c,Location pos){
        if(c.contains("biomeSkins")){
            String skin=c.getString("biomeSkins."+EncounterTools.biome(pos),"");
            if(b.models.containsKey(skin))return skin;
        }
        return variant(m,c);
    }
    String variant(Model m,YamlConfiguration c){
        int roll=ThreadLocalRandom.current().nextInt(100);
        for(String key:List.of("rare","epic")){
            int weight=clamp(c,key+"Chance",0,100);
            String id=c.getString(key+"Model",m.id+"__"+key);
            if(roll<weight&&b.models.containsKey(id))return id;
            roll-=weight;
        }
        return m.id;
    }
    boolean available(Model m,Location l){
        var c=b.settings.get(m.id);var w=l.getWorld();
        int world=0,chunk=0;
        int wc=clamp(c,"worldLimit",0,500),cc=clamp(c,"chunkLimit",0,128),pc=clamp(c,"playerLimit",0,128);
        if(c.getBoolean("boss")&&b.wild.waiting.values().stream().anyMatch(r->r.model().equals(m.id)))return false;
        if(wc+cc+pc==0)return true;
        var players=pc==0?List.<Player>of():w.getNearbyPlayers(l,96).stream().filter(p->p.getGameMode()!=GameMode.SPECTATOR).toList();
        int[] nearby=new int[players.size()];
        for(var a:b.actors.values()){
            if(a.model!=m||a.dead||a.owner!=null||a.last.getWorld()!=w||a.life.preview)continue;
            if(wc>0&&++world>=wc)return false;
            if(cc>0&&a.last.getBlockX()>>4==l.getBlockX()>>4&&a.last.getBlockZ()>>4==l.getBlockZ()>>4&&++chunk>=cc)return false;
            for(int i=0;i<players.size();i++)if(players.get(i).getLocation().distanceSquared(a.last)<=96*96&&++nearby[i]>=pc)return false;
        }
        return true;
    }
    void herd(Model m,Location center,int count){
        var c=b.settings.get(m.id);var w=center.getWorld();var rand=ThreadLocalRandom.current();
        int size=c.getBoolean("boss")?1:Math.min(bounded(c,"limit",1,20)-count,Math.clamp(c.getInt("herd",1),1,8));
        for(int k=0;k<size;k++){
            Location spot=center;
            if(k>0){
                spot=null;
                for(int n=0;n<6;n++){
                    var l=center.clone().add(rand.nextInt(-5,6),0,rand.nextInt(-5,6));
                    if(!Habitats.matches(c,l)||!Habitats.ground(c,b.catalog,w,l.getBlockX(),l.getBlockY(),l.getBlockZ()))continue;
                    if(!w.getNearbyLivingEntities(l,1.5).isEmpty())continue;
                    if(c.getString("mode","").equals("around")){
                        int min=bounded(c,"nearMin",1,96),max=bounded(c,"nearMax",1,96);
                        var nearby=w.getNearbyPlayers(l,max,p->!p.isDead()&&p.getGameMode()!=GameMode.SPECTATOR);
                        double closest=nearby.stream().mapToDouble(p->p.getLocation().distanceSquared(l)).min().orElse(Double.MAX_VALUE);
                        if(closest<min*min||closest>max*max)continue;
                    }
                    spot=l;break;
                }
            }
            if(spot==null||!available(m,spot))continue;
            Actor a=b.new Actor(m,spot,variant(m,c,spot),0);
            a.automatic=true;b.actors.put(a.body.getUniqueId(),a);b.wild.save(a,false);
            if("approach".equals(c.getString("mode")))b.triggered.add(m.id);
        }
    }
    int seconds;
    void pulse(){
        seconds++;
        if(seconds%5==0){
            double tps=Bukkit.getTPS()[0];
            b.busy=b.getConfig().getBoolean("adaptive",true)&&(tps<18||b.busy&&tps<19.5);
        }
        for(var a:new ArrayList<>(b.actors.values())){
            if(a.dead||a.removed)continue;
            var life=a.life;
            if(life.preview){
                if(b.tick>=life.expires){b.actors.remove(a.body.getUniqueId());a.remove();}
                continue;
            }
            if(a.owner!=null&&seconds%60==0){
                life.food=Math.max(0,life.food-1);life.joy=Math.clamp(life.joy+(life.food>50?1:-1),0,100);
                if(life.food==0)life.bond=Math.max(0,life.bond-1);
            }
            if((seconds+a.stagger/2)%30==0){
                if(a.owner!=null)b.persist(a,false);else b.wild.save(a,false);
            }
        }
        if(seconds%60==0)clean();
    }
    void clean(){
        for(var e:new ArrayList<>(b.boxes.entrySet()))if(e.getValue().removed||e.getValue().dead){
            b.boxes.remove(e.getKey());var entity=Bukkit.getEntity(e.getKey());if(entity!=null)entity.remove();
        }
        for(var a:new ArrayList<>(b.actors.values()))if(!a.dead&&a.body.isValid()&&a.displays.stream().anyMatch(d->!d.isValid())){
            try{a.switchVisual(a.visual);}catch(Exception ex){b.getLogger().warning(ex.toString());}
        }
    }
    void breed(Player p,Actor a){
        var l=a.life;long now=System.currentTimeMillis();
        var item=p.getInventory().getItemInMainHand();
        if(!a.owner.equals(p.getUniqueId())||l.baby()||now<l.breedTime||l.food<50||l.bond<30||l.joy<40||
            !b.catalog.matches(a.spec.getString("food"),item)||a.last.getWorld()!=p.getWorld()||a.last.distanceSquared(p.getLocation())>64){
            b.hub.msg(p,"breedNeed",false,a.spec.getString("food"));return;
        }
        for(Actor other:b.actors.values()){
            if(other==a||other.dead||other.model!=a.model||!p.getUniqueId().equals(other.owner)||other.last.getWorld()!=p.getWorld()||
                other.last.distanceSquared(a.last)>64||other.life.baby()||other.life.food<50||now<other.life.breedTime)continue;
            Actor baby=b.new Actor(a.model,a.last,ThreadLocalRandom.current().nextBoolean()?l.skin:other.life.skin,now+1000L*a.spec.getInt("extra.growSeconds",1200));
            baby.bind(a.owner,UUID.randomUUID());
            if(!b.persist(baby,false)){baby.remove();b.hub.msg(p,"storageError",false);return;}
            b.actors.put(baby.body.getUniqueId(),baby);
            l.breedTime=other.life.breedTime=now+1000L*a.spec.getInt("extra.breedSeconds",300);l.food-=20;other.life.food-=20;
            b.persist(a,false);b.persist(other,false);consume(p,item);baby.life.effect(Particle.HEART);b.hub.msg(p,"born",true);return;
        }
        b.hub.msg(p,"mateNeed",false);
    }
}
