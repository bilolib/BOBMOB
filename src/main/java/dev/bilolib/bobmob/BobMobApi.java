package dev.bilolib.bobmob;

import java.util.*;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Read-only snapshots, safe to consume outside the server thread. Register listeners normally. */
public final class BobMobApi {
    public record Mob(UUID entity,String model,int level,double health,double maximum,String arena,boolean boss){}
    public record Arena(String id,String boss,String state,int players,long respawnAt,int kills){}
    public record Snapshot(List<Mob> mobs,List<Arena> arenas,int models){public Snapshot{mobs=List.copyOf(mobs);arenas=List.copyOf(arenas);}}
    private volatile Snapshot snapshot=new Snapshot(List.of(),List.of(),0);
    public Snapshot snapshot(){return snapshot;}
    void update(BobMob b){snapshot=new Snapshot(b.actors.values().stream().filter(a->!a.removed&&!a.dead&&!a.life.preview).map(BobMobApi::mob).toList(),b.arenas.all.values().stream().map(a->new Arena(a.id,a.model(),a.state(),a.players().size(),a.readyAt(),a.c.getInt("kills"))).toList(),b.models.size());}
    static Mob mob(BobMob.Actor a){return new Mob(a.body.getUniqueId(),a.model.id,a.mobLevel,a.body.getHealth(),a.maximum(),a.arena==null?"":a.arena.id,a.bar!=null);}
    public static final class MobEvent extends Event {
        public enum Kind{SPAWN,DEATH,DESPAWN}
        private static final HandlerList HANDLERS=new HandlerList();private final Mob mob;private final Kind kind;
        MobEvent(Mob mob,Kind kind){this.mob=mob;this.kind=kind;}
        public Mob mob(){return mob;} public Kind kind(){return kind;}
        public HandlerList getHandlers(){return HANDLERS;}public static HandlerList getHandlerList(){return HANDLERS;}
    }
}
