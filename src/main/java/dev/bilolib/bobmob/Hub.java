package dev.bilolib.bobmob;

import dev.bilolib.bobmob.BobMob.Actor;
import java.util.*;
import java.nio.file.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.configuration.file.YamlConfiguration;
import static dev.bilolib.bobmob.BobMob.*;

import java.io.*;
import java.time.*;
import java.util.zip.*;

final class Hub {
    final BobMob b;
    final PetMenu pets;
    final Studio studio;
    Hub(BobMob b){this.b=b;pets=new PetMenu(b,this);studio=new Studio(b,this);}
    String t(String k,Object...args){return b.tr(k,args);}
    void msg(org.bukkit.command.CommandSender p,String k,boolean ok,Object...args){
        p.sendMessage(Menu.line("BobMob ",AQUA).append(Menu.line(ok?"✓  ":"!  ",ok?MINT:CORAL)).append(Menu.line(t(k,args),ok?0xE6F4F7:0xFFD6BA)));
    }
    Menu panel(String title,Material icon,Runnable back){
        var ui=new Menu(title);ui.button(4,icon,title,null);
        ui.button(49,Material.ARROW,t("back"),back);return ui;
    }
    void button(Menu ui,int slot,Material icon,String key,Runnable action){
        ui.button(slot,icon,t(key),action,t(key+"Tip"));
    }
    void open(Player p){
        var ui=new Menu(t("dash"));
        ui.button(20,Material.ZOMBIE_SPAWN_EGG,b.tools.l("Moblar","Mobs"),()->b.home(p,0),
            t("summary",b.mainModels.size(),b.actors.size()),b.tools.l("Model seç ve düzenle","Choose a model to edit"));
        ui.button(22,Material.BEACON,t("arenaEvents"),()->arenaEvents(p),t("arenaEntry")+" • "+t("worldEvents"));
        ui.button(24,Material.COMPARATOR,b.tools.l("Ayarlar","Settings"),()->b.options(p),
            b.tools.l("Dil, performans ve sunucu yönetimi","Language, performance and server management"));
        p.openInventory(ui.inv);
    }
    void arenaEvents(Player p){
        var ui=new Menu(t("arenaEvents"));
        ui.button(20,Material.MAP,t("arenaEntry"),()->b.arenas.list(p,0),t("arMenuTip"));
        ui.button(24,Material.BEACON,t("worldEvents"),()->b.events.menu(p,0),t("eventHint"));
        ui.button(49,Material.ARROW,t("back"),()->open(p));
        p.openInventory(ui.inv);
    }
    void report(Player p,int pg){
        var all=b.actors.values().stream().filter(a->!a.removed).sorted(Comparator.comparingDouble((Actor a)->a.life.nanos/(double)Math.max(1,a.life.frames)).reversed()).toList();
        pg=Math.min(pg,last(all.size()));
        var ui=b.grid(t("statsTab"),Material.CLOCK,all.size(),pg,n->report(p,n));
        var view=all.stream().skip(pg*PAGE).limit(PAGE).toList();int i=0;
        for(var a:view)ui.button(slot(i++,view.size()),BaseMob.resolve(a.spec).egg(),a.model.id,null,
            t("cost",ms(a.life.nanos/Math.max(1,a.life.frames)),a.displays.size()),
            t("coordinates",a.last.getWorld().getName(),a.last.getBlockX(),a.last.getBlockY(),a.last.getBlockZ()),
            t("trackedNow",t(a.rendered?"on":"off"),t(a.life.lod?"on":"off")));
        ui.button(40,Material.CLOCK,t("tpsState",String.format(Locale.ROOT,"%.1f",Math.min(20,Bukkit.getTPS()[0])),t(b.busy?"on":"off")),()->report(p,0),
            t("queuedWild",b.wild.waiting.size()),t("refreshList"));
        ui.button(49,Material.ARROW,t("back"),()->b.options(p));
        ui.button(51,Material.PAPER,t("optReport"),()->{p.closeInventory();b.performance(p);});
        p.openInventory(ui.inv);
    }
    void confirm(Player p,String title,Runnable yes,Runnable back,boolean pet){
        var ui=panel(title,Material.PAPER,back);
        if(!pet)ui.button(4,Material.PAPER,title,null,t("resetNotice"),"! "+t("wildWarn"));
        ui.button(20,Material.RED_DYE,t("cancel"),back);
        ui.button(24,Material.LIME_DYE,t("confirmYes"),yes);
        ui.pet=pet;p.openInventory(ui.inv);
    }
    void clear(Player p){
        var ui=panel(t("clearAsk"),Material.PAPER,p::closeInventory);
        ui.permission=p.hasPermission("bobmob.admin")?"bobmob.admin":"bobmob.clear";
        ui.button(20,Material.RED_DYE,t("cancel"),p::closeInventory);
        ui.button(24,Material.LIME_DYE,t("confirmYes"),()->{p.closeInventory();b.clearWild(p);});
        p.openInventory(ui.inv);
    }
    void history(String id,YamlConfiguration old,Player p,String changes)throws IOException{
        var dir=Files.createDirectories(b.storage("history").resolve(id));
        writeConfigFile(old,dir.resolve("previous.yml"));
        var file=dir.resolve("changes.log");
        if(Files.exists(file)&&Files.size(file)>1048576)Files.move(file,dir.resolve("previous.log"),StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(file,Instant.now()+" "+(p==null?"console":p.getName())+" "+changes+"\n",StandardOpenOption.APPEND,StandardOpenOption.CREATE);
    }
    void restore(Player p,Model m,boolean reset){
        try{
            var cfg=new YamlConfiguration();
            if(!reset)cfg.load(b.storage("history").resolve(m.id).resolve("previous.yml").toFile());
            else if(m.id.equals(BobMob.MUTANT))BobMob.mutantDefaults(cfg);
            else if(m.id.equals("crab")){
                cfg.set("mode","around");cfg.set("ground","animalGround");cfg.set("nearMin",25);cfg.set("nearMax",64);cfg.set("lightMin",9);
                cfg.set("night",false);cfg.set("nether",false);cfg.set("endWorld",false);cfg.set("cooldown",20);cfg.set("limit",8);
            }
            var changes=new LinkedHashMap<String,Object>();
            b.settings.get(m.id).getKeys(false).forEach(k->changes.put(k,null));
            changes.putAll(DEFAULTS);
            cfg.getValues(true).forEach((k,v)->{if(!(v instanceof org.bukkit.configuration.ConfigurationSection))changes.put(k,v);});
            if(b.saveChanges(p,m,changes))msg(p,"restored",true,m.id);
        }catch(Exception ex){msg(p,"saveError",false);}
        b.editor(p,m,0);
    }
    volatile boolean backing;
    void backup(){
        if(backing)return;
        backing=true;
        b.wild.backup();
        Bukkit.getScheduler().runTaskAsynchronously(b,()->{
            try{
                Path dir=Files.createDirectories(b.storage("backups"));
                Path tmp=Files.createTempFile(dir,"data-",".tmp");
                try(var out=new ZipOutputStream(Files.newOutputStream(tmp))){
                    for(String sub:List.of("config.yml","data/favorites.yml","data/ownership","arenas.yml","arena-rewards.yml","arena-watch.yml","arena-exports","sounds","pets","mobs","languages","models",SkillAssets.FOLDER,"history")){
                        try(var paths=Files.walk(b.storage(sub))){
                            for(Path f:paths.filter(x->Files.isRegularFile(x,LinkOption.NOFOLLOW_LINKS)&&!x.toString().endsWith(".tmp")).toList()){
                                out.putNextEntry(new ZipEntry(b.dir.relativize(f).toString().replace('\\','/')));
                                Files.copy(f,out);out.closeEntry();
                            }
                        }catch(NoSuchFileException ignored){}
                    }
                }
                Files.move(tmp,dir.resolve("data-"+(System.currentTimeMillis()/3600000%24)+".zip"),StandardCopyOption.REPLACE_EXISTING);
            }catch(Exception ex){b.getLogger().warning(ex.toString());}finally{backing=false;}
        });
    }
}
