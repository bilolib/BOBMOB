package dev.bilolib.bobmob;

import org.bukkit.*;
import org.bukkit.entity.Player;
import java.util.*;
import static dev.bilolib.bobmob.BobMob.*;

final class EncounterTools {
    final BobMob b;
    EncounterTools(BobMob b){this.b=b;}
    String l(String tr,String en){return MobAbilities.l(b,tr,en);}
    void cycle(Player p,Model m,Menu ui,int slot,Material icon,String title,String key,List<?> choices,Object def,Runnable back){
        Object val=b.settings.get(m.id).get(key,def);
        int index=choices.indexOf(val);
        ui.button(slot,icon,title+" • "+(val.equals("")?"—":val),()->{
            b.saveChanges(p,m,Map.of(key,choices.get((index+1)%choices.size())));back.run();
        },l("Sol tık • sonraki","Left • next"),l("Sağ tık • önceki","Right • previous"));
        ui.rightActions.put(slot,()->{b.saveChanges(p,m,Map.of(key,choices.get(Math.floorMod(index-1,choices.size()))));back.run();});
    }
    static final List<String> powers=List.of("blink","chain","pull","spin","poison","shield","drain","clone","veil");
    void create(Player p,Model m,int page){
        var ui=b.hub.panel(l("Yeni yetenek","New skill"),Material.NETHER_STAR,()->MobAbilities.menu(b,p,m,page));
        var modes=MobSkillSettings.MODES;
        for(int i=0;i<modes.size();i++){
            String mode=modes.get(i);
            ui.button(slot(i,modes.size()),MobSkillSettings.modeIcon(mode),MobSkillSettings.modeName(b,mode),()->{
                String id="skill_"+mode+"_"+UUID.randomUUID().toString().substring(0,6);
                var path=b.storage("mob-skill").resolve(id+".png");
                if(b.skillAssets.size()>=64){p.sendMessage(l("64 yetenek sınırı","64 skill limit"));return;}
                try{
                    java.nio.file.Files.write(path,texture(mode),java.nio.file.StandardOpenOption.CREATE_NEW);
                    var changes=new HashMap<String,Object>();
                    String root="bossSkillSettings."+id+".";
                    changes.put("bossSkillEnabled."+id,true);changes.put(root+"type",mode);
                    changes.put(root+"animation","attack");changes.put(root+"windup",10);
                    changes.put(root+"range",mode.equals("slam")?4:mode.equals("leap")?12:8);
                    changes.put(root+"groundSize",mode.equals("shockwave")?1600:800);
                    changes.put(root+"hitDiameter",Set.of("slam","leap").contains(mode)?8:3);
                    if(!b.saveChanges(p,m,changes)){java.nio.file.Files.deleteIfExists(path);return;}
                    b.force.set(true);p.closeInventory();
                    p.sendMessage(Menu.line("✓ "+id+" • "+l("Kaydedildi. Paket yüklenince sağ tıkla düzenle.","Saved. Right-click to edit once loaded."),MINT));
                }catch(Exception ex){b.getLogger().warning(ex.toString());b.hub.msg(p,"failed",false);}
            },l("Yeni görsel oluşturur ve etkinleştirir","Create an effect and enable it"),b.tr("resetNotice"));
        }
        b.showModelMenu(p,ui,m);
    }
    static byte[] texture(String mode)throws java.io.IOException{
        var image=new java.awt.image.BufferedImage(64,64,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        boolean ground=Set.of("slam","leap","shockwave").contains(mode);
        for(int x=0;x<64;x++)for(int y=0;y<64;y++){
            double dx=x-31.5,dy=y-31.5,r=Math.hypot(dx,dy),a=Math.atan2(dy,dx);
            if(r>32)continue;
            boolean edge=ground?Math.abs(r-30)<1||Math.abs(r-23-3*Math.cos(12*a))<1:r<8||Math.abs(dx*dy)<28;
            boolean glow=ground?r>16&&Math.abs(Math.sin(8*a))<.12:r<15+3*Math.cos(8*a)||Math.abs(r-23)<1;
            if(edge||glow)image.setRGB(x,y,edge?0xffedffff:0xff2fcbef);
        }
        var stream=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"png",stream);return stream.toByteArray();
    }
    void effects(Player p,Model m,int pg,String id){
        var ui=b.hub.panel(id,Material.BLAZE_POWDER,()->MobSkillSettings.menu(b,p,m,pg,id,0));
        Runnable back=()->effects(p,m,pg,id);
        String[] labels=l("Işınlan,Şimşek zinciri,Kendine çek,Dönen darbe,Zehir,Kalkan,Can çal,Klon,Gizlen","Blink,Chain lightning,Pull,Spin,Poison,Shield,Life steal,Clone,Vanish").split(",");
        Material[] icons={Material.ENDER_PEARL,Material.LIGHTNING_ROD,Material.FISHING_ROD,Material.IRON_SWORD,Material.SPIDER_EYE,Material.SHIELD,Material.REDSTONE,Material.ARMOR_STAND,Material.PHANTOM_MEMBRANE};
        for(int i=0;i<powers.size();i++){
            String key="powers."+id+"."+powers.get(i);
            boolean active=b.settings.get(m.id).getBoolean(key);
            int slot=11+i/3*9+i%3*2;
            ui.button(slot,icons[i],labels[i]+" • "+b.tr(active?"on":"off"),()->{
                b.saveChanges(p,m,Map.of(key,!active));back.run();
            },i==1||i==2||i==4||i==6?l("İsabet anında","On hit"):l("Kullanım anında","On cast"));
            ui.highlight(slot,active);
        }
        var next=new ArrayList<>(List.of(""));
        for(String skill:MobAbilities.enabled(b,b.settings.get(m.id)))if(!skill.equals(id))next.add(skill);
        cycle(p,m,ui,40,Material.REPEATER,l("Sonraki yetenek","Follow-up"),"combos."+id,next,"",back);
        b.showModelMenu(p,ui,m);
    }
    List<String> modelChoices(){
        var choices=new ArrayList<>(List.of(""));
        choices.addAll(b.models.keySet());
        return choices;
    }
    void forms(Player p,Model m,int pg,int phase){
        var ui=b.hub.panel(m.id+" • "+phase,Material.DRAGON_HEAD,()->b.editor(p,m,pg));
        String key="forms."+phase+".";
        Runnable back=()->forms(p,m,pg,phase);
        var models=modelChoices();
        var visual=b.models.getOrDefault(b.settings.get(m.id).getString(key+"model",""),m);
        var clips=new ArrayList<>(List.of(""));clips.addAll(new TreeSet<>(visual.clips.keySet()));
        cycle(p,m,ui,20,Material.PLAYER_HEAD,l("Görünüm","Model"),key+"model",models,"",back);
        cycle(p,m,ui,24,Material.ARMOR_STAND,l("Geçiş","Transition"),key+"clip",clips,"",back);
        cycle(p,m,ui,22,Material.FEATHER,l("Kaçınma %","Dodge %"),"dodgeChance",List.of(0,5,10,15,20,30,40,50),15,back);
        ui.button(30,Material.ARROW,"◀ "+(phase==1?8:phase-1),()->forms(p,m,pg,phase==1?8:phase-1));
        ui.button(32,Material.ARROW,(phase==8?1:phase+1)+" ▶",()->forms(p,m,pg,phase==8?1:phase+1));
        b.showModelMenu(p,ui,m);
    }
    void preview(Player p,Model m,int pg){
        var ui=b.hub.panel(m.id,Material.CHEST,()->b.hub.studio.loot(p,m,pg));
        var c=b.settings.get(m.id);
        for(int i=0;i<7;i++){
            String root="prizes.s"+i+".";var item=b.catalog.prize(c,root);
            if(item!=null)b.catalog.icon(ui,10+i,item,c.getString(root+"source",""),
                b.tr("dropView",c.getInt(root+"min",1),c.getInt(root+"max",1),c.getInt(root+"chance",100)),false);
        }
        ui.button(22,Material.EXPERIENCE_BOTTLE,"XP • "+c.getInt("xp"),null,c.getString("drop")+" ×"+c.getInt("amount"),b.tr("money")+" • "+c.getInt("money"));
        b.showModelMenu(p,ui,m);
    }
    void wild(Player p,Model m,int pg){
        var ui=b.hub.panel(m.id,Material.SADDLE,()->b.editor(p,m,pg));
        Runnable back=()->wild(p,m,pg);
        cycle(p,m,ui,20,Material.SADDLE,l("Binilebilir","Rideable"),"mount",List.of(false,true),false,back);
        cycle(p,m,ui,24,Material.SUGAR,l("Binek hızı %","Mount speed %"),"mountSpeed",List.of(50,75,100,125,150),100,back);
        var models=modelChoices();
        String biome=biome(p.getLocation());
        cycle(p,m,ui,22,Material.OAK_SAPLING,biome,"biomeSkins."+biome,models,"",back);
        ui.button(40,Material.MAP,l("Bulunduğun biyom","Current biome"),null,l("Yalnızca yeni doğanlara uygulanır","Only applies to new spawns"));
        b.showModelMenu(p,ui,m);
    }
    static String biome(Location pos){return pos.getBlock().getBiome().getKey().toString().replace('.','_');}
    void phase(BobMob.Actor actor,int phase){
        String key="forms."+phase+".";
        if(!actor.spec.contains("forms"))return;
        var next=b.models.getOrDefault(actor.spec.getString(key+"model",""),b.models.getOrDefault(actor.life.initialSkin,actor.model));
        actor.life.skin=next.id;
        if(actor.visual!=next)actor.switchVisual(next);
        String clip=actor.spec.getString(key+"clip","");
        if(!clip.isBlank()&&next.clips.containsKey(clip))actor.play(clip);
    }
}
