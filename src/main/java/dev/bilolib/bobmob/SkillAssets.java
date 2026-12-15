package dev.bilolib.bobmob;

import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.logging.Logger;
import com.google.gson.*;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.joml.Matrix4f;

/** Resource pack assets are independent from the mob catalog and never spawn living mobs. */
final class SkillAssets {
    static final String FOLDER="mob-skill";
    static final String NS="boss_skills/effects/";
    static final long MAX_BYTES=16L*1024*1024;
    record Asset(String id,String digest,Model model,Map<String,byte[]> files){
        int parts(){return model==null?1:model.parts.size();}
        ItemStack item(int i){
            var item=new ItemStack(Material.PAPER);String key=model==null?NS+id:model.parts.get(i).key();
            item.editMeta(meta->meta.setItemModel(new NamespacedKey("bobmob",key)));return item;
        }
        Matrix4f pose(int i,float seconds,float yaw,float scale,boolean horizontal){
            if(model==null){var matrix=new Matrix4f().rotateY((float)Math.toRadians(180-yaw));
                if(horizontal)matrix.rotateX((float)(Math.PI/2));return matrix.scale(scale);}
            Model.Clip clip=model.clips.get("effect");if(clip==null)clip=model.clips.get("idle");
            if(clip==null&&!model.clips.isEmpty())clip=model.clips.values().iterator().next();
            return Model.pose(model.parts.get(i),clip,clip==null?0:seconds%clip.length,yaw,scale);
        }
    }
    static List<Path> files(Path dir)throws IOException{
        try(var stream=Files.list(dir)){
            return stream.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)).filter(p->{String name=p.getFileName().toString();return name.matches("[a-z0-9_-]{1,48}\\.(png|bbmodel|png\\.mcmeta)");}).sorted().limit(192).toList();
        }
    }
    static Map<String,Asset> load(List<Path> files,Map<String,Asset> previous,Logger logger){
        var result=new TreeMap<String,Asset>();long total=0;
        for(Path f:files){String name=f.getFileName().toString();if(name.endsWith(".mcmeta"))continue;
            String id=name.substring(0,name.lastIndexOf('.'));
            if(result.containsKey(id)){logger.warning("Duplicate boss skill asset: "+id);continue;}
            if(result.size()>=64)break;
            try{
                long bytes=Files.size(f);if(bytes>MAX_BYTES||total+bytes>64*1024*1024L)throw new IOException("Skill asset size limit");total+=bytes;
                Path meta=f.resolveSibling(name+".mcmeta");byte[] metadata=null;
                if(name.endsWith(".png")&&files.contains(meta)){if(Files.size(meta)>65536)throw new IOException("Invalid mcmeta size");metadata=Files.readAllBytes(meta);
                    var json=JsonParser.parseString(new String(metadata,StandardCharsets.UTF_8)).getAsJsonObject();if(!json.has("animation")||!json.get("animation").isJsonObject())throw new IOException("Missing animation metadata");}
                var sha=MessageDigest.getInstance("SHA-256");sha.update(name.getBytes(StandardCharsets.UTF_8));byte[] raw=Files.readAllBytes(f);sha.update(raw);if(metadata!=null)sha.update(metadata);
                String digest=HexFormat.of().formatHex(sha.digest());Asset old=previous.get(id);if(old!=null&&old.digest().equals(digest)){result.put(id,old);continue;}
                if(name.endsWith(".bbmodel")){Model model=new Model(f,NS+id);result.put(id,new Asset(id,digest,model,Map.copyOf(model.assets)));}
                else{Model.checkTexture(raw);var assets=new TreeMap<String,byte[]>();String key=NS+id;String texture="textures/item/"+key+".png";
                    assets.put(texture,raw);if(metadata!=null)assets.put(texture+".mcmeta",metadata);
                    // A thin, two-sided plane retains PNG transparency without particle sprites.
                    String model="{\"textures\":{\"layer\":\"bobmob:item/"+key+"\"},\"elements\":[{\"from\":[0,0,7.99],\"to\":[16,16,8.01],\"faces\":{\"north\":{\"uv\":[0,0,16,16],\"texture\":\"#layer\"},\"south\":{\"uv\":[0,0,16,16],\"texture\":\"#layer\"}}}]}";
                    assets.put("models/item/"+key+".json",model.getBytes(StandardCharsets.UTF_8));
                    assets.put("items/"+key+".json",("{\"model\":{\"type\":\"minecraft:model\",\"model\":\"bobmob:item/"+key+"\"}}").getBytes(StandardCharsets.UTF_8));
                    result.put(id,new Asset(id,digest,null,Map.copyOf(assets)));
                }
            }catch(Exception e){logger.warning("Boss skill asset "+name+": "+e.getMessage());}
        }
        return result;
    }
}
