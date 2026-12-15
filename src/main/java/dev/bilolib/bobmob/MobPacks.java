package dev.bilolib.bobmob;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** One-shot, additive installation. Archive paths never select arbitrary server files. */
final class MobPacks {
    final BobMob b;
    MobPacks(BobMob b){this.b=b;}
    static final int MB=1<<20;
    static final String ID="[a-z0-9_-]{1,48}";
    static boolean allowed(String path){
        return path.matches("(models/"+ID+"\\.bbmodel|mobs/"+ID+"\\.yml|mob-skill/"+ID+"\\.(png|bbmodel|png\\.mcmeta)|sounds/"+ID+"\\.ogg)");
    }
    Path folder(String name)throws IOException{
        Path dir=Files.createDirectories(b.storage(name));
        if(!Files.isDirectory(dir,NOFOLLOW_LINKS))throw new IOException(name);
        return dir;
    }
    volatile String status="—";
    final Map<Path,String> seen=new HashMap<>();
    boolean scan(){
        boolean changed=false;
        try(var stream=Files.list(folder("packs"))){
            var list=stream.filter(f->Files.isRegularFile(f,NOFOLLOW_LINKS)&&f.getFileName().toString().endsWith(".zip")).sorted().toList();
            seen.keySet().retainAll(list);
            for(Path zip:list){
                String stamp=Files.size(zip)+"@"+Files.getLastModifiedTime(zip);
                if(("failed"+stamp).equals(seen.get(zip)))continue;
                if(!stamp.equals(seen.put(zip,stamp)))continue;
                try{install(zip);changed=true;status="✓ "+zip.getFileName();}
                catch(Exception e){status="! "+zip.getFileName()+" • "+e.getMessage();seen.put(zip,"failed"+stamp);b.getLogger().warning(zip+" • "+e);}
            }
        }catch(Exception e){b.getLogger().warning("packs • "+e);}
        return changed;
    }
    void install(Path zip)throws Exception{
        b.library.check(b.library.read(zip));
        if(Files.size(zip)>64L*MB)throw new IOException("ZIP > 64 MiB");
        Path tmp=Files.createTempDirectory(b.dir,".import-");
        var added=new ArrayList<Path>();
        try{
            var files=new TreeMap<String,Path>();
            int count=0,total=0;
            try(var in=new ZipFile(zip.toFile())){
                for(var entries=in.entries();entries.hasMoreElements();){
                    var e=entries.nextElement();
                    if(++count>192)throw new IOException("Too many entries");
                    String name=e.getName().replaceFirst("^bobmob/","");
                    if(e.isDirectory()||name.equals("pack.yml")||name.equals("KURULUM.txt")||name.equals("README.md"))continue;
                    if(!allowed(name)||files.containsKey(name))throw new IOException("Invalid or duplicate entry: "+name);
                    Path path=tmp.resolve(name);
                    Files.createDirectories(path.getParent());
                    int limit=name.startsWith("mobs/")?MB:16*MB;
                    if(e.getSize()<0||e.getSize()>limit||(total+=e.getSize())>64*MB)throw new IOException("Size limit");
                    try(var src=in.getInputStream(e)){
                        byte[] bytes=src.readNBytes((int)e.getSize()+1);
                        CRC32 crc=new CRC32();crc.update(bytes);
                        if(bytes.length!=e.getSize()||crc.getValue()!=e.getCrc())throw new IOException("CRC: "+name);
                        Files.write(path,bytes,StandardOpenOption.CREATE_NEW);
                    }
                    files.put(name,path);
                }
            }
            Set<String> models=new HashSet<>(),skills=new HashSet<>();
            Map<String,YamlConfiguration> configs=new HashMap<>();
            for(var pair:files.entrySet()){
                String name=pair.getKey();Path f=pair.getValue();
                String id=f.getFileName().toString().split("\\.")[0];
                Path target=folder(name.split("/")[0]).resolve(f.getFileName());
                if(Files.exists(target,NOFOLLOW_LINKS)&&(!Files.isRegularFile(target,NOFOLLOW_LINKS)||Files.mismatch(target,f)!=-1))
                    throw new IOException("Conflict / Dosya zaten var: "+name);
                if(name.startsWith("models/"))models.add(new Model(f).id);
                if(name.startsWith("mobs/")){
                    var c=new YamlConfiguration();c.load(f.toFile());
                    if(!c.getStringList("rewardCommands").isEmpty())throw new IOException("rewardCommands");
                    BobMob.DEFAULTS.forEach((k,v)->{if(!c.contains(k))c.set(k,v);});
                    BobMob.validateConfig(c);configs.put(id,c);
                }
                if(name.startsWith("sounds/"))checkSound(f);
                if(name.startsWith("mob-skill/")){
                    if(name.endsWith(".mcmeta")){
                        if(!files.containsKey("mob-skill/"+id+".png"))throw new IOException(name);
                    }else if(!skills.add(id))throw new IOException("Duplicate skill "+id);
                }
            }
            try(var stream=Files.list(folder("models"))){
                for(Path f:stream.filter(f->f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".bbmodel")).toList()){
                    if(models.contains(Model.idFor(f))&&!files.containsKey("models/"+f.getFileName()))throw new IOException("Model ID conflict: "+f.getFileName());
                }
            }
            long audio=0;
            for(Path f:sounds())audio+=Files.size(f);
            for(var pair:files.entrySet())if(pair.getKey().startsWith("sounds/")&&!Files.exists(b.storage(pair.getKey())))audio+=Files.size(pair.getValue());
            if(audio>64L*MB)throw new IOException("Sound capacity");
            if(models.isEmpty()||!models.containsAll(configs.keySet()))throw new IOException("Missing model");
            var existing=SkillAssets.files(folder("mob-skill"));
            var keys=new HashSet<String>();
            long bytes=0;
            for(Path file:existing)if(!file.toString().endsWith(".mcmeta")){
                keys.add(file.getFileName().toString().split("\\.")[0]);bytes+=Files.size(file);
            }
            if(!skills.isEmpty()){
                var paths=SkillAssets.files(tmp.resolve("mob-skill"));
                if(!SkillAssets.load(paths,Map.of(),b.getLogger()).keySet().equals(skills))throw new IOException("Invalid skill");
                for(Path f:paths)if(!f.toString().endsWith(".mcmeta")&&!existing.contains(b.storage("mob-skill").resolve(f.getFileName()))){
                    if(!keys.add(f.getFileName().toString().split("\\.")[0]))throw new IOException("Skill conflict");
                    bytes+=Files.size(f);
                }
                if(keys.size()>64||bytes>64L*MB)throw new IOException("Skill capacity");
            }
            for(var c:configs.values()){
                var enabled=c.getConfigurationSection("bossSkillEnabled");
                if(enabled!=null)for(String id:enabled.getKeys(false))if(enabled.getBoolean(id)&&!keys.contains(id))throw new IOException("Missing skill "+id);
            }
            for(var pair:files.entrySet()){
                Path dest=b.storage(pair.getKey());
                if(Files.exists(dest,NOFOLLOW_LINKS)){
                    if(!Files.isRegularFile(dest,NOFOLLOW_LINKS)||Files.mismatch(dest,pair.getValue())!=-1)throw new IOException(dest.toString());
                    continue;
                }
                Files.move(pair.getValue(),dest);added.add(dest);
            }
            String archive=System.currentTimeMillis()+"-"+zip.getFileName().toString().replaceFirst("^(?:[0-9]{13}-)+","");
            var protectedKeys=new TreeSet<String>();
            for(String entry:files.keySet())if(!added.contains(b.storage(entry)))protectedKeys.add(entry);
            if(!protectedKeys.isEmpty()){
                Path ledger=folder("data/ownership").resolve(archive+".txt");
                Files.write(ledger,protectedKeys,StandardOpenOption.CREATE_NEW);added.add(ledger);
            }
            Files.move(zip,folder("installed").resolve(archive));
            b.getLogger().info("ZIP ✓ "+models+" • "+skills);
        }catch(Exception ex){
            for(Path f:added.reversed())Files.deleteIfExists(f);
            throw ex;
        }finally{
            try(var paths=Files.walk(tmp)){for(Path f:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(f);}
        }
    }
    static void checkSound(Path f)throws IOException{
        try(var in=Files.newInputStream(f)){
            if(Files.size(f)>16L*MB||!Arrays.equals(in.readNBytes(4),new byte[]{79,103,103,83}))throw new IOException("Invalid Ogg "+f);
        }
    }
    List<Path> sounds()throws IOException{
        try(var s=Files.list(folder("sounds"))){
            return s.filter(f->Files.isRegularFile(f,NOFOLLOW_LINKS)&&allowed("sounds/"+f.getFileName())).sorted().toList();
        }
    }
    void export(CommandSender sender,String id){
        if(!b.models.containsKey(id)||!id.matches(ID)){b.hub.msg(sender,"missing",false);return;}
        Set<String> paths=new TreeSet<>();
        var queue=new ArrayDeque<String>();queue.add(id);
        while(!queue.isEmpty()){
            String key=queue.remove();
            if(!key.matches(ID)||!b.models.containsKey(key)||!paths.add("models/"+key+".bbmodel"))continue;
            paths.add("mobs/"+key+".yml");
            var c=b.settings.get(key);
            var skins=c.getConfigurationSection("biomeSkins");
            if(skins!=null)for(String biome:skins.getKeys(false))queue.add(skins.getString(biome,""));
            queue.add(c.getString("rareModel",key+"__rare"));queue.add(c.getString("epicModel",key+"__epic"));
            queue.add(key+"__baby");queue.add(key+"__lod");
            for(int i=1;i<=8;i++)queue.add(c.getString("forms."+i+".model",""));
            Set<String> included=new HashSet<>(MobAbilities.enabled(b,c));
            var defined=c.getConfigurationSection("bossSkillSettings");
            if(defined!=null)for(String name:defined.getKeys(false))if(b.skillAssets.containsKey(name))included.add(name);
            for(String skill:included){
                for(String ext:List.of(".png",".png.mcmeta",".bbmodel")){
                    String name="mob-skill/"+skill+ext;
                    if(Files.isRegularFile(b.storage(name),NOFOLLOW_LINKS))paths.add(name);
                }
            }
            for(String k:c.getKeys(true))if(c.isString(k)&&c.getString(k).matches("bobmob:custom\\."+ID))
                paths.add("sounds/"+c.getString(k).substring(14)+".ogg");
        }
        Bukkit.getScheduler().runTaskAsynchronously(b,()->{
            String result;
            try{result="✓ "+save(id,paths);}
            catch(Exception ex){result="! "+ex.getMessage();}
            String message=result;
            if(b.isEnabled())Bukkit.getScheduler().runTask(b,()->sender.sendMessage(BobMob.Menu.line(message,message.startsWith("✓")?BobMob.MINT:BobMob.CORAL)));
        });
    }
    synchronized Path save(String id,Set<String> paths)throws Exception{
        Path dir=folder("exports"),file=dir.resolve(id+"-"+System.currentTimeMillis()+".zip"),tmp=Files.createTempFile(dir,"pack-",".tmp");
        try{
            long total=0;
            try(var out=new ZipOutputStream(Files.newOutputStream(tmp))){
                if(paths.size()>192)throw new IOException("Too many entries");
                out.putNextEntry(new ZipEntry("pack.yml"));out.write(("name: "+id+"\nversion: '1.0'\nauthor: BobMob\ncategory: mob\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));out.closeEntry();
                for(String path:paths){
                    Path f=b.storage(path);
                    if(!allowed(path)||!Files.isDirectory(f.getParent(),NOFOLLOW_LINKS)||!Files.isRegularFile(f,NOFOLLOW_LINKS)||(total+=Files.size(f))>64L*MB)throw new IOException(path);
                    out.putNextEntry(new ZipEntry("bobmob/"+path));
                    if(path.startsWith("mobs/")){
                        var c=new YamlConfiguration();c.load(f.toFile());c.set("rewardCommands",null);
                        out.write(c.saveToString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    }else Files.copy(f,out);
                    out.closeEntry();
                }
            }
            return Files.move(tmp,file);
        }finally{Files.deleteIfExists(tmp);}
    }
}
