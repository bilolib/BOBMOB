package dev.bilolib.bobmob;

import java.nio.file.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import static dev.bilolib.bobmob.BobMob.*;

/** Arena encounters are transient; only configuration, kill cooldown and records are persisted. */
final class Arenas implements Listener {
    final BobMob b; final ArenaAdvanced advanced;
    final NamespacedKey wand;
    final Map<String,Arena> all=new TreeMap<>();
    final Map<UUID,Selection> selections=new HashMap<>();
    record Input(String id,String key,int phase){}
    final Map<UUID,Input> inputs=new java.util.concurrent.ConcurrentHashMap<>();
    
    boolean writable=true;
    Arenas(BobMob b){this.b=b;wand=new NamespacedKey(b,"arena_wand");advanced=new ArenaAdvanced(this);}
    String t(String key,Object...args){return b.tr(key,args);}
    final class Selection {
        final Arena arena; final boolean draft; Location one,two;
        Selection(Arena arena,boolean draft){this.arena=arena;this.draft=draft;}
    }
    final class Arena {
        final String id; final YamlConfiguration c=new YamlConfiguration();
        BobMob.Actor boss; final Set<BobMob.Actor> adds=new HashSet<>(); final LinkedHashSet<BobMob.Actor> companions=new LinkedHashSet<>();
        List<String> companionIds(){return Arrays.stream(c.getString("advanced.companions","").split("[, ]+")).filter(id->!id.isBlank()).limit(3).toList();}
        boolean isCaster(BobMob.Actor actor){return actor!=null&&actor.arena==this&&!actor.arenaAdd&&(boss==actor||companions.contains(actor))&&liveCompanion(actor);}
        boolean liveCompanion(BobMob.Actor x){return !x.dead&&!x.removed&&x.body.isValid();}
        int bossCount(){return (alive()?1:0)+(int)companions.stream().filter(this::liveCompanion).count();}
        final Set<UUID> visitors=new HashSet<>();
        long emptySince,started,attemptAt; boolean enraged,phaseStarted;
        Arena(String id){this.id=id;}
        String name(){return c.getString("name",id);}
        String model(){return c.getString("boss","");}
        boolean on(String key,boolean def){return c.getBoolean(key,def);}
        int n(String key,int def,int min,int max){return Math.clamp(c.getInt(key,def),min,max);}
        World world(){return Bukkit.getWorld(c.getString("world",""));}
        boolean defined(){return c.contains("one.x")&&c.contains("two.x")&&c.contains("one.y")&&c.contains("two.y")&&c.contains("one.z")&&c.contains("two.z");}
        int lo(String axis){return Math.min(c.getInt("one."+axis),c.getInt("two."+axis));}
        int hi(String axis){return Math.max(c.getInt("one."+axis),c.getInt("two."+axis));}
        int top(){World w=world();return Math.min(w==null?2047:w.getMaxHeight()-1,Math.max(hi("y"),lo("y")+n("height",30,1,384)));}
        boolean inside(Location l){return defined()&&l.getWorld()!=null&&l.getWorld().getName().equals(c.getString("world"))&&l.getBlockX()>=lo("x")&&l.getBlockX()<=hi("x")&&l.getBlockY()>=lo("y")&&l.getBlockY()<=top()&&l.getBlockZ()>=lo("z")&&l.getBlockZ()<=hi("z");}
        boolean participantAt(Player p,Location l){return p.isOnline()&&!p.isDead()&&inside(l)&&advanced.allowed(this,p)&&(p.getGameMode()==GameMode.SURVIVAL||p.getGameMode()==GameMode.ADVENTURE);}
        boolean participant(Player p){return participantAt(p,p.getLocation());}
        List<Player> players(){World w=world();return w==null?List.of():w.getPlayers().stream().filter(this::participant).toList();}
        Location spawn(){World w=world();if(w==null||!c.contains("spawn.x")||!c.contains("spawn.y")||!c.contains("spawn.z"))return null;return new Location(w,c.getDouble("spawn.x"),c.getDouble("spawn.y"),c.getDouble("spawn.z"),(float)c.getDouble("spawn.yaw"),0);}
        boolean boundsReady(){return defined()&&world()!=null;}
        boolean bossReady(){var m=b.settings.get(model());return b.models.containsKey(model())&&m!=null&&m.getBoolean("boss")&&role(m).equals("hostile");}
        boolean spawnReady(){Location l=spawn();return l!=null&&inside(l);}
        boolean ready(){return boundsReady()&&bossReady()&&spawnReady();}
        boolean enabled(){return on("enabled",true);}
        int setupCount(){return (boundsReady()?1:0)+(bossReady()?1:0)+(spawnReady()?1:0)+(enabled()?1:0);}
        String bossName(){return model().isBlank()?"-":b.mobTitle(model());}
        boolean alive(){return boss!=null&&!boss.dead&&!boss.removed&&boss.body.isValid();}
        long readyAt(){return c.getLong("readyAt",0);}
        String state(){return !on("enabled",true)?t("arDisabled"):!ready()?t("arIncomplete"):alive()?(emptySince>0?t("arResetting"):t("arFighting")):readyAt()>System.currentTimeMillis()?t("arCooldown"):t("arWaiting");}
        boolean overlaps(Arena o){return defined()&&o.defined()&&Objects.equals(c.getString("world"),o.c.getString("world"))&&lo("x")<=o.hi("x")&&hi("x")>=o.lo("x")&&lo("z")<=o.hi("z")&&hi("z")>=o.lo("z")&&lo("y")<=o.top()&&top()>=o.lo("y");}
    }
    Map<String,Arena> readArenas(Path file)throws Exception{
        var result=new TreeMap<String,Arena>();var y=new YamlConfiguration();y.load(file.toFile());var root=y.getConfigurationSection("arenas");if(root==null){if(y.contains("arenas"))throw new IllegalArgumentException("arenas");return result;}
        for(String id:root.getKeys(false)){if(!id.matches("[a-z0-9_-]{1,48}"))throw new IllegalArgumentException("Invalid arena ID: "+id);var section=root.getConfigurationSection(id);if(section==null)throw new IllegalArgumentException(id);Arena a=new Arena(id);section.getValues(true).forEach((k,v)->{if(!(v instanceof ConfigurationSection))a.c.set(k,v);});if(result.values().stream().anyMatch(a::overlaps))throw new IllegalArgumentException("Overlapping arena: "+id);result.put(id,a);}return result;
    }
    void load(){Path file=b.storage("arenas.yml");if(!Files.exists(file))return;try{all.putAll(readArenas(file));}catch(Exception e){writable=false;b.getLogger().severe("arenas.yml: "+e+"; arena editing disabled to protect data");}}
    boolean reload(){Path file=b.storage("arenas.yml");if(!Files.exists(file))return all.isEmpty();try{var fresh=readArenas(file);advanced.restoreWatchers();for(Player p:Bukkit.getOnlinePlayers())cancelSelection(p);inputs.clear();advanced.input.clear();all.values().forEach(this::clear);all.clear();all.putAll(fresh);writable=true;return true;}catch(Exception ex){b.getLogger().warning("Arena reload rejected; current arenas retained: "+ex);return false;}}
    boolean save(){if(!writable)return false;try{var y=new YamlConfiguration();y.set("schemaVersion",2);for(var a:all.values()){String root="arenas."+a.id; y.createSection(root);a.c.getValues(true).forEach((k,v)->{if(!(v instanceof ConfigurationSection))y.set(root+"."+k,v);});}writeConfigFile(y,b.storage("arenas.yml"));return true;}catch(Exception e){b.getLogger().severe("arenas.yml: "+e);return false;}}
    boolean current(Arena a){return all.get(a.id)==a;}
    boolean change(Player p,Arena a,Map<String,Object> changes,boolean reset){
        if(!current(a)||!writable){b.hub.msg(p,"arSaveFail",false);return false;}var before=a.c.saveToString();changes.forEach(a.c::set);
        if(a.n("maxPlayers",0,0,100)>0&&a.n("maxPlayers",0,0,100)<a.n("minPlayers",1,1,100)||all.values().stream().anyMatch(o->o!=a&&a.overlaps(o))||!save()){
            try{a.c.loadFromString(before);}catch(Exception ex){throw new IllegalStateException(ex);}p.sendMessage(t("arSaveFail"));return false;
        }
        if(reset)clear(a);
        if(changes.containsKey("boss")&&!a.model().isBlank())for(var actor:new ArrayList<>(b.actors.values()))if(actor.arena==null&&actor.automatic&&actor.model.id.equals(a.model())){b.wild.erase(actor);discard(actor);}
        return true;
    }
    Set<String> assignedModels(){
        if(all.isEmpty())return Set.of();
        var ids=new HashSet<String>();
        for(var arena:all.values()){
            ids.add(arena.model());
            ids.addAll(arena.companionIds());
        }
        return ids;
    }
    void discard(BobMob.Actor a){if(a==null)return;b.actors.remove(a.body.getUniqueId(),a);a.remove();}
    void clearAdds(Arena a){for(var add:new ArrayList<>(a.adds))discard(add);a.adds.clear();}
    void clear(Arena a){advanced.clear(a);discard(a.boss);a.boss=null;for(var companion:new ArrayList<>(a.companions))discard(companion);a.companions.clear();clearAdds(a);a.emptySince=0;a.started=0;a.enraged=false;a.phaseStarted=false;}
    void close(){advanced.close();all.values().forEach(this::clear);for(Player p:Bukkit.getOnlinePlayers())removeWands(p);selections.clear();inputs.clear();}
    boolean safe(Location l){return l!=null&&l.getWorld().isChunkLoaded(l.getBlockX()>>4,l.getBlockZ()>>4)&&l.getBlock().isPassable()&&l.clone().add(0,1,0).getBlock().isPassable()&&l.clone().subtract(0,1,0).getBlock().getType().isSolid();}
    boolean spawn(Arena a,boolean manual){
        long now=System.currentTimeMillis();if(!a.ready()||!a.on("enabled",true)||a.alive()||a.boss!=null&&a.boss.dead&&!a.boss.removed||!advanced.capacity(a)||!manual&&(!advanced.open(a)||now<a.readyAt()))return false;
        if(!safe(a.spawn())||a.world().getDifficulty()==Difficulty.PEACEFUL)return false;
        clear(a);BobMob.Actor actor=null;
        try{var m=b.models.get(a.model());if(m==null)return false;actor=b.new Actor(m,a.spawn(),b.sim.variant(m,b.settings.get(m.id)),0);actor.arena=a;
            // Arena targets and damage are controlled by the encounter, not native goals.
            actor.manualHostile=true;Bukkit.getMobGoals().removeAllGoals(actor.body);actor.body.setTarget(null);actor.body.setAI(true);configureArenaDetection(actor);
            int count=Math.max(1,a.players().size());double hp=actor.maximum()*advanced.hp(a)*(1+Math.min(20,count-1)*a.n("scaleHp",0,0,100)/100d);
            actor.body.getAttribute(Attribute.MAX_HEALTH).setBaseValue(Math.min(1024,hp));actor.body.setHealth(actor.maximum());
            a.boss=actor;if(b.events.active.containsKey(a))b.events.active.get(a).started=true;spawnCompanions(a,actor);advanced.spawned(a);a.started=now;a.emptySince=0;b.actors.put(actor.body.getUniqueId(),actor);actor.syncBar();actor.life.phaseTick=b.tick;
            if(actor.bar!=null){actor.bar.setColor(org.bukkit.boss.BarColor.valueOf(a.c.getString("barColor","PURPLE")));actor.bar.setStyle(org.bukkit.boss.BarStyle.valueOf(a.c.getString("barStyle","SEGMENTED_10")));}
            for(Player p:a.players())if(a.on("announce",true))p.sendMessage(t("arSpawnMessage",b.mobTitle(m.id),a.name()));
            return true;
        }catch(Exception e){discard(actor);clear(a);b.getLogger().warning("Arena "+a.id+": "+e);return false;}
    }
    void configureArenaDetection(BobMob.Actor actor){
        var range=actor.body.getAttribute(Attribute.FOLLOW_RANGE);
        if(range!=null)range.setBaseValue(128);
        if(actor.hideNameTag())actor.clearNameTag();
    }
    boolean validCompanion(String id){var cfg=b.settings.get(id);return cfg!=null&&b.models.containsKey(id)&&cfg.getBoolean("boss")&&role(cfg).equals("hostile");}
    void spawnCompanions(Arena a,BobMob.Actor primary){for(String id:a.companionIds()){if(!validCompanion(id))throw new IllegalArgumentException("Invalid companion: "+id);Location pos=null;for(int j=0;j<32&&pos==null;j++){double angle=j*Math.PI/8;double radius=3+j/16;Location candidate=a.spawn().add(Math.cos(angle)*radius,0,Math.sin(angle)*radius);if(a.inside(candidate)&&safe(candidate)&&candidate.getWorld().getNearbyLivingEntities(candidate,1.5).isEmpty())pos=candidate;}if(pos==null)throw new IllegalStateException("No safe companion spawn");BobMob.Actor companion=b.new Actor(b.models.get(id),pos);companion.arena=a;companion.arenaCompanion=true;companion.manualHostile=true;Bukkit.getMobGoals().removeAllGoals(companion.body);companion.body.setTarget(null);companion.body.setAI(true);configureArenaDetection(companion);double hp=companion.maximum()*advanced.hp(a)*(1+Math.min(20,Math.max(0,a.players().size()-1))*a.n("scaleHp",0,0,100)/100d);companion.body.getAttribute(Attribute.MAX_HEALTH).setBaseValue(Math.min(1024,hp));companion.body.setHealth(companion.maximum());a.companions.add(companion);b.actors.put(companion.body.getUniqueId(),companion);}}
    boolean intermediate(BobMob.Actor actor){var a=actor.arena;return a!=null&&!actor.arenaAdd&&(actor.arenaCompanion||a.companions.stream().anyMatch(a::liveCompanion));}
    void mergeDamage(BobMob.Actor from,BobMob.Actor to){from.life.damage.forEach((u,d)->to.life.damage.merge(u,d,Double::sum));to.life.damageNames.putAll(from.life.damageNames);}
    void support(Arena a){int heal=a.n("advanced.companionHeal",0,0,100);if(heal==0||a.players().isEmpty()||!a.alive())return;var bosses=new ArrayList<>(a.companions);bosses.add(a.boss);for(var boss:bosses)if(!boss.dead&&!boss.removed&&boss.body.isValid()&&bosses.stream().anyMatch(x->x!=boss&&a.liveCompanion(x)&&x.body.getLocation().distanceSquared(boss.body.getLocation())<=144))boss.body.setHealth(Math.min(boss.maximum(),boss.body.getHealth()+heal));}
    // Retain the old title config key so existing on/off preferences still work.
    void entering(Arena a,Player p){if(a.visitors.add(p.getUniqueId())&&a.on("title",true))p.sendActionBar(Component.text(a.bossName(),NamedTextColor.GREEN));}
    void trackEntry(Player p,Location from,Location to){
        if(to==null)return;
        if(Objects.equals(from.getWorld(),to.getWorld())&&from.getBlockX()==to.getBlockX()&&from.getBlockY()==to.getBlockY()&&from.getBlockZ()==to.getBlockZ())return;
        for(Arena a:all.values()){
            if(a.enabled()&&a.ready()&&a.participantAt(p,to))entering(a,p);
            else a.visitors.remove(p.getUniqueId());
        }
    }
    // Movement notifications are deduplicated; the existing pulse covers joins, respawns and game mode changes.
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void entryMove(PlayerMoveEvent e){trackEntry(e.getPlayer(),e.getFrom(),e.getTo());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void entryTeleport(PlayerTeleportEvent e){trackEntry(e.getPlayer(),e.getFrom(),e.getTo());}
    void syncVisitors(Arena a,List<Player> players){
        Set<UUID> present=new HashSet<>();for(Player p:players)present.add(p.getUniqueId());
        a.visitors.retainAll(present);for(Player p:players)entering(a,p);
    }
    void pulse(){b.events.pulse();long now=System.currentTimeMillis();for(Arena a:all.values()){
        if(!a.enabled()||!a.ready()||!advanced.open(a)){clear(a);a.visitors.clear();continue;}
        var players=a.players();syncVisitors(a,players);
        if(a.boss!=null&&!a.alive()){if(a.boss.dead){if(a.boss.removed)a.boss=null;}else clear(a);}
        if(a.alive()){
            if(a.companions.stream().anyMatch(x->!x.dead&&(x.removed||!x.body.isValid()))){clear(a);continue;}
            support(a);
            a.emptySince=ArenaTiming.emptySince(a.emptySince,now,players.size());
            if(ArenaTiming.despawn(a.emptySince,now,a.on("despawn",true),a.n("emptySeconds",10,0,600))){clear(a);continue;}
            if(a.n("fightLimit",0,0,3600)>0&&now-a.started>=a.n("fightLimit",0,0,3600)*1000L){clear(a);a.attemptAt=now+5000;continue;}
            if(!a.enraged&&a.n("enrage",0,0,3600)>0&&now-a.started>=a.n("enrage",0,0,3600)*1000L){a.enraged=true;for(var p:players)p.sendMessage(t("arEnraged",a.name()));}
            a.adds.removeIf(x->x.removed||x.dead||!x.body.isValid());
        }else if(a.boss==null&&!b.events.blocked(a)&&ArenaTiming.spawn(now,a.attemptAt,a.readyAt(),players.size(),a.n("minPlayers",1,1,100),a.on("spawnEmpty",false),a.on("despawn",true))){
            a.attemptAt=now+3000;spawn(a,false);
        }
    }}
    void died(BobMob.Actor actor){Arena a=actor.arena;if(a==null)return;if(actor.arenaAdd){a.adds.remove(actor);return;}if(actor.arenaCompanion){advanced.interrupt(actor);a.companions.remove(actor);if(a.alive())mergeDamage(actor,a.boss);return;}if(a.boss!=actor)return;
        advanced.interrupt(actor);
        var next=a.companions.stream().filter(a::liveCompanion).findFirst().orElse(null);if(next!=null){mergeDamage(actor,next);a.companions.remove(next);next.arenaCompanion=false;a.boss=next;a.phaseStarted=false;var run=advanced.run(a);run.revives=0;return;}
        clearAdds(a);a.emptySince=0;long now=System.currentTimeMillis();a.c.set("readyAt",now+a.n("respawn",300,0,86400)*1000L);a.c.set("kills",a.c.getLong("kills")+1);if(a.on("deathAnnounce",true))for(Player p:a.players())p.sendMessage(t("arDeathMessage",b.mobTitle(actor.model.id),a.name()));
        long elapsed=Math.max(1,(now-a.started)/1000);long best=a.c.getLong("best",0);if(best==0||elapsed<best)a.c.set("best",elapsed);
        actor.life.damage.keySet().forEach(u->{String k="players."+u;a.c.set(k,a.c.getLong(k)+1);});save();
    }
    void summon(BobMob.Actor parent,int count){summon(parent,count,false);}
    void summon(BobMob.Actor parent,int count,boolean clone){Arena a=parent.arena;var ids=clone?List.of(parent.model.id):advanced.addModels(a);count=Math.min(count,advanced.addLimit(a));
        for(int i=0;i<count;i++){String id=ids.get(i%ids.size());Model m=b.models.get(id);if((!clone&&!advanced.validAdd(id))||m==null)continue;
            Location pos=null;for(int j=0;j<24&&pos==null;j++){double angle=(i*2.399963+j*Math.PI/4);double radius=2+j/8;Location candidate=parent.body.getLocation().add(Math.cos(angle)*radius,0,Math.sin(angle)*radius);if(a.inside(candidate)&&safe(candidate))pos=candidate;}if(pos==null)continue;
            BobMob.Actor add=null;try{add=b.new Actor(m,pos);add.arena=a;add.arenaAdd=true;
            if(clone){add.body.setHealth(Math.max(1,add.maximum()*.12));if(add.bar!=null){add.bar.removeAll();add.bar=null;}}
            add.manualHostile=true;Bukkit.getMobGoals().removeAllGoals(add.body);add.body.setTarget(null);add.body.setAI(true);configureArenaDetection(add);b.actors.put(add.body.getUniqueId(),add);a.adds.add(add);}catch(Exception e){discard(add);b.getLogger().warning("Arena summon: "+e);}
        }
    }
    boolean target(BobMob.Actor actor,LivingEntity target){return actor.arena==null||target instanceof Player p&&actor.arena.participant(p);}
    double damageMultiplier(BobMob.Actor actor){if(actor.arena==null||actor.arenaAdd)return 1;Arena a=actor.arena;return (b.events.has(a,"blood")?1.35:1)*advanced.power(a)*a.n("phase."+actor.life.phase+".damage",100,0,500)/100d*(a.enraged?a.n("rageDamage",150,100,500)/100d:1);}
    boolean keepInside(BobMob.Actor actor){Arena a=actor.arena;if(a==null)return true;if(a.inside(actor.body.getLocation()))return true;actor.body.setTarget(null);actor.stopPath();Location to=a.spawn();return safe(to)&&actor.body.teleport(to);}
    void phase(BobMob.Actor actor,int phase){Arena a=actor.arena;if(a==null||actor.arenaAdd)return;b.tools.phase(actor,phase);var speed=actor.body.getAttribute(Attribute.MOVEMENT_SPEED);if(speed!=null){if(actor.arenaBaseSpeed<0)actor.arenaBaseSpeed=speed.getBaseValue();speed.setBaseValue(Math.min(1,actor.arenaBaseSpeed*advanced.n(a,"speedPercent",100,25,300)/100d*a.n("phase."+phase+".speed",100,0,300)/100d));}summon(actor,a.n("phase."+phase+".summon",0,0,6));String cmd=a.c.getString("phase."+phase+".command","").trim();if(!cmd.isBlank()){String value=cmd.replace("{arena}",a.id).replace("{boss}",actor.model.id).replace("{phase}",String.valueOf(phase));if(value.contains("{player}")){for(Player p:a.players())b.rewards.dispatch(value.replace("{player}",p.getName()));}else b.rewards.dispatch(value);}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void damage(EntityDamageEvent e){
        var victim=b.sourceActor(e.getEntity());Entity source=e.getDamageSource().getCausingEntity();var attacker=b.sourceActor(source);if(attacker==null)attacker=b.sourceActor(e.getDamageSource().getDirectEntity());
        if(attacker!=null&&attacker.arena!=null&&(!(e.getEntity() instanceof Player p)||!attacker.arena.participant(p))){e.setCancelled(true);return;}
        if(Burrow.immune(victim)){e.setCancelled(true);return;}
        if(victim!=null&&victim.arena!=null){Arena a=victim.arena;if(a.players().isEmpty()||a.on("outsideDamage",false)==false&&!(source instanceof Player p&&a.participant(p))||!victim.arenaAdd&&a.n("phase."+victim.life.phase+".shield",0,0,30)>0&&b.tick-victim.life.phaseTick<a.n("phase."+victim.life.phase+".shield",0,0,30)*20){e.setCancelled(true);return;}}
        if(victim!=null&&(victim.arena==null||victim.arenaAdd||victim.arenaCompanion)){b.combat.hit(victim,e);if(e.isCancelled())return;}
        advanced.damage(e,victim,attacker);if(e.isCancelled())return;
        if(attacker!=null&&attacker.arena!=null&&e.getEntity() instanceof Player player&&!attacker.arenaAdd){Arena a=attacker.arena;int kb=advanced.visual.hitting(attacker)||Burrow.ownHit(attacker)?0:a.n("knockback",0,0,150);String type=a.c.getString("attackEffect","none");final BobMob.Actor hit=attacker;Bukkit.getScheduler().runTask(b,()->{if(e.isCancelled()||e.getFinalDamage()<=0||player.isDead()||!a.participant(player)||hit.removed)return;if(kb>0){var v=player.getLocation().toVector().subtract(hit.body.getLocation().toVector()).setY(0);if(v.lengthSquared()>.01)player.setVelocity(v.normalize().multiply(kb/100d).setY(.25));}var effect=switch(type){case "slowness"->org.bukkit.potion.PotionEffectType.SLOWNESS;case "poison"->org.bukkit.potion.PotionEffectType.POISON;case "blindness"->org.bukkit.potion.PotionEffectType.BLINDNESS;case "weakness"->org.bukkit.potion.PotionEffectType.WEAKNESS;default->null;};if(effect!=null)player.addPotionEffect(new org.bukkit.potion.PotionEffect(effect,60,0));});}
        if(source instanceof Player p&&e.getEntity() instanceof Player other){for(Arena a:all.values())if(a.on("enabled",true)&&!a.on("pvp",false)&&a.inside(other.getLocation())){e.setCancelled(true);return;}}
    }
    @EventHandler(ignoreCancelled=true) public void target(EntityTargetLivingEntityEvent e){var a=b.sourceActor(e.getEntity());if(a!=null&&a.arena!=null&&e.getTarget()!=null&&!target(a,e.getTarget()))e.setCancelled(true);}
    boolean protectedAt(Player p,Location l){return !p.hasPermission("bobmob.admin")&&all.values().stream().anyMatch(a->a.on("enabled",true)&&a.on("protect",false)&&a.inside(l));}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void breakBlock(BlockBreakEvent e){if(isWand(e.getPlayer().getInventory().getItemInMainHand())||protectedAt(e.getPlayer(),e.getBlock().getLocation()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void damageBlock(BlockDamageEvent e){if(isWand(e.getItemInHand()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void placeBlock(BlockPlaceEvent e){if(protectedAt(e.getPlayer(),e.getBlock().getLocation()))e.setCancelled(true);}
    boolean denyEntry(Player p,Location from,Location to){if(to==null||p.hasPermission("bobmob.admin")||p.getGameMode()==GameMode.SPECTATOR||p.getGameMode()==GameMode.CREATIVE)return false;for(Arena a:all.values())if(a.on("enabled",true)&&a.inside(to)&&!a.inside(from)){
        int max=a.n("maxPlayers",0,0,100);if(advanced.deny(a,p)||a.alive()&&!a.on("lateEntry",true)||max>0&&a.players().size()>=max)return true;}return false;}
    @EventHandler(ignoreCancelled=true) public void move(PlayerMoveEvent e){if(denyEntry(e.getPlayer(),e.getFrom(),e.getTo()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true) public void teleport(PlayerTeleportEvent e){if(denyEntry(e.getPlayer(),e.getFrom(),e.getTo()))e.setCancelled(true);}
    boolean isWand(ItemStack item){return item!=null&&item.getType()==Material.GOLDEN_AXE&&item.hasItemMeta()&&item.getItemMeta().getPersistentDataContainer().has(wand,PersistentDataType.BYTE);}
    void removeWands(Player p){
        var inv=p.getInventory();
        for(int i=0;i<inv.getSize();i++)if(isWand(inv.getItem(i)))inv.setItem(i,null);
        if(isWand(p.getItemOnCursor()))p.setItemOnCursor(null);
    }
    void cancelSelection(Player p){selections.remove(p.getUniqueId());removeWands(p);}
    boolean reserved(String id){return all.containsKey(id)||selections.values().stream().anyMatch(s->s.draft&&s.arena.id.equals(id));}
    @EventHandler public void quit(PlayerQuitEvent e){cancelSelection(e.getPlayer());inputs.remove(e.getPlayer().getUniqueId());for(Arena a:all.values())a.visitors.remove(e.getPlayer().getUniqueId());}
    @EventHandler public void join(PlayerJoinEvent e){cancelSelection(e.getPlayer());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void selectionDeath(PlayerDeathEvent e){for(Arena a:all.values())a.visitors.remove(e.getEntity().getUniqueId());e.getDrops().removeIf(this::isWand);e.getItemsToKeep().removeIf(this::isWand);cancelSelection(e.getEntity());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void dropWand(PlayerDropItemEvent e){if(isWand(e.getItemDrop().getItemStack()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void swapWand(PlayerSwapHandItemsEvent e){if(isWand(e.getMainHandItem())||isWand(e.getOffHandItem()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void clickWand(InventoryClickEvent e){
        if(!(e.getWhoClicked() instanceof Player p))return;
        if(isWand(e.getCurrentItem())||isWand(e.getCursor())||(e.getHotbarButton()>=0&&isWand(p.getInventory().getItem(e.getHotbarButton())))||(e.getClick()==ClickType.SWAP_OFFHAND&&isWand(p.getInventory().getItemInOffHand())))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void dragWand(InventoryDragEvent e){if(isWand(e.getOldCursor()))e.setCancelled(true);}
    void select(Player p,Arena a){select(p,a,false);}
    void select(Player p,Arena a,boolean draft){
        if(!writable||(!draft&&!current(a))){b.hub.msg(p,"arSaveFail",false);return;}
        cancelSelection(p);
        var inv=p.getInventory();int slot=inv.getHeldItemSlot();ItemStack held=inv.getItem(slot);
        if(held!=null&&!held.getType().isAir()){
            int free=inv.firstEmpty();
            if(free<0){b.hub.msg(p,"arWandFull",false);return;}
            if(free<9)slot=free;else{inv.setItem(free,held);inv.setItem(slot,null);}
        }
        ItemStack stack=new ItemStack(Material.GOLDEN_AXE);
        stack.editMeta(m->{
            m.displayName(Component.text(t("arWandTitle"),NamedTextColor.GREEN).decorate(TextDecoration.BOLD).decoration(TextDecoration.ITALIC,false));
            m.lore(List.of(Component.text(t("arWandLeft"),NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC,false),Component.text(t("arWandRight"),NamedTextColor.AQUA).decoration(TextDecoration.ITALIC,false)));
            m.getPersistentDataContainer().set(wand,PersistentDataType.BYTE,(byte)1);
            m.setUnbreakable(true);
        });
        selections.put(p.getUniqueId(),new Selection(a,draft));
        p.closeInventory();inv.setItem(slot,stack);inv.setHeldItemSlot(slot);
        p.sendMessage(Menu.line("BOBMOB ",AQUA).append(Menu.line("◆ ",MINT)).append(Menu.line(t("arWandReady"),0xE6F4F7)));
        p.sendMessage(Menu.line("  • "+t("arWandLeft"),GOLD));
        p.sendMessage(Menu.line("  • "+t("arWandRight"),AQUA));
    }
    void cornerMessage(Player p,boolean first,Location l){
        p.sendMessage(Menu.line("BOBMOB ",AQUA).append(Menu.line("✓ ",MINT))
            .append(Component.text(t(first?"arPosOne":"arPosTwo"),first?NamedTextColor.YELLOW:NamedTextColor.AQUA).decorate(TextDecoration.BOLD))
            .append(Menu.line("  •  X: "+l.getBlockX()+"  Y: "+l.getBlockY()+"  Z: "+l.getBlockZ(),0xB8C6D8)));
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void selectCorner(PlayerInteractEvent e){
        Player p=e.getPlayer();
        if(!isWand(e.getItem())&&!isWand(p.getInventory().getItemInMainHand()))return;
        e.setCancelled(true);e.setUseInteractedBlock(Event.Result.DENY);e.setUseItemInHand(Event.Result.DENY);
        if(e.getHand()!=EquipmentSlot.HAND||!isWand(e.getItem())||!p.hasPermission("bobmob.admin")||e.getClickedBlock()==null)return;
        Selection s=selections.get(p.getUniqueId());if(s==null)return;
        Location l=e.getClickedBlock().getLocation();
        if(e.getAction()==Action.LEFT_CLICK_BLOCK){s.one=l;cornerMessage(p,true,l);}
        else if(e.getAction()==Action.RIGHT_CLICK_BLOCK){s.two=l;cornerMessage(p,false,l);}else return;
        if(s.one==null||s.two==null)return;
        if(!s.one.getWorld().equals(s.two.getWorld())){b.hub.msg(p,"arSameWorld",false);return;}
        Arena a=s.arena;
        if(s.draft?all.containsKey(a.id):!current(a)){cancelSelection(p);b.hub.msg(p,"arSaveFail",false);return;}
        Map<String,Object> changes=new HashMap<>();changes.put("world",s.one.getWorld().getName());
        for(String axis:List.of("x","y","z")){changes.put("one."+axis,coord(s.one,axis));changes.put("two."+axis,coord(s.two,axis));}changes.put("spawn",null);
        if(s.draft)all.put(a.id,a);
        if(!change(p,a,changes,true)){if(s.draft)all.remove(a.id,a);return;}
        selections.remove(p.getUniqueId());
        p.sendMessage(Menu.line("BOBMOB ",AQUA).append(Menu.line("✓ ",MINT)).append(Component.text(t(s.draft?"arCreatedSuccess":"arBoundsSuccess"),NamedTextColor.GREEN).decorate(TextDecoration.BOLD)).append(Menu.line("  •  "+a.name(),0xE6F4F7)));
        // Delay inventory changes one tick to avoid the second-hand interaction and GUI click packet.
        Bukkit.getScheduler().runTask(b,()->{if(!selections.containsKey(p.getUniqueId())){removeWands(p);if(p.isOnline()&&!p.isDead()&&p.hasPermission("bobmob.admin")&&current(a))edit(p,a);}});
    }
    static int coord(Location l,String axis){return axis.equals("x")?l.getBlockX():axis.equals("y")?l.getBlockY():l.getBlockZ();}
    void show(Player p,Arena a){if(!a.defined()||p.getWorld()!=a.world())return;int x=a.lo("x"),z=a.lo("z"),xx=a.hi("x")+1,zz=a.hi("z")+1;double y=a.lo("y")+1.1;for(int tick=0;tick<100;tick+=10)Bukkit.getScheduler().runTaskLater(b,()->{if(!p.isOnline()||p.getWorld()!=a.world())return;for(int i=0;i<=40;i++){double f=i/40d;for(Location l:List.of(new Location(a.world(),x+(xx-x)*f,y,z),new Location(a.world(),x+(xx-x)*f,y,zz),new Location(a.world(),x,y,z+(zz-z)*f),new Location(a.world(),xx,y,z+(zz-z)*f)))p.spawnParticle(Particle.END_ROD,l,1,0,0,0,0);}},tick);}
    String setupLine(String key,boolean complete){return (complete?"✓ ":"! ")+t(key)+" • "+t(complete?"arSetupDone":"arSetupMissing");}
    String setupSummary(Arena a){return t("arSetupProgress",a.setupCount(),4);}
    String[] setupLore(Arena a){return new String[]{setupSummary(a),setupLine("arCorners",a.boundsReady()),setupLine("arBoss",a.bossReady()),setupLine("arSetupSpawn",a.spawnReady()),setupLine("arEnabled",a.enabled())};}
    String spawnWarning(Arena a){
        Location l=a.spawn();if(!a.spawnReady())return "! "+t("arSetupSpawnHint");
        if(advanced.n(a,"waves",0,0,12)>0&&advanced.addModels(a).stream().noneMatch(advanced::validAdd))return "! "+advanced.l("Dalga için yardımcı mob seç.","Choose a minion for waves.");
        if(a.world().getDifficulty()==Difficulty.PEACEFUL)return "! "+t("arSetupPeaceful");
        if(!l.getWorld().isChunkLoaded(l.getBlockX()>>4,l.getBlockZ()>>4))return t("arSetupChunk");
        return safe(l)?"✓ "+t("arSetupSafe"):"! "+t("arSetupUnsafe");
    }
    void required(Menu ui,int slot,Material icon,String name,boolean complete,Runnable action,String... details){
        List<String> lore=new ArrayList<>();lore.add(setupLine("arRequired",complete));Collections.addAll(lore,details);
        ui.button(slot,icon,name,action,lore.toArray(String[]::new));
        var stack=ui.inv.getItem(slot);stack.editMeta(meta->{
            meta.displayName(Component.text((complete?"✓ ":"! ")+name,complete?NamedTextColor.GREEN:NamedTextColor.RED).decorate(TextDecoration.BOLD).decoration(TextDecoration.ITALIC,false));
            meta.setEnchantmentGlintOverride(!complete);
        });ui.inv.setItem(slot,stack);
    }
    void list(Player p,int pg){var rows=new ArrayList<>(all.values());int page=Math.clamp(pg,0,last(rows.size()));var ui=b.grid(t("arMenu"),Material.MAP,rows.size(),page,n->list(p,n));var visible=rows.stream().skip(page*PAGE).limit(PAGE).toList();int i=0;for(Arena a:visible){int index=slot(i++,visible.size());boolean configured=a.setupCount()==4;
            ui.button(index,configured?Material.MAP:Material.PAPER,a.name(),()->edit(p,a),"ID: "+a.id,t("arBoss")+": "+a.bossName(),t("arStatus")+": "+a.state(),configured?"✓ "+setupSummary(a):"! "+setupSummary(a),spawnWarning(a));
            var stack=ui.inv.getItem(index);stack.editMeta(meta->meta.displayName(Component.text(a.name(),configured?NamedTextColor.GREEN:NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC,false)));ui.inv.setItem(index,stack);
        }ui.button(47,Material.EMERALD,t("arCreate"),()->create(p,null));ui.button(49,Material.ARROW,t("back"),()->b.hub.arenaEvents(p));ui.button(51,Material.CLOCK,t("arRefresh"),()->list(p,page));p.openInventory(ui.inv);}
    void create(Player p,String requested){String id=requested;if(id==null){int n=1;while(reserved("arena_"+n))n++;id="arena_"+n;}if(!id.matches("[a-z0-9_-]{1,48}")||reserved(id)||!writable){b.hub.msg(p,"arSaveFail",false);return;}Arena a=new Arena(id);a.c.set("enabled",true);a.c.set("name",id);select(p,a,true);}
    void command(Player p,String[] args){if(args.length==1){list(p,0);return;}if(args[1].equalsIgnoreCase("cancel")){cancelSelection(p);b.hub.msg(p,"arSelectionCancelled",true);list(p,0);return;}if(args[1].equalsIgnoreCase("create")&&args.length==3){create(p,args[2].toLowerCase(Locale.ROOT));return;}if(args.length>=3){Arena a=all.get(args[2]);if(a!=null){if(args[1].equals("name")&&args.length>=4){String name=String.join(" ",Arrays.copyOfRange(args,3,args.length));if(name.length()<=80&&change(p,a,Map.of("name",name),false))edit(p,a);return;}if(args[1].equals("edit")){edit(p,a);return;}}}p.sendMessage("/bobmob arenas | /bobmob arenas cancel | /bobmob arenas create <id> | /bobmob arenas name <id> <name> | /bobmob arenas edit <id>");}
    void edit(Player p,Arena a){if(!current(a)){list(p,0);return;}var ui=b.hub.panel(a.name(),Material.MAP,()->list(p,0));List<String> header=new ArrayList<>(List.of("ID: "+a.id,t("arStatus")+": "+a.state(),t("arBoss")+": "+a.bossName(),t("arWorld")+": "+a.c.getString("world","-"),""));Collections.addAll(header,setupLore(a));header.add(spawnWarning(a));header.add(t("arSetupOptional"));
        ui.button(4,a.setupCount()==4?Material.EMERALD:Material.GOLD_INGOT,t("arSetupHeader")+" • "+a.name(),null,header.toArray(String[]::new));
        required(ui,10,Material.GOLDEN_AXE,t("arCorners"),a.boundsReady(),()->select(p,a),a.defined()?a.c.getInt("one.x")+", "+a.c.getInt("one.y")+", "+a.c.getInt("one.z"):"-",a.defined()?a.c.getInt("two.x")+", "+a.c.getInt("two.y")+", "+a.c.getInt("two.z"):"-");
        required(ui,12,Material.DRAGON_HEAD,t("arBoss"),a.bossReady(),()->choose(p,a,false,0),a.bossName(),t("arSetupBossHint"));required(ui,14,Material.ENDER_EYE,t("arSpawnPoint"),a.spawnReady(),()->{Location l=p.getLocation();if(!a.inside(l)||!safe(l)){p.sendMessage(t("arBadSpawn"));return;}change(p,a,Map.of("spawn.x",l.getX(),"spawn.y",l.getY(),"spawn.z",l.getZ(),"spawn.yaw",l.getYaw()),true);edit(p,a);},a.spawn()==null?"-":a.spawn().getBlockX()+", "+a.spawn().getBlockY()+", "+a.spawn().getBlockZ(),spawnWarning(a));
        ui.button(16,Material.SPECTRAL_ARROW,t("arShow"),()->{p.closeInventory();show(p,a);});
        ui.button(19,Material.NAME_TAG,t("arName"),()->prompt(p,a,"name",0));
        ui.button(21,Material.CLOCK,t("arSpawnSettings"),()->rules(p,a,0));ui.button(23,Material.SHIELD,t("arRules"),()->rules(p,a,1));ui.button(25,Material.BLAZE_POWDER,t("arCombat"),()->rules(p,a,2));
        ui.button(28,Material.NOTE_BLOCK,t("arVisual"),()->rules(p,a,3));ui.button(30,Material.CHEST,t("arRewards"),()->rules(p,a,4));ui.button(32,Material.NETHER_STAR,t("arPhases"),()->phases(p,a));ui.button(34,Material.PAPER,t("arStats"),()->stats(p,a));
        ui.button(37,Material.ENDER_PEARL,t("arTeleport"),()->{if(a.spawn()!=null){p.closeInventory();p.teleport(a.spawn());}});
        ui.button(38,Material.ZOMBIE_SPAWN_EGG,t("arManualSpawn"),()->{if(current(a)&&!spawn(a,true))p.sendMessage(t("arBadSpawn"));edit(p,a);});
        ui.button(39,Material.BARRIER,t("arRemoveBoss"),()->{clear(a);a.attemptAt=System.currentTimeMillis()+10000;edit(p,a);});
        ui.button(40,Material.REDSTONE,t("arReset"),()->{if(change(p,a,Map.of("readyAt",0L),true)){a.attemptAt=0;}edit(p,a);});
        ui.button(41,Material.BOOK,t("arCopy"),()->copy(p,a));
        ui.button(43,Material.RED_DYE,t("arDelete"),()->confirmDelete(p,a));
        ui.button(51,Material.COMPARATOR,advanced.l("Gelişmiş ayarlar","Advanced settings"),()->advanced.menu(p,a));
        required(ui,47,a.enabled()?Material.LIME_DYE:Material.RED_DYE,t("arEnabled"),a.enabled(),()->{change(p,a,Map.of("enabled",!a.enabled()),true);edit(p,a);},t("arSetupEnableHint"));p.openInventory(ui.inv);
    }
    void copy(Player p,Arena source){int i=1;while(reserved(source.id+"_"+i))i++;String id=source.id+"_"+i;if(id.length()>48){p.sendMessage(t("arSaveFail"));return;}Arena a=new Arena(id);try{a.c.loadFromString(source.c.saveToString());}catch(Exception e){return;}for(String k:List.of("world","one","two","spawn","kills","best","players","readyAt","daily","weekly","advanced.firstClaims","advanced.entryPoint","advanced.exitPoint","advanced.respawnPoint","advanced.spectatorPoint"))a.c.set(k,null);a.c.set("name",source.name()+" "+i);select(p,a,true);}
    void confirmDelete(Player p,Arena a){var ui=b.hub.panel(t("arDelete")+" • "+a.name(),Material.BARRIER,()->edit(p,a));ui.button(20,Material.RED_DYE,t("cancel"),()->edit(p,a));ui.button(24,Material.LIME_DYE,t("confirmYes"),()->{if(!current(a))return;all.remove(a.id);if(save()){clear(a);list(p,0);}else{all.put(a.id,a);p.sendMessage(t("arSaveFail"));edit(p,a);}});p.openInventory(ui.inv);}
    void choose(Player p,Arena a,boolean add,int pg){if(!current(a))return;var rows=b.mainModels.stream().filter(m->{var c=b.settings.get(m.id);return c!=null&&role(c).equals("hostile")&&c.getBoolean("boss")!=add;}).toList();int page=Math.clamp(pg,0,last(rows.size()));var ui=b.grid(t(add?"arSummonModel":"arBoss"),Material.DRAGON_HEAD,rows.size(),page,n->choose(p,a,add,n));var view=rows.stream().skip(page*PAGE).limit(PAGE).toList();int i=0;for(var m:view)ui.button(slot(i++,view.size()),BaseMob.resolve(b.settings.get(m.id)).egg(),b.mobTitle(m.id),()->{change(p,a,Map.of(add?"summonModel":"boss",m.id,"readyAt",0L),true);if(add)rules(p,a,2);else edit(p,a);},m.id);ui.button(47,Material.BARRIER,t("arNone"),()->{change(p,a,Map.of(add?"summonModel":"boss",""),true);edit(p,a);});ui.button(49,Material.ARROW,t("back"),()->edit(p,a));p.openInventory(ui.inv);}
    void toggle(Player p,Arena a,Menu ui,int slot,Material mat,String key,String label,boolean def,Runnable back){boolean old=a.on(key,def);ui.button(slot,mat,t(label)+" • "+t(old?"on":"off"),()->{change(p,a,Map.of(key,!old),key.equals("enabled"));back.run();});ui.highlight(slot,old);}
    void number(Player p,Arena a,Menu ui,int slot,Material mat,String key,String label,int def,int... values){number(p,a,ui,slot,mat,key,label,def,()->edit(p,a),values);}
    void number(Player p,Arena a,Menu ui,int slot,Material mat,String key,String label,int def,Runnable back,int... values){int old=a.c.getInt(key,def),min=Arrays.stream(values).min().orElse(0),max=Arrays.stream(values).max().orElse(100);ui.button(slot,mat,t(label)+" • "+old,()->advanced.promptNumber(p,a,"raw:"+key,t(label),min,max,back),advanced.l("Tıkla ve sayı yaz","Click and type a number"),min+" – "+max);}
    void choice(Player p,Arena a,Menu ui,int slot,Material mat,String key,String label,String def,Runnable back,String... values){String old=a.c.getString(key,def);String next=values[(Arrays.asList(values).indexOf(old)+1)%values.length];ui.button(slot,mat,t(label)+" • "+(old.isBlank()?"-":old),()->{change(p,a,Map.of(key,next),false);back.run();},t("optNext",next));}
    void rules(Player p,Arena a,int group){if(!current(a))return;String[] labels={"arSpawnSettings","arRules","arCombat","arVisual","arRewards"};var ui=b.hub.panel(t(labels[group])+" • "+a.name(),Material.COMPARATOR,()->edit(p,a));Runnable back=()->rules(p,a,group);
        switch(group){
        case 0->{toggle(p,a,ui,10,Material.LEVER,"enabled","arEnabled",true,back);toggle(p,a,ui,12,Material.CLOCK,"despawn","arDespawn",true,back);toggle(p,a,ui,14,Material.EGG,"spawnEmpty","arSpawnEmpty",false,back);number(p,a,ui,16,Material.CLOCK,"emptySeconds","arEmptySeconds",10,back,0,5,10,15,20,30,60,120,300,600);number(p,a,ui,20,Material.REPEATER,"respawn","arRespawn",300,back,0,10,30,60,120,300,600,1800,3600,86400);number(p,a,ui,22,Material.LADDER,"height","arHeight",30,back,3,5,10,15,20,30,40,60,100,200,384);number(p,a,ui,24,Material.PLAYER_HEAD,"minPlayers","arMinPlayers",1,back,1,2,3,4,5,10,20,50,100);number(p,a,ui,30,Material.PLAYER_HEAD,"maxPlayers","arMaxPlayers",0,back,0,1,2,3,4,5,10,20,50,100);}
        case 1->{toggle(p,a,ui,11,Material.BOW,"outsideDamage","arOutsideDamage",false,back);toggle(p,a,ui,13,Material.IRON_PICKAXE,"protect","arProtect",false,back);toggle(p,a,ui,15,Material.IRON_DOOR,"lateEntry","arLateEntry",true,back);toggle(p,a,ui,22,Material.IRON_SWORD,"pvp","arPvp",false,back);}
        case 2->{number(p,a,ui,10,Material.CLOCK,"enrage","arEnrage",0,back,0,30,60,120,180,300,600,1200,3600);number(p,a,ui,12,Material.BLAZE_POWDER,"rageDamage","arRageDamage",150,back,100,125,150,175,200,250,300,500);number(p,a,ui,14,Material.CLOCK,"fightLimit","arFightLimit",0,back,0,60,120,300,600,1200,3600);number(p,a,ui,16,Material.GOLDEN_APPLE,"scaleHp","arScaleHp",0,back,0,10,20,25,50,75,100);choice(p,a,ui,20,Material.COMPASS,"target","arTarget","nearest",back,"nearest","highest_damage","lowest_health");ui.button(22,Material.ZOMBIE_SPAWN_EGG,t("arSummonModel"),()->choose(p,a,true,0),a.c.getString("summonModel","-"));number(p,a,ui,30,Material.SLIME_BALL,"knockback","arKnockback",0,back,0,20,40,60,100,150);choice(p,a,ui,32,Material.POTION,"attackEffect","arAttackEffect","none",back,"none","slowness","poison","blindness","weakness");}
        case 3->{choice(p,a,ui,11,Material.NETHER_STAR,"barColor","arBarColor","PURPLE",back,"PURPLE","RED","GREEN","BLUE","YELLOW","WHITE","PINK");choice(p,a,ui,13,Material.PAPER,"barStyle","arBarStyle","SEGMENTED_10",back,"SEGMENTED_10","SOLID","SEGMENTED_6","SEGMENTED_12","SEGMENTED_20");toggle(p,a,ui,15,Material.ENDER_EYE,"barVisible","arBarVisible",true,back);toggle(p,a,ui,20,Material.NAME_TAG,"title","arEntryActionbar",true,back);toggle(p,a,ui,22,Material.BELL,"announce","arAnnounce",true,back);toggle(p,a,ui,30,Material.BELL,"deathAnnounce","arDeathAnnounce",true,back);}
        case 4->{int weekly=a.n("weeklyLimit",0,0,700);
            ui.button(31,Material.CLOCK,advanced.l("Haftalık ödül sınırı","Weekly reward limit")+" • "+weekly,()->advanced.promptNumber(p,a,"raw:weeklyLimit",advanced.l("Haftalık ödül sınırı","Weekly reward limit"),0,700,back),advanced.l("0 • sınırsız","0 • unlimited"));
            number(p,a,ui,11,Material.GOLD_INGOT,"minDamage","arMinDamage",0,back,0,1,5,10,15,20,25,50,75,100);number(p,a,ui,13,Material.CLOCK,"dailyLimit","arDailyLimit",0,back,0,1,2,3,5,10,20,50,100);ui.button(15,Material.CHEST,t("arRewardEditor"),()->{Model m=b.models.get(a.model());if(m!=null)b.hub.studio.loot(p,m,0);});for(int rank=1;rank<=3;rank++){int r=rank;String key="topReward."+rank;ItemStack item=a.c.getItemStack(key);ui.button(19+rank*2,item==null?Material.GOLD_INGOT:item.getType(),t("arTopReward",rank),()->{ItemStack hand=p.getInventory().getItemInMainHand();Map<String,Object> changes=new HashMap<>();changes.put(key,hand.getType().isAir()?null:hand.clone());change(p,a,changes,false);back.run();},item==null?"-":item.getType()+" x"+item.getAmount(),t("arTopRewardHint"));}}
        }p.openInventory(ui.inv);
    }
    int phaseCount(Arena a){return a.n("phaseCount",3,1,8);}
    int threshold(Arena a,int phase){if(phase==1)return 100;int def=phase==2?60:phase==3?25:Math.max(1,25-(phase-3)*4);int prev=threshold(a,phase-1);return Math.clamp(a.c.getInt("phase."+phase+".threshold",def),phaseCount(a)-phase+1,prev-1);}
    void phases(Player p,Arena a){if(!current(a))return;var ui=b.hub.panel(t("arPhases"),Material.NETHER_STAR,()->edit(p,a));int count=phaseCount(a);for(int i=1;i<=count;i++){int phase=i;ui.button(slot(i-1,count),Material.BLAZE_POWDER,t("arPhase",i),()->phaseEdit(p,a,phase),t("arThreshold")+": "+threshold(a,i)+"%");}number(p,a,ui,47,Material.EMERALD,"phaseCount","arPhaseCount",3,()->phases(p,a),1,2,3,4,5,6,7,8);toggle(p,a,ui,51,Material.LEVER,"phasesEnabled","arPhases",b.settings.get(a.model())==null||b.settings.get(a.model()).getBoolean("phases",true),()->phases(p,a));p.openInventory(ui.inv);}
    void phaseEdit(Player p,Arena a,int phase){if(!current(a))return;var ui=b.hub.panel(t("arPhase",phase),Material.BLAZE_POWDER,()->phases(p,a));Runnable back=()->phaseEdit(p,a,phase);String root="phase."+phase+".";if(phase>1){int low=phaseCount(a)-phase+1,high=threshold(a,phase-1)-1,old=threshold(a,phase);int next=Math.min(high,old+5);if(old>=high)next=low;int target=next;ui.button(10,Material.REDSTONE,t("arThreshold")+" • "+old+"%",()->{advanced.promptNumber(p,a,"raw:"+root+"threshold",t("arThreshold"),low,high,back);},t("optNext",target));}number(p,a,ui,12,Material.IRON_SWORD,root+"damage","arDamage",100,back,50,75,100,125,150,175,200,250,300,500);number(p,a,ui,14,Material.SUGAR,root+"speed","arSpeed",100,back,25,50,75,100,125,150,200,300);number(p,a,ui,16,Material.SHIELD,root+"shield","arShield",0,back,0,1,2,3,5,10,15,30);number(p,a,ui,20,Material.ZOMBIE_SPAWN_EGG,root+"summon","arSummonCount",0,back,0,1,2,3,4,5,6);choice(p,a,ui,24,Material.JUKEBOX,root+"music","arMusic","inherit",back,"inherit","mute","minecraft:music_disc.cat","minecraft:music_disc.pigstep","minecraft:music_disc.otherside","minecraft:music_disc.relic");number(p,a,ui,30,Material.GOLDEN_APPLE,root+"heal","arPhaseHeal",0,back,0,5,10,15,20,25,50);ui.button(34,Material.COMMAND_BLOCK,t("arPhaseCommand"),()->prompt(p,a,root+"command",phase),a.c.getString(root+"command","-"));p.openInventory(ui.inv);}
    void stats(Player p,Arena a){var ui=b.hub.panel(t("arStats"),Material.PAPER,()->edit(p,a));ui.button(11,Material.NETHER_STAR,t("arKills")+" • "+a.c.getLong("kills"),null);ui.button(13,Material.CLOCK,t("arBest")+" • "+a.c.getLong("best")+" s",null);ui.button(15,Material.COMPASS,t("arStatus")+" • "+a.state(),null,t("arRespawn")+": "+Math.max(0,(a.readyAt()-System.currentTimeMillis()+999)/1000)+" s");var section=a.c.getConfigurationSection("players");if(section!=null){var ids=section.getKeys(false).stream().sorted(Comparator.comparingLong((String k)->section.getLong(k)).reversed()).limit(7).toList();for(int i=0;i<ids.size();i++){String id=ids.get(i);String name;try{name=Bukkit.getOfflinePlayer(UUID.fromString(id)).getName();}catch(Exception e){name=null;}ui.button(28+i,Material.PLAYER_HEAD,name==null?id:name,null,""+section.getLong(id));}}p.openInventory(ui.inv);}
    void prompt(Player p,Arena a,String key,int phase){if(!current(a))return;b.extra.inputs.remove(p.getUniqueId());advanced.input.remove(p.getUniqueId());inputs.put(p.getUniqueId(),new Input(a.id,key,phase));p.closeInventory();p.sendMessage(t(phase==0?"arNamePrompt":"arCommandPrompt"));}
    @EventHandler(priority=EventPriority.LOWEST) public void input(io.papermc.paper.event.player.AsyncChatEvent e){Player p=e.getPlayer();Input input=inputs.remove(p.getUniqueId());if(input==null)return;e.setCancelled(true);String value=net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(e.message()).trim();Bukkit.getScheduler().runTask(b,()->{if(!p.isOnline()||!p.hasPermission("bobmob.admin"))return;Arena a=all.get(input.id());if(a==null)return;if(!value.equalsIgnoreCase("cancel")&&!value.isBlank()&&value.length()<=(input.phase()==0?80:256)){String text=input.phase()==0?value:value.equalsIgnoreCase("clear")?"":value.replaceFirst("^/","");change(p,a,Map.of(input.key(),text),false);}if(input.phase()==0)edit(p,a);else phaseEdit(p,a,input.phase());});}
    void topRecipients(BobMob.Actor actor,List<Map.Entry<UUID,Double>> ranking,Set<Player> recipients){if(actor.arena==null)return;for(int i=0;i<Math.min(3,ranking.size());i++){Player p=Bukkit.getPlayer(ranking.get(i).getKey());if(p!=null&&actor.arena.participant(p)&&actor.arena.c.getItemStack("topReward."+(i+1))!=null)recipients.add(p);}}
    void giveTop(BobMob.Actor actor,Player p){if(actor.arena==null)return;var ranking=actor.life.damage.entrySet().stream().sorted(Map.Entry.<UUID,Double>comparingByValue().reversed().thenComparing(Map.Entry::getKey)).limit(3).toList();for(int i=0;i<ranking.size();i++)if(ranking.get(i).getKey().equals(p.getUniqueId())){ItemStack item=actor.arena.c.getItemStack("topReward."+(i+1));if(item!=null)advanced.deliver(actor,p,item.clone());}}
    boolean eligible(BobMob.Actor actor,Player p){if(actor.arena==null)return true;var a=actor.arena;if(!a.participant(p)&&advanced.contribution(actor,p.getUniqueId())<=0)return false;double total=advanced.contributors(actor).stream().mapToDouble(id->advanced.contribution(actor,id)).sum();double contribution=advanced.contribution(actor,p.getUniqueId());if(a.n("minDamage",0,0,100)>0&&(total<=0||contribution*100/total<a.n("minDamage",0,0,100)))return false;int limit=a.n("dailyLimit",0,0,100);String day=java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();int weekly=a.n("weeklyLimit",0,0,700);
        return (limit==0||a.c.getInt("daily."+p.getUniqueId()+"."+day)<limit)
            &&(weekly==0||a.c.getInt("weekly."+p.getUniqueId()+"."+week())<weekly);}
    String week(){return java.time.LocalDate.now(java.time.ZoneOffset.UTC).with(java.time.DayOfWeek.MONDAY).toString();}
    void rewarded(BobMob.Actor actor,Player p){if(actor.arena==null)return;var a=actor.arena;String day=java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString(),root="daily."+p.getUniqueId();int count=a.c.getInt(root+"."+day);a.c.set(root,null);a.c.set(root+"."+day,count+1);
        String wk="weekly."+p.getUniqueId(),date=week();int old=a.c.getInt(wk+"."+date);
        a.c.set(wk,null);a.c.set(wk+"."+date,old+1);save();}
}
