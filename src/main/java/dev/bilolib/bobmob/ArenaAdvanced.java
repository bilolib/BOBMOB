package dev.bilolib.bobmob;

import java.util.*;
import dev.bilolib.bobmob.BobMob.Actor;
import java.util.concurrent.ConcurrentHashMap;
import java.nio.file.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.Vector;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import static dev.bilolib.bobmob.BobMob.*;

/** Optional encounter extensions. All runtime state is confined to the server thread. */
final class ArenaAdvanced implements Listener {
    final Arenas ar; final BobMob b; final VisualSkills visual;
    final Map<Arenas.Arena,Run> runs=new IdentityHashMap<>();
    final Map<UUID,TextInput> input=new ConcurrentHashMap<>();
    final Map<UUID,Location> respawns=new HashMap<>();
    final Map<UUID,Arenas.Arena> climate=new HashMap<>();
    final Map<Arenas.Arena,TextDisplay> holograms=new IdentityHashMap<>();
    final Map<TextDisplay,Arenas.Arena> indicators=new HashMap<>();
    final Map<UUID,HealCredit> healingCredits=new HashMap<>();
    record HealCredit(Arenas.Arena arena,Run run,UUID caster,int tick){}
    final YamlConfiguration watching=new YamlConfiguration(); final Path watchFile; boolean watchWritable=true;
    boolean isWatching(Player p){return watching.contains(p.getUniqueId().toString()+".mode");}
    boolean saveWatch(){if(!watchWritable)return false;try{writeConfigFile(watching,watchFile);return true;}catch(Exception e){b.getLogger().warning("arena-watch.yml: "+e);return false;}}
    boolean restoreWatcher(Player p){String key=p.getUniqueId().toString();if(!isWatching(p))return true;GameMode mode;try{mode=GameMode.valueOf(watching.getString(key+".mode","SURVIVAL"));}catch(Exception e){mode=GameMode.SURVIVAL;}Location loc=null;try{loc=watching.getLocation(key+".return");}catch(Exception ignored){}String old=watching.saveToString();watching.set(key,null);if(loc==null||loc.getWorld()==null)loc=p.getWorld().getSpawnLocation();if(!p.teleport(loc)){try{watching.loadFromString(old);}catch(Exception ignored){}return false;}p.setGameMode(mode);if(p.getGameMode()!=mode){try{watching.loadFromString(old);}catch(Exception ignored){}return false;}p.saveData();if(!saveWatch())b.getLogger().warning("Watcher restored; recovery file could not be updated: "+p.getUniqueId());return true;}
    boolean watch(Player p,Arenas.Arena a,Location loc){if(!watchWritable||isWatching(p)||p.isDead()||!a.inside(loc)||p.getGameMode()==GameMode.SPECTATOR||deny(a,p))return false;String k=p.getUniqueId().toString();watching.set(k+".mode",p.getGameMode().name());watching.set(k+".return",p.getLocation());watching.set(k+".arena",a.id);if(!saveWatch()){watching.set(k,null);return false;}p.setGameMode(GameMode.SPECTATOR);if(p.getGameMode()!=GameMode.SPECTATOR||!p.teleport(loc)){restoreWatcher(p);return false;}p.saveData();p.sendMessage(Component.text(l("İzleme modu. Çıkış: /bobmob leave ","Viewing mode. Exit: /bobmob leave ")+a.id,NamedTextColor.GREEN));return true;}
    boolean watchBoundary(Player p,Location to){if(!isWatching(p))return false;var a=ar.all.get(watching.getString(p.getUniqueId()+".arena",""));return to==null||a==null||!a.inside(to);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void watchMove(PlayerMoveEvent e){if(watchBoundary(e.getPlayer(),e.getTo()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void watchTeleport(PlayerTeleportEvent e){if(watchBoundary(e.getPlayer(),e.getTo()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void watchMode(PlayerGameModeChangeEvent e){if(isWatching(e.getPlayer())&&e.getNewGameMode()!=GameMode.SPECTATOR)e.setCancelled(true);}
    @EventHandler public void watchJoin(PlayerJoinEvent e){if(isWatching(e.getPlayer()))Bukkit.getScheduler().runTask(b,()->restoreWatcher(e.getPlayer()));}

    final Random rng=new Random();
    final YamlConfiguration mailbox=new YamlConfiguration(); boolean mailWritable=true;
    final Path mailFile;
    record Loot(Location at,List<ItemStack> items,int xp){}
    final Map<EntityDeathEvent,Loot> captured=new WeakHashMap<>();
    final Set<Runnable> pending=new LinkedHashSet<>();
    Actor collecting; List<Runnable> collected; long releaseAt;
    void later(Runnable task,int ticks){pending.add(task);Bukkit.getScheduler().runTaskLater(b,()->{if(pending.remove(task))task.run();},Math.max(1,ticks));}
    boolean deferLoot(Actor a){return a.arena!=null&&!a.arenaAdd&&(on(a.arena,"deathDelay")||on(a.arena,"rewardChest"));}
    void captureLoot(Actor a,EntityDeathEvent e){if(!deferLoot(a))return;captured.put(e,new Loot(a.body.getLocation().clone(),e.getDrops().stream().map(ItemStack::clone).toList(),e.getDroppedExp()));e.getDrops().clear();e.setDroppedExp(0);}
    void delayLoot(Actor a,EntityDeathEvent e){
        Loot loot=captured.remove(e);List<Runnable> actions=new ArrayList<>();
        boolean chest=on(a.arena,"rewardChest"),delay=on(a.arena,"deathDelay");
        Player recipient=a.body.getKiller();if(recipient!=null&&!ar.eligible(a,recipient))recipient=null;
        if(recipient==null&&chest)recipient=contributors(a).stream().sorted(Comparator.comparingDouble((UUID id)->contribution(a,id)).reversed()).map(Bukkit::getPlayer).filter(Objects::nonNull).filter(p->ar.eligible(a,p)).findFirst().orElse(null);
        final UUID owner=recipient==null?null:recipient.getUniqueId();
        collecting=a;collected=actions;releaseAt=System.currentTimeMillis()+(delay?Math.max(1,a.end-b.tick)*50L:0);try{b.rewards.finish(a,loot==null?e.getDroppedExp():loot.xp());}finally{collecting=null;collected=null;releaseAt=0;}
        if(loot!=null&&chest&&owner!=null){for(ItemStack item:loot.items())store(owner,item,System.currentTimeMillis()+(delay?Math.max(1,a.end-b.tick)*50L:0),loot.at());loot=new Loot(loot.at(),List.of(),loot.xp());}
        final Loot finalLoot=loot;
        if(finalLoot!=null)actions.add(()->{Location pos=finalLoot.at();if(!pos.getWorld().isChunkLoaded(pos.getBlockX()>>4,pos.getBlockZ()>>4))pos.getChunk().load();for(ItemStack item:finalLoot.items())if(chest&&owner!=null){Player p=Bukkit.getPlayer(owner);if(p!=null)queue(p,item);else queueOffline(owner,item,pos);}else pos.getWorld().dropItemNaturally(pos,item);if(finalLoot.xp()>0)pos.getWorld().spawn(pos,ExperienceOrb.class,x->x.setExperience(finalLoot.xp()));});
        Runnable delivery=()->{for(Runnable action:actions)try{action.run();}catch(Exception ex){b.getLogger().warning("Arena loot delivery: "+ex);}};
        later(delivery,delay?Math.max(1,a.end-b.tick):1);
    }

    record TextInput(Arenas.Arena arena,Field field,Runnable back){}
    static final class Skills {
        final Map<String,Integer> cooldowns=new HashMap<>();
        String last=""; int chainUntil; int next,combo; Cast cast; UUID castVictim,meleeTarget; int meleeTick=-100;
    }
    Skills skills(Actor actor){
        if(actor.skills==null)actor.skills=new Skills();
        return actor.skills;
    }
    static final class Run {
        int wave,revives,spawnUntil,nextWave; boolean waveActive;
        final Map<UUID,Double> tank=new HashMap<>(),heal=new HashMap<>();
    }
    record Cast(Actor owner,String type,Location origin,Vector direction,List<Location> centers,int due,int phase,String ability,int range,int height,int damage,UUID target){}
    record Field(String key,String tr,String en,int def,int min,int max,String text) {
        boolean numeric(){return text==null;}
    }
    ArenaAdvanced(Arenas ar){this.ar=ar;this.b=ar.b;this.visual=new VisualSkills(this);mailFile=b.storage("arena-rewards.yml");watchFile=b.storage("arena-watch.yml");if(Files.exists(watchFile))try{watching.load(watchFile.toFile());}catch(Exception ex){watchWritable=false;b.getLogger().severe("arena-watch.yml: "+ex);}if(Files.exists(mailFile))try{mailbox.load(mailFile.toFile());}catch(Exception e){mailWritable=false;b.getLogger().severe("arena-rewards.yml: "+e);}}
    String l(String tr,String en){return b.languages.current().equals("tr")?tr:en;}
    int n(Arenas.Arena a,String k,int d,int min,int max){return a.n("advanced."+k,d,min,max);}
    boolean on(Arenas.Arena a,String k){return a.on("advanced."+k,false);}
    String s(Arenas.Arena a,String k,String d){return a.c.getString("advanced."+k,d);}
    Run run(Arenas.Arena a){return runs.computeIfAbsent(a,x->new Run());}
    void clear(Arenas.Arena a){visual.clear(a);for(TextDisplay d:new ArrayList<>(indicators.keySet()))if(indicators.get(d)==a){indicators.remove(d);d.remove();}runs.remove(a);removeHologram(a);for(var e:new ArrayList<>(climate.entrySet()))if(e.getValue()==a){Player p=Bukkit.getPlayer(e.getKey());if(p!=null)resetClimate(p);climate.remove(e.getKey());}}
    void restoreWatchers(){for(Player p:Bukkit.getOnlinePlayers())if(isWatching(p))try{restoreWatcher(p);}catch(Exception ex){b.getLogger().warning("Watcher recovery: "+ex);}}
    void close(){restoreWatchers();for(Runnable task:new ArrayList<>(pending)){pending.remove(task);try{task.run();}catch(Exception ex){b.getLogger().warning("Pending loot: "+ex);}}for(Arenas.Arena a:new ArrayList<>(ar.all.values()))clear(a);for(TextDisplay d:indicators.keySet())d.remove();indicators.clear();input.clear();respawns.clear();healingCredits.clear();}
    void resetClimate(Player p){p.resetPlayerTime();p.resetPlayerWeather();}
    boolean open(Arenas.Arena a){int start=n(a,"openHour",0,0,23),end=n(a,"closeHour",0,0,23),hour=java.time.ZonedDateTime.now(java.time.ZoneId.systemDefault()).getHour();return ArenaRules.open(hour,start,end);}
    boolean allowed(Arenas.Arena a,Player p){if(p.hasPermission("bobmob.admin"))return true;String perm=s(a,"permission","");String item=s(a,"entryItem","");Material m=item.isBlank()?null:Material.matchMaterial(item);return (perm.isBlank()||p.hasPermission(perm))&&(item.isBlank()||m!=null&&p.getInventory().contains(m,n(a,"entryAmount",1,1,64)));}
    boolean deny(Arenas.Arena a,Player p){return !open(a)||!allowed(a,p);}
    boolean capacity(Arenas.Arena a){return ar.all.values().stream().mapToInt(Arenas.Arena::bossCount).sum()-a.bossCount()+1+a.companionIds().size()<=Math.clamp(b.getConfig().getInt("arena-limits.bosses",16),1,128);}
    int addLimit(Arenas.Arena a){long total=ar.all.values().stream().mapToLong(x->x.adds.size()).sum();return ArenaRules.slots(a.adds.size(),n(a,"addLimit",12,1,48),total,Math.clamp(b.getConfig().getInt("arena-limits.adds",96),1,512));}
    double hp(Arenas.Arena a){return n(a,"hpPercent",100,1,500)/100d;}
    double power(Arenas.Arena a){return n(a,"damagePercent",100,0,500)/100d;}
    void spawned(Arenas.Arena a){Run r=run(a);r.spawnUntil=b.tick+n(a,"spawnTicks",0,0,400);skills(a.boss).next=r.spawnUntil+20;
        int delay=26;
        for(var companion:a.companions){skills(companion).next=r.spawnUntil+delay;delay+=6;}
        if(r.spawnUntil>b.tick){a.boss.play("spawn");a.boss.end=r.spawnUntil;}removeHologram(a);}
    boolean paused(Actor a){if(a.arena==null||a.arenaAdd)return false;Run r=run(a.arena);return b.tick<r.spawnUntil||r.waveActive||r.wave<n(a.arena,"waves",0,0,12);}
    void combatTick(){visual.begin();for(var a:ar.all.values())if(a.alive()&&a.enabled()&&a.ready())try{tick(a);}catch(Exception e){b.getLogger().warning("Arena skill "+a.id+": "+e.getMessage());interrupt(a);}}
    void tick(Arenas.Arena a){
        Run r=run(a);
        var participants=b.tick<r.spawnUntil?List.<Player>of():a.players();
        if(participants.isEmpty()){interrupt(a);return;}
        int waves=n(a,"waves",0,0,12);if(r.wave<waves){if(r.waveActive&&!a.adds.isEmpty()||b.tick<r.nextWave)return;r.nextWave=b.tick+20;r.waveActive=false;int before=a.adds.size();ar.summon(a.boss,n(a,"waveSize",3,1,24));if(a.adds.size()>before){r.wave++;r.waveActive=true;for(Player p:a.players())p.sendActionBar(Component.text(l("Dalga ","Wave ")+r.wave+"/"+waves,NamedTextColor.GOLD));return;}return;}
        if(r.waveActive){if(!a.adds.isEmpty())return;r.waveActive=false;}
        decide(a,a.boss,participants);
        for(Actor companion:a.companions)if(a.liveCompanion(companion))decide(a,companion,participants);
    }
    void interrupt(Arenas.Arena a){
        if(a.boss!=null)interrupt(a.boss);
        for(var companion:a.companions)interrupt(companion);
    }
    void interrupt(Actor actor){
        visual.cancel(actor);
        if(actor.skills!=null){actor.skills.cast=null;actor.skills.meleeTarget=null;}
    }
    void decide(Arenas.Arena a,Actor caster,List<Player> participants){
        if(b.tick<caster.stunnedUntil||visual.busy(caster)||!Burrow.normalSkills(caster))return;
        if(caster.arenaCompanion)caster.life.phase=a.boss.life.phase;
        Skills r=skills(caster);
        try{castTick(a,caster,participants,r);}
        catch(RuntimeException ex){
            interrupt(caster);r.next=b.tick+100;
            b.getLogger().warning("Arena skill "+a.id+" / "+caster.model.id+" • "+ex);
        }
    }
    void castTick(Arenas.Arena a,Actor caster,List<Player> participants,Skills r){
        if(r.cast!=null){
            Cast c=r.cast;
            if(c.phase()!=caster.life.phase||(!Flight.skillAllowed(caster,c.type())||!Burrow.skillAllowed(caster,c.type()))||!MobAbilities.castAllowed(this,a,c)){r.cast=null;return;}

            var aim=new Aim(caster,participants);
            Player victim=c.type().equals("melee")?Bukkit.getPlayer(r.castVictim):null;
            boolean fixed=caster.spec.getBoolean("combat.warn",true)&&Set.of("dash","laser","leap","meteor").contains(c.type());
            var targets=aim.targets(c.type(),c.ability(),victim,fixed&&!c.type().equals("meteor")?c.target():null);
            if(targets.isEmpty()||!MobSkillSettings.conditions(this,caster,c.type(),c.ability(),participants.size())){
                r.cast=null;r.next=b.tick+2;
                return;
            }
            if(!Burrow.enabled(caster)&&!Flight.inAir(caster)&&b.tick<c.due()&&(c.due()-b.tick)%10==0)b.combat.warn(c);
            if(b.tick>=c.due()){
                r.cast=null;
                // Keep announced target positions fixed after the windup starts.
                r.last=c.ability();r.chainUntil=b.tick+90;
                visual.start(a,fixed||c.type().equals("melee")?c:aim.cast(c.type(),c.ability(),targets,c.due()));
            }
            return;
        }
        if(b.tick<r.next&&r.meleeTarget==null)return;
        r.next=b.tick+10;
        Player melee=VisualSkillMath.recentMelee(b.tick,r.meleeTick,r.meleeTarget!=null)?Bukkit.getPlayer(r.meleeTarget):null;
        r.meleeTarget=null;
        var cfg=caster.spec;
        var enabled=MobAbilities.enabled(b,caster.spec);
        if(enabled.isEmpty())return;
        Aim aim=null;
        int best=-1;
        var choices=new ArrayList<Cast>();
        for(String id:enabled){
            String type=MobAbilities.type(cfg,id);
            if(Burrow.enabled(caster)&&id.equals(cfg.getString("burrow.poisonSkill","")))continue;
            if((!Flight.skillAllowed(caster,type)||!Burrow.skillAllowed(caster,type))||r.cooldowns.getOrDefault(id,0)>b.tick||type.equals("melee")&&melee==null
                ||!MobSkillSettings.conditions(this,caster,type,id,participants.size()))continue;
            if(aim==null)aim=new Aim(caster,participants);
            int score=effective(caster.spec,type,id,"priority",0,0,100);
            if(id.equals(r.last))score-=Math.min(35,score);
            if(b.tick<r.chainUntil&&id.equals(cfg.getString("combos."+r.last)))score+=310;
            if(type.equals("melee"))score+=202;
            else if(aim.close&&type.equals("slam"))score+=101;
            if(score<best)continue;
            var targets=aim.targets(type,id,melee);
            if(targets.isEmpty())continue;
            if(score>best){best=score;choices.clear();}
            int due=b.tick+Math.max(2,effective(caster.spec,type,id,"windup",type.equals("melee")?0:40,0,200));
            choices.add(aim.cast(type,id,targets,due));
        }
        if(choices.isEmpty())return; // No cast lock: normal pursuit and close attacks continue.
        Cast chosen=choices.get(Math.floorMod(r.combo++,choices.size()));
        String id=chosen.ability(),type=chosen.type();
        r.cooldowns.put(id,b.tick+20*effective(caster.spec,type,id,"cooldown",10,1,120));
        if(rng.nextInt(100)>=effective(caster.spec,type,id,"chance",100,0,100))return;
        r.castVictim=type.equals("melee")?melee.getUniqueId():null;
        r.cast=chosen;
        if(Set.of("projectile","tornado").contains(type))caster.body.setRotation(chosen.origin().clone().setDirection(chosen.direction()).getYaw(),0);
        if(!Burrow.enabled(caster)&&!Flight.inAir(caster))b.combat.warn(chosen);
    }
    record Contact(Player player,Location pos,double flat,double dy){}
    final class Aim {
        UUID primaryTarget;
        final Actor caster;
        final Location origin;
        final List<Contact> visible=new ArrayList<>();
        boolean close;
        Aim(Actor caster,List<Player> players){
            this.caster=caster;origin=caster.body.getLocation();
            for(Player p:players){
                Location pos=p.getLocation();
                if(pos.getWorld()!=origin.getWorld()||!caster.body.hasLineOfSight(p))continue;
                double x=pos.getX()-origin.getX(),z=pos.getZ()-origin.getZ(),dy=pos.getY()-origin.getY();
                double flat=x*x+z*z;
                visible.add(new Contact(p,pos,flat,dy));
                close|=BossTactics.near(flat,dy);
            }
            String mode=caster.arena.c.getString("target","nearest");
            visible.sort(Comparator.comparingDouble(t->switch(mode){
                case "highest_damage" -> -caster.arena.boss.life.damage.getOrDefault(t.player().getUniqueId(),0d);
                case "lowest_health" -> t.player().getHealth();
                default -> t.flat()+t.dy()*t.dy();
            }));
        }
        List<Location> targets(String type,String id,Player victim){return targets(type,id,victim,null);}
        List<Location> targets(String type,String id,Player victim,UUID only){
            if(visible.isEmpty()||(!Flight.skillAllowed(caster,type)||!Burrow.skillAllowed(caster,type))||close&&!BossTactics.closeSkill(type)&&!Flight.inAir(caster)&&!Burrow.enabled(caster))return List.of();
            var cfg=caster.spec;
            int activation=effective(caster.spec,type,id,"activationRange",0,0,128);
            int range=effective(caster.spec,type,id,"range",6,1,64);
            int height=effective(caster.spec,type,id,"height",5,1,32);
            int diameter=effective(caster.spec,type,id,"hitDiameter",(int)MobSkillSettings.defaultValue(cfg,id,type,"hitDiameter"),1,128);
            int travel=effective(caster.spec,type,id,"travelRange",20,1,64);
            int speed=effective(cfg,type,id,"moveSpeed",(int)MobSkillSettings.defaultValue(cfg,id,type,"moveSpeed"),0,12);
            var result=new ArrayList<Location>();
            for(var t:visible){
                if(only!=null&&!only.equals(t.player().getUniqueId()))continue;
                if(type.equals("melee")&&t.player()!=victim)continue;
                if(!fits(type,t.flat(),t.dy(),activation,range,height,diameter*.5,travel,speed))continue;
                if(!clearShot(type,t.pos(),speed,diameter*.5,range))continue;
                Location aim=t.pos();
                if(type.equals("projectile")||type.equals("dash")||type.equals("leap")){
                    var lead=t.player().getVelocity().setY(0).multiply(Math.min(6,Math.sqrt(t.flat())));
                    if(lead.lengthSquared()>2.25)lead.normalize().multiply(1.5);
                    var prediction=aim.clone().add(lead);
                    double px=prediction.getX()-origin.getX(),pz=prediction.getZ()-origin.getZ();
                    if(caster.arena.inside(prediction)
                        &&fits(type,px*px+pz*pz,prediction.getY()-origin.getY(),activation,range,height,diameter*.5,travel,speed)
                        &&clearShot(type,prediction,speed,diameter*.5,range))aim=prediction;
                }
                if(result.isEmpty())primaryTarget=t.player().getUniqueId();
                result.add(aim);
                if(!type.equals("meteor")||result.size()>=8)break;
            }
            return result;
        }
        boolean fits(String type,double flat,double dy,int activation,int range,int height,double radius,int travel,int speed){
            if(Flight.inAir(caster)){
                if(type.equals("projectile"))return FlightMath.projectileFits(flat,dy,activation,range,speed,radius);
                if(type.equals("leap")||type.equals("slam"))return FlightMath.diveFits(flat,dy,activation,range,radius,type.equals("slam"));
                if(type.equals("laser"))return FlightMath.projectileFits(flat,dy,activation,range,1,radius);
                if(type.equals("meteor"))return (activation==0||flat+dy*dy<=activation*(double)activation)&&flat<=range*(double)range;
            }
            return BossTactics.fits(type,close&&!Burrow.enabled(caster),flat,dy,activation,range,height,radius,travel,speed);
        }
        boolean clearShot(String type,Location target,int speed,double radius,int range){
            Location from;
            Location to;
            if(type.equals("projectile")||type.equals("tornado")){
                from=origin.clone().add(0,type.equals("projectile")?.9:0,0);
                to=target.clone();if(Flight.inAir(caster)&&type.equals("projectile"))to.add(0,.9,0);else to.setY(from.getY());
                if(speed==0)return from.distanceSquared(to)<=radius*radius&&passable(from);
            }else if(type.equals("laser")){
                from=caster.body.getEyeLocation();to=target.clone().add(0,.9,0);
                if(from.distanceSquared(to)>range*(double)range)return false;
            }else return true;
            var delta=to.toVector().subtract(from.toVector());
            double distance=delta.length();
            int samples=Math.max(1,(int)Math.ceil(distance/.2));
            for(int i=0;i<=samples;i++)if(!passable(from.clone().add(delta.clone().multiply(i/(double)samples))))return false;
            return true;
        }
        boolean passable(Location pos){return VisualSkills.loaded(pos)&&caster.arena.inside(pos)&&pos.getBlock().isPassable();}
        Cast cast(String type,String id,List<Location> centers,int due){
            var dir=centers.getFirst().toVector().subtract(origin.toVector()).setY(0);
            if(dir.lengthSquared()<.01)dir=new Vector(1,0,0);else dir.normalize();
            return new Cast(caster,type,origin,dir,centers,due,caster.life.phase,id,
                effective(caster.spec,type,id,"range",6,1,64),effective(caster.spec,type,id,"height",5,1,32),
                effective(caster.spec,type,id,"damage",type.equals("melee")?0:10,0,100),primaryTarget);
        }
    }
    Cast movingAim(Cast old,List<Player> players,boolean sameTarget){
        if(old.owner()==null)return old;
        var aim=new Aim(old.owner(),players);
        var targets=aim.targets(old.type(),old.ability(),null,sameTarget?old.target():null);
        return targets.isEmpty()?null:aim.cast(old.type(),old.ability(),targets,old.due());
    }
    /** Only confirmed normal attacks can trigger a melee-linked texture skill; skill damage never retriggers it. */
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void meleeSkillHit(EntityDamageByEntityEvent e){
        if(e.getCause()!=EntityDamageEvent.DamageCause.ENTITY_ATTACK||e.getFinalDamage()<=0||!(e.getEntity() instanceof Player p))return;
        Actor actor=b.sourceActor(e.getDamager());if(actor==null||actor.arena==null||actor.arenaAdd||!actor.arena.isCaster(actor)||visual.hitting(actor)||Burrow.ownHit(actor)||!Burrow.normalSkills(actor))return;
        var a=actor.arena;if(!a.alive()||!a.participant(p)||paused(actor)||visual.busy(actor))return;
        Skills r=skills(actor);if(r.cast!=null)return;
        var cfg=actor.spec;if(MobAbilities.enabled(b,cfg).stream().noneMatch(id->MobAbilities.type(cfg,id).equals("melee")))return;
        r.meleeTarget=p.getUniqueId();r.meleeTick=b.tick;
    }
    int effective(YamlConfiguration cfg,String type,String id,String key,int fallback,int min,int max){if(key.equals("height"))fallback=MobSkillSettings.heightDefault(cfg,id,type,fallback);return MobSkillSettings.number(cfg,id,key,fallback,min,max);}
    void damage(EntityDamageEvent e,Actor victim,Actor attacker){if(victim!=null&&victim.arena!=null&&!victim.arenaAdd&&!victim.arenaCompanion){var a=victim.arena;Run r=run(a);if(paused(victim)||on(a,"addShield")&&!a.adds.isEmpty()){e.setCancelled(true);return;}String key=switch(e.getCause()){case PROJECTILE->"arrowResist";case FIRE,FIRE_TICK,LAVA->"fireResist";case BLOCK_EXPLOSION,ENTITY_EXPLOSION->"blastResist";case MAGIC,POISON,WITHER->"magicResist";default->"";};if(!key.isEmpty())e.setDamage(e.getDamage()*(1-n(a,key,0,0,100)/100d));Entity src=e.getDamageSource().getCausingEntity();if(src instanceof Player p&&on(a,"weakPoint")&&p.getWorld()==victim.body.getWorld()){Vector back=victim.body.getLocation().getDirection().setY(0);Vector to=p.getLocation().toVector().subtract(victim.body.getLocation().toVector()).setY(0);if(back.lengthSquared()>.01&&to.lengthSquared()>.01&&back.normalize().dot(to.normalize())<-.5)e.setDamage(e.getDamage()*n(a,"weakPercent",150,100,400)/100d);}
        b.combat.hit(victim,e);if(e.isCancelled())return;
        if(e.getFinalDamage()>=victim.body.getHealth()&&r.revives<n(a,"revives",0,0,5)){e.setCancelled(true);r.revives++;interrupt(a);victim.body.setHealth(Math.max(1,victim.maximum()*n(a,"reviveHp",50,1,100)/100d));victim.play("spawn");r.spawnUntil=b.tick+20;return;}}
        if(attacker!=null&&attacker.arena!=null&&!attacker.arenaAdd&&e.getEntity() instanceof Player&&rng.nextInt(100)<n(attacker.arena,"critChance",0,0,100))e.setDamage(e.getDamage()*n(attacker.arena,"critPower",150,100,400)/100d);}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void recordDamage(EntityDamageEvent e){Actor v=b.sourceActor(e.getEntity());Actor src=b.sourceActor(e.getDamageSource().getCausingEntity());if(src!=null&&src.arena!=null&&e.getEntity() instanceof Player p&&src.arena.participant(p))run(src.arena).tank.merge(p.getUniqueId(),Math.min(p.getHealth(),e.getFinalDamage()),Double::sum);if(v!=null&&v.arena!=null&&on(v.arena,"damageText")&&e.getFinalDamage()>0&&indicators.size()<64){TextDisplay d=display(v.body.getLocation().add(0,v.body.getHeight()+.6,0),Component.text(String.format(Locale.ROOT,"-%.1f",e.getFinalDamage()),NamedTextColor.RED));indicators.put(d,v.arena);Bukkit.getScheduler().runTaskLater(b,()->{d.remove();indicators.remove(d);},15);}}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void splash(PotionSplashEvent e){if(!(e.getPotion().getShooter() instanceof Player caster)||e.getPotion().getEffects().stream().noneMatch(x->x.getType().equals(org.bukkit.potion.PotionEffectType.INSTANT_HEALTH)))return;for(var a:ar.all.values())if(a.alive()&&a.participant(caster)){for(LivingEntity target:e.getAffectedEntities())if(target instanceof Player p&&!p.equals(caster)&&a.participant(p)&&e.getIntensity(p)>0)healingCredits.put(p.getUniqueId(),new HealCredit(a,run(a),caster.getUniqueId(),b.tick));break;}}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void healing(EntityRegainHealthEvent e){if(!(e.getEntity() instanceof Player p)||e.getRegainReason()!=EntityRegainHealthEvent.RegainReason.MAGIC)return;HealCredit credit=healingCredits.remove(p.getUniqueId());if(credit!=null&&b.tick-credit.tick<=2&&runs.get(credit.arena)==credit.run&&credit.arena.alive()&&credit.arena.participant(p)){double amount=Math.max(0,Math.min(e.getAmount(),p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue()-p.getHealth()));credit.run.heal.merge(credit.caster,amount,Double::sum);}}
    double contribution(Actor actor,UUID id){var a=actor.arena;if(a==null)return actor.life.damage.getOrDefault(id,0d);Run r=run(a);return ArenaRules.weighted(actor.life.damage.getOrDefault(id,0d),r.tank.getOrDefault(id,0d),r.heal.getOrDefault(id,0d),n(a,"tankWeight",0,0,100),n(a,"healWeight",0,0,100));}
    Set<UUID> contributors(Actor actor){Set<UUID> ids=new HashSet<>(actor.life.damage.keySet());if(actor.arena!=null){Run r=run(actor.arena);ids.addAll(r.tank.keySet());ids.addAll(r.heal.keySet());}return ids;}
    TextDisplay display(Location l,Component text){return l.getWorld().spawn(l,TextDisplay.class,d->{d.setPersistent(false);d.setBillboard(Display.Billboard.CENTER);d.text(text);});}
    void removeHologram(Arenas.Arena a){TextDisplay d=holograms.remove(a);if(d!=null)d.remove();}
    void pulse(){healingCredits.values().removeIf(x->b.tick-x.tick>2);for(Player p:Bukkit.getOnlinePlayers())if(isWatching(p)){var a=ar.all.get(watching.getString(p.getUniqueId()+".arena",""));if(a==null||!a.enabled()||!open(a))restoreWatcher(p);}long now=System.currentTimeMillis();for(var a:ar.all.values()){if(a.enabled()&&a.ready()&&on(a,"hologram")&&a.readyAt()>now&&a.spawn()!=null&&a.world().isChunkLoaded(a.spawn().getBlockX()>>4,a.spawn().getBlockZ()>>4)){TextDisplay d=holograms.get(a);Component text=Component.text(a.bossName()+" • "+((a.readyAt()-now+999)/1000)+"s",NamedTextColor.GOLD);if(d==null||!d.isValid())holograms.put(a,display(a.spawn().add(0,2.4,0),text));else d.text(text);}else removeHologram(a);}
        for(Player p:Bukkit.getOnlinePlayers()){Arenas.Arena a=ar.all.values().stream().filter(x->x.enabled()&&x.inside(p.getLocation())&&(n(x,"visualTime",-1,-1,23999)>=0||!s(x,"weather","inherit").equals("inherit"))).findFirst().orElse(null);if(climate.get(p.getUniqueId())!=a){if(climate.remove(p.getUniqueId())!=null)resetClimate(p);if(a!=null){climate.put(p.getUniqueId(),a);int time=n(a,"visualTime",-1,-1,23999);if(time>=0)p.setPlayerTime(time,false);String w=s(a,"weather","inherit");if(!w.equals("inherit"))p.setPlayerWeather(w.equals("rain")?WeatherType.DOWNFALL:WeatherType.CLEAR);}}}}
    Location point(Arenas.Arena a,String key){try{return a.c.getLocation("advanced."+key);}catch(IllegalArgumentException e){return null;}}
    boolean protectedBlock(Location l){return ar.all.values().stream().anyMatch(a->a.enabled()&&on(a,"environmentProtect")&&a.inside(l));}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void explode(EntityExplodeEvent e){e.blockList().removeIf(x->protectedBlock(x.getLocation()));}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void explode(BlockExplodeEvent e){e.blockList().removeIf(x->protectedBlock(x.getLocation()));}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void flow(BlockFromToEvent e){if(protectedBlock(e.getBlock().getLocation())||protectedBlock(e.getToBlock().getLocation()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void piston(BlockPistonExtendEvent e){if(protectedBlock(e.getBlock().getLocation())||protectedBlock(e.getBlock().getRelative(e.getDirection()).getLocation())||e.getBlocks().stream().anyMatch(x->protectedBlock(x.getLocation())||protectedBlock(x.getRelative(e.getDirection()).getLocation())))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void piston(BlockPistonRetractEvent e){if(protectedBlock(e.getBlock().getLocation())||protectedBlock(e.getBlock().getRelative(e.getDirection()).getLocation())||e.getBlocks().stream().anyMatch(x->protectedBlock(x.getLocation())||protectedBlock(x.getRelative(e.getDirection()).getLocation())||protectedBlock(x.getRelative(e.getDirection().getOppositeFace()).getLocation())))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void bucket(PlayerBucketEmptyEvent e){if(protectedBlock(e.getBlock().getLocation()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void bucket(PlayerBucketFillEvent e){if(protectedBlock(e.getBlock().getLocation()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void potion(EntityPotionEffectEvent e){Actor actor=b.sourceActor(e.getEntity());if(actor==null||actor.arena==null||actor.arenaAdd||e.getNewEffect()==null)return;var type=e.getNewEffect().getType();if(Set.of(org.bukkit.potion.PotionEffectType.POISON,org.bukkit.potion.PotionEffectType.WITHER,org.bukkit.potion.PotionEffectType.SLOWNESS,org.bukkit.potion.PotionEffectType.WEAKNESS,org.bukkit.potion.PotionEffectType.BLINDNESS).contains(type)&&rng.nextInt(100)<n(actor.arena,"magicResist",0,0,100))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void command(PlayerCommandPreprocessEvent e){Player p=e.getPlayer();if(isWatching(p)){if(!e.getMessage().toLowerCase(Locale.ROOT).matches("/bobmob leave [a-z0-9_-]+"))e.setCancelled(true);return;}if(p.hasPermission("bobmob.admin"))return;String cmd=e.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);String base=cmd.substring(cmd.lastIndexOf(':')+1);for(var a:ar.all.values())if(a.enabled()&&a.inside(p.getLocation())&&Arrays.stream(s(a,"blockedCommands","").toLowerCase(Locale.ROOT).split("[, ]+")).anyMatch(x->x.equals(cmd)||x.equals(base))){e.setCancelled(true);p.sendMessage(Component.text(l("Bu komut arenada kapalı.","This command is blocked in the arena."),NamedTextColor.RED));return;}}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void death(PlayerDeathEvent e){for(var a:ar.all.values())if(a.enabled()&&a.inside(e.getEntity().getLocation())){Location p=point(a,"respawnPoint");if(p!=null)respawns.put(e.getEntity().getUniqueId(),p);break;}}
    @EventHandler public void respawn(PlayerRespawnEvent e){Location p=respawns.remove(e.getPlayer().getUniqueId());if(p!=null&&p.getWorld()!=null)e.setRespawnLocation(p);}
    @EventHandler public void quit(PlayerQuitEvent e){if(isWatching(e.getPlayer()))restoreWatcher(e.getPlayer());input.remove(e.getPlayer().getUniqueId());if(climate.remove(e.getPlayer().getUniqueId())!=null)resetClimate(e.getPlayer());}
    boolean saveMail(){if(!mailWritable)return false;try{Path temp=mailFile.resolveSibling("arena-rewards.yml.tmp");Files.writeString(temp,mailbox.saveToString());try(var channel=java.nio.channels.FileChannel.open(temp,StandardOpenOption.WRITE)){channel.force(true);}try{Files.move(temp,mailFile,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException ex){Files.move(temp,mailFile,StandardCopyOption.REPLACE_EXISTING);}return true;}catch(Exception e){b.getLogger().severe("arena-rewards.yml: "+e);return false;}}
    boolean store(UUID id,ItemStack item,long available,Location fallback){String k=id+"."+UUID.randomUUID();mailbox.set(k,item.clone());mailbox.set("_release."+k,available);if(!saveMail()){mailbox.set(k,null);mailbox.set("_release."+k,null);fallback.getWorld().dropItemNaturally(fallback,item);return false;}return true;}
    void queueOffline(UUID id,ItemStack item,Location fallback){store(id,item,0,fallback);}
    void queue(Player p,ItemStack item){if(store(p.getUniqueId(),item,0,p.getLocation()))p.sendMessage(Component.text(l("Ödül sandığı: /bobmob rewards","Reward chest: /bobmob rewards"),NamedTextColor.GREEN));}
    void deliver(Actor a,Player p,ItemStack item){if(collecting==a&&collected!=null){if(store(p.getUniqueId(),item,releaseAt,p.getLocation()))p.sendMessage(l("Ödül kaydedildi: /bobmob rewards","Reward saved: /bobmob rewards"));return;}if(a.arena!=null&&on(a.arena,"rewardChest")){queue(p,item);return;}for(ItemStack rest:p.getInventory().addItem(item).values())if(a.arena!=null&&on(a.arena,"pendingRewards"))queue(p,rest);else p.getWorld().dropItemNaturally(p.getLocation(),rest);}
    org.bukkit.NamespacedKey receiptKey(){return new org.bukkit.NamespacedKey(b,"reward_receipt");}
    boolean receipt(ItemStack item,String key){return item!=null&&item.hasItemMeta()&&key.equals(item.getItemMeta().getPersistentDataContainer().get(receiptKey(),org.bukkit.persistence.PersistentDataType.STRING));}
    void stripReceipt(ItemStack item){if(item!=null&&item.hasItemMeta())item.editMeta(m->m.getPersistentDataContainer().remove(receiptKey()));}
    void recoverClaims(Player p){String root=p.getUniqueId().toString();var section=mailbox.getConfigurationSection("_claim."+root);if(section==null)return;for(String key:new ArrayList<>(section.getKeys(false))){String k=root+"."+key;int foundSlot=-1;ItemStack[] contents=p.getInventory().getStorageContents();for(int i=0;i<contents.length;i++)if(receipt(contents[i],k)){foundSlot=i;break;}ItemStack found=foundSlot<0?null:contents[foundSlot];if(found!=null){ItemStack previous=mailbox.getItemStack(k);long release=mailbox.getLong("_release."+k);mailbox.set(k,null);mailbox.set("_release."+k,null);mailbox.set("_claim."+k,null);if(saveMail()){stripReceipt(found);p.getInventory().setItem(foundSlot,found);p.saveData();}else{mailbox.set(k,previous);mailbox.set("_release."+k,release);mailbox.set("_claim."+k,true);p.getInventory().setItem(foundSlot,null);p.saveData();}}else{mailbox.set("_claim."+k,null);if(!saveMail())mailbox.set("_claim."+k,true);}}}
    @EventHandler public void recoverJoin(PlayerJoinEvent e){recoverClaims(e.getPlayer());}
    void claimOne(Player p,String k,int pg){recoverClaims(p);ItemStack item=mailbox.getItemStack(k);if(item==null||mailbox.getBoolean("_claim."+k)||mailbox.getLong("_release."+k)>System.currentTimeMillis())return;int slot=p.getInventory().firstEmpty();if(slot<0){p.sendMessage(l("Ödül için boş bir envanter yuvası gerekli.","An empty inventory slot is required for this reward."));return;}mailbox.set("_claim."+k,true);if(!saveMail()){mailbox.set("_claim."+k,null);return;}ItemStack copy=item.clone();copy.editMeta(m->m.getPersistentDataContainer().set(receiptKey(),org.bukkit.persistence.PersistentDataType.STRING,k));p.getInventory().setItem(slot,copy);p.saveData();recoverClaims(p);claim(p,pg);}
    void claim(Player p,int page){recoverClaims(p);String root=p.getUniqueId().toString();ConfigurationSection section=mailbox.getConfigurationSection(root);var keys=section==null?List.<String>of():new ArrayList<>(section.getKeys(false));int pg=Math.clamp(page,0,last(keys.size()));Menu ui=b.grid(l("Ödül sandığı","Reward chest"),Material.CHEST,keys.size(),pg,n->claim(p,n));ui.permission="bobmob.rewards";var view=keys.stream().skip(pg*PAGE).limit(PAGE).toList();for(int i=0;i<view.size();i++){String k=root+"."+view.get(i);ItemStack item=mailbox.getItemStack(k);if(item==null)continue;boolean ready=mailbox.getLong("_release."+k)<=System.currentTimeMillis();ui.button(slot(i,view.size()),ready?item.getType():Material.CLOCK,item.getType()+" x"+item.getAmount(),ready?()->claimOne(p,k,pg):null,ready?l("Teslim al","Claim"):l("Animasyon bitiyor...","Animation finishing..."));}ui.button(49,Material.BARRIER,l("Kapat","Close"),p::closeInventory);p.openInventory(ui.inv);}
    void dispatchReward(Actor a,String command){if(collecting==a&&collected!=null)collected.add(()->Bukkit.dispatchCommand(Bukkit.getConsoleSender(),command));else b.rewards.dispatch(command);}
    void bonuses(Actor actor,Player p){var a=actor.arena;if(a==null)return;String key="advanced.firstClaims."+p.getUniqueId();ItemStack first=a.c.getItemStack("advanced.firstReward");if(first!=null&&!a.c.getBoolean(key)){a.c.set(key,true);if(ar.save())deliver(actor,p,first.clone());else a.c.set(key,null);}ItemStack bonus=a.c.getItemStack("advanced.difficultyReward");if(bonus!=null){int left=ArenaRules.bonus(bonus.getAmount(),n(a,"rewardPercent",100,0,300));while(left>0){int count=Math.min(left,bonus.getMaxStackSize());deliver(actor,p,bonus.asQuantity(count));left-=count;}}}
    static Field num(String k,String tr,String en,int d,int min,int max){return new Field(k,tr,en,d,min,max,null);}
    static Field txt(String k,String tr,String en,String d){return new Field(k,tr,en,0,0,0,d);}
    static final Field[][] FIELDS={
        {num("revives","Dirilme sayısı","Revives",0,0,5),num("reviveHp","Dirilme canı (%)","Revive HP (%)",50,1,100),num("critChance","Kritik ihtimali (%)","Critical chance (%)",0,0,100),num("critPower","Kritik hasarı (%)","Critical damage (%)",150,100,400),num("weakPercent","Zayıf nokta hasarı (%)","Weak point damage (%)",150,100,400),num("arrowResist","Mermi direnci (%)","Projectile resistance (%)",0,0,100),num("fireResist","Ateş direnci (%)","Fire resistance (%)",0,0,100),num("blastResist","Patlama direnci (%)","Explosion resistance (%)",0,0,100),num("magicResist","Büyü direnci (%)","Magic resistance (%)",0,0,100)},
        {txt("summonModels","Yardımcı mob ID listesi","Minion model IDs",""),num("waves","Dalga sayısı","Wave count",0,0,12),num("waveSize","Dalga mob sayısı","Mobs per wave",3,1,24),num("addLimit","Yardımcı mob sınırı","Minion limit",12,1,48),num("hpPercent","Boss canı (%)","Boss health (%)",100,1,500),num("damagePercent","Boss hasarı (%)","Boss damage (%)",100,0,500),num("speedPercent","Boss hızı (%)","Boss speed (%)",100,25,300),num("rewardPercent","Ek ödül miktarı (%)","Bonus reward amount (%)",100,0,300)},
        {txt("permission","Giriş izni","Entry permission",""),txt("entryItem","Giriş eşyası (materyal)","Entry item (material)",""),num("entryAmount","Giriş eşya miktarı","Entry item amount",1,1,64),txt("blockedCommands","Engellenen komutlar","Blocked commands",""),num("openHour","Açılış saati (0–23)","Opening hour (0–23)",0,0,23),num("closeHour","Kapanış saati (0–23)","Closing hour (0–23)",0,0,23),num("visualTime","Görsel saat (-1: dünya)","Visual time (-1: world)",-1,-1,23999),txt("weather","Hava: inherit/clear/rain","Weather: inherit/clear/rain","inherit")},
        {num("tankWeight","Tanklama katkısı (%)","Tanking weight (%)",0,0,100),num("healWeight","İyileştirme katkısı (%)","Healing weight (%)",0,0,100),num("spawnTicks","Doğuş süresi (tick)","Spawn duration (ticks)",0,0,400),num("musicVolume","Müzik sesi (%)","Music volume (%)",65,0,100),num("musicRange","Müzik mesafesi (0: arena)","Music range (0: arena)",0,0,256)}
    };
    String title(int group){return switch(group){case 0->l("Dirençler ve savaş kuralları","Resistances and combat rules");case 1->l("Dalgalar ve zorluk","Waves and difficulty");case 2->l("Giriş ve çevre","Access and environment");default->l("Ödül ve görseller","Rewards and visuals");};}
    void menu(Player p,Arenas.Arena a){if(!ar.current(a))return;Menu ui=b.hub.panel(l("Gelişmiş arena","Advanced arena"),Material.COMPARATOR,()->ar.edit(p,a));for(int i=0;i<4;i++){int g=i;ui.button(10+i*2,Material.BOOK,title(g),()->group(p,a,g,0));}ui.button(42,Material.DRAGON_HEAD,l("Çoklu boss","Multiple bosses"),()->companions(p,a));ui.button(21,Material.COMPASS,l("Konumlar","Locations"),()->points(p,a));ui.button(23,Material.WRITABLE_BOOK,l("Şablonlar","Presets"),()->presets(p,a));ui.button(25,Material.PAPER,l("Canlı kontrol / hata analizi","Live debug / validation"),()->debug(p,a));ui.button(30,Material.ENDER_CHEST,l("Dışa aktar","Export"),()->transfer(p,a,false));ui.button(34,Material.COMPARATOR,l("Sunucu limitleri","Server limits"),()->global(p,a));ui.button(32,Material.CHEST,l("İçe aktar","Import"),()->b.hub.confirm(p,l("Gelişmiş ayarları içe aktar?","Import advanced settings?"),()->transfer(p,a,true),()->menu(p,a),false));p.openInventory(ui.inv);}
    void promptNumber(Player p,Arenas.Arena a,String key,String title,int min,int max,Runnable back){ar.inputs.remove(p.getUniqueId());b.extra.inputs.remove(p.getUniqueId());input.put(p.getUniqueId(),new TextInput(a,num(key,title,title,0,min,max),back));p.closeInventory();p.sendMessage(Component.text(l("Değer yaz: ","Enter value: ")+min+" – "+max,NamedTextColor.GREEN));}
    void global(Player p,Arenas.Arena a){Menu ui=b.hub.panel(l("Sunucu limitleri","Server limits"),Material.COMPARATOR,()->menu(p,a));ui.button(11,Material.DRAGON_HEAD,l("Aktif boss sınırı","Active boss limit")+" • "+b.getConfig().getInt("arena-limits.bosses",16),()->promptNumber(p,a,"global:arena-limits.bosses",l("Boss sınırı","Boss limit"),1,128,()->global(p,a)));ui.button(15,Material.ZOMBIE_SPAWN_EGG,l("Yardımcı mob sınırı","Global minion limit")+" • "+b.getConfig().getInt("arena-limits.adds",96),()->promptNumber(p,a,"global:arena-limits.adds",l("Mob sınırı","Mob limit"),1,512,()->global(p,a)));p.openInventory(ui.inv);}
    void companions(Player p,Arenas.Arena a){if(!ar.current(a))return;var ui=b.hub.panel(l("Çoklu boss","Multiple bosses"),Material.DRAGON_HEAD,()->menu(p,a));ui.button(20,Material.DRAGON_HEAD,l("Ek bosslar","Additional bosses")+" • "+String.join(", ",a.companionIds()),()->b.extra.prompt(p,v->{if(!ar.current(a))return;String text=v.equalsIgnoreCase("clear")?"":v;var ids=Arrays.stream(text.split("[, ]+")).filter(x->!x.isBlank()).toList();if(ids.size()>3||ids.stream().anyMatch(x->!ar.validCompanion(x)))throw new IllegalArgumentException("boss ID");ar.change(p,a,Map.of("advanced.companions",String.join(",",ids)),true);},()->companions(p,a),l("En fazla 3 boss ID (clear: temizle)","Up to 3 boss IDs (clear: reset)")+" • "+String.join(", ",b.models.keySet().stream().filter(ar::validCompanion).toList())));ui.button(24,Material.GHAST_TEAR,l("Yakındaki bosslara iyileştirme / sn","Nearby boss healing / s")+" • "+a.n("advanced.companionHeal",0,0,100),()->b.extra.prompt(p,v->{if(!ar.current(a))return;int n=Integer.parseInt(v);if(n<0||n>100)throw new IllegalArgumentException("0–100");ar.change(p,a,Map.of("advanced.companionHeal",n),false);},()->companions(p,a),"0–100"));p.openInventory(ui.inv);}
    void group(Player p,Arenas.Arena a,int g,int page){if(!ar.current(a))return;var fields=FIELDS[g];Menu ui=b.grid(title(g),Material.BOOK,fields.length,page,n->group(p,a,g,n));ui.button(49,Material.ARROW,l("Geri","Back"),()->menu(p,a));int count=Math.min(PAGE,fields.length-page*PAGE);for(int i=0;i<count;i++){Field f=fields[page*PAGE+i];String value=f.numeric()?String.valueOf(n(a,f.key,f.def,f.min,f.max)):s(a,f.key,f.text);ui.button(slot(i,count),f.numeric()?Material.CLOCK:Material.PAPER,l(f.tr,f.en)+" • "+(value.isBlank()?"-":value),()->{ar.inputs.remove(p.getUniqueId());b.extra.inputs.remove(p.getUniqueId());input.put(p.getUniqueId(),new TextInput(a,f,()->group(p,a,g,page)));p.closeInventory();p.sendMessage(Component.text(f.numeric()?l("Değer yaz: ","Enter value: ")+f.min+" – "+f.max:l("Değer yaz; clear = temizle","Enter value; clear = reset"),NamedTextColor.GREEN));},l("Tıkla ve sohbete yaz","Click and type in chat"));}
        // Bottom row is separate from the main grid; use a dedicated toggles page.
        ui.button(47,Material.LEVER,l("Aç/kapat ve eşya ayarları","Toggles and item settings"),()->toggles(p,a,g));p.openInventory(ui.inv);}
    void toggle(Player p,Arenas.Arena a,Menu ui,int slot,String k,String tr,String en,Runnable back){boolean old=on(a,k);ui.button(slot,old?Material.LIME_DYE:Material.RED_DYE,l(tr,en)+" • "+ar.t(old?"on":"off"),()->{ar.change(p,a,Map.of("advanced."+k,!old),false);back.run();});ui.highlight(slot,old);}
    void item(Player p,Arenas.Arena a,Menu ui,int slot,String k,String tr,String en,Runnable back){ItemStack old=a.c.getItemStack("advanced."+k);ui.button(slot,old==null?Material.CHEST:old.getType(),l(tr,en),()->{ItemStack hand=p.getInventory().getItemInMainHand();Map<String,Object> map=new HashMap<>();map.put("advanced."+k,hand.getType().isAir()?null:hand.clone());ar.change(p,a,map,false);back.run();},old==null?"-":old.getType()+" x"+old.getAmount(),l("Elindeki eşyayı kullanır; boş el siler","Uses held item; empty hand clears"));}
    void toggles(Player p,Arenas.Arena a,int g){Menu ui=b.hub.panel(title(g),Material.LEVER,()->group(p,a,g,0));Runnable back=()->toggles(p,a,g);switch(g){case 0->{toggle(p,a,ui,13,"weakPoint","Arkadan zayıf nokta","Rear weak point",back);toggle(p,a,ui,15,"addShield","Yardımcılar bossu korur","Minion shield",back);}case 1->{ui.button(22,Material.WRITABLE_BOOK,l("Zorluk şablonları","Difficulty presets"),()->presets(p,a));}case 2->{toggle(p,a,ui,13,"environmentProtect","Patlama/sıvı/piston koruması","Explosion/fluid/piston protection",back);}case 3->{toggle(p,a,ui,10,"pendingRewards","Bekleyen ödüller","Pending rewards",back);toggle(p,a,ui,12,"rewardChest","Kişisel ödül sandığı","Personal reward chest",back);toggle(p,a,ui,14,"hologram","Respawn hologramı","Respawn hologram",back);toggle(p,a,ui,16,"damageText","Hasar göstergesi","Damage indicator",back);toggle(p,a,ui,20,"phaseBar","Boss bar evresi","Boss bar phase",back);toggle(p,a,ui,22,"deathDelay","Animasyon sonrası eşya ödülü","Item loot after death animation",back);item(p,a,ui,30,"firstReward","İlk öldürme ödülü","First kill reward",back);item(p,a,ui,32,"difficultyReward","Zorluk ek ödülü","Difficulty bonus",back);}}p.openInventory(ui.inv);}
    void points(Player p,Arenas.Arena a){Menu ui=b.hub.panel(l("Arena konumları","Arena locations"),Material.COMPASS,()->menu(p,a));String[] keys={"entryPoint","exitPoint","respawnPoint","spectatorPoint"};String[] tr={"Giriş","Çıkış","Oyuncu respawn","İzleme noktası"},en={"Entry","Exit","Player respawn","Viewing point"};for(int i=0;i<4;i++){String key=keys[i];Location old=point(a,key);ui.button(10+i*2,Material.ENDER_PEARL,l(tr[i],en[i]),()->{Location pos=p.getLocation().clone();if(!ar.safe(pos)||(key.equals("entryPoint")||key.equals("spectatorPoint"))&&!a.inside(pos)||!(key.equals("entryPoint")||key.equals("spectatorPoint"))&&a.inside(pos)){p.sendMessage(l("Güvenli konum seç; giriş ve izleme içeride; çıkış ve respawn dışarıda olmalı.","Choose safe point; entry and viewing inside; exit and respawn outside."));return;}ar.change(p,a,Map.of("advanced."+key,pos),false);points(p,a);},old==null?"-":(old.getWorld()==null?"?":old.getWorld().getName())+" "+old.getBlockX()+", "+old.getBlockY()+", "+old.getBlockZ(),l("Bulunduğun konumu kaydet","Save current location"));ui.button(28+i*2,Material.BARRIER,l("Temizle","Clear")+" • "+l(tr[i],en[i]),()->{Map<String,Object> m=new HashMap<>();m.put("advanced."+key,null);ar.change(p,a,m,false);points(p,a);});}p.openInventory(ui.inv);}
    boolean travel(Player p,String op,String id){if(isWatching(p))return op.equals("leave")&&restoreWatcher(p);var a=ar.all.get(id);if(a==null||!a.enabled())return false;String key=switch(op){case "enter"->"entryPoint";case "leave"->"exitPoint";default->"spectatorPoint";};Location pos=point(a,key);if(pos==null||!ar.safe(pos)||op.equals("enter")&&(deny(a,p)||!a.ready())||op.equals("leave")&&!a.inside(p.getLocation())||op.equals("watch")&&!a.inside(pos))return false;return op.equals("watch")?watch(p,a,pos):p.teleport(pos);}
    void presets(Player p,Arenas.Arena a){Menu ui=b.hub.panel(l("Şablonlar","Presets"),Material.BOOK,()->menu(p,a));int[][] vals={{75,75,90,75},{100,100,100,100},{150,150,120,150},{250,200,140,200}};String[] tr={"Kolay","Normal","Zor","Efsanevi"},en={"Easy","Normal","Hard","Legendary"};for(int i=0;i<4;i++){int[] v=vals[i];ui.button(10+i*2,Material.NETHER_STAR,l(tr[i],en[i]),()->{ar.change(p,a,Map.of("advanced.hpPercent",v[0],"advanced.damagePercent",v[1],"advanced.speedPercent",v[2],"advanced.rewardPercent",v[3]),true);presets(p,a);});}p.openInventory(ui.inv);}
    void debug(Player p,Arenas.Arena a){Menu ui=b.hub.panel(l("Canlı kontrol","Live debug"),Material.COMPASS,()->menu(p,a));Run r=runs.get(a);List<String> lines=new ArrayList<>(Arrays.asList(ar.setupLore(a)));lines.add(ar.spawnWarning(a));lines.add(l("Takvim açık: ","Schedule open: ")+open(a));lines.add(l("Boss kapasitesi: ","Boss capacity: ")+capacity(a));lines.add(l("Yardımcı kapasitesi: ","Minion capacity: ")+addLimit(a));if(n(a,"waves",0,0,12)>0&&addModels(a).stream().noneMatch(this::validAdd))lines.add("! "+l("Dalgalar için saldırgan yardımcı mob gerekli.","Waves require a hostile minion model."));if(r!=null&&r.wave<n(a,"waves",0,0,12)&&a.adds.isEmpty())lines.add("! "+l("Dalga bekliyor: yardımcı alanı ve limitleri kontrol et.","Wave waiting: check minion space and limits."));for(String id:s(a,"summonModels","").split("[, ]+"))if(!id.isBlank()&&!validAdd(id))lines.add("! "+l("Geçersiz mob: ","Invalid minion: ")+id);ui.button(11,Material.PAPER,l("Doğrulama","Validation"),null,lines.toArray(String[]::new));ui.button(13,Material.CLOCK,l("Savaş durumu","Encounter state"),null,a.state(),l("Oyuncular: ","Players: ")+a.players().size(),l("Yardımcılar: ","Adds: ")+a.adds.size(),l("Dalga: ","Wave: ")+(r==null?0:r.wave),l("Saldırı: ","Cast: ")+(visual.state(a)),l("Dirilme: ","Revives: ")+(r==null?0:r.revives));ui.button(15,Material.COMPASS,l("Yenile","Refresh"),()->debug(p,a));p.openInventory(ui.inv);}
    boolean validAdd(String id){var cfg=b.settings.get(id);return b.models.containsKey(id)&&cfg!=null&&!cfg.getBoolean("boss")&&role(cfg).equals("hostile");}
    List<String> addModels(Arenas.Arena a){var list=Arrays.stream(s(a,"summonModels","").split("[, ]+")).filter(this::validAdd).distinct().toList();return list.isEmpty()?List.of(a.c.getString("summonModel","")):list;}
    static final Set<String> BASE_KEYS=Set.of("name","enabled","boss","world","height","despawn","spawnEmpty","emptySeconds","respawn","minPlayers","maxPlayers","outsideDamage","protect","lateEntry","pvp","enrage","rageDamage","fightLimit","scaleHp","target","summonModel","knockback","attackEffect","barColor","barStyle","barVisible","title","announce","deathAnnounce","minDamage","weeklyLimit","dailyLimit","phaseCount","phasesEnabled");
    static final List<String> SWITCHES=List.of("weakPoint","addShield","environmentProtect","pendingRewards","rewardChest","hologram","damageText","phaseBar","deathDelay");
    static boolean baseKey(String k){return BASE_KEYS.contains(k)||k.matches("(one|two)\\.[xyz]")||k.matches("spawn\\.(x|y|z|yaw)")||k.matches("phase\\.[1-8]\\.(threshold|damage|speed|shield|summon|music|heal|command)")||k.matches("topReward\\.[1-3]");}
    static final List<String> EXTRAS=List.of("entryPoint","exitPoint","respawnPoint","spectatorPoint","firstReward","difficultyReward");
    void transfer(Player p,Arenas.Arena a,boolean load){
        Path path=b.storage("arena-exports").resolve(a.id+".yml");try{Files.createDirectories(path.getParent());
            if(load){var y=new YamlConfiguration();y.load(path.toFile());Map<String,Object> changes=new HashMap<>();
                for(Field[] group:FIELDS)for(Field f:group)if(y.contains(f.key)){Object v=y.get(f.key);if(f.numeric()){if(!(v instanceof Number no)||no.doubleValue()!=no.intValue()||no.intValue()<f.min||no.intValue()>f.max)throw new IllegalArgumentException(f.key);changes.put("advanced."+f.key,no.intValue());}else if(v instanceof String str&&validText(f,str))changes.put("advanced."+f.key,str);else throw new IllegalArgumentException(f.key);}
                for(String k:SWITCHES)if(y.contains(k)){if(!y.isBoolean(k))throw new IllegalArgumentException(k);changes.put("advanced."+k,y.getBoolean(k));}
                for(String k:EXTRAS)if(y.contains(k)){Object v=y.get(k);if(k.endsWith("Point")?!(v instanceof Location):!(v instanceof ItemStack))throw new IllegalArgumentException(k);changes.put("advanced."+k,v);}
                for(var e:y.getValues(true).entrySet()){String k=e.getKey();Object v=e.getValue();if(k.equals("companions")&&v instanceof String text&&Arrays.stream(text.split("[, ]+")).filter(x->!x.isBlank()).count()<=3&&Arrays.stream(text.split("[, ]+")).filter(x->!x.isBlank()).allMatch(ar::validCompanion))changes.put("advanced."+k,text);else if(k.equals("companionHeal")&&v instanceof Number no&&no.intValue()>=0&&no.intValue()<=100)changes.put("advanced."+k,no.intValue());}
                var base=y.getConfigurationSection("arena");if(base!=null)for(var entry:base.getValues(true).entrySet()){String k=entry.getKey();Object v=entry.getValue();if(baseKey(k)&&!(v instanceof ConfigurationSection)){Object previous=a.c.get(k);if(previous instanceof Boolean&&!(v instanceof Boolean)||previous instanceof Number&&!(v instanceof Number)||k.startsWith("topReward.")&&!(v instanceof ItemStack)||!(v instanceof String||v instanceof Boolean||v instanceof Number||v instanceof ItemStack))throw new IllegalArgumentException(k);changes.put(k,v);}}
                if(!ar.change(p,a,changes,true))return;
            }else{var y=new YamlConfiguration();var section=a.c.getConfigurationSection("advanced");if(section!=null){for(Field[] group:FIELDS)for(Field f:group)if(section.contains(f.key))y.set(f.key,section.get(f.key));for(String k:SWITCHES)if(section.contains(k))y.set(k,section.getBoolean(k));for(String k:EXTRAS)if(section.contains(k))y.set(k,section.get(k));section.getValues(true).forEach((k,v)->{if(!(v instanceof ConfigurationSection)&&(k.equals("companions")||k.equals("companionHeal")))y.set(k,v);});}a.c.getValues(true).forEach((k,v)->{if(baseKey(k)&&!(v instanceof ConfigurationSection))y.set("arena."+k,v);});writeConfigFile(y,path);}
            p.sendMessage(l("Başarılı: ","Success: ")+path.getFileName());
        }catch(Exception e){p.sendMessage(l("İşlem başarısız: ","Operation failed: ")+e.getMessage());}menu(p,a);
    }
    boolean validText(Field f,String v){if(v.length()>256)return false;if(v.isBlank())return true;return switch(f.key){case "summonModels"->Arrays.stream(v.split("[, ]+")).allMatch(this::validAdd);case "entryItem"->Material.matchMaterial(v)!=null&&Material.matchMaterial(v).isItem()&&!Material.matchMaterial(v).isAir();case "weather"->Set.of("inherit","clear","rain").contains(v);case "permission"->v.matches("[a-zA-Z0-9_.-]{1,128}");case "blockedCommands"->v.matches("[a-zA-Z0-9_:, .-]+");default->false;};}
    @EventHandler(priority=EventPriority.LOWEST,ignoreCancelled=true) public void chat(io.papermc.paper.event.player.AsyncChatEvent e){TextInput in=input.remove(e.getPlayer().getUniqueId());if(in==null)return;e.setCancelled(true);String text=net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(e.message()).trim();Player p=e.getPlayer();Bukkit.getScheduler().runTask(b,()->{if(!p.isOnline()||!p.hasPermission("bobmob.admin")||!ar.current(in.arena))return;if(text.equalsIgnoreCase("cancel")){in.back.run();return;}Field f=in.field;try{Object value;if(f.numeric()){int n=Integer.parseInt(text);if(n<f.min||n>f.max)throw new IllegalArgumentException();value=n;}else{String v=text.equalsIgnoreCase("clear")?f.text:text;if(!validText(f,v))throw new IllegalArgumentException();value=v;}if(f.key.startsWith("global:")){b.getConfig().set(f.key.substring(7),value);b.saveConfig();}else if(f.key.startsWith("raw:")){String key=f.key.substring(4);ar.change(p,in.arena,Map.of(key,value),key.equals("height"));}else ar.change(p,in.arena,Map.of("advanced."+f.key,value),false);}catch(Exception ex){p.sendMessage(Component.text(l("Geçersiz değer.","Invalid value."),NamedTextColor.RED));}in.back.run();});}
}
