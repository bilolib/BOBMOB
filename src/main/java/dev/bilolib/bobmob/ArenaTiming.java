package dev.bilolib.bobmob;

/** Pure encounter timing rules, independent of the server API. */
final class ArenaTiming {
    private ArenaTiming() {}
    static long emptySince(long previous,long now,int players){return players>0?0:previous==0?now:previous;}
    static boolean despawn(long emptySince,long now,boolean enabled,int seconds){return enabled&&emptySince>0&&now-emptySince>=seconds*1000L;}
    static boolean spawn(long now,long retryAt,long respawnAt,int players,int minPlayers,boolean spawnEmpty,boolean despawnEmpty){return now>=retryAt&&now>=respawnAt&&(players>=minPlayers||players==0&&spawnEmpty&&!despawnEmpty);}
}
