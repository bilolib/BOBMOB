package dev.bilolib.bobmob;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import java.lang.reflect.*;

/** Optional WorldGuard 7 flag checks; no runtime dependency when WorldGuard is absent. */
final class RegionBridge implements Listener {
    final BobMob b; RegionBridge(BobMob b){this.b=b;}
    boolean warned;
    boolean test(Location loc,Player p,String flag){var plugin=Bukkit.getPluginManager().getPlugin("WorldGuard");if(plugin==null||!plugin.isEnabled()||!b.getConfig().getBoolean("worldguard",true))return true;try{ClassLoader cl=plugin.getClass().getClassLoader();Class<?> wg=cl.loadClass("com.sk89q.worldguard.WorldGuard"), adapter=cl.loadClass("com.sk89q.worldedit.bukkit.BukkitAdapter"), regionQuery=cl.loadClass("com.sk89q.worldguard.protection.regions.RegionQuery"), stateFlag=cl.loadClass("com.sk89q.worldguard.protection.flags.StateFlag"), subject=cl.loadClass("com.sk89q.worldguard.protection.association.RegionAssociable"), weLoc=cl.loadClass("com.sk89q.worldedit.util.Location");Object instance=wg.getMethod("getInstance").invoke(null);Object platform=wg.getMethod("getPlatform").invoke(instance);Object container=cl.loadClass("com.sk89q.worldguard.internal.platform.WorldGuardPlatform").getMethod("getRegionContainer").invoke(platform);Object query=cl.loadClass("com.sk89q.worldguard.protection.regions.RegionContainer").getMethod("createQuery").invoke(container);Object location=adapter.getMethod("adapt",Location.class).invoke(null,loc);Object player=p==null?null:plugin.getClass().getMethod("wrapPlayer",Player.class).invoke(plugin,p);Object flags=Array.newInstance(stateFlag,1);Array.set(flags,0,cl.loadClass("com.sk89q.worldguard.protection.flags.Flags").getField(flag).get(null));return (boolean)regionQuery.getMethod("testState",weLoc,subject,flags.getClass()).invoke(query,location,player,flags);}catch(ReflectiveOperationException|RuntimeException|LinkageError e){if(!warned){warned=true;b.getLogger().warning("WorldGuard bridge unavailable; protected actions blocked: "+e);}return false;}}
    @EventHandler(priority=EventPriority.HIGH,ignoreCancelled=true) public void damage(EntityDamageEvent e){var victim=b.sourceActor(e.getEntity());var attacker=b.sourceActor(e.getDamageSource().getCausingEntity());if(victim!=null&&e.getDamageSource().getCausingEntity() instanceof Player p&&!test(e.getEntity().getLocation(),p,"DAMAGE_ANIMALS")&& !victim.spec.getBoolean("hostile"))e.setCancelled(true);if(attacker!=null&&e.getEntity() instanceof Player p&&!test(p.getLocation(),p,"MOB_DAMAGE"))e.setCancelled(true);}
}
