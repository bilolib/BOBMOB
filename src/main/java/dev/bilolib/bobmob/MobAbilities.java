package dev.bilolib.bobmob;

import java.util.*;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.YamlConfiguration;
import static dev.bilolib.bobmob.BobMob.*;

/** Only actual, successfully loaded custom assets can become skills. */
final class MobAbilities {
    static final String PREFIX="bossSkillEnabled.";
    static boolean id(String id){return id.matches("[a-z0-9_-]{1,48}");}
    static void validate(YamlConfiguration c){
        if(!c.contains("bossSkillEnabled"))return;
        var sec=c.getConfigurationSection("bossSkillEnabled");
        if(sec==null)throw new IllegalArgumentException("bossSkillEnabled");
        for(String key:sec.getKeys(false))if(!id(key)||!sec.isBoolean(key))throw new IllegalArgumentException(PREFIX+key);
    }
    static YamlConfiguration config(BobMob b,Arenas.Arena a){return b.settings.get(a.alive()?a.boss.model.id:a.model());}
    static boolean selected(YamlConfiguration c,String id){return c!=null&&c.getBoolean(PREFIX+id,false);}
    static String type(YamlConfiguration c,String id){return c==null?"projectile":c.getString(MobSkillSettings.key(id,"type"),"projectile");}
    static boolean castAllowed(ArenaAdvanced ad,Arenas.Arena a,ArenaAdvanced.Cast cast){
        if(!a.isCaster(cast.owner()))return false;var c=cast.owner().spec;String id=cast.ability();return ad.b.skillAssets.containsKey(id)&&selected(c,id)&&type(c,id).equals(cast.type());
    }
    static List<String> enabled(BobMob b,YamlConfiguration c){return b.skillAssets.keySet().stream().filter(id->selected(c,id)).sorted().toList();}
    static String l(BobMob b,String tr,String en){return b.languages.current().equals("tr")?tr:en;}
    static void menu(BobMob b,Player player,Model m,int page){menu(b,player,m,page,0);}
    static void menu(BobMob b,Player player,Model m,int page,int requested){
        if(b.models.get(m.id)!=m){b.home(player,page);return;}
        var c=b.settings.get(m.id);var ids=b.skillAssets.keySet().stream().sorted().toList();int pg=Math.clamp(requested,0,last(ids.size()));
        var ui=b.grid(l(b,"Boss Yetenekleri","Boss Skills"),Material.BLAZE_POWDER,ids.size(),pg,n->menu(b,player,m,page,n));
        ui.button(4,Material.BLAZE_POWDER,l(b,"Boss Yetenekleri","Boss Skills")+" • "+ids.size(),null,l(b,"Yalnızca yüklenen modeller ve texture dosyaları","Loaded models and textures only"),l(b,"Klasör boşsa liste de boştur.","An empty folder means an empty list."),"content/"+SkillAssets.FOLDER);
        var view=ids.stream().skip((long)pg*PAGE).limit(PAGE).toList();
        for(int i=0;i<view.size();i++){
            String id=view.get(i);var asset=b.skillAssets.get(id);boolean on=selected(c,id);int pos=slot(i,view.size());
            ui.button(pos,MobSkillSettings.modeIcon(type(c,id)),id,()->{if(b.skillAssets.containsKey(id))b.saveChanges(player,m,Map.of(PREFIX+id,!on));menu(b,player,m,page,pg);},
                l(b,on?"Aktif":"Kapalı",on?"Enabled":"Disabled"),l(b,"Sol tık: aç / kapat","Left click: toggle"),l(b,"Sağ tık: ayarlar","Right click: settings"));
            var icon=ui.inv.getItem(pos);
            icon.editMeta(meta->{
                var lore=meta.lore();
                if(lore!=null&&!lore.isEmpty()){
                    var colored=new ArrayList<>(lore);
                    colored.set(0,Menu.line(l(b,on?"Aktif":"Kapalı",on?"Enabled":"Disabled"),on?0x55FF55:0xFF5555));
                    meta.lore(colored);
                }
                if(asset!=null&&asset.model()==null)meta.setItemModel(new org.bukkit.NamespacedKey("bobmob",SkillAssets.NS+id));
            });
            ui.inv.setItem(pos,icon);
            ui.rightActions.put(pos,()->MobSkillSettings.menu(b,player,m,page,id,0));ui.highlight(pos,on);
        }
        ui.button(51,Material.NETHER_STAR,l(b,"Yeni yetenek","New skill"),()->b.tools.create(player,m,page));
        ui.button(47,Material.COMPARATOR,l(b,"Efekt performans sınırları","Effect performance limits"),()->b.arenas.advanced.visual.limits(player,()->menu(b,player,m,page,pg)));
        ui.button(49,Material.ARROW,b.tr("back"),()->b.editor(player,m,page));
        b.showModelMenu(player,ui,m);
    }
}
