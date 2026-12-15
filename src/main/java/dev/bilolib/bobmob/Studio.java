package dev.bilolib.bobmob;

import dev.bilolib.bobmob.BobMob.Actor;
import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.configuration.file.YamlConfiguration;
import static dev.bilolib.bobmob.BobMob.*;

final class Studio {
    final BobMob b;final Hub h;
    Studio(BobMob b,Hub h){this.b=b;this.h=h;}
    String t(String k,Object...args){return b.tr(k,args);}
    static final String[] titles={"mind","population","design","encounter","prizes","safety","clipMap","audioMap","relations"};
    static final Material[] icons={Material.BRAIN_CORAL,Material.OAK_SAPLING,Material.ARMOR_STAND,Material.DRAGON_HEAD,Material.CHEST,Material.SHIELD,Material.CLOCK,Material.JUKEBOX,Material.LEAD};
    static final String[] events={"idle","walk","run","attack","hurt","death","interact","spawn","sleep"};
    static final String[] soundEvents={"step","attack","hurt","death","interact","spawn"};
    static final String[] sounds={"","mute","minecraft:entity.cat.purr","minecraft:entity.wolf.ambient","minecraft:entity.fox.ambient","minecraft:block.amethyst_block.chime","minecraft:entity.ender_dragon.growl","minecraft:entity.zombie.hurt"};
    static final String[] music={"","minecraft:music_disc.cat","minecraft:music_disc.pigstep","minecraft:music_disc.otherside","minecraft:music_disc.relic"};
    static final int[] positions={11,13,15,20,22,24,29,31,33,40};
    void open(Player p,Model m,int pg){
        if(b.models.get(m.id)!=m){h.open(p);return;}
        var ui=h.panel(b.tools.l("Ek mob ayarları","More mob settings")+" • "+m.id,Material.CRAFTING_TABLE,()->b.editor(p,m,pg));
        for(int i=0;i<9;i++){
            if(i==4)continue;
            int j=i;h.button(ui,positions[i],icons[i],titles[i],()->page(p,m,pg,j));
        }
        ui.button(39,Material.COMPASS,b.extra.l("Gelişmiş davranış","Advanced behavior"),()->b.extra.menu(p,m,pg,0));
        if(b.settings.get(m.id).getBoolean("boss"))ui.button(43,Material.ELYTRA,b.extra.l("Uçan boss ayarları","Flying boss settings"),()->new FlightMenu(b).open(p,m,pg,0));
        if(b.settings.get(m.id).getBoolean("boss"))ui.button(37,Material.SAND,b.extra.l("Yer altı boss ayarları","Burrowing boss settings"),()->new BurrowMenu(b).open(p,m,pg,0));
        ui.button(41,Material.NAME_TAG,b.extra.l("Gelişmiş animasyon","Advanced animation"),()->b.extra.menu(p,m,pg,1));
        b.showModelMenu(p,ui,m);
    }
    class Screen {
        Player p;Model m;int pg,g;Menu ui;YamlConfiguration c;
        Screen(Player p,Model m,int pg,int g){
            this.p=p;this.m=m;this.pg=pg;this.g=g;c=b.settings.get(m.id);
            ui=h.panel(t(titles[g]),icons[g],()->{if(g==4)b.advanced(p,m,pg,TABS.get(6));else open(p,m,pg);});
            ui.button(4,icons[g],m.id,null,t(titles[g]+"Tip"),t("resetNotice"));
        }
        void set(String k,Object v){b.saveChanges(p,m,Map.of(k,v));page(p,m,pg,g);}
        void toggle(int i,Material icon,String key,boolean def){
            boolean value=c.getBoolean(key,def);
            ui.button(positions[i],icon,t(key)+" • "+t(value?"on":"off"),()->set(key,!value),t(key+"Tip"));ui.highlight(positions[i],value);
        }
        void number(int i,Material icon,String key,int... values){
            int value=c.getInt(key,values[0]);int next=values[0];
            for(int j=0;j<values.length-1;j++)if(values[j]==value)next=values[j+1];
            if(key.equals("rareChance")&&next+c.getInt("epicChance")>100||key.equals("epicChance")&&next+c.getInt("rareChance")>100)next=0;
            int target=next;
            ui.button(positions[i],icon,t(key)+" • "+value,()->set(key,target),t(key+"Tip"),t("optNext",target));
        }
        void choice(int i,Material icon,String key,String label,List<String> list,String def){
            String val=c.getString(key,def);
            String next=list.get((list.indexOf(val)+1)%list.size());
            ui.button(positions[i],icon,t(label),()->set(key,next),t("selectedNow",nice(val)),t("optNext",nice(next)));
        }
        String nice(String s){return s.isBlank()?t("autoSound"):s.startsWith("minecraft:")?s.substring(10):t(s);}
    }
    void page(Player p,Model m,int pg,int g){
        if(b.models.get(m.id)!=m){h.open(p);return;}
        if(g==4){loot(p,m,pg);return;}
        var s=new Screen(p,m,pg,g);var ui=s.ui;
        switch(g){
            case 0->{
                s.toggle(0,Material.ENDER_EYE,"look",false);s.toggle(1,Material.RABBIT_FOOT,"flee",false);s.toggle(2,Material.IRON_SWORD,"retaliate",false);
                s.number(3,Material.REDSTONE,"fleeBelow",0,10,20,25,40,50);s.toggle(4,Material.WHITE_BED,"sleepNight",false);s.toggle(5,Material.WHEAT,"flock",false);
                s.number(6,Material.LEAD,"leash",0,8,16,24,32,48,64);s.choice(7,Material.FEATHER,"travel","travel",List.of("land","water","fly"),"land");
            }
            case 1->{
                s.toggle(0,Material.CHEST,"persistent",true);s.number(1,Material.WHEAT,"herd",1,2,3,4,5,6,7,8);s.number(2,Material.MAP,"chunkLimit",0,1,2,4,8,12,16);
                s.number(3,Material.GRASS_BLOCK,"worldLimit",0,1,2,4,8,16,32,64);s.number(4,Material.PLAYER_HEAD,"playerLimit",0,1,2,4,8,12,16);
                ui.button(24,Material.MOSS_BLOCK,t("floors"),()->{
                    var held=p.getInventory().getItemInMainHand().getType();var set=new TreeSet<>(s.c.getStringList("floors"));
                    String key=Catalog.key(p.getInventory().getItemInMainHand());
                    if(key.startsWith(Catalog.BLOCK)&&b.catalog.floors()){if(!set.add(key))set.remove(key);}
                    else if(Catalog.custom(key)){h.msg(p,"biMissing",false);return;}
                    else if(held.isAir())set.clear();else if(held.isBlock()){if(!set.add(held.name()))set.remove(held.name());}else return;
                    s.set("floors",List.copyOf(set));
                },t("floorsTip"),String.join(", ",s.c.getStringList("floors")));
                s.number(6,Material.LAPIS_LAZULI,"rareChance",0,1,5,10,15,20,30,50,100);
                s.number(8,Material.GOLD_INGOT,"epicChance",0,1,2,5,10,15,25,50,100);
            }
            case 2->{
                s.number(0,Material.SCAFFOLDING,"boxWidth",0,3,5,7,10,12,15,20,30,40,50,60,80,100,120,160);
                s.number(1,Material.LADDER,"boxHeight",14,3,5,7,10,12,15,20,30,40,50,60,80,100,120,160);
                s.number(2,Material.PISTON,"boxY",0,2,5,10,15,-10,-5,-2);
                s.number(3,Material.CLOCK,"animRate",100,125,150,175,200,250,300,25,50,75);
                h.button(ui,22,Material.SPYGLASS,"previewModel",()->preview(p,m));
                s.number(5,Material.SLIME_BALL,"blend",2,3,4,5,6,8,10,0,1);
                s.toggle(7,Material.GLASS,"lod",true);
            }
            case 3->{
                s.toggle(0,Material.NETHER_STAR,"boss",false);s.toggle(2,Material.BLAZE_POWDER,"phases",true);
                s.number(3,Material.COMPASS,"arena",0,8,16,24,32,48,64);s.choice(5,Material.JUKEBOX,"music","bossMusic",List.of(music),"");
                s.toggle(7,Material.EXPERIENCE_BOTTLE,"contributors",false);
            }
            case 5->{
                h.button(ui,20,Material.CLOCK,"rollback",()->h.confirm(p,t("rollback"),()->h.restore(p,m,false),()->open(p,m,pg),false));
                h.button(ui,24,Material.REDSTONE_BLOCK,"resetAll",()->h.confirm(p,t("resetAll"),()->h.restore(p,m,true),()->open(p,m,pg),false));
            }
            case 6,7->{
                String[] keys=g==6?events:soundEvents;
                for(int i=0;i<keys.length;i++){
                    var key=keys[i];var choices=new LinkedHashSet<String>();
                    if(g==6){choices.add(key);choices.addAll(m.clips.keySet());}else choices.addAll(List.of(sounds));
                    s.choice(i<3?i:g==7?i+3:i,g==6?Material.AMETHYST_SHARD:Material.NOTE_BLOCK,(g==6?"clips.":"sounds.")+key,"action_"+key,List.copyOf(choices),g==6?key:"");
                }
            }
            case 8->{relations(p,m,pg,0);return;}
        }
        if(g==1)b.catalog.pickButton(ui,40,t("biFloors"),true,()->b.catalog.pick(p,m,"floors",true,0,()->page(p,m,pg,1)));
        if(g==2)s.toggle(9,Material.ENDER_EYE,"occlusion",false);
        b.showModelMenu(p,ui,m);
    }
    void relations(Player p,Model m,int pg,int page){
        var list=b.mainModels.stream().filter(x->x!=m).toList();
        var ui=b.grid(t("relations"),Material.LEAD,list.size(),page,n->relations(p,m,pg,n));
        var c=b.settings.get(m.id);var view=list.stream().skip(page*PAGE).limit(PAGE).toList();int i=0;
        for(var other:view){
            var friends=new TreeSet<>(c.getStringList("friends"));var enemies=new TreeSet<>(c.getStringList("enemies"));
            String id=other.id;boolean good=friends.contains(id),bad=enemies.contains(id);
            ui.button(slot(i++,view.size()),good?Material.LIME_DYE:bad?Material.RED_DYE:Material.GRAY_DYE,id,()->{
                if(good){friends.remove(id);enemies.add(id);}else if(bad)enemies.remove(id);else friends.add(id);
                b.saveChanges(p,m,Map.of("friends",List.copyOf(friends),"enemies",List.copyOf(enemies)));relations(p,m,pg,page);
            },t(good?"friendly":bad?"enemyRole":"neutralRole"),t("cycle"));
        }
        if(list.isEmpty())ui.button(22,Material.PAPER,t("needOther"),null);
        ui.button(49,Material.ARROW,t("back"),()->open(p,m,pg));b.showModelMenu(p,ui,m);
    }
    void preview(Player p,Model m){preview(p,m,"");}
    void preview(Player p,Model m,String clip){
        p.closeInventory();var at=p.getLocation();var direction=at.getDirection().setY(0);
        if(direction.lengthSquared()>.01)at.add(direction.normalize().multiply(3));at.setYaw(at.getYaw()+180);
        if(!at.getBlock().isPassable())at=p.getLocation();
        try{
            b.bench.close(p.getUniqueId());var a=b.new Actor(m,at);a.life.preview=true;a.manualHostile=false;b.bench.previews.put(p.getUniqueId(),a);a.previewClip=clip;a.life.expires=b.tick+300;
            a.body.setAI(false);a.body.setInvulnerable(true);a.body.setGravity(false);a.body.setCollidable(false);
            if(a.bar!=null){a.bar.removeAll();a.bar=null;}
            b.actors.put(a.body.getUniqueId(),a);h.msg(p,"previewModelTip",true);
        }catch(Exception e){h.msg(p,"failed",false);}
    }
    void loot(Player p,Model m,int pg){
        if(b.models.get(m.id)!=m){h.open(p);return;}
        var s=new Screen(p,m,pg,4);var ui=s.ui;
        for(int i=0;i<7;i++){
            int k=i;String root="prizes.s"+k+".";var item=b.catalog.prize(s.c,root);
            String source=s.c.getString(root+"source");
            if(item==null&&source==null)ui.button(10+i,Material.LIGHT_GRAY_STAINED_GLASS_PANE,t("addDrop"),()->{
                var hand=p.getInventory().getItemInMainHand();
                if(hand.getType().isAir()){
                    if(b.catalog.enabled())b.catalog.pick(p,m,root+"source",false,0,()->loot(p,m,pg));
                    else h.msg(p,"needItem",false);
                    return;
                }
                String key=Catalog.key(hand);
                if(Catalog.custom(key)){
                    if(b.catalog.resolve(key)==null){h.msg(p,"biMissing",false);return;}
                    s.set(root+"source",key);
                }else s.set(root+"item",hand.asOne());
            },t("addDropTip"),t("biEmptyHand"));
            else{
                String stats=t("dropView",s.c.getInt(root+"min",1),s.c.getInt(root+"max",1),s.c.getInt(root+"chance",100));
                ui.button(10+i,Material.BARRIER,t("biMissing"),()->prize(p,m,pg,k),String.valueOf(source),t("edit"));
                if(item!=null)b.catalog.icon(ui,10+i,item,source==null?t("itemNum",i+1):source,stats,false);
            }
        }
        s.toggle(3,Material.ENDER_CHEST,"personal",false);s.number(4,Material.GOLD_INGOT,"money",0,5,10,25,50,100,250,500,1000);
        s.number(5,Material.DIAMOND,"bobAmount",1,2,3,4,5,10,16,32,64);
        b.tools.cycle(p,m,ui,38,Material.BELL,b.tools.l("Nadir duyuru ≤ %5","Rare notice ≤ 5%"),"announceRare",List.of(false,true),false,()->loot(p,m,pg));
        ui.button(42,Material.SPYGLASS,b.tools.l("Ödül önizleme","Loot preview"),()->b.tools.preview(p,m,pg));
        ui.button(29,Material.COMMAND_BLOCK,t("specialDrop"),null,t("specialDropTip"),t("commandCount",s.c.getStringList("rewardCommands").size()));
        b.catalog.pickButton(ui,33,t("biBonus")+" • "+s.c.getString("bobItem","—"),false,
            ()->b.catalog.pick(p,m,"bobItem",false,0,()->loot(p,m,pg)));
        b.catalog.pickButton(ui,40,t("biPool"),false,()->{
            for(int index=0;index<7;index++)if(!s.c.contains("prizes.s"+index)){
                b.catalog.pick(p,m,"prizes.s"+index+".source",false,0,()->loot(p,m,pg));return;
            }
            h.msg(p,"biFull",false);
        });
        b.showModelMenu(p,ui,m);
    }
    void prize(Player p,Model m,int pg,int id){
        var c=b.settings.get(m.id);String root="prizes.s"+id+".";
        var ui=h.panel(t("itemNum",id+1),Material.CHEST,()->loot(p,m,pg));
        var stack=b.catalog.prize(c,root);
        if(stack!=null)ui.inv.setItem(4,stack.clone());
        else ui.button(4,Material.BARRIER,t("biMissing"),null,c.getString(root+"source",""));
        b.catalog.pickButton(ui,38,t("biReplace"),false,()->b.catalog.pick(p,m,root+"source",false,0,()->prize(p,m,pg,id)));
        for(int i=0;i<3;i++){
            String key=List.of("min","max","chance").get(i);int v=c.getInt(root+key,i==2?100:1);
            int lo=i==2?0:1,hi=i==2?100:64;
            ui.button(21+i,Material.PAPER,t("prize_"+key)+" • "+v,null);
            for(int sign:new int[]{-1,1}){
                int next=v+sign;
                if(next<lo||next>hi)continue;
                ui.button(21+i-sign*9,sign>0?Material.LIME_DYE:Material.RED_DYE,t("prize_"+key)+" "+(sign>0?"+1":"−1"),()->{
                    Map<String,Object> changes=new HashMap<>();changes.put(root+key,next);
                    if(key.equals("min")&&next>c.getInt(root+"max",1))changes.put(root+"max",next);
                    if(key.equals("max")&&next<c.getInt(root+"min",1))changes.put(root+"min",next);
                    b.saveChanges(p,m,changes);prize(p,m,pg,id);
                },t("optNext",next));
            }
        }
        ui.button(42,Material.BARRIER,t("deleteDrop"),()->h.confirm(p,t("deleteDrop"),()->{
            b.saveChanges(p,m,Collections.singletonMap("prizes.s"+id,null));loot(p,m,pg);
        },()->loot(p,m,pg),false));
        b.showModelMenu(p,ui,m);
    }
}
