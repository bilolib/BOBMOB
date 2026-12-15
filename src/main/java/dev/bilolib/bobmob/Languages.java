package dev.bilolib.bobmob;

import org.bukkit.configuration.file.YamlConfiguration;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

final class Languages {
    private final BobMob plugin;
    private final Path folder;
    private final Map<String,String> fallback;
    private volatile Map<String,Map<String,String>> entries=Map.of();
    private volatile String active="tr";

    Languages(BobMob plugin){
        this.plugin=plugin;
        folder=plugin.storage("languages");
        for(String id:List.of("tr","en")){
            String path="languages/"+id+".yml";
            var file=folder.resolve(id+".yml").toFile();
            if(!file.exists())try(var stream=Objects.requireNonNull(plugin.getResource(path))){
                Files.createDirectories(folder);Files.copy(stream,file.toPath());
            }catch(IOException e){throw new UncheckedIOException(e);}
            else try(var reader=new InputStreamReader(Objects.requireNonNull(plugin.getResource(path)),StandardCharsets.UTF_8)){
                var existing=new YamlConfiguration();
                existing.load(file);
                var bundled=YamlConfiguration.loadConfiguration(reader);
                boolean changed=false;
                for(String key:bundled.getKeys(false))if(!existing.contains(key)){
                    existing.set(key,bundled.get(key));changed=true;
                }
                if(changed)existing.save(file);
            }catch(Exception e){plugin.getLogger().warning(path+" • "+e.getMessage());}
        }
        try(var reader=new InputStreamReader(Objects.requireNonNull(plugin.getResource("languages/en.yml")),StandardCharsets.UTF_8)){
            fallback=values(YamlConfiguration.loadConfiguration(reader));
        }catch(IOException e){throw new UncheckedIOException(e);}
        refresh();
    }
    private static Map<String,String> values(YamlConfiguration yaml){
        Map<String,String> strings=new HashMap<>();
        for(String key:yaml.getKeys(false))
            if(yaml.isString(key)&&!yaml.getString(key).isBlank())strings.put(key,yaml.getString(key));
        return Map.copyOf(strings);
    }
    void refresh(){
        var found=new TreeMap<String,Map<String,String>>();
        try(var files=Files.list(folder)){
            for(Path file:files.sorted().toList()){
                String filename=file.getFileName().toString();
                if(!filename.matches("(?i)[a-z0-9_-]+[.]ya?ml")||!Files.isRegularFile(file))continue;
                String code=filename.substring(0,filename.indexOf('.')).toLowerCase(Locale.ROOT);
                try{
                    var yaml=new YamlConfiguration();
                    yaml.load(file.toFile());
                    var map=values(yaml);
                    if(!map.containsKey("name")||found.putIfAbsent(code,map)!=null)
                        throw new IOException("Missing name or duplicate language code");
                }catch(Exception e){plugin.getLogger().warning(filename+" • "+e.getMessage());}
            }
        }catch(IOException e){plugin.getLogger().warning(e.toString());return;}
        found.putIfAbsent("en",fallback);
        entries=Collections.unmodifiableMap(found);
        String selected=plugin.getConfig().getString("language","tr").toLowerCase(Locale.ROOT);
        active=found.containsKey(selected)?selected:"en";
    }
    String current(){return active;}
    List<String> codes(){return List.copyOf(entries.keySet());}
    String title(String id){return entries.getOrDefault(id,Map.of()).getOrDefault("name",id);}
    String text(String key,Object... args){
        String result=entries.getOrDefault(active,fallback).getOrDefault(key,fallback.getOrDefault(key,key));
        for(int i=0;i<args.length;i++)result=result.replace("{"+i+"}",String.valueOf(args[i]));
        return result;
    }
    boolean select(String id){
        refresh();
        if(!entries.containsKey(id))return false;
        var config=plugin.getConfig();
        Object before=config.get("language");
        config.set("language",id);
        try{
            Path target=folder.getParent().resolve("config.yml");
            Path temp=target.resolveSibling("config.yml.tmp");
            Files.writeString(temp,config.saveToString());
            Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);
            active=id;
            return true;
        }catch(IOException e){
            config.set("language",before);
            plugin.getLogger().warning(e.toString());
            return false;
        }
    }
}
