package dev.bilolib.bobmob;

import dev.bilolib.bobmob.BobMob.Actor;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import net.kyori.adventure.text.Component;
import static dev.bilolib.bobmob.BobMob.*;

final class Rewards {
    final BobMob b;
    Rewards(BobMob b){this.b=b;}
    void give(Player p,ItemStack item){
        for(var rest:p.getInventory().addItem(item).values())p.getWorld().dropItemNaturally(p.getLocation(),rest);
    }
    void roll(Actor a,Player p,List<ItemStack> drops){
        var rng=ThreadLocalRandom.current();
        for(int i=0;i<7;i++){
            String root="prizes.s"+i+".";
            ItemStack template=b.catalog.prize(a.spec,root);
            if(template==null||template.getType().isAir()||rng.nextInt(100)>=a.spec.getInt(root+"chance",100))continue;
            int min=Math.clamp(a.spec.getInt(root+"min",1),1,64);
            int quantity=rng.nextInt(min,Math.clamp(a.spec.getInt(root+"max",1),min,64)+1);
            if(a.spec.getBoolean("announceRare")&&a.spec.getInt(root+"chance",100)<=5)
                Bukkit.broadcast(Menu.line("✦ "+b.mobTitle(a.model.id)+" • ",GOLD).append(template.displayName()).append(Menu.line(" ×"+quantity+(p==null?"":" • "+p.getName()),MINT)));
            if(p!=null)p.sendMessage(Menu.line("◆ "+b.mobTitle(a.model.id)+"  +"+quantity+"  ",MINT).append(template.displayName()));
            while(quantity>0){
                int count=Math.min(template.getMaxStackSize(),quantity);
                if(count<1)break;
                ItemStack stack=template.asQuantity(count);
                if(p==null)drops.add(stack);else b.arenas.advanced.deliver(a,p,stack);
                quantity-=count;
            }
        }
    }
    void death(Actor a,EntityDeathEvent e){
        if(a.owner!=null){
            for(ItemStack item:a.life.bag)if(item!=null)e.getDrops().add(item.clone());
            return;
        }
        if(a.life.preview)return;
        if(!a.spec.getBoolean("personal")&&(!a.killer||a.body.getKiller()!=null))roll(a,null,e.getDrops());
    }
    Component killLine(Actor a,int xp){
        var line=Menu.line("⚔ "+b.tr("killLabel"),MINT).append(DIVIDER).append(b.mobLabel(a));
        return xp>0?line.append(DIVIDER).append(Menu.line(b.tr("droppedXp",xp),GOLD)):line;
    }
    Component victory(Actor a,Player killer,List<Map.Entry<UUID,Double>> ranking){
        var line=Menu.line("✦ "+b.tr("victoryTitle"),GOLD).append(DIVIDER).append(b.mobLabel(a));
        if(a.arena!=null){
            long seconds=Math.max(1,(System.currentTimeMillis()-a.arena.started)/1000);
            line=line.append(Menu.line(String.format(java.util.Locale.ROOT,"\n  ◷ %02d:%02d  •  %s %d",seconds/60,seconds%60,
                b.tools.l("Hasar veren","Contributors"),ranking.size()),AQUA));
        }
        if(killer!=null)line=line.append(Menu.line("\n  "+b.tr("finalHit")+"  ",0xAFBED1))
            .append(Menu.line(killer.getName(),MINT));
        int place=0;
        for(var entry:ranking){
            String name=a.life.damageNames.get(entry.getKey());
            if(name==null)continue;
            if(place==0)line=line.append(Menu.line("\n  "+b.tr("topDamage"),0xAFBED1));
            int color=switch(++place){case 1->GOLD;case 2->0xD1DFEF;default->0xE5A578;};
            line=line.append(Menu.line("\n  "+place+".  ",color)).append(Menu.line(name,0xF4F8FF))
                .append(DIVIDER).append(Menu.line(b.tr("damageTotal",Math.round(entry.getValue())),CORAL));
            if(place==3)break;
        }
        if(a.arena!=null)line=line.append(Menu.line("\n  ◷ "+b.tr("respawnIn",a.arena.n("respawn",300,0,86400)),0xAFBED1));
        else if(a.automatic)line=line.append(Menu.line("\n  ◷ "+b.tr("respawnIn",bounded(a.spec,"cooldown",1,86400)),0xAFBED1));
        return line;
    }
    void finish(Actor a,int xp){
        if(a.owner!=null||a.life.preview)return;
        var c=a.spec;
        Set<Player> recipients=new LinkedHashSet<>();
        var killer=a.body.getKiller();
        if(killer!=null)recipients.add(killer);
        if(a.bar!=null){
            var ranking=a.life.damage.entrySet().stream()
                .sorted(Map.Entry.<UUID,Double>comparingByValue().reversed().thenComparing(Map.Entry::getKey)).toList();
            if(b.getConfig().getBoolean("bossKillMessages",true)){
                Set<Player> audience=new LinkedHashSet<>(a.bar.getPlayers());
                if(killer!=null)audience.add(killer);
                var message=victory(a,killer,ranking);
                for(Player viewer:audience)viewer.sendMessage(message);
            }
            b.arenas.topRecipients(a,ranking,recipients);
            if(c.getBoolean("contributors"))for(var entry:ranking){
                var p=Bukkit.getPlayer(entry.getKey());
                if(p!=null&&p.getWorld()==a.last.getWorld()&&p.getLocation().distanceSquared(a.last)<=96*96)recipients.add(p);
            }
        }else if(killer!=null&&b.getConfig().getBoolean("mobKillMessages",true)){
            killer.sendActionBar(killLine(a,xp));
        }
        if(a.arena!=null&&c.getBoolean("contributors"))for(UUID id:b.arenas.advanced.contributors(a)){Player p=Bukkit.getPlayer(id);if(p!=null&&a.arena.participant(p))recipients.add(p);}
        for(var p:recipients){
            if(!b.arenas.eligible(a,p))continue;
            if(a.arena!=null)b.arenas.rewarded(a,p);
            if(c.getBoolean("personal"))roll(a,p,null);
            if(b.events.has(a.arena,"hunt")||b.events.has(a.arena,"season"))roll(a,p,null);
            b.arenas.giveTop(a,p);b.arenas.advanced.bonuses(a,p);
            var id=c.getString("bobItem","");
            if(id.matches("[a-zA-Z0-9_./-]+")&&Bukkit.getPluginManager().isPluginEnabled("bobitem"))
                b.arenas.advanced.dispatchReward(a,"bobitem give "+p.getName()+" "+id+" "+Math.clamp(c.getInt("bobAmount",1),1,64));
            int money=Math.clamp(c.getInt("money"),0,1000000);
            if(money>0){
                var cmd=b.getConfig().getString("moneyCommand","eco give {player} {amount}");
                if(Bukkit.getPluginCommand(cmd.split(" ")[0])!=null)b.arenas.advanced.dispatchReward(a,cmd.replace("{amount}",""+money).replace("{player}",p.getName()));
                else b.getLogger().warning("Economy • "+cmd.split(" ")[0]);
            }
            for(String command:c.getStringList("rewardCommands"))if(!command.isBlank())b.arenas.advanced.dispatchReward(a,command.replace("{player}",p.getName()));
        }
    }
    void dispatch(String command){
        Bukkit.getScheduler().runTask(b,()->Bukkit.dispatchCommand(Bukkit.getConsoleSender(),command));
    }
}
