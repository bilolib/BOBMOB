package dev.bilolib.bobmob;

import java.util.*;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

record Optimization(int animationTicks,int farBlocks,int aiTicks,int spawnSeconds,int petBatch) {
    static final Optimization STANDARD=new Optimization(2,0,4,1,4);
    static final Optimization BALANCED=new Optimization(2,32,6,2,3);
    static final Optimization ECONOMY=new Optimization(4,16,8,3,2);
    static final List<Optimization> PRESETS=List.of(STANDARD,BALANCED,ECONOMY);
    record Option(String key,Material icon,String unit,List<Integer> choices){}
    static final List<Option> OPTIONS=List.of(
        new Option("animationTicks",Material.CLOCK,"optTicks",List.of(2,4,6)),
        new Option("farBlocks",Material.SPYGLASS,"optBlocks",List.of(0,16,24,32,48,64)),
        new Option("aiTicks",Material.COMPASS,"optTicks",List.of(4,6,8,10)),
        new Option("spawnSeconds",Material.OAK_SAPLING,"optSeconds",List.of(1,2,3,5)),
        new Option("petBatch",Material.BONE,"optPets",List.of(1,2,3,4,6,8))
    );
    String profile(){
        if(equals(STANDARD))return "optStandard";
        if(equals(BALANCED))return "optBalanced";
        if(equals(ECONOMY))return "optEconomy";
        return "optCustom";
    }
    int[] values(){return new int[]{animationTicks,farBlocks,aiTicks,spawnSeconds,petBatch};}
    static Optimization from(int[] v){return new Optimization(v[0],v[1],v[2],v[3],v[4]);}
    Optimization next(int index){
        int[] v=values();
        var list=OPTIONS.get(index).choices();
        v[index]=list.get((list.indexOf(v[index])+1)%list.size());
        return from(v);
    }
    static Optimization read(ConfigurationSection config,java.util.function.Consumer<String> warn){
        int[] v=STANDARD.values();
        for(int i=0;i<v.length;i++){
            var option=OPTIONS.get(i);
            String path="optimization."+option.key();
            if(!config.contains(path))continue;
            if(config.isInt(path)&&option.choices().contains(config.getInt(path)))v[i]=config.getInt(path);
            else warn.accept(path+" = "+config.get(path)+" → "+v[i]);
        }
        return from(v);
    }
    void write(ConfigurationSection config){
        int[] v=values();
        for(int i=0;i<v.length;i++)config.set("optimization."+OPTIONS.get(i).key(),v[i]);
    }
}
