package dev.bilolib.bobmob;
import static dev.bilolib.bobmob.BobMob.*;
import dev.bilolib.bobmob.BobMob.Actor;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.YamlConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import java.util.concurrent.ThreadLocalRandom;
final class WorldEvents {
    final BobMob b;
    WorldEvents(BobMob b){this.b=b;}
    String l(String tr,String en){return b.tools.l(tr,en);}
    static final List<String> kinds=List.of("boss","blood","invasion","hunt","season","meteor");
    String label(String k){
        int i=Math.max(0,kinds.indexOf(k));
        return l("Dünya bossu,Kanlı ay,İstila,Nadir av,Mevsimlik av,Meteor yağmuru","World boss,Blood moon,Invasion,Rare hunt,Seasonal hunt,Meteor shower").split(",")[i];
    }
    static class Run {
        String kind;long end;int seconds;boolean started;Location strike;
        final Set<UUID> night=new HashSet<>();
    }
    final Map<Arenas.Arena,Run> active=new HashMap<>();
    final Map<String,Long> announced=new HashMap<>();
    boolean has(Arenas.Arena a,String type){return a!=null&&active.containsKey(a)&&active.get(a).kind.equals(type);}
    boolean blocked(Arenas.Arena a){var r=active.get(a);return r==null?a.on("event.enabled",false):r.started;}
    void menu(Player p,int pg){
        var list=new ArrayList<>(b.arenas.all.values());
        var ui=b.grid(l("Dünya etkinlikleri","World events"),Material.BEACON,list.size(),pg,n->menu(p,n));
        int i=0;var view=list.stream().skip(pg*PAGE).limit(PAGE).toList();
        for(var a:view){
            int slot=slot(i++,view.size());
            ui.button(slot,Material.MAP,a.name(),()->edit(p,a),label(a.c.getString("event.kind","boss")),
                active.containsKey(a)?l("Etkin","Live"):b.tr(a.on("event.enabled",false)?"on":"off"));
            ui.highlight(slot,active.containsKey(a));
        }
        ui.button(49,Material.ARROW,b.tr("back"),()->b.hub.arenaEvents(p));p.openInventory(ui.inv);
    }
    void cycle(Player p,Arenas.Arena a,Menu ui,int slot,Material icon,String title,String key,List<?> opts){
        Object v=a.c.get("event."+key,opts.getFirst());
        ui.button(slot,icon,title+" • "+(key.equals("kind")?label(v.toString()):v),()->{
            if(!active.containsKey(a))b.arenas.change(p,a,Map.of("event."+key,opts.get((opts.indexOf(v)+1)%opts.size())),false);
            edit(p,a);
        });
    }
    void edit(Player p,Arenas.Arena a){
        if(!b.arenas.current(a))return;
        var ui=b.hub.panel(a.name(),Material.BEACON,()->menu(p,0));
        cycle(p,a,ui,11,Material.NETHER_STAR,l("Tür","Type"),"kind",kinds);
        cycle(p,a,ui,13,Material.CLOCK,l("Aralık • dk","Interval • min"),"interval",List.of(60,120,360,720,1440,5,15,30));
        cycle(p,a,ui,15,Material.REPEATER,l("Süre • dk","Duration • min"),"duration",List.of(10,15,30,45,60,3,5));
        cycle(p,a,ui,20,Material.BELL,l("Duyuru • sn","Notice • sec"),"notice",List.of(60,120,300,10,30));
        cycle(p,a,ui,24,Material.CHERRY_SAPLING,l("Mevsimlik ay • 0 tümü","Season month • 0 all"),"month",List.of(0,1,2,3,4,5,6,7,8,9,10,11,12));
        boolean enabled=a.on("event.enabled",false);
        ui.button(22,Material.DAYLIGHT_DETECTOR,l("Takvim","Schedule")+" • "+b.tr(enabled?"on":"off"),()->{
            if(!active.containsKey(a)&&!a.alive())b.arenas.change(p,a,Map.of("event.enabled",!enabled,"event.next",System.currentTimeMillis()+60000L*a.n("event.interval",60,5,1440)),false);
            edit(p,a);
        },l("Açılınca normal arena doğumu durur","Replaces ordinary arena spawning"),l("Kalan dk","Minutes left")+" • "+Math.max(0,(a.c.getLong("event.next")-System.currentTimeMillis())/60000));
        ui.highlight(22,enabled);
        ui.button(30,Material.EMERALD,l("Şimdi başlat","Start now"),()->{if(!begin(a))p.sendMessage(Menu.line(l("Hazır, açık ve boşta bir arena gerekli.","Requires a ready, open, idle arena."),CORAL));edit(p,a);});
        ui.button(32,Material.BARRIER,l("Durdur","Stop"),()->{if(active.containsKey(a))finish(a,true);edit(p,a);});
        p.openInventory(ui.inv);
    }
    void announce(Arenas.Arena a,String kind,String text){
        for(var p:Bukkit.getOnlinePlayers()){
            var msg=Menu.line("✦ "+label(kind)+" • "+a.name()+"  ",GOLD).append(Menu.line(text,AQUA));
            if(active.containsKey(a)&&p.hasPermission("bobmob.arena.play")&&b.arenas.advanced.point(a,"entryPoint")!=null)
                msg=msg.append(Menu.line(l("  [KATIL]","  [JOIN]"),MINT).clickEvent(ClickEvent.runCommand("/bobmob enter "+a.id)));
            p.sendMessage(msg);
        }
    }
    boolean begin(Arenas.Arena a){
        if(!b.arenas.current(a)||!a.enabled()||!a.ready()||!b.arenas.advanced.open(a)||a.alive()||a.readyAt()>System.currentTimeMillis()||active.containsKey(a))return false;
        var r=new Run();r.kind=a.c.getString("event.kind","boss");
        if(r.kind.equals("invasion")&&b.arenas.advanced.addModels(a).stream().noneMatch(b.arenas.advanced::validAdd))return false;
        r.end=System.currentTimeMillis()+60000L*a.n("event.duration",10,1,60);
        active.put(a,r);announce(a,r.kind,l("Başladı","Started"));return true;
    }
    void finish(Arenas.Arena a,boolean clear){
        var r=active.remove(a);if(r==null)return;
        for(var id:r.night){var p=Bukkit.getPlayer(id);if(p!=null)p.resetPlayerTime();}
        if(clear&&r.started&&a.alive())b.arenas.clear(a);
        announce(a,r.kind,l("Sona erdi","Ended"));
    }
    void close(){for(var a:List.copyOf(active.keySet()))finish(a,true);announced.clear();}
    void pulse(){
        long now=System.currentTimeMillis();
        for(var a:List.copyOf(active.keySet())){
            Run r=active.get(a);
            if(!b.arenas.current(a)||!a.enabled()||!a.ready()||!b.arenas.advanced.open(a)||now>=r.end||r.started&&!a.alive()){finish(a,true);continue;}
            if(!a.alive())continue;
            r.started=true;var players=a.players();int t=r.seconds++;
            if(r.kind.equals("hunt")&&!a.boss.body.isGlowing())a.boss.body.setGlowing(true);
            if(r.kind.equals("blood")){
                r.night.removeIf(id->{var p=Bukkit.getPlayer(id);if(p!=null&&players.contains(p))return false;if(p!=null)p.resetPlayerTime();return true;});
                for(var p:players){p.setPlayerTime(18000,false);r.night.add(p.getUniqueId());}
            }
            if(players.isEmpty()){r.strike=null;continue;}
            if(r.kind.equals("invasion")&&t%25==0)b.arenas.summon(a.boss,3);
            if(r.kind.equals("season")&&t%3==0)a.boss.body.getWorld().spawnParticle(Particle.SNOWFLAKE,a.boss.body.getLocation().add(0,3,0),32,2,1,2,.01);
            if(r.kind.equals("meteor")){
                if(r.strike!=null){
                    var loc=r.strike;r.strike=null;
                    loc.getWorld().spawnParticle(Particle.EXPLOSION,loc,2);
                    for(var p:players)if(p.getLocation().distanceSquared(loc)<=9&&a.participant(p)){boolean old=a.boss.attacking;a.boss.attacking=true;try{p.damage(6,a.boss.body);}finally{a.boss.attacking=old;}}
                }
                if(t%6==0){
                    r.strike=players.get(ThreadLocalRandom.current().nextInt(players.size())).getLocation();
                    Combat.ring(r.strike,3);
                }
            }
        }
        for(var a:b.arenas.all.values())if(a.on("event.enabled",false)){
            long due=a.c.getLong("event.next",0);String kind=a.c.getString("event.kind","boss");
            int month=a.n("event.month",0,0,12);
            if(kind.equals("season")&&month!=0&&java.time.LocalDate.now().getMonthValue()!=month)continue;
            if(now>=due){
                begin(a);a.c.set("event.next",now+60000L*a.n("event.interval",60,5,1440));b.arenas.save();
            }else if(due-now<=1000L*a.n("event.notice",60,0,300)&&!Objects.equals(announced.get(a.id),due)){
                announced.put(a.id,due);announce(a,kind,((due-now+999)/1000)+" s");
            }
        }
    }
}
