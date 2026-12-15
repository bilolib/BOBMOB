package dev.bilolib.bobmob;

import dev.bilolib.bobmob.BobMob.Actor;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.util.Vector;
import static dev.bilolib.bobmob.BobMob.*;

/** Bounded, server-thread visual casts. No real blocks or explosions are created. */
final class VisualSkills implements Listener {
    static final Set<String> TYPES=Set.of("leap","slam","laser","tornado","shockwave","spikes","meteor","projectile","dash","melee");
    static final int MAX_TICKS=600;
    record Option(String key,String tr,String en,int def,int min,int max){}
    static final Option[] OPTIONS={
        new Option("shotCount","Aynı anda atılan büyü","Spells per round",1,1,9),
        new Option("spreadAngle","Yay açısı (°)","Fan angle (°)",50,0,180),
        new Option("burstCount","Seri atış sayısı","Burst rounds",1,1,12),
        new Option("burstInterval","Atış aralığı (tick)","Round interval (ticks)",5,2,40),
        new Option("sweepAngle","Tarama açısı (°)","Sweep angle (°)",0,0,180),
        new Option("turnRate","Takip dönüşü (°/tick)","Turn rate (°/tick)",4,1,20),
        new Option("jumpHeight","Zıplama yüksekliği (blok)","Jump height (blocks)",4,0,12),
        new Option("airTicks","Havada bekleme (tick)","Air hold (ticks)",8,0,100),
        new Option("fallSpeed","İniş hızı (blok/sn)","Descent speed (blocks/s)",16,2,40),
        new Option("launchPower","Yukarı savurma (%)","Launch strength (%)",100,0,250),
        new Option("pushPower","Yatay savurma (%)","Horizontal push (%)",80,0,250),
        new Option("pullPower","Çekme gücü (%)","Pull strength (%)",65,0,200),
        new Option("effectTicks","Efekt süresi (tick)","Effect duration (ticks)",60,10,200),
        new Option("effectWidth","Hasar genişliği (blok)","Hit width (blocks)",2,1,12),
        new Option("hitDiameter","Hasar alanı çapı (blok)","Damage area diameter (blocks)",12,1,128),
        new Option("groundSize","Zemin görseli ölçeği (%)","Ground visual scale (%)",1200,10,6400),
        new Option("activationRange","Mesafe sınırı (0 = otomatik)","Distance cap (0 = automatic)",0,0,128),
        new Option("visualWidth","Görsel yatay ölçek (%)","Visual horizontal scale (%)",100,10,1000),
        new Option("visualHeight","Görsel dikey ölçek (%)","Visual vertical scale (%)",100,10,1000),
        new Option("beamSegments","Işın model sayısı","Beam model segments",8,1,16),
        new Option("pulseTicks","Temas hasarı aralığı (tick)","Contact damage interval (ticks)",10,2,200),
        new Option("visualYaw","Görsel yönü (derece)","Visual yaw offset (degrees)",0,-180,180),
        new Option("visualOffsetY","Görsel Y ofseti (0.1 blok)","Visual Y offset (0.1 block)",0,-50,100),
        new Option("effectHeight","Efekt yüksekliği (blok)","Effect height (blocks)",6,1,16),
        new Option("blockCount","Model tekrar sayısı","Model repetitions",16,0,48),
        new Option("travelRange","İlerleme mesafesi (blok)","Travel distance (blocks)",20,1,64),
        new Option("moveSpeed","Efekt hızı (blok/sn)","Effect speed (blocks/s)",2,0,12),
        new Option("spinSpeed","Dönüş hızı (derece/tick)","Spin speed (degrees/tick)",12,0,90),
        new Option("effectDelay","Animasyondan sonra efekt (tick)","Effect offset after animation (ticks)",0,0,100)
    };
    static final Set<String> FLAGS=Set.of("homing","freezeMovement","preventFall","syncAnimation","groundFlat","piercePlayers");
    static final Set<String> TEXT=Set.of("startSound","endSound");
    static int def(String type,Option o){return switch(o.key){case "effectTicks"->switch(type){case "slam"->30;case "meteor"->60;case "tornado"->100;case "laser"->40;case "spikes"->40;case "melee"->20;default->40;};case "effectWidth"->type.equals("tornado")?3:2;case "moveSpeed"->type.equals("dash")?12:type.equals("projectile")?8:type.equals("tornado")?4:o.def;case "spinSpeed"->Set.of("projectile","dash","melee").contains(type)?0:o.def;case "launchPower"->Set.of("leap","slam","shockwave","spikes").contains(type)?100:0;case "pushPower"->Set.of("leap","slam","shockwave","spikes","meteor").contains(type)?80:0;default->o.def;};}
    static String textDefault(String type,String key){return switch(key){case "startSound"->switch(type){case "laser"->"minecraft:entity.guardian.attack";case "tornado"->"minecraft:entity.blaze.ambient";default->"minecraft:entity.iron_golem.attack";};case "endSound"->"minecraft:entity.generic.explode";default->"";};}
    static boolean flagDefault(String type,String k){if(k.equals("homing"))return false;if(k.equals("piercePlayers"))return type.equals("tornado");return !(type.equals("melee")&&Set.of("freezeMovement","syncAnimation").contains(k));}
    static boolean valid(String k,Object v){for(Option o:OPTIONS)if(o.key.equals(k))return v instanceof Number n&&n.doubleValue()==n.intValue()&&n.intValue()>=o.min&&n.intValue()<=o.max;if(FLAGS.contains(k))return v instanceof Boolean;if(!(v instanceof String s))return false;return switch(k){case "startSound","endSound"->s.isBlank()||s.equals("mute")||s.matches("[a-z0-9_.-]+(:[a-z0-9_./-]+)?")&&s.length()<=128;default->false;};}
    final ArenaAdvanced ad; final BobMob b;
    final Map<Actor,Effect> active=new IdentityHashMap<>();
    final Map<UUID,Effect> previews=new HashMap<>();
    record Grace(Arenas.Arena arena,int expires,int start){}
    final Map<UUID,Grace> grace=new HashMap<>();
    int displays; Actor hitting;
    VisualSkills(ArenaAdvanced ad){this.ad=ad;b=ad.b;}
    String l(String tr,String en){return ad.l(tr,en);}
    int limit(String key,int d,int min,int max){return Math.clamp(b.getConfig().getInt("visual-limits."+key,d),min,max);}
    int number(Arenas.Arena a,ArenaAdvanced.Cast c,String key,int fallback,int min,int max){return MobSkillSettings.number(c.owner()==null?MobAbilities.config(b,a):c.owner().spec,c.ability(),key,fallback,min,max);}
    boolean flag(Arenas.Arena a,ArenaAdvanced.Cast c,String key,boolean fallback){return MobSkillSettings.flag(c.owner()==null?MobAbilities.config(b,a):c.owner().spec,c.ability(),key,fallback);}
    String text(Arenas.Arena a,ArenaAdvanced.Cast c,String key,String fallback){return MobSkillSettings.text(c.owner()==null?MobAbilities.config(b,a):c.owner().spec,c.ability(),key,fallback);}
    boolean locked(Actor boss){if(b.tick<boss.stunnedUntil)return true;if(boss.arena==null)return false;Effect e=active.get(boss);if(e!=null&&e.boss==boss)return e.flag("freezeMovement")||e.cast.type().equals("dash")||Set.of("slam","leap").contains(e.cast.type())&&!e.impacted;var r=boss.skills;return r!=null&&r.cast!=null&&TYPES.contains(r.cast.type())&&(r.cast.type().equals("dash")||Set.of("slam","leap").contains(r.cast.type())||flag(boss.arena,r.cast,"freezeMovement",flagDefault(r.cast.type(),"freezeMovement")));}
    boolean controlsBody(Actor boss){Effect e=active.get(boss);return e!=null&&(e.cast.type().equals("dash")||Set.of("slam","leap").contains(e.cast.type())&&!e.impacted);}
    boolean hitting(Actor boss){return hitting==boss;}
    boolean busy(Actor a){return active.containsKey(a);}
    String state(Arenas.Arena a){var shown=new ArrayList<String>();for(var entry:active.entrySet())if(entry.getKey().arena==a)shown.add(entry.getValue().cast.ability());
        if(a.boss!=null&&a.boss.skills!=null&&a.boss.skills.cast!=null)shown.add(a.boss.skills.cast.ability());
        for(var boss:a.companions)if(boss.skills!=null&&boss.skills.cast!=null)shown.add(boss.skills.cast.ability());
        return shown.isEmpty()?"-":String.join(", ",shown);}
    static boolean loaded(Location p){return p.getWorld()!=null&&p.getBlockY()>=p.getWorld().getMinHeight()&&p.getBlockY()<p.getWorld().getMaxHeight()&&p.getWorld().isChunkLoaded(p.getBlockX()>>4,p.getBlockZ()>>4);}
    void begin(){grace.entrySet().removeIf(e->{Player p=Bukkit.getPlayer(e.getKey());Grace g=e.getValue();return p==null||p.isDead()||b.tick>g.expires||!g.arena.inside(p.getLocation());});
        for(var e:new ArrayList<>(active.entrySet())){Effect fx=e.getValue();try{if(!fx.step())cancel(e.getKey());}catch(Exception ex){b.getLogger().warning("Visual skill "+fx.a.id+": "+ex);cancel(e.getKey());}}
        for(var e:new ArrayList<>(previews.entrySet())){Effect fx=e.getValue();try{if(!fx.step())stopPreview(e.getKey());}catch(Exception ex){b.getLogger().warning("Visual preview: "+ex);stopPreview(e.getKey());}}
    }
    void start(Arenas.Arena a,ArenaAdvanced.Cast c){if(!a.alive()||!MobAbilities.castAllowed(ad,a,c)||active.size()+previews.size()>=limit("casts",16,1,64))return;cancel(c.owner());Effect fx=new Effect(a,c,c.owner(),null);if(fx.custom==null||fx.custom.parts()+displays>limit("displays",128,0,512))return;active.put(c.owner(),fx);try{fx.start();}catch(RuntimeException ex){cancel(c.owner());throw ex;}}
    void cancel(Actor a){Effect e=active.remove(a);if(e!=null)e.clean();}
    void clear(Arenas.Arena a){for(Actor actor:new ArrayList<>(active.keySet()))if(actor.arena==a)cancel(actor);for(var e:new ArrayList<>(previews.entrySet()))if(e.getValue().a==a)stopPreview(e.getKey());grace.entrySet().removeIf(e->e.getValue().arena==a);}
    void stopPreview(UUID id){Effect e=previews.remove(id);if(e!=null)e.clean();}
    @EventHandler public void quit(PlayerQuitEvent e){stopPreview(e.getPlayer().getUniqueId());grace.remove(e.getPlayer().getUniqueId());}
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR) public void teleport(PlayerTeleportEvent e){grace.remove(e.getPlayer().getUniqueId());stopPreview(e.getPlayer().getUniqueId());}
    @EventHandler public void death(PlayerDeathEvent e){grace.remove(e.getEntity().getUniqueId());stopPreview(e.getEntity().getUniqueId());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void land(io.papermc.paper.event.entity.EntityLandEvent e){if(!(e.getEntity() instanceof Player p))return;Grace g=grace.get(p.getUniqueId());if(g!=null&&b.tick-g.start>=3){grace.remove(p.getUniqueId());if(b.tick<=g.expires&&g.arena.inside(p.getLocation()))e.setFallDistance(0);}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void fall(EntityDamageEvent e){if(e.getCause()!=EntityDamageEvent.DamageCause.FALL||!(e.getEntity() instanceof Player p))return;Grace g=grace.remove(p.getUniqueId());if(g!=null&&b.tick<=g.expires&&g.arena.inside(p.getLocation()))e.setCancelled(true);}
    void preview(Player p,Arenas.Arena a,String id,String type){if(!ad.ar.current(a)||!a.enabled()||!a.ready()||!p.hasPermission("bobmob.admin")||!a.inside(p.getLocation())){p.sendMessage(l("Önizleme için hazır ve aktif arenanın içinde dur.","Stand inside a ready, enabled arena to preview."));return;}if(!TYPES.contains(type)){p.sendMessage(l("Bu türde görsel önizleme yok.","No visual preview for this type."));return;}stopPreview(p.getUniqueId());if(active.size()+previews.size()>=limit("casts",16,1,64)){p.sendMessage(l("Efekt limiti dolu.","Effect limit reached."));return;}Location origin=p.getLocation().clone();Vector d=origin.getDirection().setY(0);if(d.lengthSquared()<.01)d=new Vector(1,0,0);else d.normalize();int range=ad.effective(MobAbilities.config(b,a),type,id,"range",6,1,64);Location target=origin.clone().add(d.clone().multiply(Math.min(4,range)));if(!a.inside(target))target=origin.clone();var c=new ArenaAdvanced.Cast(null,type,origin,d,List.of(target),b.tick,0,id,range,ad.effective(MobAbilities.config(b,a),type,id,"height",5,1,32),0,null);Effect fx=new Effect(a,c,null,p.getUniqueId());if(fx.custom==null){p.sendMessage(l("Seçilen texture/model bulunamadı.","Selected texture/model not found."));return;}previews.put(p.getUniqueId(),fx);p.closeInventory();try{fx.start();p.sendMessage(l("Görsel önizleme (hasarsız).","Visual preview (no damage)."));}catch(Exception ex){stopPreview(p.getUniqueId());p.sendMessage(l("Önizleme başlatılamadı.","Preview could not start."));}}

    final class Effect {
        final Arenas.Arena a; ArenaAdvanced.Cast cast; final Actor boss; final UUID viewer;
        final Map<String,Integer> numbers=new HashMap<>();final Map<String,Boolean> flags=new HashMap<>();final Map<String,String> texts=new HashMap<>();
        final Set<UUID> hit=new HashSet<>();final Map<UUID,Integer> tornadoHits=new HashMap<>();final Set<UUID> meteorHit=new HashSet<>();final Set<Integer> meteorImpacts=new HashSet<>();
        final String customId;
        final SkillAssets.Asset custom;
        final float modelScale;
        final Map<Integer,List<ItemDisplay>> models=new HashMap<>();
        final Set<Integer> usedModels=new HashSet<>();
        final Map<Integer,Location> spikeModels=new LinkedHashMap<>();
        final int started=b.tick; int impactAt=-1,lastPulse=-100,spikeIndex; boolean aborted,jumpInitialized,impacted,gravityChanged,originalGravity,cleaned; Location origin; double jump,lastTravelDistance;
        final ProjectilePattern pattern;
        final boolean aerial;
        Effect(Arenas.Arena a,ArenaAdvanced.Cast cast,Actor boss,UUID viewer){this.a=a;this.cast=cast;this.boss=boss;this.viewer=viewer;origin=cast.origin().clone();String type=cast.type();customId=cast.ability();custom=b.skillAssets.get(customId);modelScale=Set.of("leap","slam","shockwave").contains(type)?1f:MobSkillSettings.number(boss==null?MobAbilities.config(b,a):boss.spec,customId,"assetScale",100,10,1000)/100f;for(Option o:OPTIONS)numbers.put(o.key,number(a,cast,o.key,MobSkillSettings.visualDefault(boss==null?MobAbilities.config(b,a):boss.spec,customId,type,o),o.min,o.max));for(String k:FLAGS)flags.put(k,VisualSkills.this.flag(a,cast,k,flagDefault(type,k)));for(String k:TEXT){String v=text(a,cast,k,textDefault(type,k));texts.put(k,valid(k,v)?v:textDefault(type,k));}
            aerial=Flight.inAir(boss);
            pattern=type.equals("projectile")&&(aerial||n("shotCount")>1||n("burstCount")>1||flag("homing"))
                ?new ProjectilePattern(n("shotCount"),n("spreadAngle"),n("burstCount"),n("burstInterval"),n("sweepAngle"),flag("homing")?n("turnRate"):0):null;
        }
        int n(String k){return numbers.get(k);} boolean flag(String k){return flags.get(k);} String s(String k){return texts.get(k);}
        void sound(String k,Location p){String sound=s(k);if(!sound.isBlank()&&!sound.equals("mute")&&loaded(p))p.getWorld().playSound(p,sound,SoundCategory.HOSTILE,1,1);}
        void animation(){if(boss==null||!flag("syncAnimation")||Burrow.enabled(boss)&&boss.burrow!=null&&boss.burrow.state.equals("attack"))return;boss.play("attack");String anim=MobSkillSettings.text(boss.spec,customId,"animation","");if(aerial&&Set.of("leap","slam").contains(cast.type())&&!boss.visual.clips.containsKey(anim)&&boss.visual.clips.containsKey(Flight.diveClip(boss)))anim=Flight.diveClip(boss);if(boss.visual.clips.containsKey(anim)){boss.attackClip=anim;boss.action="attack";boss.state="attack";boss.start=b.tick;boss.end=b.tick+Math.max(2,(int)Math.ceil(boss.visual.clips.get(anim).length*20/boss.animationSpeed()));}}
        boolean chained;
        boolean power(String id){return boss!=null&&boss.spec.getBoolean("powers."+customId+"."+id);}
        void boost(){
            if(power("blink")&&!cast.centers().isEmpty()&&!Set.of("dash","slam","leap","melee").contains(cast.type())){
                var dest=floor(cast.centers().getFirst().clone().subtract(cast.direction().clone().multiply(2)));
                if(dest!=null&&dashSafe(dest)&&boss.body.teleport(dest))origin=boss.body.getLocation();
            }
            if(power("clone"))ad.ar.summon(boss,1,true);
            if(power("shield"))boss.body.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.RESISTANCE,60,1));
            if(power("veil"))boss.veilUntil=b.tick+40;
            if(power("spin")){
                boss.spinUntil=b.tick+12;
                if(!Burrow.enabled(boss))origin.getWorld().spawnParticle(Particle.SWEEP_ATTACK,origin.clone().add(0,1,0),12,1,.2,1,0);
                for(Player p:a.players())if(circle(p,origin,3)&&boss.body.hasLineOfSight(p))hurt(p,origin,true);
            }
        }
        void onHit(Player p,double loss){
            if(power("drain")&&boss.body.isValid()&&!boss.body.isDead())boss.body.setHealth(Math.min(boss.maximum(),boss.body.getHealth()+loss*.25));
            if(power("poison"))p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.POISON,60,0));
            if(power("pull")){
                var dir=boss.body.getLocation().toVector().subtract(p.getLocation().toVector());
                if(dir.lengthSquared()>1)p.setVelocity(dir.normalize().multiply(.85).setY(.26));
            }
            if(!chained&&power("chain")){
                chained=true;int count=0;
                for(Player q:a.players())if(q!=p&&q.getLocation().distanceSquared(p.getLocation())<=36&&p.hasLineOfSight(q)){
                    if(!Burrow.enabled(boss))q.getWorld().spawnParticle(Particle.ELECTRIC_SPARK,q.getLocation().add(0,1,0),25,.35,.8,.35,.05);
                    hurt(q,p.getLocation(),false);if(++count==2)break;
                }
            }
        }
        void start(){if(boss!=null){origin=boss.body.getLocation().clone();boost();if(flag("freezeMovement")||Set.of("leap","slam","dash").contains(cast.type())){boss.stopPath();boss.body.setVelocity(new Vector());}animation();}sound("startSound",origin);if(boss!=null){String sound=MobSkillSettings.text(boss.spec,customId,"sound","");if(!sound.isBlank()&&!sound.equals("mute"))origin.getWorld().playSound(origin,sound,SoundCategory.HOSTILE,1,1);}}
        boolean validNow(){if(!ad.ar.current(a)||custom==null||custom!=b.skillAssets.get(customId))return false;if(viewer!=null){Player p=Bukkit.getPlayer(viewer);return p!=null&&p.isOnline()&&!p.isDead()&&a.inside(p.getLocation());}return a.enabled()&&a.ready()&&ad.open(a)&&a.alive()&&a.isCaster(boss)&&!boss.dead&&!boss.removed&&boss.body.isValid()&&boss.life.phase==cast.phase()&&MobAbilities.castAllowed(ad,a,cast);}
        int duration(){return switch(cast.type()){
            case "tornado"->VisualSkillMath.movingDuration(n("moveSpeed"),n("travelRange"),n("effectTicks"));
            case "projectile"->pattern==null?flightTicks():pattern.duration(flightTicks());
            case "dash"->VisualSkillMath.movingDuration(n("moveSpeed"),cast.range(),n("effectTicks"));
            default->n("effectTicks");};}
        double hitRadius(){return VisualSkillMath.radius(n("hitDiameter"));}
        float groundSize(double progress,boolean expands){return (float)VisualSkillMath.groundScale(n("groundSize")/100d,progress,expands);}
        // The participant snapshot lives only for this effect step. hurt() revalidates each target.
        private List<Player> targets=List.of();
        boolean step(){
            if(!validNow())return false;
            targets=viewer==null?a.players():List.of();
            try{return (viewer!=null||!targets.isEmpty())&&advance();}
            finally{targets=List.of();}
        }
        private boolean advance(){int lifetime=Math.max(MAX_TICKS,n("effectDelay")+duration()+4);if(b.tick-started>lifetime)return false;int age=b.tick-started;if(age<n("effectDelay"))return true;int elapsed=age-n("effectDelay");usedModels.clear();if(Set.of("slam","leap").contains(cast.type())&&!impacted){if(!(aerial?airDive(elapsed):cast.type().equals("leap")?leap(elapsed):slam(elapsed)))return true;if(aborted)return false;impacted=true;impactAt=b.tick;boolean visible=render(0,origin.clone().add(0,.08,0),0,groundSize(1,false),flag("groundFlat"));if(!visible)return false;sound("endSound",origin);for(Player p:targets)if(circle(p,origin,hitRadius()))hurt(p,origin,true);}
            if(impactAt<0){
                if(boss!=null&&Set.of("projectile","tornado").contains(cast.type())){
                    var aim=ad.movingAim(cast,targets,false);
                    if(aim==null)return false;
                    cast=aim;origin=aim.origin().clone();
                    boss.body.setRotation(origin.clone().setDirection(aim.direction()).getYaw(),0);
                }
                impactAt=b.tick;
            }int t=b.tick-impactAt;double progress=Math.clamp(t/(double)n("effectTicks"),0,1);switch(cast.type()){
                case "slam","leap"->render(0,origin.clone().add(0,.08,0),0,groundSize(1,false),flag("groundFlat"));
                case "laser"->laser(t);
                case "tornado"->tornado(t);
                case "shockwave"->shock(t,progress);
                case "spikes"->spikes(progress);
                case "meteor"->meteor(t,progress);
                case "projectile"->{if(pattern==null)projectile(t);else barrage(t);}
                case "dash"->dash(t);
                case "melee"->melee(t);
                default->{return false;}}
            if(aborted)return false;pruneModels();if(t>=duration()){if(!Set.of("slam","leap").contains(cast.type()))sound("endSound",origin);return false;}return true;}
        boolean free(Location p){if(boss==null)return loaded(p)&&a.inside(p);double half=Math.max(.25,boss.body.getWidth()/2);double h=Math.max(1,boss.body.getHeight());for(double dx:new double[]{-half,half})for(double dz:new double[]{-half,half})for(double dy=0;dy<=h+.5;dy+=.5){Location q=p.clone().add(dx,Math.min(dy,h),dz);if(!loaded(q)||!a.inside(q)||!q.getBlock().isPassable())return false;}return true;}
        boolean nearbyForSlam(){
            for(Player p:targets){
                var pos=p.getLocation();
                if(pos.getWorld()==origin.getWorld()&&BossTactics.fits("slam",true,horizontal(pos,origin),
                        pos.getY()-origin.getY(),n("activationRange"),cast.range(),cast.height(),hitRadius(),0,0)
                        &&boss.body.hasLineOfSight(p))return true;
            }
            return false;
        }
        Location landing,previousJump;
        boolean airDive(int t){
            if(landing==null){
                if(boss==null||cast.centers().isEmpty()){aborted=true;return true;}
                Location destination=cast.type().equals("slam")?origin:cast.centers().getFirst();
                landing=Flight.floor(boss,destination);
                if(landing==null||!Flight.sweep(boss,origin,landing)){aborted=true;return true;}
                previousJump=origin.clone();originalGravity=boss.body.hasGravity();boss.body.setGravity(false);gravityChanged=true;
            }
            int total=VisualSkillMath.descentTicks(origin.distance(landing),n("fallSpeed"));
            double u=Math.clamp(t/(double)total,0,1);
            Location next=origin.clone().add(landing.toVector().subtract(origin.toVector()).multiply(u));
            next.setYaw(origin.getYaw());next.setPitch(0);
            if(!Flight.sweep(boss,previousJump,next)||!boss.body.teleport(next)){aborted=true;restore();return true;}
            boss.body.setVelocity(new Vector());boss.body.setFallDistance(0);previousJump=next;
            if(t<total)return false;
            origin=landing;restore();return true;
        }
        boolean leap(int t){
            if(landing==null){
                if(cast.centers().isEmpty()){aborted=true;return true;}
                landing=floor(cast.centers().getFirst());
                if(landing!=null){landing.setY(landing.getBlockY());landing.setX(cast.centers().getFirst().getX());landing.setZ(cast.centers().getFirst().getZ());}
                if(landing==null||!dashSafe(landing)||horizontal(origin,landing)>Math.pow(Math.min(16,cast.range()),2)
                    ||Math.abs(landing.getY()-origin.getY())>3){aborted=true;return true;}
                previousJump=origin;
                if(boss!=null){originalGravity=boss.body.hasGravity();boss.body.setGravity(false);gravityChanged=true;}
            }
            int rise=10,hold=n("airTicks"),height=Math.max(1,n("jumpHeight"));
            int descent=VisualSkillMath.descentTicks(height,n("fallSpeed")),total=rise+hold+descent;
            double u=Math.clamp(t/(double)total,0,1);
            Location pos=origin.clone().add(landing.toVector().subtract(origin.toVector()).multiply(u))
                .add(0,VisualSkillMath.jumpY(t,rise,hold,descent,height),0);
            pos.setDirection(cast.direction());
            var step=pos.toVector().subtract(previousJump.toVector());
            int count=Math.max(1,(int)Math.ceil(step.length()*4));
            for(int i=1;i<=count;i++)if(!free(previousJump.clone().add(step.clone().multiply(i/(double)count)))){
                aborted=true;restore();return true;
            }
            if(t>=total&&!dashSafe(landing)){aborted=true;restore();return true;}
            if(boss!=null){
                if(!boss.body.teleport(pos)){aborted=true;restore();return true;}
                boss.body.setVelocity(new Vector());boss.body.setFallDistance(0);
            }
            previousJump=pos;
            if(t<total)return false;
            origin=landing;restore();return true;
        }
        boolean slam(int t){int rise=12,hold=n("airTicks");if(!jumpInitialized){if(boss!=null&&!nearbyForSlam()){aborted=true;return true;}jumpInitialized=true;jump=n("jumpHeight");for(double y=.5;y<=jump;y+=.5)if(!free(origin.clone().add(0,y,0))){jump=y-.5;break;}if(boss!=null&&jump>0&&!gravityChanged){originalGravity=boss.body.hasGravity();boss.body.setGravity(false);gravityChanged=true;}}
            int descent=VisualSkillMath.descentTicks(jump,n("fallSpeed"));int total=rise+hold+descent;double y=VisualSkillMath.jumpY(t,rise,hold,descent,jump);Location pos=origin.clone().add(0,y,0);
            if(boss!=null&&gravityChanged){if(!free(pos)||!boss.body.teleport(pos)){aborted=true;restore();return true;}boss.body.setVelocity(new Vector());boss.body.setFallDistance(0);}if(t>=total||jump==0){restore();return true;}return false;}
        void restore(){if(!gravityChanged)return;gravityChanged=false;if(boss!=null&&boss.body.isValid()){boss.body.setGravity(originalGravity);boss.body.setFallDistance(0);}}
        boolean circle(Player p,Location o,double r){Location q=p.getLocation();return a.participant(p)&&q.getWorld()==o.getWorld()&&Math.abs(q.getY()-o.getY())<=cast.height()&&horizontal(q,o)<=r*r;}
        double horizontal(Location p,Location o){double x=p.getX()-o.getX(),z=p.getZ()-o.getZ();return x*x+z*z;}
        boolean hurt(Player p,Location from,boolean launch){if(boss==null||!validNow()||!a.participant(p))return false;double before=p.getHealth()+p.getAbsorptionAmount();Actor previous=hitting;boolean old=boss.attacking;hitting=boss;boss.attacking=true;try{p.damage(cast.damage()*ad.ar.damageMultiplier(boss),boss.body);}finally{boss.attacking=old;hitting=previous;}if(p.isDead()||p.getHealth()+p.getAbsorptionAmount()>=before)return false;
            onHit(p,before-p.getHealth()-p.getAbsorptionAmount());
            Burrow.poisonHit(boss,customId,p);
            if(!power("pull")&&launch&&(n("launchPower")>0||n("pushPower")>0)){Vector d=p.getLocation().toVector().subtract(from.toVector()).setY(0);if(d.lengthSquared()>.001)d.normalize().multiply(n("pushPower")/100d);else d=new Vector();d.setY(n("launchPower")/100d);p.setVelocity(d);if(flag("preventFall")&&n("launchPower")>0)grace.put(p.getUniqueId(),new Grace(a,b.tick+160,b.tick));}return true;}
        void laser(int t){Location from=boss==null?origin.clone().add(0,1.4,0):boss.body.getEyeLocation();Vector dir=cast.centers().getFirst().clone().add(0,.9,0).toVector().subtract(from.toVector());if(dir.lengthSquared()<.01)dir=cast.direction().clone();else dir.normalize();double max=0;for(double d=.25;d<=cast.range();d+=.25){Location p=from.clone().add(dir.clone().multiply(d));if(!a.inside(p)||!loaded(p)||!p.getBlock().isPassable())break;max=d;}
            {if(max<=0)return;int count=n("beamSegments");float yaw=from.clone().setDirection(dir).getYaw()+90;boolean shown=true;for(int i=0;i<count&&max>0;i++)shown&=render(i,from.clone().add(dir.clone().multiply(max*(i+.5)/count)),yaw,(float)Math.max(.2,max/count),false);if(!shown)return;}
            if(t-lastPulse>=n("pulseTicks")){lastPulse=t;for(Player p:targets){Vector d=p.getLocation().clone().add(0,.9,0).toVector().subtract(from.toVector());double along=d.dot(dir);if(VisualSkillMath.beamHit(along,d.subtract(dir.clone().multiply(along)).lengthSquared(),max,n("effectWidth")))hurt(p,from,false);}}}
        /** Sort swept contacts by first intersection, independent of player iteration order. */
        List<Player> movingContacts(Location center,double previous,double distance){
            record Contact(Player player,double entry){}
            List<Contact> contacts=new ArrayList<>();
            for(Player p:targets){
                if(!a.participant(p)||hit.contains(p.getUniqueId()))continue;
                Location q=p.getLocation();
                if(q.getWorld()!=center.getWorld()||Math.abs(q.getY()-center.getY())>cast.height())continue;
                Vector rel=q.toVector().subtract(origin.toVector()).setY(0);
                double along=rel.dot(cast.direction());
                double perpendicular=rel.subtract(cast.direction().clone().multiply(along)).lengthSquared();
                double entry=VisualSkillMath.sweptEntry(along,perpendicular,previous,distance,hitRadius());
                if(Double.isFinite(entry))contacts.add(new Contact(p,entry));
            }
            contacts.sort(Comparator.comparingDouble(Contact::entry).thenComparing(c->c.player().getUniqueId()));
            return contacts.stream().map(Contact::player).toList();
        }
        void tornadoHit(Player p,Location center){
            boolean damaged=hurt(p,center,false);
            if(damaged&&boss!=null&&!p.isDead()&&a.participant(p)&&n("pullPower")>0){
                Vector v=center.toVector().subtract(p.getLocation().toVector()).setY(0);
                if(v.lengthSquared()>.01)p.setVelocity(v.normalize().multiply(n("pullPower")/100d).setY(.15));
            }
        }
        void tornado(int t){
            double distance=VisualSkillMath.travel(n("moveSpeed"),t,n("travelRange"));
            double previous=lastTravelDistance;
            for(double d=previous;d<distance;d+=.2){Location q=origin.clone().add(cast.direction().clone().multiply(d));if(!a.inside(q)||!loaded(q)||!q.getBlock().isPassable()){aborted=true;return;}}
            Location center=origin.clone().add(cast.direction().clone().multiply(distance));
            if(!a.inside(center)||!loaded(center)||!center.getBlock().isPassable()){aborted=true;return;}
            if(!render(0,center,(float)(t*n("spinSpeed")),1,false))return;
            lastTravelDistance=distance;
            if(boss==null)return;
            if(!flag("piercePlayers")){
                for(Player p:movingContacts(center,previous,distance))if(a.participant(p)&&hit.add(p.getUniqueId())){tornadoHit(p,center);aborted=true;return;}
                return;
            }
            // Per-player pulse timing: a fast, narrow tornado must not skip a new target.
            for(Player p:movingContacts(center,previous,distance)){
                UUID id=p.getUniqueId();
                if(!a.participant(p)||!VisualSkillMath.contactReady(t,tornadoHits.get(id),n("pulseTicks")))continue;
                tornadoHits.put(id,t);tornadoHit(p,center);
            }
        }
        void shock(int t,double progress){double r=cast.range()*progress,previous=cast.range()*Math.max(0,t-2)/(double)n("effectTicks");
            if(!render(0,origin.clone().add(0,.08,0),0,groundSize(progress,true),flag("groundFlat")))return;
            for(Player p:targets)if(a.participant(p)&&Math.abs(p.getLocation().getY()-origin.getY())<=cast.height()&&VisualSkillMath.waveHit(Math.sqrt(horizontal(p.getLocation(),origin)),Math.min(previous,r),r,n("effectWidth"))&&hit.add(p.getUniqueId()))hurt(p,origin,true);}
        void spikes(double progress){int count=Math.max(1,n("blockCount")),reached=VisualSkillMath.reachedSpikes(progress,count);for(;spikeIndex<reached;spikeIndex++){double d=cast.range()*(spikeIndex+1)/count;Location pos=origin.clone().add(cast.direction().clone().multiply(d));Location floor=floor(pos);if(floor==null)continue;if(!render(spikeIndex,floor,0,1,false))continue;spikeModels.put(spikeIndex,floor);for(Player p:targets)if(circle(p,floor,hitRadius())&&hit.add(p.getUniqueId()))hurt(p,floor,true);}for(var e:spikeModels.entrySet())render(e.getKey(),e.getValue(),0,1,false);}
        void meteor(int t,double progress){List<Location> centers=cast.centers();int count=Math.max(1,centers.size());for(int i=0;i<count;i++){Location floor=floor(centers.get(i));if(floor==null)continue;int impact=VisualSkillMath.meteorImpact(n("effectTicks"),i,count);if(t<impact){double h=n("effectHeight")*(1-t/(double)impact);Location pos=floor.clone().add(0,h,0);render(i,pos,(float)(t*n("spinSpeed")),1,false);}else if(meteorImpacts.add(i)){if(!models.containsKey(i))continue;if(!render(i,floor,0,1,false))continue;for(Player p:targets)if(circle(p,floor,hitRadius())&&meteorHit.add(p.getUniqueId()))hurt(p,floor,true);}}}
        /** Dash the real boss along a swept, collision-checked route. Preview moves only the model. */
        void dash(int t){
            double distance=VisualSkillMath.travel(n("moveSpeed"),t,cast.range());
            double previous=VisualSkillMath.travel(n("moveSpeed"),Math.max(0,t-2),cast.range());
            Location next=origin.clone().add(cast.direction().clone().multiply(distance));
            for(double d=previous;d<=distance+.00001;d+=.2){Location q=origin.clone().add(cast.direction().clone().multiply(d));if(!dashSafe(q)){aborted=true;return;}}
            if(!dashSafe(next)){aborted=true;return;}
            float yaw=next.clone().setDirection(cast.direction()).getYaw();next.setYaw(yaw);
            if(boss!=null){boss.stopPath();if(!boss.body.teleport(next)){aborted=true;return;}boss.body.setVelocity(new Vector());}
            if(!render(0,next.clone().add(0,.5,0),yaw+t*n("spinSpeed"),1,false)){aborted=true;return;}
            for(Player p:targets)if(a.participant(p)&&Math.abs(p.getLocation().getY()-next.getY())<=cast.height()){
                Vector rel=p.getLocation().toVector().subtract(origin.toVector()).setY(0);double along=rel.dot(cast.direction());
                double r=hitRadius();
                if(VisualSkillMath.dashHit(along,rel.subtract(cast.direction().clone().multiply(along)).lengthSquared(),previous,distance,r)&&hit.add(p.getUniqueId()))hurt(p,next,true);
            }
            if(distance>=cast.range()){sound("endSound",next);aborted=true;}
        }
        boolean dashSafe(Location q){Location below=q.clone().subtract(0,.1,0);return free(q)&&loaded(below)&&below.getBlock().getType().isSolid();}
        /** A successful ordinary attack anchors the visual on the original victim's position. */
        void melee(int t){Location center=cast.centers().getFirst();if(!render(0,center.clone().add(0,.5,0),t*n("spinSpeed"),1,false)){aborted=true;return;}
            if(t==0&&cast.damage()>0&&horizontal(center,origin)<=cast.range()*cast.range())for(Player p:targets)if(circle(p,center,hitRadius())&&hit.add(p.getUniqueId()))hurt(p,center,true);
        }
        // Independent positions and collision history. Never schedule a task per shot.
        final class Shot {
            final int id, start;
            final Set<UUID> touched=new HashSet<>();
            final Set<UUID> roundHits;
            Location pos;
            double heading,travelled,pitch;
            int last;
            Shot(int id,int start,Location source,double heading,double pitch,Set<UUID> roundHits){
                this.id=id;this.start=start;this.pos=source;this.heading=heading;this.pitch=pitch;this.roundHits=roundHits;
            }
            boolean advanceShot(int t,Location target){
                int age=t-start;
                int dt=Math.max(0,age-last);
                last=age;
                if(target!=null&&age>0&&!touched.contains(cast.target())){
                    double x=target.getX()-pos.getX(),z=target.getZ()-pos.getZ();
                    if(x*x+z*z>.01)heading=pattern.steer(heading,Math.toDegrees(Math.atan2(-x,z)),dt);
                    if(aerial)pitch=pattern.steer(pitch,Math.toDegrees(Math.atan2(target.getY()+.9-pos.getY(),Math.hypot(x,z))),dt);
                }
                double angle=Math.toRadians(heading);
                double tilt=Math.toRadians(pitch);
                double dx=-Math.sin(angle)*Math.cos(tilt),dz=Math.cos(angle)*Math.cos(tilt),dy=Math.sin(tilt);
                double total=VisualSkillMath.travel(n("moveSpeed"),age,cast.range());
                double step=total-travelled;
                Location next=pos.clone().add(dx*step,dy*step,dz*step);
                Location check=pos.clone();
                for(double d=0;d<step;d+=.2){
                    check.setX(pos.getX()+dx*d);check.setY(pos.getY()+dy*d);check.setZ(pos.getZ()+dz*d);
                    if(!passable(check))return false;
                }
                if(!passable(next)||!render(id,next,(float)(heading+age*n("spinSpeed")),1,false))return false;
                if(boss!=null){
                    record Contact(Player player,double distance){}
                    List<Contact> contacts=null;
                    for(Player p:targets){
                        if(touched.contains(p.getUniqueId())||!a.participant(p))continue;
                        Location q=p.getLocation();
                        if(q.getWorld()!=pos.getWorld())continue;
                        double x=q.getX()-pos.getX(),z=q.getZ()-pos.getZ(),side=x*dz-z*dx;
                        double entry;
                        if(aerial){double y=q.getY()+.9-pos.getY(),along=x*dx+y*dy+z*dz;double perpendicular=Math.max(0,x*x+y*y+z*z-along*along);entry=VisualSkillMath.sweptEntry(along,perpendicular,0,step,hitRadius());}
                        else{if(Math.abs(q.getY()-pos.getY())>cast.height())continue;entry=VisualSkillMath.sweptEntry(x*dx+z*dz,side*side,0,step,hitRadius());}
                        if(!Double.isFinite(entry))continue;
                        if(contacts==null)contacts=new ArrayList<>();
                        contacts.add(new Contact(p,entry));
                    }
                    if(contacts!=null){
                        contacts.sort(Comparator.comparingDouble(Contact::distance).thenComparing(c->c.player().getUniqueId()));
                        for(var contact:contacts){
                            Player p=contact.player();
                            if(!a.participant(p)||!touched.add(p.getUniqueId()))continue;
                            // Overlapping lanes cannot multiply one round's damage.
                            if(roundHits.add(p.getUniqueId()))hurt(p,next,true);
                            if(cleaned||!flag("piercePlayers"))return false;
                        }
                    }
                }
                travelled=total;pos=next;
                return total<cast.range()&&age<flightTicks();
            }
        }
        final List<Shot> shots=new ArrayList<>();
        int nextRound;
        boolean passable(Location p){return loaded(p)&&a.inside(p)&&p.getBlock().isPassable();}
        int flightTicks(){return VisualSkillMath.movingDuration(n("moveSpeed"),cast.range(),n("effectTicks"));}
        Location trackingTarget(){
            if(pattern.turn()==0)return null;
            if(viewer!=null)return cast.centers().getFirst();
            for(Player p:targets)if(p.getUniqueId().equals(cast.target())&&a.participant(p)&&!p.isDead()){
                Location q=p.getLocation();
                if(q.getWorld()==origin.getWorld()&&a.inside(q))return q;
            }
            return null;
        }
        void barrage(int t){
            Location target=trackingTarget();
            for(var it=shots.iterator();it.hasNext();){
                var shot=it.next();
                if(!shot.advanceShot(t,target)){removeModel(shot.id);it.remove();}
                if(cleaned)return;
            }
            while(nextRound<pattern.rounds()&&pattern.due(nextRound)<=t){
                int round=nextRound++;
                int count=pattern.available(limit("displays",128,0,512)-displays,custom.parts());
                if(count==0)continue;
                // Already flying shots continue; only new rounds need a reachable target.
                var aim=boss==null?cast:ad.movingAim(cast,targets,true);
                if(aim==null){nextRound=pattern.rounds();break;}
                Location source=aim.origin().clone().add(0,.9,0);
                if(!passable(source))continue;
                double base=Math.toDegrees(Math.atan2(-aim.direction().getX(),aim.direction().getZ()));
                Set<UUID> roundHits=new HashSet<>();
                for(int i=0;i<count;i++){
                    Shot s=new Shot(round*pattern.count()+i,pattern.due(round),source.clone(),
                        base+pattern.angle(round,i,count),aerial?Math.toDegrees(Math.atan2(aim.centers().getFirst().getY()-aim.origin().getY(),Math.sqrt(horizontal(aim.centers().getFirst(),aim.origin())))):0,roundHits);
                    if(s.advanceShot(t,target))shots.add(s);else removeModel(s.id);
                    if(cleaned)return;
                }
            }
            if(shots.isEmpty()&&nextRound>=pattern.rounds())aborted=true;
        }

        void projectile(int t){
            double distance=VisualSkillMath.travel(n("moveSpeed"),t,cast.range());
            Location pos=origin.clone().add(0,.9,0).add(cast.direction().clone().multiply(distance));
            // Check the swept path, not merely its endpoint, so fast effects cannot cross walls.
            double before=lastTravelDistance;
            for(double d=before;d<distance;d+=.2){Location q=origin.clone().add(0,.9,0).add(cast.direction().clone().multiply(d));if(!loaded(q)||!a.inside(q)||!q.getBlock().isPassable()){aborted=true;return;}}
            if(!loaded(pos)||!a.inside(pos)||!pos.getBlock().isPassable()){aborted=true;return;}
            float yaw=pos.clone().setDirection(cast.direction()).getYaw()+(float)(t*n("spinSpeed"));
            if(!render(0,pos,yaw,1,false)){aborted=true;return;}
            lastTravelDistance=distance;
            // A projectile may hit each participant once, even when the first hit is lethal.
            // Preview never applies damage or stops on players.
            if(boss!=null)for(Player player:movingContacts(pos,before,distance)){
                if(!a.participant(player)||!hit.add(player.getUniqueId()))continue;
                hurt(player,pos,true);
                if(!flag("piercePlayers")){aborted=true;return;}
            }
            if(distance>=cast.range())aborted=true;
        }
        Location floor(Location loc){Location p=loc.clone();for(int i=0;i<8;i++,p.subtract(0,1,0)){if(!loaded(p)||!a.inside(p))return null;Location below=p.clone().subtract(0,1,0);if(loaded(below)&&p.getBlock().isPassable()&&below.getBlock().getType().isSolid()){p.setX(p.getBlockX()+.5);p.setZ(p.getBlockZ()+.5);return p;}}return null;}
        boolean render(int id,Location loc,float yaw,float scale,boolean horizontal){
            if(custom==null||cleaned||!loaded(loc)||!a.inside(loc))return false;
            usedModels.add(id);var group=models.get(id);
            Location base=loc.clone().add(0,n("visualOffsetY")/10d,0);if(!loaded(base)||!a.inside(base))return false;base.setYaw(0);base.setPitch(0);
            if(group==null){
                if(displays+custom.parts()>limit("displays",128,0,512))return false;
                group=new ArrayList<>();models.put(id,group);
                for(int i=0;i<custom.parts();i++){
                    var item=custom.item(i);ItemDisplay d=base.getWorld().spawn(base,ItemDisplay.class,e->{e.setPersistent(false);e.setItemStack(item);e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);e.setTeleportDuration(2);e.setInterpolationDuration(2);e.setBrightness(new Display.Brightness(15,15));});
                    group.add(d);displays++;
                }
            }
            for(int i=0;i<group.size();i++){
                var d=group.get(i);if(!d.isValid()||!d.teleport(base)){removeModel(id);return false;}
                d.setInterpolationDelay(0);var pose=custom.pose(i,(b.tick-started)/20f,yaw+n("visualYaw"),Math.max(.05f,scale*modelScale),horizontal);
                float width=n("visualWidth")/100f,height=n("visualHeight")/100f;
                d.setTransformationMatrix(new org.joml.Matrix4f().scaling(width,height,width).mul(pose));
            }
            return true;
        }
        void removeModel(int id){var group=models.remove(id);if(group!=null)for(var d:group){d.remove();displays--;}}
        void pruneModels(){for(int id:new ArrayList<>(models.keySet()))if(!usedModels.contains(id))removeModel(id);}
        void clean(){if(cleaned)return;cleaned=true;restore();for(int id:new ArrayList<>(models.keySet()))removeModel(id);spikeModels.clear();}
    }
    void limits(Player p,Runnable back){var ui=b.hub.panel(l("Efekt performans sınırları","Effect performance limits"),Material.COMPARATOR,back);String[] keys={"casts","displays"};int[] defaults={16,128},mins={1,0},maxs={64,512};String[] tr={"Eş zamanlı efektler","Görsel model parçaları"},en={"Concurrent effects","Display model parts"};for(int i=0;i<keys.length;i++){final int j=i;ui.button(11+i*2,Material.COMPARATOR,l(tr[i],en[i])+" • "+limit(keys[i],defaults[i],mins[i],maxs[i]),()->b.extra.prompt(p,v->{int n=Integer.parseInt(v);if(n<mins[j]||n>maxs[j])throw new IllegalArgumentException();b.getConfig().set("visual-limits."+keys[j],n);b.saveConfig();},()->limits(p,back),mins[j]+" – "+maxs[j]));}ui.button(31,Material.PAPER,l("Canlı kullanım","Live usage"),null,l("Efekt: ","Effects: ")+(active.size()+previews.size()),l("Model parçası: ","Displays: ")+displays);p.openInventory(ui.inv);}
}
