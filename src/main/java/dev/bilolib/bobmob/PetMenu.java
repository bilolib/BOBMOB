package dev.bilolib.bobmob;

import dev.bilolib.bobmob.BobMob.Actor;
import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import static dev.bilolib.bobmob.BobMob.*;

final class PetMenu {
    final BobMob b;final Hub h;
    PetMenu(BobMob b,Hub h){this.b=b;this.h=h;}
    String t(String k,Object... args){return b.tr(k,args);}
    boolean owns(Player p,Actor a){
        if(!a.dead&&!a.removed&&a.body.isValid()&&p.getUniqueId().equals(a.owner))return true;
        p.closeInventory();h.msg(p,"petGone",false);return false;
    }
    void show(Player p,Menu ui){ui.pet=true;p.openInventory(ui.inv);}
    void list(Player p,int requested){
        Map<UUID,Actor> active=new LinkedHashMap<>();List<UUID> ids=new ArrayList<>();
        for(Actor a:b.actors.values())if(!a.dead&&p.getUniqueId().equals(a.owner)){active.put(a.petId,a);ids.add(a.petId);}
        for(var entry:b.sleeping.entrySet())if(p.getUniqueId().toString().equals(entry.getValue().getString("owner")))ids.add(entry.getKey());
        int pg=Math.min(requested,last(ids.size()));
        var ui=b.grid(t("petTab"),Material.BONE,ids.size(),pg,n->list(p,n));
        var view=ids.stream().skip(pg*PAGE).limit(PAGE).toList();int i=0;
        for(var id:view){
            var a=active.get(id);int pos=slot(i++,view.size());
            if(a!=null)ui.button(pos,BaseMob.resolve(a.spec).egg(),name(a),()->detail(p,a),
                t("levelLine",a.life.level(),a.life.experience%100),t("petLocation",a.last.getWorld().getName(),a.last.getBlockX(),a.last.getBlockZ()));
            else{
                var c=b.sleeping.get(id);
                ui.button(pos,Material.LEAD,c.getString("nickname",c.getString("model")),()->{
                    var cfg=b.sleeping.get(id);
                    if(cfg==null||!p.getUniqueId().toString().equals(cfg.getString("owner"))){list(p,pg);return;}
                    var spec=b.settings.get(cfg.getString("model"));
                    if(spec==null||role(spec).equals("hostile")||spec.getBoolean("boss")){h.msg(p,"petLocked",false);return;}
                    if(!safe(p))return;
                    Location loc=p.getLocation();
                    cfg.set("point.world",p.getWorld().getName());cfg.set("point.x",loc.getX());cfg.set("point.y",loc.getY());cfg.set("point.z",loc.getZ());
                    cfg.set("stay",false);cfg.set("free",false);b.pausedPets.remove(id);b.retryPets.remove(id);
                    b.sleeping.putFirst(id,cfg);b.restorePets();list(p,pg);
                },t("sleepCall"));
            }
        }
        if(ids.isEmpty())ui.button(22,Material.BONE,t("emptyPets"),null,t("petHelp"));
        ui.button(49,Material.BARRIER,t("close"),p::closeInventory);show(p,ui);
    }
    boolean safe(Player p){
        if(p.getGameMode()==GameMode.SPECTATOR||!p.isOnGround()||!p.getLocation().getBlock().isPassable()||!p.getLocation().add(0,1,0).getBlock().isPassable()){
            h.msg(p,"safeGround",false);return false;
        }return true;
    }
    String name(Actor a){return a.nickname==null?a.model.id:a.nickname;}
    void detail(Player p,Actor a){
        if(!owns(p,a))return;var l=a.life;
        var ui=h.panel(name(a),BaseMob.resolve(a.spec).egg(),()->list(p,0));
        ui.button(4,BaseMob.resolve(a.spec).egg(),name(a),null,t("levelLine",l.level(),l.experience%100),
            t("careLine",l.food,l.joy,l.bond),t("petYears",t(l.baby()?"babyLabel":"adultLabel")));
        String[] modes={"stayCmd","followCmd","protectCmd","wanderCmd"};
        Material[] icons={Material.RED_BED,Material.LEAD,Material.SHIELD,Material.FEATHER};
        for(int i=0;i<4;i++){
            int k=i,pos=new int[]{10,12,14,16}[i];
            boolean current=(a.staying?0:l.free?3:l.defend?2:1)==i;
            ui.button(pos,icons[i],t(modes[i]),()->{
                if(!owns(p,a))return;
                boolean stay=a.staying,defend=l.defend,free=l.free;
                a.staying=k==0;l.defend=k==2;l.free=k==3;a.stopPath();
                if(!b.persist(a,false)){a.staying=stay;l.defend=defend;l.free=free;h.msg(p,"storageError",false);}
                detail(p,a);
            },t(modes[i]+"Tip"));ui.highlight(pos,current);
        }
        h.button(ui,20,Material.ENDER_PEARL,"callPet",()->{
            if(!owns(p,a)||!safe(p))return;
            if(a.body.getWorld()!=p.getWorld()){h.msg(p,"sameWorld",false);return;}
            if(a.body.teleport(p.getLocation())){a.staying=l.free=false;b.persist(a,false);p.closeInventory();}
        });
        h.button(ui,22,Material.CHEST,"petBag",()->bag(p,a));
        h.button(ui,24,Material.WRITABLE_BOOK,"transferPet",()->transfer(p,a,0));
        if(a.spec.getBoolean("mount")&&!l.baby())ui.button(40,Material.SADDLE,b.tools.l("Bin","Ride"),()->{
            if(!owns(p,a)||p.isInsideVehicle()||!a.body.isEmpty()||p.getWorld()!=a.body.getWorld()
                ||p.getLocation().distanceSquared(a.body.getLocation())>16||!p.hasLineOfSight(a.body))return;
            p.closeInventory();a.stopPath();a.body.addPassenger(p);
        },b.tools.l("En fazla 4 blok • Eğilerek in","Within 4 blocks • Sneak to dismount"));
        ui.button(30,Material.APPLE,t("feedPet"),()->{
            if(!owns(p,a))return;
            ItemStack item=p.getInventory().getItemInMainHand();
            if(!b.catalog.matches(a.spec.getString("food"),item)||item.getType().isAir()||l.food>=100){h.msg(p,"foodNeed",false,a.spec.getString("food"));return;}
            int food=l.food,joy=l.joy,bond=l.bond,xp=l.experience;
            l.feed();if(b.persist(a,false))consume(p,item);
            else{l.food=food;l.joy=joy;l.bond=bond;l.experience=xp;h.msg(p,"storageError",false);}
            detail(p,a);
        },t("careLine",l.food,l.joy,l.bond),t("foodNeed",a.spec.getString("food")));
        ui.button(32,Material.WHEAT,t("breedPets"),()->{if(owns(p,a)){b.sim.breed(p,a);detail(p,a);}},t("breedNeed",a.spec.getString("food")),t("mateNeed"));
        show(p,ui);
    }
    void bag(Player p,Actor a){
        if(!owns(p,a))return;
        var ui=h.panel(t("petBag"),Material.CHEST,()->detail(p,a));
        ui.button(4,Material.CHEST,t("petBag"),null,t("bagIn"),t("bagOut"));
        for(int i=0;i<9;i++){
            int k=i,pos=11+i%3*2+i/3*9;
            ui.button(pos,Material.LIGHT_GRAY_STAINED_GLASS_PANE,t("bagIn"),()->{
                if(!owns(p,a))return;
                var inv=p.getInventory();ItemStack hand=inv.getItemInMainHand(),stored=a.life.bag[k];
                if(stored==null&&hand.getType().isAir())return;
                if(stored!=null&&!hand.getType().isAir()){h.msg(p,"bagOut",false);return;}
                a.life.bag[k]=stored==null?hand.clone():null;
                if(b.persist(a,false))inv.setItemInMainHand(stored);
                else{a.life.bag[k]=stored;h.msg(p,"storageError",false);}
                bag(p,a);
            });
            if(a.life.bag[k]!=null)ui.inv.setItem(pos,a.life.bag[k].clone());
        }
        show(p,ui);
    }
    void transfer(Player p,Actor a,int pg){
        if(!owns(p,a))return;
        var all=p.getWorld().getNearbyPlayers(p.getLocation(),12,q->!q.equals(p)&&p.canSee(q)&&q.hasPermission("bobmob.pet")).stream().toList();
        int page=Math.min(pg,last(all.size()));var ui=b.grid(t("transferPet"),Material.LEAD,all.size(),page,n->transfer(p,a,n));
        var view=all.stream().skip(page*PAGE).limit(PAGE).toList();int i=0;
        for(var q:view)ui.button(slot(i++,view.size()),Material.PLAYER_HEAD,q.getName(),()->{
            if(!owns(p,a))return;
            h.confirm(p,t("transferAsk",q.getName()),()->{
                if(!owns(p,a)||!q.isOnline()||q.getWorld()!=p.getWorld()||q.getLocation().distanceSquared(p.getLocation())>144){p.closeInventory();return;}
                a.owner=q.getUniqueId();a.stopPath();
                if(!b.persist(a,false)){a.owner=p.getUniqueId();h.msg(p,"storageError",false);}
                else{h.msg(p,"petSent",true,name(a),q.getName());h.msg(q,"petReceived",true,name(a));}
                list(p,0);
            },()->detail(p,a),true);
        },t("transferWarn"));
        if(view.isEmpty())ui.button(22,Material.PAPER,t("noRecipient"),null);
        ui.button(49,Material.ARROW,t("back"),()->detail(p,a));show(p,ui);
    }
}
