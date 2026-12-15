package dev.bilolib.bobmob;

import java.util.*;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.entity.CreatureSpawnEvent;

record BaseMob(String id,Material egg,EntityType type) {
    static final Map<String,BaseMob> ALL=discover();
    private static Map<String,BaseMob> discover(){
        var entries=new TreeMap<String,BaseMob>();
        String suffix="_spawn_egg";
        for(Material egg:Material.values()){
            if(egg.isLegacy()||!egg.name().endsWith("_SPAWN_EGG")||!egg.isItem())continue;
            String name=egg.getKey().getKey();
            String id=name.substring(0,name.length()-suffix.length());
            var type=Registry.ENTITY_TYPE.get(NamespacedKey.minecraft(id));
            entries.put(id,new BaseMob(id,egg,type));
        }
        return Collections.unmodifiableMap(entries);
    }
    boolean supported(){
        return type!=null&&type.getEntityClass()!=null&&Mob.class.isAssignableFrom(type.getEntityClass());
    }
    static String configured(YamlConfiguration c){
        return c.getString("baseMob","auto").trim().toLowerCase(Locale.ROOT).replaceFirst("^minecraft:","");
    }
    static boolean automatic(YamlConfiguration c){return configured(c).equals("auto");}
    static BaseMob resolve(YamlConfiguration c){
        String id=configured(c);
        if(id.equals("auto"))id=BobMob.role(c).equals("hostile")?"husk":"cow";
        var base=ALL.get(id);
        if(base==null||!base.supported())throw new IllegalArgumentException("baseMob: "+id);
        return base;
    }
    String hint(){
        return switch(id){
            case "cod","salmon","pufferfish","tropical_fish","squid","glow_squid","dolphin","tadpole","nautilus","zombie_nautilus","axolotl" -> "baseWater";
            case "wither","ender_dragon","warden","creeper","shulker","creaking" -> "baseSpecial";
            default -> "newOnly";
        };
    }
    Mob spawn(Location pos,boolean passive){
        return pos.getWorld().spawn(pos,type.getEntityClass().asSubclass(Mob.class),CreatureSpawnEvent.SpawnReason.CUSTOM,false,mob->{
            mob.setPersistent(false);
            mob.setRemoveWhenFarAway(false);
            mob.setSilent(true);
            mob.setInvisible(true);
            if(passive)mob.setDespawnInPeacefulOverride(net.kyori.adventure.util.TriState.FALSE);
            if(mob instanceof Boss boss){
                mob.setAI(false);
                if(boss.getBossBar()!=null)boss.getBossBar().setVisible(false);
            }
            if(mob instanceof Wither wither)wither.setInvulnerableTicks(0);
            if(mob instanceof AbstractSkeleton skeleton)skeleton.setShouldBurnInDay(false);
            if(mob instanceof Snowman snowman)snowman.setDerp(true);
            if(mob instanceof AbstractCubeMob cube)cube.setSize(1);
        });
    }
}
