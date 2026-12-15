package dev.bilolib.bobmob;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import static dev.bilolib.bobmob.BobMob.*;

final class Habitats {
    static final String[] DIMS={"overworld","nether","endWorld"};
    static final Material[] ICONS={Material.GRASS_BLOCK,Material.NETHERRACK,Material.END_STONE};
    static final Set<String> NETHER=Set.of("nether_wastes","crimson_forest","warped_forest","soul_sand_valley","basalt_deltas");
    static final Set<String> END=Set.of("the_end","end_barrens","end_highlands","end_midlands","small_end_islands");
    static String group(NamespacedKey key){
        if(key.getNamespace().equals("minecraft")){
            if(NETHER.contains(key.getKey()))return "nether";
            if(END.contains(key.getKey()))return "endWorld";
        }
        return "overworld";
    }
    static Material icon(NamespacedKey key){
        if(!key.getNamespace().equals("minecraft"))return Material.MAP;
        return switch(key.getKey()){
            case "badlands" -> Material.TERRACOTTA;
            case "bamboo_jungle" -> Material.BAMBOO;
            case "basalt_deltas" -> Material.BASALT;
            case "beach" -> Material.SAND;
            case "birch_forest" -> Material.BIRCH_SAPLING;
            case "cherry_grove" -> Material.CHERRY_SAPLING;
            case "cold_ocean" -> Material.COD;
            case "crimson_forest" -> Material.CRIMSON_FUNGUS;
            case "dappled_forest" -> Material.POPLAR_SAPLING;
            case "dark_forest" -> Material.DARK_OAK_SAPLING;
            case "deep_cold_ocean" -> Material.SALMON;
            case "deep_dark" -> Material.SCULK_SHRIEKER;
            case "deep_frozen_ocean" -> Material.BLUE_ICE;
            case "deep_lukewarm_ocean" -> Material.TUBE_CORAL_BLOCK;
            case "deep_ocean" -> Material.HEART_OF_THE_SEA;
            case "desert" -> Material.CACTUS;
            case "dripstone_caves" -> Material.POINTED_DRIPSTONE;
            case "end_barrens" -> Material.END_STONE;
            case "end_highlands" -> Material.CHORUS_FLOWER;
            case "end_midlands" -> Material.CHORUS_FRUIT;
            case "eroded_badlands" -> Material.RED_SANDSTONE;
            case "flower_forest" -> Material.ALLIUM;
            case "forest" -> Material.OAK_SAPLING;
            case "frozen_ocean" -> Material.PACKED_ICE;
            case "frozen_peaks" -> Material.BLUE_ICE;
            case "frozen_river" -> Material.ICE;
            case "grove" -> Material.SPRUCE_SAPLING;
            case "ice_spikes" -> Material.PACKED_ICE;
            case "jagged_peaks" -> Material.CALCITE;
            case "jungle" -> Material.JUNGLE_SAPLING;
            case "lukewarm_ocean" -> Material.SEAGRASS;
            case "lush_caves" -> Material.FLOWERING_AZALEA;
            case "mangrove_swamp" -> Material.MANGROVE_PROPAGULE;
            case "meadow" -> Material.CORNFLOWER;
            case "mushroom_fields" -> Material.RED_MUSHROOM;
            case "nether_wastes" -> Material.NETHERRACK;
            case "ocean" -> Material.KELP;
            case "old_growth_birch_forest" -> Material.BIRCH_LOG;
            case "old_growth_pine_taiga" -> Material.PODZOL;
            case "old_growth_spruce_taiga" -> Material.SPRUCE_LOG;
            case "pale_garden" -> Material.PALE_OAK_SAPLING;
            case "plains" -> Material.GRASS_BLOCK;
            case "river" -> Material.WATER_BUCKET;
            case "savanna" -> Material.ACACIA_SAPLING;
            case "savanna_plateau" -> Material.ACACIA_LOG;
            case "small_end_islands" -> Material.ENDER_PEARL;
            case "snowy_beach" -> Material.SNOW_BLOCK;
            case "snowy_plains" -> Material.SNOWBALL;
            case "snowy_slopes" -> Material.POWDER_SNOW_BUCKET;
            case "snowy_taiga" -> Material.SPRUCE_LEAVES;
            case "soul_sand_valley" -> Material.SOUL_SAND;
            case "sparse_jungle" -> Material.JUNGLE_LEAVES;
            case "stony_peaks" -> Material.STONE;
            case "stony_shore" -> Material.COBBLESTONE;
            case "sulfur_caves" -> Material.SULFUR;
            case "sunflower_plains" -> Material.SUNFLOWER;
            case "swamp" -> Material.LILY_PAD;
            case "taiga" -> Material.SPRUCE_SAPLING;
            case "the_end" -> Material.DRAGON_EGG;
            case "the_void" -> Material.BARRIER;
            case "warm_ocean" -> Material.TROPICAL_FISH;
            case "warped_forest" -> Material.WARPED_FUNGUS;
            case "windswept_forest" -> Material.OAK_LEAVES;
            case "windswept_gravelly_hills" -> Material.GRAVEL;
            case "windswept_hills" -> Material.ANDESITE;
            case "windswept_savanna" -> Material.ACACIA_LEAVES;
            case "wooded_badlands" -> Material.RED_SAND;
            default -> Material.MAP;
        };
    }
    static String dimension(World.Environment env){
        return switch(env){case NETHER->"nether";case THE_END->"endWorld";default->"overworld";};
    }
    static boolean worldAllowed(YamlConfiguration c,World w){
        if(!c.getBoolean(dimension(w.getEnvironment()),true)||!allowedTime(c,w.getTime()))return false;
        if(role(c).equals("hostile")&&w.getDifficulty()==Difficulty.PEACEFUL)return false;
        if(w.getEnvironment()!=World.Environment.NORMAL)return true;
        return switch(c.getString("weather","anyWeather")){
            case "clearSky" -> !w.hasStorm()&&!w.isThundering();
            case "rainy" -> w.hasStorm();
            case "stormy" -> w.isThundering();
            default -> true;
        };
    }
    static String biome(Location loc){
        return Registry.BIOME.getKeyOrThrow(loc.getBlock().getBiome()).toString();
    }
    static boolean matches(YamlConfiguration c,Location loc){
        var w=loc.getWorld();
        int y=loc.getBlockY();
        if(y<w.getMinHeight()||y+1>=w.getMaxHeight()||!w.isChunkLoaded(loc.getBlockX()>>4,loc.getBlockZ()>>4))return false;
        if(!w.getWorldBorder().isInside(loc)||y<c.getInt("heightMin",-2048)||y>c.getInt("heightMax",2047))return false;
        var selected=c.getStringList("biomes");
        if(!selected.contains("*")&&!selected.contains(biome(loc)))return false;
        int light=loc.getBlock().getLightLevel();
        return light>=c.getInt("lightMin",0)&&light<=c.getInt("lightMax",15);
    }
    static boolean ground(YamlConfiguration c,Catalog catalog,World w,int x,int y,int z){
        if(y<=w.getMinHeight()||y+1>=w.getMaxHeight())return false;
        if(w.getEnvironment()==World.Environment.NETHER&&y>=w.getMinHeight()+w.getLogicalHeight())return false;
        var floor=w.getBlockAt(x,y-1,z);
        boolean animal="animalGround".equals(c.getString("ground"));
        var accepted=c.contains("floors")?c.getStringList("floors"):List.<String>of();
        if(!catalog.floor(accepted,floor))return false;
        boolean explicitBlock=floor.getType()==Material.NOTE_BLOCK&&!accepted.isEmpty()&&!accepted.contains("NOTE_BLOCK");
        if(animal&&!explicitBlock&&!Tag.ANIMALS_SPAWNABLE_ON.isTagged(floor.getType()))return false;
        if(!floor.getType().isSolid()||!floor.getType().isOccluding()||floor.isLiquid())return false;
        if(floor.getType()==Material.MAGMA_BLOCK||floor.getType()==Material.CACTUS)return false;
        var feet=w.getBlockAt(x,y,z);
        if(animal&&(feet.getLightLevel()<9||!feet.getType().isAir()))return false;
        boolean water=feet.getType()==Material.WATER;
        if(water?c.getString("ground","dryGround").equals("dryGround"):
            c.getString("ground","dryGround").equals("shallows")||!feet.getType().isAir())return false;
        int blocks=(int)Math.ceil((role(c).equals("hostile")?1.96:1.4)*Math.clamp(c.getDouble("scale",1),.1,5));
        for(int j=1;j<Math.max(2,blocks);j++)
            if(y+j>=w.getMaxHeight()||!w.getBlockAt(x,y+j,z).getType().isAir())return false;
        return true;
    }
    static boolean animalsAllowed(World w){
        // Modern Paper uses the spawn gamerule and category limits.
        return Boolean.TRUE.equals(w.getGameRuleValue(GameRules.SPAWN_MOBS))
            &&w.getSpawnLimit(org.bukkit.entity.SpawnCategory.ANIMAL)!=0;
    }
    static Location around(YamlConfiguration c,Catalog catalog,List<Location> players){
        if(players.isEmpty())return null;
        int min=bounded(c,"nearMin",1,96),max=bounded(c,"nearMax",1,96);
        if(min>max)return null;
        var r=ThreadLocalRandom.current();
        int first=r.nextInt(players.size());
        for(int attempt=0;attempt<10;attempt++){
            Location center=players.get((first+attempt)%players.size());
            World w=center.getWorld();
            double angle=r.nextDouble()*Math.PI*2;
            double radius=Math.sqrt(min*min+r.nextDouble()*(max*max-min*min));
            int x=(int)Math.floor(center.getX()+radius*Math.cos(angle));
            int z=(int)Math.floor(center.getZ()+radius*Math.sin(angle));
            if(!w.isChunkLoaded(x>>4,z>>4))continue;
            if("animalGround".equals(c.getString("ground"))){
                if(!animalsAllowed(w))continue;
                int y=w.getHighestBlockYAt(x,z,HeightMap.MOTION_BLOCKING_NO_LEAVES)+1;
                if(!ground(c,catalog,w,x,y,z))continue;
                var spot=new Location(w,x+.5,y,z+.5,r.nextFloat()*360,0);
                double distance=center.distanceSquared(spot);
                if(distance<min*min||distance>max*max||players.stream().anyMatch(p->p.getWorld()==w&&p.distanceSquared(spot)<min*min))continue;
                if(matches(c,spot))return spot;
                continue;
            }
            double horizontal=Math.hypot(x+.5-center.getX(),z+.5-center.getZ());
            if(horizontal<min||horizontal>max)continue;
            if(players.stream().anyMatch(p->p.getWorld()==w&&Math.hypot(x+.5-p.getX(),z+.5-p.getZ())<min))continue;
            // Start near the player, even in caves and under the Nether ceiling.
            for(int i=0;i<=32;i++){
                int y=center.getBlockY()+(i%2==0?i/2:-(i+1)/2);
                if(!ground(c,catalog,w,x,y,z))continue;
                var spot=new Location(w,x+.5,y,z+.5,r.nextFloat()*360,0);
                if(matches(c,spot))return spot;
            }
        }
        return null;
    }
    static Location around(YamlConfiguration c,Catalog catalog){
        var eligible=new ArrayList<Location>();
        for(Player p:Bukkit.getOnlinePlayers()){
            if(!p.isDead()&&p.getGameMode()!=GameMode.SPECTATOR&&worldAllowed(c,p.getWorld()))eligible.add(p.getLocation());
        }
        return around(c,catalog,eligible);
    }
}
