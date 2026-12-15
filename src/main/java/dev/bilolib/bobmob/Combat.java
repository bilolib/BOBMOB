package dev.bilolib.bobmob;
import static dev.bilolib.bobmob.BobMob.*;
import dev.bilolib.bobmob.BobMob.Actor;
import java.util.*;
import java.nio.file.*;
import java.io.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffectType;
final class Combat {
    final BobMob b;
    Combat(BobMob b){this.b=b;}
    String l(String tr,String en){return b.tools.l(tr,en);}
    static final List<String> elements=List.of("fire","ice","storm","poison","dark");
    void menu(Player p,Model m,int pg){
        Runnable back=()->menu(p,m,pg);
        var ui=b.hub.panel(m.id,Material.SHIELD,()->b.editor(p,m,pg));
        b.tools.cycle(p,m,ui,11,Material.SHIELD,l("Kalkan canı","Shield HP"),"combat.shield",List.of(0,10,25,50,100,200,500),0,back);
        b.tools.cycle(p,m,ui,13,Material.ANVIL,l("Sersemleme eşiği","Stagger threshold"),"combat.stagger",List.of(0,10,25,50,100,200),0,back);
        b.tools.cycle(p,m,ui,15,Material.TARGET,l("Kafa isabeti %","Head hit %"),"combat.head",List.of(100,125,150,175,200),100,back);
        var icons=List.of(Material.BLAZE_POWDER,Material.BLUE_ICE,Material.LIGHTNING_ROD,Material.SPIDER_EYE,Material.ECHO_SHARD);
        String[] labels=l("Ateş,Buz,Elektrik,Zehir,Karanlık","Fire,Ice,Storm,Poison,Dark").split(",");
        for(int i=0;i<5;i++)b.tools.cycle(p,m,ui,20+i,icons.get(i),labels[i]+l(" direnci %"," resist %"),"combat."+elements.get(i),List.of(0,25,50,75,100,-50,-25),0,back);
        b.tools.cycle(p,m,ui,29,Material.BELL,l("Alan uyarısı","Telegraph"),"combat.warn",List.of(true,false),true,back);
        b.tools.cycle(p,m,ui,31,Material.NAME_TAG,l("Hasar bildirimi","Damage feedback"),"combat.feedback",List.of(false,true),false,back);
        b.tools.cycle(p,m,ui,33,Material.SOUL_LANTERN,l("Ölüm efekti","Death FX"),"combat.death",List.of("off","soul","ash","spark"),"off",back);
        ui.button(40,Material.BOOK,l("Direnç ve zayıflık","Resistance and weakness"),null,l("Negatif değer daha fazla hasar verir.","Negative values amplify damage."),l("Sersemleme • 1,5 sn, arena bossları","Stagger • 1.5 s, arena bosses"));
        b.showModelMenu(p,ui,m);
    }
    static void ring(Location c,double radius){
        if(c==null||c.getWorld()==null)return;
        var dust=new Particle.DustOptions(Color.fromRGB(255,84,40),1.2f);
        for(int i=0;i<28;i++){
            double a=i*Math.PI/14;
            c.getWorld().spawnParticle(Particle.DUST,c.getX()+Math.cos(a)*radius,c.getY()+.16,c.getZ()+Math.sin(a)*radius,1,0,0,0,0,dust);
        }
    }
    void warn(ArenaAdvanced.Cast cast){
        Actor a=cast.owner();if(b.busy||!a.spec.getBoolean("combat.warn",true))return;
        String t=cast.type();
        if(t.equals("dash")||t.equals("laser")){
            for(int i=1;i<=Math.min(32,cast.range());i++)cast.origin().getWorld().spawnParticle(Particle.FLAME,cast.origin().clone().add(cast.direction().clone().multiply(i)).add(0,.25,0),1,0,0,0,0);
        }else if(Set.of("meteor","leap","slam","shockwave","melee").contains(t)){
            int diameter=(int)MobSkillSettings.defaultValue(a.spec,cast.ability(),t,"hitDiameter");
            double r=t.equals("shockwave")?cast.range():Math.clamp(a.spec.getDouble("bossSkillSettings."+cast.ability()+".hitDiameter",diameter)/2,.5,32);
            if(t.equals("slam")||t.equals("shockwave"))ring(cast.origin(),r);
            else for(var pos:cast.centers())ring(pos,r);
        }
    }
    String element(EntityDamageEvent e,Player p){
        var cause=e.getCause().name();
        if(Set.of("FIRE","FIRE_TICK","HOT_FLOOR","LAVA").contains(cause))return "fire";
        if(cause.equals("FREEZE"))return "ice";
        if(cause.equals("LIGHTNING"))return "storm";
        if(cause.equals("POISON"))return "poison";
        if(cause.equals("WITHER"))return "dark";
        if(p==null)return "";
        var held=p.getInventory().getItemInMainHand();
        var item=held.getItemMeta();
        if(item!=null){String key=item.getPersistentDataContainer().get(new NamespacedKey(b,"element"),org.bukkit.persistence.PersistentDataType.STRING);
            if(key!=null&&elements.contains(key))return key;}
        if(e.getDamageSource().getDirectEntity() instanceof org.bukkit.entity.Snowball)return "ice";
        if(held.getType()==Material.POWDER_SNOW_BUCKET)return "ice";
        if(held.getType()==Material.LIGHTNING_ROD)return "storm";
        if(held.getType()==Material.SPIDER_EYE)return "poison";
        if(held.getType()==Material.ECHO_SHARD)return "dark";
        if(held.getType()==Material.BLAZE_ROD)return "fire";
        if(held.containsEnchantment(org.bukkit.enchantments.Enchantment.FIRE_ASPECT))return "fire";
        return "";
    }
    void hit(Actor a,EntityDamageEvent e){
        if(a.life.preview||!a.spec.contains("combat")||e.getDamage()<=0)return;
        Player p=e.getDamageSource().getCausingEntity() instanceof Player player?player:null;
        String el=element(e,p);double raw=e.getDamage();
        if(!el.isEmpty())raw*=1-Math.clamp(a.spec.getInt("combat."+el),-100,100)/100d;
        boolean head=e.getDamageSource().getDirectEntity() instanceof org.bukkit.entity.Projectile arrow&&arrow.getLocation().getY()>=a.body.getLocation().getY()+a.body.getHeight()*.75;
        if(head)raw*=Math.clamp(a.spec.getInt("combat.head",100),100,300)/100d;
        if(a.shield<0)a.shield=Math.clamp(a.spec.getInt("combat.shield"),0,5000);
        if(a.shield>0&&raw>0){
            double used=Math.min(a.shield,raw);raw-=used;a.shield-=used;
            if(p!=null)p.sendActionBar(Menu.line(a.shield==0?l("Kalkan kırıldı","Shield broken"):"◆ "+Math.ceil(a.shield),AQUA));
            if(a.shield==0)a.body.getWorld().playSound(a.body.getLocation(),Sound.ITEM_SHIELD_BREAK,1,1);
        }
        if(raw<=0){e.setCancelled(true);return;}
        e.setDamage(raw);
        if(p!=null&&a.spec.getBoolean("combat.feedback")){
            boolean crit=head||p.getFallDistance()>0&&!p.isOnGround()&&!p.isSprinting()&&e.getDamageSource().getDirectEntity()==p;
            p.sendActionBar(Menu.line((crit?"✦ ":"♥ ")+String.format(Locale.ROOT,"%.1f",e.getFinalDamage())+" "+el,crit?GOLD:CORAL));
        }
    }
    void stagger(Actor a,double damage){
        int threshold=a.spec.getInt("combat.stagger");
        if(a.arena==null||a.arenaAdd||threshold<=0||b.tick<a.stunnedUntil+60||damage>=a.body.getHealth())return;
        a.pressure+=damage;
        if(a.pressure>=threshold){
            a.pressure=0;a.stunnedUntil=b.tick+30;a.pendingTarget=null;a.stopPath();b.arenas.advanced.interrupt(a);
            if(!Burrow.enabled(a))a.body.getWorld().spawnParticle(Particle.CRIT,a.body.getEyeLocation(),16,.5,.3,.5,.05);
        }
    }
    void death(Actor a){
        Particle particle=switch(a.spec.getString("combat.death","off")){case "soul"->Particle.SOUL;case "ash"->Particle.ASH;case "spark"->Particle.ELECTRIC_SPARK;default->null;};
        if(particle!=null&&!a.life.preview)a.body.getWorld().spawnParticle(particle,a.body.getEyeLocation(),45,.45,.6,.45,.08);
    }
}
