package dev.bilolib.bobmob;
import static dev.bilolib.bobmob.BobMob.*;
import dev.bilolib.bobmob.BobMob.Actor;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.YamlConfiguration;
final class Workbench {
    final BobMob b;
    Workbench(BobMob b){this.b=b;}
    String l(String tr,String en){return b.tools.l(tr,en);}
    final Set<UUID> simple=new HashSet<>(),starOnly=new HashSet<>();
    final Map<UUID,String> queries=new HashMap<>();
    final Map<UUID,Actor> previews=new HashMap<>();
    final YamlConfiguration prefs=new YamlConfiguration();
    void init(){
        try{var file=b.storage("data/favorites.yml");if(Files.exists(file))prefs.load(file.toFile());}
        catch(Exception ex){b.getLogger().warning(ex.toString());}
    }
    void close(UUID id){
        var a=previews.remove(id);
        if(a!=null&&!a.removed){b.actors.remove(a.body.getUniqueId(),a);a.remove();}
    }
    void quit(UUID id){close(id);queries.remove(id);starOnly.remove(id);simple.remove(id);}
    void catalog(Player p,int index){
        UUID id=p.getUniqueId();String q=queries.getOrDefault(id,"");
        var fav=new LinkedHashSet<>(prefs.getStringList(id.toString()));
        var list=b.mainModels.stream().filter(m->m.id.contains(q)&&(!starOnly.contains(id)||fav.contains(m.id))).toList();
        int pg=Math.clamp(index,0,last(list.size()));
        Runnable back=()->catalog(p,pg);
        var ui=b.grid(b.tr("models")+" • "+list.size(),Material.DRAGON_EGG,list.size(),pg,n->catalog(p,n));
        ui.button(2,Material.SPYGLASS,l("Model ara","Find model")+" • "+q,()->b.extra.prompt(p,s->{if(s.length()<=48)queries.put(id,s.toLowerCase(Locale.ROOT));},back,l("Model adı","Model name")),l("Sağ tık • temizle","Right click • clear"));
        ui.rightActions.put(2,()->{queries.remove(id);back.run();});
        ui.button(6,Material.NETHER_STAR,l("Favoriler","Favorites")+" • "+fav.size(),()->{if(!starOnly.add(id))starOnly.remove(id);back.run();});
        ui.highlight(6,starOnly.contains(id));
        var view=list.stream().skip(pg*PAGE).limit(PAGE).toList();int i=0;
        for(var m:view){
            int n=slot(i++,view.size());
            ui.button(n,BaseMob.resolve(b.settings.get(m.id)).egg(),(fav.contains(m.id)?"★ ":"")+m.id,()->b.editor(p,m,pg),
                b.tr("parts",m.parts.size(),m.clips.size()),l("Sol • Düzenle    Sağ • Favori","Left • Edit    Right • Favorite"));
            ui.highlight(n,fav.contains(m.id));
            ui.rightActions.put(n,()->{
                if(!fav.add(m.id))fav.remove(m.id);
                prefs.set(id.toString(),List.copyOf(fav));
                try{BobMob.writeYaml(prefs.saveToString(),b.storage("data/favorites.yml"));}catch(Exception e){b.hub.msg(p,"saveError",false);}
                back.run();
            });
        }
        if(view.isEmpty())ui.button(22,Material.PAPER,b.tr("empty"),null,l("Aramayı veya yıldız filtresini temizle","Clear search or favorites filter"));
        if(p.hasPermission("bobmob.pet"))ui.button(40,Material.WOLF_SPAWN_EGG,b.tr("petTab"),()->b.hub.pets.list(p,0),b.tr("petTabTip"));
        ui.button(49,Material.ARROW,b.tr("back"),()->b.hub.open(p));p.openInventory(ui.inv);
    }
    void copy(Player p,Model m,int page,int index){
        var list=b.mainModels.stream().filter(x->x!=m).toList();
        var ui=b.grid(l("Kaynak seç","Copy from"),Material.WRITABLE_BOOK,list.size(),index,n->copy(p,m,page,n));
        var view=list.stream().skip(index*PAGE).limit(PAGE).toList();int i=0;
        for(var src:view)ui.button(slot(i++,view.size()),Material.BOOK,src.id+" → "+m.id,()->{
            var cfg=b.settings.get(src.id);var target=b.settings.get(m.id);
            b.hub.confirm(p,src.id+" → "+m.id,()->{
                if(cfg==b.settings.get(src.id)&&target==b.settings.get(m.id)){
                    Map<String,Object> changes=new HashMap<>();
                    for(String k:DEFAULTS.keySet())if(!Set.of("point","mode","boss","baseMob","hostile","guard","tame").contains(k))changes.put(k,cfg.get(k));
                    b.saveChanges(p,m,changes);
                }
                b.editor(p,m,page);
            },()->b.editor(p,m,page),false);
        },l("Temel ayarlar • konum ve boss durumu korunur","Basic settings • position and boss flag kept"),b.tr("resetNotice"));
        ui.button(49,Material.ARROW,b.tr("back"),()->b.editor(p,m,page));b.showModelMenu(p,ui,m);
    }
}
