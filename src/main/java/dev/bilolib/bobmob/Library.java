package dev.bilolib.bobmob;
import static dev.bilolib.bobmob.BobMob.*;
import dev.bilolib.bobmob.BobMob.Actor;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.YamlConfiguration;
import java.util.zip.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

final class Library {
    final BobMob b;
    Library(BobMob b){this.b=b;}
    record Pack(Path file,String name,String author,String version,String category,String desc,List<String> files,List<String> models,List<String> requires){}
    String l(String tr,String en){return b.tools.l(tr,en);}
    Pack read(Path file)throws Exception{
        if(!Files.isRegularFile(file,NOFOLLOW_LINKS)||Files.size(file)>64L*MobPacks.MB)throw new IOException("ZIP");
        List<String> files=new ArrayList<>(),models=new ArrayList<>();
        var meta=new YamlConfiguration();
        try(var zip=new ZipFile(file.toFile())){
            if(zip.size()>192)throw new IOException("ZIP limit");
            for(var entry:Collections.list(zip.entries())){
                String name=entry.getName().replaceFirst("^bobmob/","");
                if(name.equals("pack.yml")){
                    if(entry.getSize()<0||entry.getSize()>16384)throw new IOException("pack.yml");
                    try(var in=zip.getInputStream(entry)){meta.loadFromString(new String(in.readNBytes(16384),java.nio.charset.StandardCharsets.UTF_8));}
                }
                if(!MobPacks.allowed(name))continue;
                files.add(name);
                if(name.startsWith("models/"))models.add(name.substring(7,name.length()-8));
            }
        }
        if(models.isEmpty())throw new IOException("Missing model");
        return new Pack(file,meta.getString("name",models.getFirst()),meta.getString("author","—"),meta.getString("version","—"),meta.getString("category","mob"),meta.getString("description",""),List.copyOf(files),List.copyOf(models),meta.getStringList("requires"));
    }
    List<Pack> list(String dir)throws Exception{
        var result=new ArrayList<Pack>();
        try(var stream=Files.list(b.packs.folder(dir))){
            for(Path path:stream.filter(f->f.toString().endsWith(".zip")).sorted(Comparator.reverseOrder()).toList()){
                try{result.add(read(path));}catch(Exception ex){b.getLogger().warning(path+" • "+ex.getMessage());}
            }
        }
        return result;
    }
    void check(Pack x)throws Exception{
        for(String key:x.requires())if(!key.matches(MobPacks.ID)||!Files.isRegularFile(b.storage("models/"+key+".bbmodel"),NOFOLLOW_LINKS))throw new IOException("Missing dependency / Eksik model: "+key);
    }
    String name(Pack x){return x.file().getFileName().toString();}
    void menu(Player p,String dir,int pg){
        p.closeInventory();
        Bukkit.getScheduler().runTaskAsynchronously(b,()->{
            try{
                var packs=list(dir);
                var missing=new HashMap<Path,Long>();
                for(var x:packs)missing.put(x.file(),x.files().stream().filter(f->!Files.isRegularFile(b.storage(f),NOFOLLOW_LINKS)).count());
                Bukkit.getScheduler().runTask(b,()->{
                    if(!p.isOnline()||!p.hasPermission("bobmob.admin"))return;
                    var ui=b.grid(l("Paketler","Packs")+" • "+dir,Material.BUNDLE,packs.size(),pg,n->menu(p,dir,n));
                    var view=packs.stream().skip(pg*PAGE).limit(PAGE).toList();int i=0;
                    for(var x:view){
                        long absent=missing.get(x.file());
                        ui.button(slot(i++,view.size()),absent>0?Material.ORANGE_BUNDLE:Material.LIME_BUNDLE,x.name()+" • "+x.version(),()->details(p,x,dir),
                        x.author()+" • "+x.category(),x.desc(),l("Eksik dosya","Missing files")+" • "+absent,String.join(", ",x.models()),l("Bağımlılıklar","Requires")+" • "+String.join(", ",x.requires()));
                    }
                    ui.button(2,Material.CHEST,l("Kurulu","Installed"),()->menu(p,"installed",0));
                    ui.button(6,Material.BARREL,l("Devre dışı","Disabled"),()->menu(p,"packs/disabled",0));
                    ui.button(39,Material.HOPPER,l("Yükle","Install"),()->{b.force.set(true);p.closeInventory();p.sendMessage("plugins/bobmob/packs/ • ZIP");},b.packs.status);
                    ui.button(41,Material.CLOCK,l("Önceki sürümler","Previous versions"),()->menu(p,"packs/versions",0));
                    ui.button(49,Material.ARROW,b.tr("back"),()->b.options(p));p.openInventory(ui.inv);
                });
            }catch(Exception e){b.getLogger().warning(e.toString());}
        });
    }
    void details(Player p,Pack x,String dir){
        Runnable back=()->menu(p,dir,0);
        var ui=b.hub.panel(x.name(),Material.BUNDLE,back);
        var active=dir.equals("installed");
        if(active){
            ui.button(20,Material.SPYGLASS,b.tr("previewModel"),()->{var m=b.models.get(x.models().getFirst());if(m!=null)b.hub.studio.preview(p,m);});
            action(ui,22,p,x,"disable",l("Devre dışı bırak","Disable"),back);
            action(ui,24,p,x,"update",l("Güncelle","Update")+" • packs/updates/"+x.models().getFirst()+".zip",back);
            action(ui,40,p,x,"remove",l("Kaldır ve arşivle","Remove and archive"),back);
        }else action(ui,22,p,x,dir.equals("packs/disabled")?"enable":"rollback",dir.equals("packs/disabled")?l("Etkinleştir","Enable"):l("Geri al","Restore"),back);
        p.openInventory(ui.inv);
    }
    void action(Menu ui,int slot,Player p,Pack x,String op,String title,Runnable back){
        ui.button(slot,op.equals("remove")?Material.BARRIER:Material.REPEATER,title,()->b.hub.confirm(p,title,()->{
            p.closeInventory();
            Bukkit.getScheduler().runTaskAsynchronously(b,()->{
                String output;
                try{synchronized(b){change(x,op);b.force.set(true);}output="✓ "+x.name();}
                catch(Exception ex){output="! "+ex.getMessage();}
                String msg=output;
                Bukkit.getScheduler().runTask(b,()->p.sendMessage(Menu.line(msg,msg.startsWith("✓")?MINT:CORAL)));
            });
        },back,false),l("Değiştirilen dosyalar korunur","Edited files are protected"));
    }
    boolean same(Path path,ZipFile zip,String key)throws Exception{
        var e=zip.getEntry("bobmob/"+key);if(e==null)e=zip.getEntry(key);
        if(e==null||!Files.isRegularFile(path,NOFOLLOW_LINKS)||e.getSize()<0||e.getSize()>16*MobPacks.MB||Files.size(path)>16*MobPacks.MB)return false;
        try(var in=zip.getInputStream(e)){
            byte[] bytes=in.readNBytes((int)e.getSize()+1);
            if(Arrays.equals(bytes,Files.readAllBytes(path)))return true;
            if(!key.startsWith("mobs/"))return false;
            var original=new YamlConfiguration();original.loadFromString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8));
            DEFAULTS.forEach((k,v)->{if(!original.contains(k))original.set(k,v);});original.set("schemaVersion",2);
            var now=new YamlConfiguration();now.load(path.toFile());
            return BobMob.valuesOf(original).equals(BobMob.valuesOf(now));
        }
    }
    void move(Path from,Path to,List<Path[]> moved)throws Exception{
        Files.createDirectories(to.getParent());Files.move(from,to);moved.add(new Path[]{from,to});
    }
    void change(Pack selected,String op)throws Exception{
        if(!read(selected.file()).equals(selected))throw new IOException("Package changed");
        var active=list("installed");var moved=new ArrayList<Path[]>();
        try{
            var x=selected;
            if(op.equals("enable")){
                for(String key:x.files())if(!key.startsWith("models/")&&!Files.isRegularFile(b.storage(key),NOFOLLOW_LINKS))throw new IOException("Missing file: "+key);
                check(x);
                for(String key:x.files())if(key.startsWith("models/"))move(b.storage("data/disabled/"+name(x)+"/"+key),b.storage(key),moved);
                move(x.file(),b.packs.folder("installed").resolve(name(x)),moved);return;
            }
            if(op.equals("rollback")){
                x=null;
                for(var current:active)if(new HashSet<>(current.models()).equals(new HashSet<>(selected.models()))){x=current;break;}
                if(x==null){b.packs.install(selected.file());return;}
            }
            boolean replace=op.equals("update")||op.equals("rollback");
            Path next=op.equals("update")?b.packs.folder("packs/updates").resolve(x.models().getFirst()+".zip"):selected.file();
            if(replace&&!new HashSet<>(read(next).models()).equals(new HashSet<>(x.models())))throw new IOException("Model IDs differ");
            var shared=new HashSet<String>();
            Path ledger=b.storage("data/ownership/"+name(x)+".txt");
            if(Files.isRegularFile(ledger,NOFOLLOW_LINKS))shared.addAll(Files.readAllLines(ledger));
            if(x.models().stream().anyMatch(id->id.equals("crab")||id.equals(BobMob.MUTANT)))throw new IOException("Built-in model / Yerleşik model");
            try(var stream=Files.list(b.storage("mobs"))){
                for(Path cfg:stream.filter(f->Files.isRegularFile(f,NOFOLLOW_LINKS)&&f.toString().endsWith(".yml")).toList()){
                    if(x.files().contains("mobs/"+cfg.getFileName()))continue;
                    String source=Files.readString(cfg);
                    for(String key:x.files()){
                        String id=key.substring(key.indexOf('/')+1,key.indexOf('.'));
                        if(source.contains(id))shared.add(key);
                    }
                }
            }
            var tracked=new ArrayList<>(active);tracked.addAll(list("packs/disabled"));
            for(var other:tracked)if(!other.file().equals(x.file())){
                if(!replace&&!Collections.disjoint(other.requires(),x.models()))throw new IOException("Required by "+other.name());
                shared.addAll(other.files());
            }
            String dest=op.equals("disable")?"data/disabled/"+name(x):"data/revisions/"+UUID.randomUUID();
            try(var zip=new ZipFile(x.file().toFile())){
                for(String k:x.files()){
                    if(op.equals("disable")&&!k.startsWith("models/"))continue;
                    if(shared.contains(k)){if(k.startsWith("models/"))throw new IOException("Shared model "+k);continue;}
                    Path f=b.storage(k);
                    if(Files.notExists(f,NOFOLLOW_LINKS)&&replace)continue;
                    if(!same(f,zip,k))throw new IOException("Modified or missing / Değişmiş veya eksik: "+k);
                    move(f,b.storage(dest+"/"+k),moved);
                }
            }
            move(x.file(),b.packs.folder(op.equals("disable")?"packs/disabled":"packs/versions").resolve(name(x)),moved);
            if(replace)b.packs.install(next);
        }catch(Exception ex){
            for(var entry:moved.reversed())try{Files.move(entry[1],entry[0]);}catch(IOException err){ex.addSuppressed(err);}
            throw ex;
        }
    }
}
