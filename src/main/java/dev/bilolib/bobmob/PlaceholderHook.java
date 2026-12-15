package dev.bilolib.bobmob;

/** Keeps optional PlaceholderAPI types (including synthetic lambda signatures)
 * out of BobMob, whose methods Paper inspects when registering listeners. */
final class PlaceholderHook {
    private PlaceholderHook(){}

    static Runnable register(BobMob plugin){
        BobMobExpansion expansion=new BobMobExpansion(plugin);
        if(!expansion.register()) return ()->{};
        return ()->expansion.unregister();
    }
}
