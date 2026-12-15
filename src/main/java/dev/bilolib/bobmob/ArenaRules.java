package dev.bilolib.bobmob;

/** Pure rules shared by the Paper adapter and standalone tests. */
final class ArenaRules {
    private ArenaRules(){}
    static boolean open(int hour,int from,int to){return from==to||(from<to?hour>=from&&hour<to:hour>=from||hour<to);}
    static double weighted(double damage,double tank,double heal,int tankWeight,int healWeight){return damage+tank*tankWeight/100d+heal*healWeight/100d;}
    static int bonus(int count,int percent){return (int)Math.round(count*percent/100d);}
    static int slots(int local,int localLimit,long global,int globalLimit){return (int)Math.max(0,Math.min(localLimit-local,globalLimit-global));}
}
