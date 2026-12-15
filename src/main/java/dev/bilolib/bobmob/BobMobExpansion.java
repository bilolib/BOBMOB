package dev.bilolib.bobmob;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** Loaded only when PlaceholderAPI is enabled. */
final class BobMobExpansion extends PlaceholderExpansion {
    final BobMob b;
    BobMobExpansion(BobMob b){this.b=b;}
    @Override public String getIdentifier(){return "bobmob";}
    @Override public String getAuthor(){return "BiloliB";}
    @Override public String getVersion(){return b.getPluginMeta().getVersion();}
    @Override public boolean persist(){return true;}
    @Override public String onRequest(OfflinePlayer p,String key){var snap=b.api.snapshot();return switch(key){case "active_mobs"->String.valueOf(snap.mobs().size());case "models"->String.valueOf(snap.models());case "arenas"->String.valueOf(snap.arenas().size());default->{if(!key.startsWith("arena_"))yield null;String k=key.substring(6);var row=snap.arenas().stream().filter(a->k.equals(a.id()+"_players")||k.equals(a.id()+"_kills")||k.equals(a.id()+"_state")||k.equals(a.id()+"_respawn")).findFirst().orElse(null);if(row==null)yield null;yield k.endsWith("_players")?""+row.players():k.endsWith("_kills")?""+row.kills():k.endsWith("_state")?row.state():""+Math.max(0,(row.respawnAt()-System.currentTimeMillis()+999)/1000);}};}
}
