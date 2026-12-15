package dev.bilolib.bobmob;

import com.sun.net.httpserver.HttpServer;
import java.io.*;
import net.kyori.adventure.text.Component;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.plugin.java.JavaPlugin;

public class BobMob extends JavaPlugin implements Listener {
    static final UUID PACK=UUID.fromString("00b02eab-8163-4a2f-bb51-a4dfec813752");
    final Catalog catalog=new Catalog(this);
    Languages languages;
    Wildlife wild;
    final Hub hub=new Hub(this);
    final Simulation sim=new Simulation(this);
    final Rewards rewards=new Rewards(this);
    final MobExtensions extra=new MobExtensions(this);
    final BobMobApi api=new BobMobApi(); final RegionBridge regions=new RegionBridge(this);
    private Runnable unregisterExpansion=()->{};
    Arenas arenas;
    final Map<UUID,Actor> boxes=new HashMap<>();
    boolean busy;
    void park(Actor a,boolean sleeping){
        if(a.dead||a.life.preview||a.arena!=null)return;
        if(a.owner!=null)persist(a,sleeping);else wild.save(a,sleeping);
    }
    String tr(String key,Object... args){return languages.text(key,args);}
    Path dir;
    Path storage(String name){return StorageLayout.resolve(dir,name);}
    HttpServer http;
    volatile byte[] zip;
    byte[] hash;
    final java.util.concurrent.atomic.AtomicBoolean force=new java.util.concurrent.atomic.AtomicBoolean(true);
    Map<String,Model> models=new TreeMap<>();
    List<Model> mainModels=List.of();
    Map<String,YamlConfiguration> settings=new HashMap<>();
    Map<UUID,Actor> actors=new HashMap<>();
    final Map<String,Long> readyAt=new HashMap<>();
    final Set<String> triggered=new HashSet<>();
    static final Map<String,Object> DEFAULTS=Map.ofEntries(
        Map.entry("hostile",false),Map.entry("drop","AIR"),Map.entry("baseMob","auto"),Map.entry("overworld",true),Map.entry("nether",true),Map.entry("endWorld",true),
        Map.entry("biomes",List.of("*")),Map.entry("spawnChance",100),
        Map.entry("lightMin",0),Map.entry("lightMax",15),Map.entry("heightMin",-2048),Map.entry("heightMax",2047),
        Map.entry("nearMin",8),Map.entry("nearMax",24),Map.entry("weather","anyWeather"),Map.entry("ground","dryGround"),
        Map.entry("xp",0), Map.entry("chance",100), Map.entry("amount",1),
        Map.entry("killer",false), Map.entry("boss",false), Map.entry("speed",100),
        Map.entry("range",32), Map.entry("immune",false), Map.entry("mode","off"),
        Map.entry("day",true),Map.entry("night",true),Map.entry("cooldown",60),
        Map.entry("radius",16), Map.entry("limit",1),
        Map.entry("health",20),Map.entry("damage",3),Map.entry("scale",1.0),
        Map.entry("startHp",100),Map.entry("regen",0),Map.entry("period",5),Map.entry("rest",10),
        Map.entry("showHp",false),Map.entry("guard",false),Map.entry("guardRadius",12),
        Map.entry("strike",20),Map.entry("push",true),Map.entry("armor",0),Map.entry("resist",0),
        Map.entry("fall",false),Map.entry("drown",false),Map.entry("interact",false),Map.entry("info",true),
        Map.entry("feed",false),Map.entry("food","APPLE"),Map.entry("healing",4),Map.entry("tame",false),
        Map.entry("bait","BONE"),Map.entry("odds",100),Map.entry("protect",true),
        Map.entry("follow",4),Map.entry("safe",true)
    );
    static final String MUTANT="mutant_zombie";
    static void mutantDefaults(YamlConfiguration c){
        c.set("baseMob","husk");c.set("hostile",true);c.set("boss",true);
        c.set("health",150);c.set("damage",9);c.set("armor",6);c.set("speed",90);
        c.set("phases",true);c.set("mode","off");
        c.set("xp",50);c.set("drop","ROTTEN_FLESH");c.set("amount",6);
    }
    String mobTitle(String id){
        if(MUTANT.equals(id))return tr("mutantZombie");
        if(id.equals("crab"))return tr("crabName");
        String text=id.replace('_',' ').replace('-',' ').trim();
        return text.isEmpty()?id:Character.toUpperCase(text.charAt(0))+text.substring(1);
    }
    static String role(YamlConfiguration c){return c.getBoolean("guard")?"guard":c.getBoolean("hostile")?"hostile":"passive";}
    static int bounded(YamlConfiguration c,String key,int min,int max){
        return Math.clamp(c.getInt(key,(int)DEFAULTS.get(key)),min,max);
    }
    static boolean allowedTime(YamlConfiguration c,long time){
        return c.getBoolean(time<13000||time>=23000?"day":"night",true);
    }
    void delay(String id){
        var c=settings.get(id);
        if(c!=null)readyAt.put(id,System.currentTimeMillis()+1000L*bounded(c,"cooldown",1,86400));
    }
    static Location point(YamlConfiguration c){
        String world=c.getString("point.world","");
        World w=world.isBlank()?null:Bukkit.getWorld(world);
        if(w==null)return null;
        return new Location(w,c.getDouble("point.x"),c.getDouble("point.y"),c.getDouble("point.z"),(float)c.getDouble("point.yaw"),0);
    }
    boolean inRange(Location loc,int r){
        for(Player p:loc.getWorld().getPlayers()){
            if(p.isDead()||p.getGameMode()==GameMode.SPECTATOR)continue;
            if(p.getLocation().distanceSquared(loc)<=r*r)return true;
        }
        return false;
    }
    int spawnRound;
    void automatic(){
        boolean searchAround=spawnRound++%optimization.spawnSeconds()==0;
        if(models.isEmpty())return;
        var assigned=arenas.assignedModels();
        Map<String,Integer> counts=new HashMap<>();
        for(var a:actors.values())if(a.owner==null&&!a.life.preview)counts.merge(a.model.id,1,Integer::sum);
        for(var m:models.values()){
            var c=settings.get(m.id);
            if(assigned.contains(m.id))continue;
            String mode=c.getString("mode","off");
            boolean around=mode.equals("around"),proximity=mode.equals("approach");
            if(around&&(!searchAround||busy&&((spawnRound-1)/optimization.spawnSeconds())%2!=0))continue;
            if(!around&&!mode.equals("timer")&&!proximity)continue;
            Location pos=around?null:point(c);
            if(!around&&pos==null)continue;
            if(proximity&&!inRange(pos,bounded(c,"radius",1,128))){
                triggered.remove(m.id);continue;
            }
            if(proximity&&triggered.contains(m.id))continue;
            if(System.currentTimeMillis()<readyAt.getOrDefault(m.id,0L))continue;
            if(c.getStringList("biomes").isEmpty()||c.getInt("spawnChance",100)<=0)continue;
            int count=counts.getOrDefault(m.id,0);
            if(count>=(c.getBoolean("boss")?1:bounded(c,"limit",1,20)))continue;
            if(around){
                if(Bukkit.getOnlinePlayers().isEmpty())continue;
                pos=Habitats.around(c,catalog);
                if(pos==null)continue;
            }else{
                if(!Habitats.worldAllowed(c,pos.getWorld())||!Habitats.matches(c,pos))continue;
                if(c.contains("floors")&&(pos.getBlockY()<=pos.getWorld().getMinHeight()||!catalog.floor(c.getStringList("floors"),pos.clone().subtract(0,1,0).getBlock())))continue;
                if(!pos.getBlock().isPassable()||!pos.clone().add(0,1,0).getBlock().isPassable())continue;
            }
            delay(m.id);
            if(java.util.concurrent.ThreadLocalRandom.current().nextInt(100)>=bounded(c,"spawnChance",0,100))continue;
            try{
                sim.herd(m,pos,count);
            }catch(Exception ex){getLogger().warning(m.id+" • "+ex);}
        }
    }
    int tick,actorSequence;

    final long[] costs=new long[100];
    int samples,writeIndex;
    void performance(CommandSender s){
        int tracked=0,parts=0;
        var counts=new HashMap<String,Integer>();
        for(var a:actors.values()){
            if(a.rendered)tracked++;
            parts+=a.displays.size()+(a.namePlate==null?0:1);
            counts.merge(a.model.id,a.displays.size()+(a.namePlate==null?0:1),Integer::sum);
        }
        s.sendMessage(Menu.line(tr("optTitle")+" • "+tr(optimization.profile()),AQUA));
        s.sendMessage(Menu.line(tr("perfActors",actors.size(),tracked,parts,pausedPets.size()),MINT));
        s.sendMessage(Menu.line(tr("perfQueue",sleeping.size(),retryPets.size(),pendingPacks.size()),GOLD));
        var runtime=Runtime.getRuntime();s.sendMessage(extra.l("JVM bellek (MiB): ","JVM memory (MiB): ")+(runtime.totalMemory()-runtime.freeMemory())/1048576+" / "+runtime.maxMemory()/1048576+" • TPS: "+String.format(Locale.ROOT,"%.2f",Bukkit.getTPS()[0]));
        s.sendMessage(extra.l("Aktif arena: ","Active arenas: ")+arenas.all.values().stream().filter(Arenas.Arena::alive).count()+" • "+extra.l("Yardımcı mob: ","Minions: ")+arenas.all.values().stream().mapToInt(a->a.adds.size()).sum());
        if(samples>0){
            long[] times=Arrays.copyOf(costs,samples);
            Arrays.sort(times);
            s.sendMessage(tr("perfTimes",samples,ms(times[samples/2]),ms(times[(int)Math.ceil(samples*.95)-1]),ms(times[samples-1])));
        }
        counts.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed()).limit(5)
            .forEach(e->s.sendMessage(tr("perfModel",e.getKey(),e.getValue())));
    }
    static String ms(long nanos){return String.format(Locale.ROOT,"%.3f",nanos/1_000_000d);}
    final List<Actor> updates=new ArrayList<>();
    public void onEnable(){
        dir=getDataFolder().toPath();
        try{
            int moved=StorageLayout.prepare(dir);
            if(moved>0)getLogger().info("BobMob • Klasör düzeni güncellendi / Storage migrated • "+moved);
        }catch(IOException ex){throw new IllegalStateException("BobMob storage / Dosya düzeni: "+ex.getMessage(),ex);}
        saveDefaultConfig();
        if(!getConfig().contains("schemaVersion",true)){getConfig().set("schemaVersion",2);saveConfig();}
        Bukkit.getScheduler().runTaskTimer(this,catalog::refresh,40,40);
        loadOptimization();
        languages=new Languages(this);bench.init();
        if(!getConfig().isSet("language")||!getConfig().contains("language",true))saveConfig();

        try {
            for(String sub:List.of("models","mobs","resourcepack","packs","installed","packs/updates","exports","sounds",SkillAssets.FOLDER))Files.createDirectories(storage(sub));
            if(Files.isDirectory(storage("boss-skills"))||Files.isDirectory(storage("mob-skills")))
                getLogger().warning("Legacy skill folders are no longer scanned. Move your skill files to content/"+SkillAssets.FOLDER+" (keep file names and matching .png.mcmeta files; do not overwrite duplicates). / Eski yetenek dosyalarini content/"+SkillAssets.FOLDER+" klasorune tasiyin.");
            Path crab=storage("models/crab.bbmodel");
            if(Files.isRegularFile(crab,LinkOption.NOFOLLOW_LINKS)&&Files.size(crab)<1000000){
                String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(crab)));
                if(digest.equals("76217ddd4e0d1b7cd1ac9044cd0bf6db410453e87823199c00ff4dd287cc680b")){
                    Path backup=Files.createDirectories(storage("backups")).resolve("crab-0.4.1-"+UUID.randomUUID()+".bbmodel.bak");
                    Files.copy(crab,backup);
                    Path temp=Files.createTempFile(dir,"crab-",".tmp");
                    try(var input=Objects.requireNonNull(getResource("models/crab.bbmodel"))){
                        Files.copy(input,temp,StandardCopyOption.REPLACE_EXISTING);
                        Files.move(temp,crab,StandardCopyOption.REPLACE_EXISTING);
                    }
                    getLogger().info("Crab 0.4.2 • "+backup.getFileName());
                }
            }
            Path mutantMarker=storage(".mutant-zombie-installed");
            if(!Files.exists(mutantMarker,LinkOption.NOFOLLOW_LINKS)){
                String path="models/"+MUTANT+".bbmodel";
                if(!Files.exists(storage(path),LinkOption.NOFOLLOW_LINKS)){
                    try(var stream=Objects.requireNonNull(getResource(path))){
                        Files.copy(stream,storage(path));
                    }
                }
                Files.createFile(mutantMarker);
            }
            Path marker=storage(".crab-installed");
            if(!Files.exists(marker)){
                if(!Files.exists(storage("models/crab.bbmodel")))try(var in=Objects.requireNonNull(getResource("models/crab.bbmodel"))){Files.copy(in,crab);}
                Path old=storage("models/filiz.bbmodel");
                if(Files.isRegularFile(old,LinkOption.NOFOLLOW_LINKS)&&Files.size(old)<1000000){
                    String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(old)));
                    if(hash.equals("0a60c36b5a1a8a54489bba68570be6835cf09f3cf1f18241ad0915acf7532b5d")){
                        Path backups=Files.createDirectories(storage("backups"));
                        Files.move(old,backups.resolve("filiz-"+UUID.randomUUID()+".bbmodel.bak"));
                    }
                }
                Files.createFile(marker);
            }
        }catch(Exception e){throw new IllegalStateException(e);}
        if(getConfig().getBoolean("http"))try{
            http=HttpServer.create(new InetSocketAddress(getConfig().getString("bind","127.0.0.1"),getConfig().getInt("port")),8);
            http.createContext("/bobmob.zip",exchange->{
                try(exchange){
                    byte[] body=zip;
                    if(body==null||!exchange.getRequestURI().getPath().equals("/bobmob.zip")){exchange.sendResponseHeaders(404,-1);return;}
                    exchange.getResponseHeaders().set("Content-Type","application/zip");
                    exchange.getResponseHeaders().set("Cache-Control","no-cache");
                    exchange.sendResponseHeaders(200,body.length);
                    exchange.getResponseBody().write(body);
                }
            });
            http.start();
        }catch(Exception e){http=null;getLogger().warning(tr("httpError")+" • "+e);}
        try{wild=new Wildlife(this);}catch(Exception e){throw new IllegalStateException(e);}
        arenas=new Arenas(this);arenas.load();
        Bukkit.getPluginManager().registerEvents(arenas,this);
        Bukkit.getPluginManager().registerEvents(arenas.advanced,this);
        Bukkit.getPluginManager().registerEvents(arenas.advanced.visual,this);
        Bukkit.getScheduler().runTaskTimer(this,arenas.advanced::pulse,20,20);
        Bukkit.getScheduler().runTaskTimer(this,arenas.advanced::combatTick,2,2);
        Bukkit.getScheduler().runTaskTimer(this,arenas::pulse,20,20);
        Bukkit.getScheduler().runTaskTimer(this,wild::restore,30,40);
        Bukkit.getScheduler().runTaskTimer(this,sim::pulse,20,20);
        Bukkit.getScheduler().runTaskTimer(this,hub::backup,200,72000);
        try{loadPets();}catch(IOException e){throw new IllegalStateException(e);}
        Bukkit.getScheduler().runTaskTimer(this,this::restorePets,15,40);
        Bukkit.getPluginManager().registerEvents(this,this);
        Bukkit.getPluginManager().registerEvents(extra,this);
        Bukkit.getPluginManager().registerEvents(regions,this);
        Bukkit.getServicesManager().register(BobMobApi.class,api,this,org.bukkit.plugin.ServicePriority.Normal);
        Bukkit.getScheduler().runTaskTimer(this,()->api.update(this),20,20);
        if(Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")){
            try{unregisterExpansion=PlaceholderHook.register(this);}
            catch(LinkageError|RuntimeException ex){getLogger().warning("PlaceholderAPI: "+ex);}
        }
        Bukkit.getScheduler().runTaskTimer(this,this::automatic,20,20);
        Bukkit.getScheduler().runTaskTimerAsynchronously(this,this::scan,1,40);
        Bukkit.getScheduler().runTaskTimer(this,()->{
            tick+=2;
            long before=System.nanoTime();
            for(Actor a:actors.values())updates.add(a);
            try{
                for(Actor a:updates){
                    if(a.removed)continue;
                    try{long stamp=System.nanoTime();boolean keep=a.update();
                        a.life.nanos+=System.nanoTime()-stamp;a.life.frames++;
                        if(keep)continue;}catch(Exception e){getLogger().warning(a.model.id+" • "+e);}
                    if(!actors.remove(a.body.getUniqueId(),a))continue;
                    park(a,true);
                    a.remove();
                }
            }finally{
                updates.clear();
                costs[writeIndex]=System.nanoTime()-before;
                writeIndex=(writeIndex+1)%costs.length;
                samples=Math.min(costs.length,samples+1);
            }
        },2,2);
    }
    public void onDisable(){
        try{unregisterExpansion.run();}
        catch(LinkageError|RuntimeException ex){getLogger().warning("PlaceholderAPI cleanup: "+ex);}
        finally{unregisterExpansion=()->{};}
        Bukkit.getServicesManager().unregisterAll(this);
        if(http!=null)http.stop(0);
        if(arenas!=null){events.close();arenas.close();}
        new ArrayList<>(actors.values()).forEach(a->{park(a,false);a.remove();});
        actors.clear();if(wild!=null)wild.close();
    }
    void addSoundFile(ZipOutputStream out,String path)throws IOException{
        try(var in=getResource(path)){
            if(in==null)throw new IOException(path);
            entry(out,"assets/bobmob/"+path,in.readAllBytes());
        }
    }
    static void entry(ZipOutputStream out,String path,byte[] data)throws IOException{
        var e=new ZipEntry(path);e.setTime(0);
        out.putNextEntry(e);out.write(data);out.closeEntry();
    }
    private Map<String,Model> parsed=Map.of();
    private Map<String,SkillAssets.Asset> parsedSkills=Map.of();
    Map<String,SkillAssets.Asset> skillAssets=Map.of();
    private final Map<String,String> fileStamps=new HashMap<>();
    final EncounterTools tools=new EncounterTools(this);
    final MobPacks packs=new MobPacks(this);
    List<Path> soundFiles=List.of();
    synchronized void scan(){
        if(force.get())packs.seen.entrySet().removeIf(e->e.getValue().startsWith("failed"));
        if(packs.scan())force.set(true);
        try(var stream=Files.list(storage("models"))){
            var paths=stream.filter(p->p.toString().toLowerCase(Locale.ROOT).endsWith(".bbmodel")).sorted().toList();
            boolean manual=force.getAndSet(false);
            var signatures=new HashMap<String,String>();
            for(Path p:paths)signatures.put(p.getFileName().toString(),Files.size(p)+"@"+Files.getLastModifiedTime(p));
            soundFiles=packs.sounds();
            for(Path f:soundFiles)signatures.put("sounds/"+f.getFileName(),Files.size(f)+"@"+Files.getLastModifiedTime(f));
            var skillFiles=SkillAssets.files(storage(SkillAssets.FOLDER));
            for(Path p:skillFiles)signatures.put(p.getParent().getFileName()+"/"+p.getFileName(),Files.size(p)+"@"+Files.getLastModifiedTime(p));
            if(!manual&&zip!=null&&fileStamps.equals(signatures)&&Files.isRegularFile(storage("resourcepack/bobmob.zip")))return;
            var next=new TreeMap<String,Model>();
            for(Path p:paths){
                String name=p.getFileName().toString(),id=Model.idFor(p);
                Model prior=parsed.get(id);
                if(next.containsKey(id)){getLogger().warning(tr("invalid",name)+" • duplicate id");continue;}
                try{
                    var model=!manual&&prior!=null&&Objects.equals(fileStamps.get(name),signatures.get(name))
                        ?prior:new Model(p);
                    next.put(id,prior!=null&&prior.digest.equals(model.digest)?prior:model);
                }catch(Exception e){
                    getLogger().warning(tr("invalid",name)+" • "+e);
                    if(prior!=null)next.put(id,prior);
                }
            }
            var nextSkills=SkillAssets.load(skillFiles,parsedSkills,getLogger());
            boolean soundsChanged=java.util.stream.Stream.concat(signatures.keySet().stream(),fileStamps.keySet().stream()).anyMatch(k->k.startsWith("sounds/")&&!Objects.equals(signatures.get(k),fileStamps.get(k)));
            boolean rebuild=soundsChanged||!next.equals(parsed)||!nextSkills.equals(parsedSkills)||zip==null||!Files.isRegularFile(storage("resourcepack/bobmob.zip"));
            byte[] data=rebuild?buildPack(next,nextSkills):null;
            byte[] digest=data==null?null:MessageDigest.getInstance("SHA-1").digest(data);
            parsed=Map.copyOf(next);parsedSkills=Map.copyOf(nextSkills);
            fileStamps.clear();fileStamps.putAll(signatures);
            if(isEnabled())Bukkit.getScheduler().runTask(this,()->{skillAssets=Map.copyOf(nextSkills);install(next,data,digest);});
        }catch(Exception e){force.set(true);getLogger().warning(tr("scanError")+" • "+e);}
    }
    byte[] buildPack(Map<String,Model> next,Map<String,SkillAssets.Asset> skills)throws Exception{
        var bytes=new ByteArrayOutputStream();
        try(var out=new ZipOutputStream(bytes)){
            entry(out,"pack.mcmeta","{\"pack\":{\"description\":\"BobMob 26.3\",\"min_format\":[97,0],\"max_format\":[97,1]}}".getBytes());
            var sounds=new com.google.gson.JsonObject();
            for(String name:List.of("crab",MUTANT)){
                if(!next.containsKey(name))continue;
                String manifest=name.equals(MUTANT)?"mutant_sounds.json":"sounds.json";
                try(var stream=Objects.requireNonNull(getResource(manifest))){
                    var json=com.google.gson.JsonParser.parseReader(new InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    for(var entry:json.entrySet()){
                        sounds.add(entry.getKey(),entry.getValue());
                        for(var sound:entry.getValue().getAsJsonObject().getAsJsonArray("sounds"))
                            addSoundFile(out,"sounds/"+sound.getAsString().substring("bobmob:".length())+".ogg");
                    }
                }
            }
            long soundBytes=0;
            for(Path f:soundFiles){
                try{MobPacks.checkSound(f);}catch(IOException ex){getLogger().warning(ex.toString());continue;}
                if((soundBytes+=Files.size(f))>67108864){getLogger().warning("Sounds > 64 MiB");break;}
                String key=f.getFileName().toString().replace(".ogg","");
                var sound=new com.google.gson.JsonObject();var list=new com.google.gson.JsonArray();
                list.add("bobmob:custom/"+key);sound.add("sounds",list);sounds.add("custom."+key,sound);
                entry(out,"assets/bobmob/sounds/custom/"+key+".ogg",Files.readAllBytes(f));
            }
            if(sounds.size()>0)entry(out,"assets/bobmob/sounds.json",sounds.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            for(var m:next.values())for(var asset:m.assets.entrySet())entry(out,"assets/bobmob/"+asset.getKey(),asset.getValue());
            for(var skill:skills.values())for(var asset:skill.files().entrySet())entry(out,"assets/bobmob/"+asset.getKey(),asset.getValue());
        }
        byte[] data=bytes.toByteArray();
        Path file=storage("resourcepack/bobmob.zip");
        Files.move(Files.write(file.resolveSibling("bobmob.tmp"),data),file,StandardCopyOption.REPLACE_EXISTING);
        return data;
    }
    static void validateConfig(YamlConfiguration c){
        if(Boolean.FALSE.equals(c.get("mode")))c.set("mode","off");
        for(var entry:DEFAULTS.entrySet()){
            String key=entry.getKey();
            Object expected=entry.getValue(),value=c.get(key);
            if(expected instanceof Number&&(!(value instanceof Number n)||!Double.isFinite(n.doubleValue()))
                ||expected instanceof Boolean&&!(value instanceof Boolean)
                ||expected instanceof String&&!(value instanceof String)
                ||expected instanceof List&&!(value instanceof List))
                throw new IllegalArgumentException(key);
        }
        if(!Set.of("land","water","fly").contains(c.getString("travel","land")))throw new IllegalArgumentException("travel");
        if(c.getInt("rareChance",0)+c.getInt("epicChance",0)>100)throw new IllegalArgumentException("rareChance + epicChance");
        if(c.getInt("money",0)<0)throw new IllegalArgumentException("money");
        if(!Set.of("dryGround","animalGround","shallows","mixedGround").contains(c.getString("ground")))throw new IllegalArgumentException("ground");
        if(!Set.of("anyWeather","clearSky","rainy","stormy").contains(c.getString("weather")))throw new IllegalArgumentException("weather");
        for(String key:List.of("drop","food","bait")){
            if(!key.equals("drop")&&Catalog.custom(c.getString(key)))continue;
            var item=Material.matchMaterial(c.getString(key,""));
            if(item==null||!(key.equals("drop")&&item==Material.AIR)&&(!item.isItem()||item.isAir()))
                throw new IllegalArgumentException(key);
        }
        if(!Set.of("off","timer","approach","around").contains(c.getString("mode")))throw new IllegalArgumentException("mode");
        for(String key:PAIRS.keySet())if(!validBounds(c,key,c.getInt(key)))throw new IllegalArgumentException(key);
        if(c.contains("point")){
            if(!c.isString("point.world"))throw new IllegalArgumentException("point.world");
            if(!Float.isFinite((float)c.getDouble("point.yaw",0)))throw new IllegalArgumentException("point.yaw");
            for(String axis:List.of("x","y","z"))if(!(Math.abs(c.getDouble("point."+axis,Double.NaN))<=30000000))
                throw new IllegalArgumentException("point."+axis);
        }
        MobExtensions.validate(c);
        FlightMenu.validate(c);
        BurrowMenu.validate(c);
        MobAbilities.validate(c);
        MobSkillSettings.validate(c);
        BaseMob.resolve(c);
    }
    final Map<String,byte[]> settingsHashes=new HashMap<>();
    static byte[] configDigest(byte[] data){
        try{return MessageDigest.getInstance("SHA-256").digest(data);}
        catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    Path safeConfig(String id){return storage("history").resolve(id).resolve("valid.yml");}
    void remember(String id,YamlConfiguration c){
        try{
            var path=safeConfig(id);Files.createDirectories(path.getParent());
            writeConfigFile(c,path);
        }catch(IOException ex){getLogger().warning(ex.toString());}
    }
    void install(Map<String,Model> next,byte[] data,byte[] digest){
        var configs=new HashMap<String,YamlConfiguration>();
        for(String id:next.keySet())try{
            var f=yaml(id);
            var c=new YamlConfiguration();
            byte[] original=null;
            if(f.exists()){
                if(!Files.isRegularFile(f.toPath(),LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid mob file");
                original=Files.readAllBytes(f.toPath());
                c.loadFromString(new String(original,java.nio.charset.StandardCharsets.UTF_8));
            }
            else if(id.equals(MUTANT))mutantDefaults(c);
            else if(id.equals("crab")){
                c.set("mode","around");c.set("ground","animalGround");
                c.set("nearMin",25);c.set("nearMax",64);c.set("lightMin",9);
                c.set("night",false);c.set("nether",false);c.set("endWorld",false);
                c.set("cooldown",20);c.set("limit",8);
            }
            boolean changedConfig=false;
            if(c.getInt("schemaVersion",0)<2){c.set("schemaVersion",2);changedConfig=true;}
            for(var entry:DEFAULTS.entrySet())if(!c.contains(entry.getKey())){
                c.set(entry.getKey(),entry.getValue());changedConfig=true;
            }
            validateConfig(c);
            if(changedConfig){
                String content=c.saveToString();
                writeYaml(content,f.toPath());
                original=content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            }
            settingsHashes.put(id,configDigest(original));
            var previous=settings.get(id);
            configs.put(id,previous!=null&&valuesOf(previous).equals(valuesOf(c))?previous:c);
            if(configs.get(id)!=previous)remember(id,c);
        }catch(Exception e){
            getLogger().warning(tr("invalid",id+".yml")+" • "+e);
            if(settings.containsKey(id))configs.put(id,settings.get(id));
            else if(Files.isRegularFile(safeConfig(id)))try{
                var recovered=new YamlConfiguration();recovered.load(safeConfig(id).toFile());validateConfig(recovered);
                configs.put(id,recovered);getLogger().warning(id+" • "+tr("fallbackGood"));
            }catch(Exception ex){getLogger().warning(ex.toString());}
        }
        next.keySet().retainAll(configs.keySet());
        var oldModels=models;
        var oldSettings=settings;
        models=next;settings=configs;
        mainModels=models.values().stream().filter(m->!m.id.matches(".+__(rare|epic|baby|lod)$")).toList();
        for(String id:oldModels.keySet()){
            if(!models.containsKey(id)){
                for(Actor a:new ArrayList<>(actors.values()))if(a.model.id.equals(id)&&actors.remove(a.body.getUniqueId(),a)){park(a,true);a.remove();}
            }else if(models.get(id)!=oldModels.get(id)||oldSettings.containsKey(id)&&!valuesOf(oldSettings.get(id)).equals(valuesOf(settings.get(id))))
                purgeModel(id,null);
        }
        settingsHashes.keySet().retainAll(models.keySet());
        readyAt.keySet().retainAll(models.keySet());
        triggered.retainAll(models.keySet());
        if(data!=null){
            boolean changed=!Arrays.equals(hash,digest)||oldModels.isEmpty()!=models.isEmpty();
            zip=data;hash=digest;
            if(changed)Bukkit.getOnlinePlayers().forEach(this::offerPack);
        }else if(oldModels.isEmpty()!=models.isEmpty())Bukkit.getOnlinePlayers().forEach(this::offerPack);
        getLogger().info(tr("ready",models.keySet()));
    }
    File yaml(String id){return storage("mobs/"+id+".yml").toFile();}
    final Map<UUID,org.bukkit.scheduler.BukkitTask> pendingPacks=new HashMap<>();
    final Map<UUID,byte[]> loadingPacks=new HashMap<>();
    boolean requiredPack(){return getConfig().getBoolean("requireResourcePack",true);}
    boolean clearPack(Player p){
        loadingPacks.remove(p.getUniqueId());
        var timer=pendingPacks.remove(p.getUniqueId());
        if(timer==null)return false;
        timer.cancel();return true;
    }
    void awaitPack(Player p){
        clearPack(p);
        pendingPacks.put(p.getUniqueId(),Bukkit.getScheduler().runTaskLater(this,()->{
            pendingPacks.remove(p.getUniqueId());loadingPacks.remove(p.getUniqueId());
            if(p.isOnline()&&requiredPack())p.kick(Component.text(tr("packTimeout")));
        },20L*120));
    }
    boolean send(Player p){
        // Reusing the same pack UUID while a download is pending can discard the first request.
        if(requiredPack()&&loadingPacks.containsKey(p.getUniqueId()))return true;
        String url=getConfig().getString("url","").trim();
        if(!p.isOnline()||hash==null||url.isBlank()||models.isEmpty()||(getConfig().getBoolean("http")&&http==null))return false;
        if(url.startsWith("http://127.0.0.1:")&&(p.getAddress()==null||!p.getAddress().getAddress().isLoopbackAddress()))return false;
        boolean required=requiredPack();
        try{
            var uri=java.net.URI.create(url);
            if(uri.getHost()==null||!("http".equalsIgnoreCase(uri.getScheme())||"https".equalsIgnoreCase(uri.getScheme())))return false;
            p.addResourcePack(PACK,url,hash,tr(required?"packRequired":"prompt"),required);
        }catch(IllegalArgumentException ex){getLogger().warning(tr("unavailable"));return false;}
        if(required){awaitPack(p);loadingPacks.put(p.getUniqueId(),hash);}else clearPack(p);
        return true;
    }
    void offerPack(Player p){
        if(!p.isOnline())return;
        // The first successful model scan sends the pack to everyone already online.
        if(hash==null){if(requiredPack())awaitPack(p);return;}
        if(models.isEmpty()){clearPack(p);return;}
        if(!send(p)&&requiredPack()){
            clearPack(p);
            p.kick(Component.text(tr("packUnavailable")));
        }
    }
    @EventHandler public void join(PlayerJoinEvent e){
        pausedPets.values().removeIf(e.getPlayer().getUniqueId()::equals);
        offerPack(e.getPlayer());
    }
    @EventHandler public void leave(PlayerQuitEvent e){bench.quit(e.getPlayer().getUniqueId());clearPack(e.getPlayer());}
    @EventHandler public void packStatus(PlayerResourcePackStatusEvent e){
        if(!PACK.equals(e.getID())||!loadingPacks.containsKey(e.getPlayer().getUniqueId()))return;
        var p=e.getPlayer();
        switch(e.getStatus()){
            case ACCEPTED,DOWNLOADED -> {}
            case SUCCESSFULLY_LOADED -> {
                byte[] sent=loadingPacks.get(p.getUniqueId());
                if(sent!=null){
                    clearPack(p);
                    if(!Arrays.equals(sent,hash))offerPack(p);
                }
            }
            default -> {
                if(clearPack(p)&&requiredPack()&&p.isOnline())
                    p.kick(Component.text(tr(e.getStatus()==PlayerResourcePackStatusEvent.Status.DECLINED?"packRequired":"packFailed")));
            }
        }
    }
    final LinkedHashMap<UUID,YamlConfiguration> sleeping=new LinkedHashMap<>();
    Path petFile(UUID id){return storage("pets").resolve(id+".yml");}
    void loadPets()throws IOException{
        try(var files=Files.list(Files.createDirectories(storage("pets")))){
            for(Path f:files.filter(x->x.toString().endsWith(".yml")).toList())try{
                if(!Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS)||Files.size(f)>4194304)throw new IOException("Invalid pet file");
                var c=new YamlConfiguration();c.load(f.toFile());
                UUID.fromString(c.getString("owner",""));
                if(c.getString("model","").isBlank()||c.getString("point.world","").isBlank())throw new IOException("Missing pet model/world");
                for(String key:List.of("hp","point.x","point.y","point.z")){
                    double value=c.getDouble(key,Double.NaN);
                    if(!Double.isFinite(value)||Math.abs(value)>30000000)throw new IOException("Invalid "+key);
                }
                if(c.getString("nickname","").length()>100)throw new IOException("Invalid nickname");
                var name=f.getFileName().toString();
                sleeping.put(UUID.fromString(name.substring(0,name.length()-4)),c);
            }catch(Exception ex){getLogger().warning(f+" "+ex);}
        }
    }
    boolean persist(Actor a,boolean sleep){
        if(a.owner==null||a.dead)return false;
        var c=new YamlConfiguration();
        Location loc=a.body.isValid()?a.body.getLocation():a.last;
        a.life.save(c);
        c.set("nickname",a.nickname);c.set("model",a.model.id);c.set("owner",a.owner.toString());c.set("stay",a.staying);
        c.set("hp",a.body.getHealth());c.set("point.world",loc.getWorld().getName());
        c.set("point.x",loc.getX());c.set("point.y",loc.getY());c.set("point.z",loc.getZ());
        if(sleep)sleeping.put(a.petId,c);
        try{
            writeConfigFile(c,petFile(a.petId));
            return true;
        }catch(IOException e){getLogger().warning(e.toString());return false;}
    }
    final Map<UUID,Long> retryPets=new HashMap<>();
    void restorePets(){
        int budget=optimization.petBatch();
        // Rotate deferred entries so unloaded worlds cannot starve later pets.
        for(int left=Math.min(128,sleeping.size());left>0&&budget>0;left--){
            var entry=sleeping.firstEntry();
            sleeping.putLast(entry.getKey(),entry.getValue());
            if(pausedPets.containsKey(entry.getKey())||retryPets.getOrDefault(entry.getKey(),0L)>System.currentTimeMillis())continue;
            var c=entry.getValue();
            Model m=models.get(c.getString("model",""));
            if(m==null)continue;
            var spec=settings.get(m.id);
            if(role(spec).equals("hostile")||spec.getBoolean("boss"))continue;
            UUID owner;
            try{owner=UUID.fromString(c.getString("owner",""));}catch(Exception e){continue;}
            Location loc=point(c);
            if(loc==null)continue;
            Player player=Bukkit.getPlayer(owner);
            if(!c.getBoolean("stay")&&player!=null&&player.getWorld()==loc.getWorld()&&!player.isDead()
                &&loc.distanceSquared(player.getLocation())>576&&player.isOnGround())loc=player.getLocation();
            if(!loc.getWorld().isChunkLoaded(loc.getBlockX()>>4,loc.getBlockZ()>>4))continue;
            budget--;
            Actor a=null;
            try{
                a=new Actor(m,loc,c.getString("skin",m.id),c.getLong("grown"));a.life.load(c);a.level(c.getInt("mobLevel",1));
                a.body.setHealth(Math.clamp(c.getDouble("hp",1),1,a.maximum()));
                a.nickname=c.getString("nickname");a.refreshTag();
                a.bind(owner,entry.getKey());a.staying=c.getBoolean("stay");
                actors.put(a.body.getUniqueId(),a);sleeping.remove(entry.getKey());retryPets.remove(entry.getKey());
            }catch(Exception ex){
                if(a!=null)a.remove();
                retryPets.put(entry.getKey(),System.currentTimeMillis()+30000L);
                getLogger().warning(entry.getKey()+" • "+ex);
            }
        }
    }
    void forget(Actor a){
        if(a.petId!=null)try{
            sleeping.remove(a.petId);pausedPets.remove(a.petId);retryPets.remove(a.petId);
            Files.deleteIfExists(petFile(a.petId));
        }
        catch(IOException e){getLogger().warning(e.toString());}
    }
    @EventHandler public void unload(org.bukkit.event.world.EntitiesUnloadEvent event){
        for(Entity entity:event.getEntities()){
            Actor a=actors.get(entity.getUniqueId());
            if(a!=null&&!a.removed){
                actors.remove(entity.getUniqueId());
                park(a,true);
                a.remove();
            }
        }
    }
    static void consume(Player p,ItemStack held){
        if(p.getGameMode()!=GameMode.CREATIVE)held.setAmount(held.getAmount()-1);
    }
    boolean interactionMessages(){return getConfig().getBoolean("interactionMessages",true);}
    void messageButton(Menu ui,int slot,Material icon,String key,String hint,Player p){
        boolean enabled=getConfig().getBoolean(key,true);
        ui.button(slot,icon,tr(key)+" • "+tr(enabled?"on":"off"),()->{
            var config=getConfig();
            config.set(key,!enabled);
            try{writeYaml(config.saveToString(),storage("config.yml"));}
            catch(IOException ex){
                config.set(key,enabled);
                getLogger().warning(ex.toString());hub.msg(p,"saveError",false);
            }
            messageOptions(p);
        },tr(hint),tr("messageToggle"));
        ui.highlight(slot,enabled);
    }
    void messageOptions(Player p){
        var ui=new Menu(tr("messageSettings"));
        ui.button(4,Material.BELL,tr("messageSettings"),null);
        messageButton(ui,20,Material.NAME_TAG,"interactionMessages","messageScope",p);
        messageButton(ui,22,Material.IRON_SWORD,"mobKillMessages","mobKillHint",p);
        messageButton(ui,24,Material.NETHER_STAR,"bossKillMessages","bossKillHint",p);
        ui.button(49,Material.ARROW,tr("back"),()->options(p));
        p.openInventory(ui.inv);
    }
    static final int AQUA=0x72E6ED,MINT=0x99EBB5,GOLD=0xFFD687,CORAL=0xFF858F;
    static final Component DIVIDER=Menu.line("  •  ",0x8094AC);
    Component mobLabel(Actor a){
        if(a.nickname!=null)return Menu.line(a.nickname,AQUA);
        return Menu.line(mobTitle(a.model.id),AQUA);
    }
    void feedback(Player p,Actor a,String key,boolean success){
        if(interactionMessages())p.sendActionBar(mobLabel(a).append(DIVIDER).append(Menu.line(tr(key),success?MINT:GOLD)));
    }
    Component itemHint(String key,Material item){
        return Menu.line(tr(key)+" ",0xCFD9E7).append(Component.translatable(item.translationKey()).color(net.kyori.adventure.text.format.TextColor.color(GOLD)));
    }
    void showStatus(Player p,Actor a,boolean mine,boolean tame,String bait){
        if(!interactionMessages())return;
        var c=a.options();
        double hp=a.body.getHealth(),max=a.maximum();
        Component line=mobLabel(a).append(DIVIDER).append(Menu.line("♥ ",CORAL))
            .append(Menu.line(""+(int)Math.ceil(hp),hp<=max*.25?CORAL:0xF4F8FF))
            .append(Menu.line("/"+(int)Math.ceil(max),0xB0C0D4)).append(DIVIDER);
        if(mine){
            line=line.append(Menu.line(tr(a.staying?"petWaiting":a.life.free?"wanderCmd":a.life.defend?"protectCmd":"petMoving"),MINT))
                .append(DIVIDER).append(Menu.line(tr(a.staying?"askFollow":"askStay"),GOLD));
        }else{
            String role=role(a.spec);
            line=line.append(Menu.line(tr(role),role.equals("hostile")?CORAL:MINT));
            if(tame&&bait!=null)line=line.append(DIVIDER).append(catalog.hint("useBait",bait));
            else if(c.getBoolean("feed")&&hp<max){
                line=line.append(DIVIDER).append(catalog.hint("useFood",c.getString("food","APPLE")));
            }
        }
        p.sendActionBar(line);
    }
    void rename(Player p,Actor a,ItemStack held){
        var custom=held.getItemMeta().customName();
        String name=custom==null?"":net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
            .plainText().serialize(custom).strip();
        if(name.isBlank()||name.codePointCount(0,name.length())>50||name.indexOf('§')>=0
            ||name.codePoints().anyMatch(Character::isISOControl)){
            feedback(p,a,"tagHint",false);return;
        }
        if(name.equals(a.nickname)){feedback(p,a,"tagSame",false);return;}
        String old=a.nickname;
        a.nickname=name;
        if(a.owner!=null&&!persist(a,false)){
            a.nickname=old;feedback(p,a,"storageError",false);return;
        }
        a.refreshTag();if(a.owner==null)wild.save(a,false);
        consume(p,held);
        feedback(p,a,"tagApplied",true);
    }
    // Keep vanilla shield timing, cooldown and damage handling. Do not restart an
    // active use on duplicate main/off-hand or interact-at packets.
    private void shieldOnCombatClick(Player p){
        if(p.isDead()||p.getGameMode()==GameMode.SPECTATOR||p.hasActiveItem())return;
        var main=p.getInventory().getItemInMainHand();
        var off=p.getInventory().getItemInOffHand();
        if(main.getType()==Material.SHIELD&&!p.hasCooldown(main)){
            p.startUsingItem(EquipmentSlot.HAND);
        }else if(off.getType()==Material.SHIELD&&!p.hasCooldown(off)){
            p.startUsingItem(EquipmentSlot.OFF_HAND);
        }
    }
    @EventHandler(ignoreCancelled=true)
    public void interact(PlayerInteractEntityEvent e){
        var a=actors.getOrDefault(e.getRightClicked().getUniqueId(),boxes.get(e.getRightClicked().getUniqueId()));
        if(a==null)return;
        e.setCancelled(true);
        if(a.life.preview||a.dead||a.removed||!a.body.isValid())return;
        var p=e.getPlayer();
        // Bosses and arena combatants are attack targets, not pet/info interactions.
        // Cancelling an entity interaction alone does not make the client use its shield.
        if(a.arena!=null||a.options().getBoolean("boss")){
            shieldOnCombatClick(p);
            return;
        }
        if(e.getHand()!=EquipmentSlot.HAND)return;
        var c=a.options();
        if(p.getGameMode()==GameMode.SPECTATOR)return;
        // A single use can generate both interaction variants for the same hand.
        int now=Bukkit.getCurrentTick();
        if(p.getUniqueId().equals(a.lastUser)&&now-a.lastUse<=1)return;
        a.lastUser=p.getUniqueId();a.lastUse=now;
        if(!c.getBoolean("interact")){
            if(c.getBoolean("tame")||c.getBoolean("feed")||p.getInventory().getItemInMainHand().getType()==Material.NAME_TAG)feedback(p,a,"interactionOff",false);
            return;
        }
        var held=p.getInventory().getItemInMainHand();
        boolean empty=held.getType().isAir(),mine=p.getUniqueId().equals(a.owner);
        boolean tame=c.getBoolean("tame")&&a.owner==null&&!role(a.spec).equals("hostile")&&a.bar==null;
        if(a.owner!=null&&!mine){feedback(p,a,"notOwner",false);return;}
        if(held.getType()==Material.NAME_TAG&&!Catalog.custom(Catalog.key(held))){rename(p,a,held);return;}
        if(mine&&empty&&p.isSneaking()){
            boolean roaming=a.life.free;a.life.free=false;a.staying=!a.staying;
            a.body.getPathfinder().stopPathfinding();
            if(!persist(a,false)){a.life.free=roaming;a.staying=!a.staying;feedback(p,a,"storageError",false);return;}
            feedback(p,a,a.staying?"stay":"following",true);return;
        }
        String bait=c.getString("bait","BONE");
        boolean requested=c.getBoolean("tame")&&a.owner==null;
        if(requested&&!tame&&!empty&&catalog.matches(bait,held)){
            feedback(p,a,a.bar!=null?"petHint2":"hostileTame",false);return;
        }
        if(extra.breed(p,a,held))return;
        if(tame&&!empty&&catalog.matches(bait,held)){
            if(!extra.tame(p,a)){p.sendMessage(extra.l("Evcilleştirme şartları karşılanmadı.","Taming requirements not met."));return;}
            if(java.util.concurrent.ThreadLocalRandom.current().nextInt(100)>=bounded(c,"odds",1,100)){
                consume(p,held);feedback(p,a,"missed",false);return;
            }
            a.owner=p.getUniqueId();a.petId=UUID.randomUUID();
            if(!persist(a,false)){a.owner=null;a.petId=null;feedback(p,a,"storageError",false);return;}
            wild.erase(a);a.bind(a.owner,a.petId);consume(p,held);
            a.body.getWorld().spawnParticle(Particle.HEART,a.body.getEyeLocation(),6,.35,.35,.35,0);
            feedback(p,a,"petReady",true);return;
        }
        if(!empty&&c.getBoolean("feed")&&catalog.matches(c.getString("food","APPLE"),held)){
            if(a.body.getHealth()>=a.maximum()&&(!mine||a.life.food>=100)){feedback(p,a,"full",false);return;}
            a.body.setHealth(Math.min(a.maximum(),a.body.getHealth()+bounded(c,"healing",1,1024)));
            if(mine){a.life.feed();persist(a,false);}consume(p,held);feedback(p,a,"healed",true);return;
        }
        if(tame&&!empty){
            if(interactionMessages()&&bait!=null)p.sendActionBar(mobLabel(a).append(DIVIDER).append(catalog.hint("useBait",bait)));
            return;
        }
        if(empty&&c.getBoolean("info")){
            showStatus(p,a,mine,tame,bait);
            a.play("interact");
        }
    }
    final WorldEvents events=new WorldEvents(this);
    final Combat combat=new Combat(this);
    final Library library=new Library(this);
    final Workbench bench=new Workbench(this);
    class Actor {
        Flight flight;
        Burrow burrow;
        double shield=-1,pressure;int stunnedUntil=-100;
        YamlConfiguration spec;
        ArenaAdvanced.Skills skills;
        Arenas.Arena arena; boolean arenaAdd,arenaCompanion; double arenaBaseSpeed=-1;
        Location anchor;
        UUID owner,petId,lastUser;
        int lastUse;
        boolean staying,guard,manualHostile,attacking;
        Location destination;
        int retryAt;
        void navigate(Location goal,double speed){
            var path=body.getPathfinder();
            if(destination!=null&&goal.getWorld()==destination.getWorld()
                &&destination.distanceSquared(goal)<.64&&tick<retryAt)return;
            destination=goal.clone();
            retryAt=tick+(path.moveTo(goal,speed)?12:20);
        }
        void stopPath(){
            var path=body.getPathfinder();
            if(path.hasPath())path.stopPathfinding();
            destination=null;
        }
        double meleeReach(LivingEntity target){
            return Math.min(5,Math.max(1.9,body.getWidth()/2+target.getWidth()/2+1.1));
        }
        void engage(LivingEntity target){
            if(!arenas.target(this,target)||(arenas.advanced.paused(this)||arenas.advanced.visual.locked(this)))return;
            body.lookAt(target);
            double reach=meleeReach(target);
            if(body.getLocation().distanceSquared(target.getLocation())>reach*reach||!body.hasLineOfSight(target)){
                if(body.hasAI())pursue(target.getLocation());
                return;
            }
            stopPath();
            if(tick<nextStrike||pendingTarget!=null)return;
            nextStrike=tick+bounded(spec,"strike",10,100);
            double power=Math.clamp(spec.getDouble("damage",3)*arenas.damageMultiplier(this)*(owner==null?1:1+Math.min(25,life.level()-1)*.02),0,100);
            if(power>0){
                power=Math.min(100,power*(1+(mobLevel-1)*spec.getInt("extra.levelDamage",0)/100d));
                if(spec.getInt("extra.hitTick",0)>0){play("attack");pendingTarget=target;hitPower=power;hitAt=tick+spec.getInt("extra.hitTick");}else strikeNow(target,power);
            }
        }
        Location pursuitSample;
        int sampleTick,evadeTick;
        boolean sidestep(Location here,Location goal,boolean dodge){
            if(!body.isOnGround()||tick<evadeTick||!body.hasAI())return false;
            var dir=goal.toVector().subtract(here.toVector()).setY(0);
            if(dir.lengthSquared()<.1)return false;
            dir.normalize();
            for(int sign:new int[]{1,-1}){
                Location pos=here.clone().add(dir.getZ()*sign*2,0,-dir.getX()*sign*2);
                if(!arena.inside(pos)||!pos.getWorld().isChunkLoaded(pos.getBlockX()>>4,pos.getBlockZ()>>4)
                    ||!pos.getBlock().isPassable()||!pos.clone().add(0,1,0).getBlock().isPassable()
                    ||!pos.clone().subtract(0,1,0).getBlock().getType().isSolid())continue;
                evadeTick=tick+(dodge?80:30);stopPath();navigate(pos,1.4);return true;
            }
            return false;
        }
        void hunt(){
            Location here=body.getLocation();
            int r=bounded(spec,"range",1,128);
            boolean arenaCombat=arena!=null;
            boolean primary=arenaCombat&&!arenaAdd&&(arena.boss==this||arenaCompanion);
            String mode=arena==null?"nearest":arena.c.getString("target","nearest");
            Player target=null;
            Location pursuit=null;
            double best=Double.POSITIVE_INFINITY,closest=Double.POSITIVE_INFINITY;
            boolean inCloseGroup=false;
            Collection<Player> candidates=arenaCombat?arena.players():body.getWorld().getNearbyPlayers(here,r);
            for(Player p:candidates){
                if(!arenas.target(this,p)||p.isDead()||
                    (p.getGameMode()!=GameMode.SURVIVAL&&p.getGameMode()!=GameMode.ADVENTURE))continue;
                Location pos=p.getLocation();
                double d=pos.distanceSquared(here);
                if(arenaCombat&&d<closest){closest=d;pursuit=pos;}
                if(!arenaCombat&&d>r*r)continue;
                double dy=pos.getY()-here.getY();
                boolean near=primary&&BossTactics.near(d-dy*dy,dy);
                if(inCloseGroup&&!near)continue;
                double score=switch(mode){
                    case "highest_damage" -> -life.damage.getOrDefault(p.getUniqueId(),0d);
                    case "lowest_health" -> p.getHealth();
                    default -> d;
                };
                if((near&&!inCloseGroup||score<best)&&body.hasLineOfSight(p)){
                    inCloseGroup=near;best=score;target=p;
                }
            }
            if(primary&&pursuit!=null){
                if(tick>=sampleTick){
                    boolean stuck=pursuitSample!=null&&here.distanceSquared(pursuitSample)<.16&&closest>12;
                    sampleTick=tick+40;pursuitSample=here.clone();
                    if(stuck&&sidestep(here,pursuit,false))return;
                }
                if(target!=null&&closest<10&&target.getAttackCooldown()<.35&&tick>=evadeTick
                    &&java.util.concurrent.ThreadLocalRandom.current().nextInt(100)<Math.clamp(spec.getInt("dodgeChance",15),0,100)
                    &&sidestep(here,target.getLocation(),true))return;
            }
            if(target!=null)engage(target);
            else if(pursuit!=null&&body.hasAI())pursue(pursuit);
            else stopPath();
        }
        // Native path searches are bounded; use intermediate goals in very large arenas.
        void pursue(Location goal){
            Location here=body.getLocation();
            if(arena!=null&&here.distanceSquared(goal)>96d*96){
                var delta=goal.toVector().subtract(here.toVector()).normalize().multiply(96);
                Location step=here.clone().add(delta);
                if(VisualSkills.loaded(step)&&arena.inside(step)){navigate(step,1.15);return;}
            }
            navigate(goal,1.15);
        }
        int nextStrike,nextHeal;
        int mobLevel=1; boolean extraSleeping; String attackClip="",idleClip="",previewClip="";
        LivingEntity pendingTarget; int hitAt; double hitPower;
        void level(int value){mobLevel=Math.clamp(value,1,100);double old=body.getHealth()/maximum();body.getAttribute(Attribute.MAX_HEALTH).setBaseValue(Math.clamp(spec.getDouble("health",20)*(1+(mobLevel-1)*spec.getInt("extra.levelHp",0)/100d),1,1024));body.setHealth(Math.max(1,maximum()*old));}
        void strikeNow(LivingEntity target,double power){if(removed||dead||!life.valid(target)||!arenas.target(this,target)||arenas.advanced.paused(this)||arenas.advanced.visual.locked(this)||!body.hasLineOfSight(target)||body.getLocation().distanceSquared(target.getLocation())>(arena==null?36:Math.pow(meleeReach(target)+.35,2)))return;attacking=true;try{target.damage(power,body);}finally{attacking=false;}}
        double maximum(){return body.getAttribute(Attribute.MAX_HEALTH).getValue();}
        YamlConfiguration options(){return settings.getOrDefault(model.id,spec);}
        String nickname;
        TextDisplay namePlate;
        Location plateLocation(Location base){
            return base.clone().add(0,body.getHeight()+(spec.contains("extra.nameOffset")?spec.getInt("extra.nameOffset")/10d:.18),0);
        }
        boolean hideNameTag(){return spec.getBoolean("boss")||arena!=null&&!arenaAdd;}
        void clearNameTag(){
            if(namePlate!=null){namePlate.remove();namePlate=null;}
            body.setCustomNameVisible(false);
            if(body.customName()!=null)body.customName(null);
        }
        void refreshTag(){
            if(hideNameTag()){clearNameTag();if(bar!=null&&nickname!=null&&!nickname.equals(bar.getTitle()))bar.setTitle(nickname);return;}
            if(nickname==null&&!spec.getBoolean("extra.nameVisible"))return;
            // A separate label stays visible even though the underlying mob is invisible.
            body.setCustomNameVisible(false);
            if(body.customName()!=null)body.customName(null);
            if(namePlate==null||!namePlate.isValid()){
                namePlate=body.getWorld().spawn(plateLocation(body.getLocation()),TextDisplay.class,d->{
                    d.setPersistent(false);d.setBillboard(Display.Billboard.CENTER);
                    d.setTeleportDuration(2);d.setShadowed(true);d.setLineWidth(400);
                    d.setBackgroundColor(Color.fromARGB(110,15,22,32));
                });
            }
            String display=nickname==null?spec.getString("extra.nameText",""):nickname;if(display.isBlank())display=mobTitle(model.id);
            int color=Integer.parseInt(spec.getString("extra.nameColor","55FFFF"),16);
            Component title=Menu.line(display,color);if(spec.getBoolean("extra.showLevel"))title=title.append(Menu.line(" • Lv. "+mobLevel,GOLD));
            if(spec.getBoolean("showHp"))title=title.append(Menu.line("  ♥ ",CORAL))
                .append(Menu.line((int)Math.ceil(body.getHealth())+"/"+(int)Math.ceil(maximum()),0xF4F8FF));
            if(!title.equals(namePlate.text()))namePlate.text(title);
            if(bar!=null&&nickname!=null&&!nickname.equals(bar.getTitle()))bar.setTitle(nickname);
        }
        void healthTick(){
            if(hideNameTag())clearNameTag();
            else if(nickname!=null||spec.getBoolean("extra.nameVisible")){
                if(namePlate==null||!namePlate.isValid()||spec.getBoolean("showHp"))refreshTag();
            }else if(spec.getBoolean("showHp")){
                var label=net.kyori.adventure.text.Component.text(model.id+"  ♥ "+(int)Math.ceil(body.getHealth())+"/"+(int)Math.ceil(maximum()));
                if(!label.equals(body.customName()))body.customName(label);
            }
            int regen=bounded(spec,"regen",0,1024);
            if(regen>0&&tick>=nextHeal&&body.getHealth()<maximum()){
                body.setHealth(Math.min(maximum(),body.getHealth()+regen));
                nextHeal=tick+20*bounded(spec,"period",1,3600);
            }
        }
        boolean threat(LivingEntity e){
            if(e==body||e.isDead()||!e.isValid()||e instanceof Creeper)return false;
            var other=actors.get(e.getUniqueId());
            return other==null?e instanceof Enemy:!other.life.preview&&!spec.getStringList("friends").contains(other.model.id)&&other.owner==null&&role(other.spec).equals("hostile");
        }
        boolean mounted(){
            if(owner==null||!spec.getBoolean("mount")||body.isEmpty())return false;
            var rider=Bukkit.getPlayer(owner);
            if(rider==null||rider.getVehicle()!=body||life.baby())return false;
            stopPath();var input=rider.getCurrentInput();
            float yaw=rider.getLocation().getYaw();body.setRotation(yaw,0);
            double angle=Math.toRadians(yaw);
            int f=(input.isForward()?1:0)-(input.isBackward()?1:0);
            int s=(input.isRight()?1:0)-(input.isLeft()?1:0);
            var v=new org.bukkit.util.Vector(-Math.sin(angle)*f-Math.cos(angle)*s,0,Math.cos(angle)*f-Math.sin(angle)*s);
            if(v.lengthSquared()>0)v.normalize().multiply(.26*Math.clamp(spec.getInt("mountSpeed",100),50,150)/100d);
            v.setY(input.isJump()&&body.isOnGround()?.46:body.getVelocity().getY());
            body.setVelocity(v);return true;
        }
        void think(){
            Location here=body.getLocation();
            Location center=anchor;
            boolean pet=owner!=null;
            if(pet){
                Player player=Bukkit.getPlayer(owner);
                if(staying||player==null||player.isDead()||player.getWorld()!=body.getWorld()){
                    stopPath();return;
                }
                center=player.getLocation();
            }
            if(center.getWorld()!=here.getWorld())return;
            int radius=bounded(spec,"guardRadius",2,32);
            double distance=center.distanceSquared(here);
            if(pet&&distance>24*24){
                if(center.getBlock().isPassable()&&center.clone().add(0,1,0).getBlock().isPassable()
                    &&center.clone().subtract(0,1,0).getBlock().getType().isSolid())body.teleport(center);
                return;
            }
            if((!pet||life.defend)&&distance<=radius*radius){
                LivingEntity target=null;
                double best=Double.POSITIVE_INFINITY;
                for(var e:center.getWorld().getNearbyLivingEntities(center,radius,radius,radius,this::threat)){
                    Location at=e.getLocation();
                    double d=at.distanceSquared(here);
                    if(d<best&&at.distanceSquared(center)<=radius*radius&&body.hasLineOfSight(e)){
                        target=e;best=d;
                    }
                }
                if(target!=null){
                    engage(target);
                    return;
                }
            }
            int gap=pet?bounded(options(),"follow",1,12):2;
            if(distance>gap*gap)life.travel(center);
            else stopPath();
        }

        Model model,visual;
        Life life;
        Mob body;
        List<ItemDisplay> displays=new ArrayList<>();
        float scale;
        Material drop;
        int xp,chance,amount;
        boolean killer,immune,automatic;
        org.bukkit.boss.BossBar bar;
        void syncBar(){
            if(bar==null||dead)return;
            double progress=Math.clamp(body.getHealth()/maximum(),0,1);
            if(bar.getProgress()!=progress)bar.setProgress(progress);
            var here=body.getLocation();
            if(arena!=null){
                String title=(nickname==null?mobTitle(model.id):nickname)
                    +(arenas.advanced.on(arena,"phaseBar")?" • "+tr("arPhase",life.phase):"");
                if(!title.equals(bar.getTitle()))bar.setTitle(title);
                boolean visible=arena.on("barVisible",true);
                if(bar.isVisible()!=visible)bar.setVisible(visible);
                var joining=new LinkedHashSet<>(arena.players());
                for(var p:bar.getPlayers())if(!joining.remove(p))bar.removePlayer(p);
                for(var p:joining)bar.addPlayer(p);
                return;
            }
            for(var p:bar.getPlayers()){
                if(!p.isOnline()||p.getWorld()!=here.getWorld()||p.getLocation().distanceSquared(here)>2304)
                    bar.removePlayer(p);
            }
            var shown=new HashSet<>(bar.getPlayers());
            for(Player p:here.getWorld().getNearbyPlayers(here,48))
                if(!shown.contains(p)&&p.getLocation().distanceSquared(here)<=2304)bar.addPlayer(p);
        }
        Location last,displayAnchor;
        CrabMotion crab;
        boolean rendered,distant,veiled; int veilUntil,spinUntil;
        int lastRange;
        boolean poseDue(Location loc,Set<Player> viewers,Model.Clip clip){
            if(dead||!rendered||previousClip!=clip)return true;
            int range=optimization.farBlocks();if(busy&&(range==0||range>24))range=24;
            if(range==0)distant=false;
            if(range>0&&(range!=lastRange||(tick+stagger)%10==0)){
                int gate=range+(distant?0:2);
                distant=true;
                for(Player viewer:viewers){
                    if(viewer.getWorld()==loc.getWorld()&&viewer.getLocation().distanceSquared(loc)<=gate*gate){
                        distant=false;break;
                    }
                }
            }
            lastRange=range;
            int interval=optimization.animationTicks()*(range>0&&distant?(busy?3:2):1);
            if(arena!=null&&!arenaAdd&&(tick<end||Burrow.enabled(this)&&burrow!=null&&Set.of("dive","emerge","attack").contains(burrow.state))&&!busy)interval=2;
            return (tick+stagger)%interval==0;
        }
        float previousYaw;
        Model.Clip previousClip;
        final int stagger=Math.floorMod(actorSequence++,30)*2;
        org.joml.Matrix4f[] matrices;
        String action="",state="";
        int end,start;
        boolean dead;
        Actor(Model m,Location pos){this(m,pos,m.id,0);}
        Actor(Model m,Location pos,String skin,long grown){
            model=m;anchor=pos.clone();spec=settings.get(m.id);guard=role(spec).equals("guard");
            var c=settings.get(m.id);
            life=new Life(BobMob.this,this,skin,grown);
            scale=(float)Math.clamp(c.getDouble("scale",1),.1,5)*(life.baby()?.55f:1f);
            drop=Material.matchMaterial(c.getString("drop","AIR"));
            xp=bounded(c,"xp",0,10000);chance=bounded(c,"chance",0,100);amount=bounded(c,"amount",1,64);
            killer=c.getBoolean("killer");immune=c.getBoolean("immune");
            boolean hostile=role(c).equals("hostile");
            last=pos.clone();
            manualHostile=hostile&&(!BaseMob.automatic(c)||c.getInt("extra.hitTick",0)>0||!c.getString("extra.attackClips","").isBlank()||c.getInt("extra.levelDamage",0)>0||c.getBoolean("extra.fearPlayers")||!c.getString("extra.activeTime","any").equals("any")||c.getInt("extra.territory",0)>0);
            if(!regions.test(pos,null,"MOB_SPAWNING"))throw new IllegalStateException("WorldGuard: mob-spawning denied");
            body=BaseMob.resolve(c).spawn(pos,!hostile);
            try{
                if(!body.isValid()){body.remove();throw new IllegalStateException("Mob doğamadı");}
                body.setPersistent(false);body.setRemoveWhenFarAway(false);body.setInvisible(true);body.setSilent(true);body.setCanPickupItems(false);
                if(body.getEquipment()!=null)body.getEquipment().clear();
                if(body instanceof Zombie z){z.setAdult();z.setShouldBurnInDay(false);}
                body.getAttribute(Attribute.MAX_HEALTH).setBaseValue(Math.clamp(c.getDouble("health",20),1,1024));
                level(java.util.concurrent.ThreadLocalRandom.current().nextInt(c.getInt("extra.levelMin",1),c.getInt("extra.levelMax",1)+1));
                body.setHealth(Math.max(1,maximum()*bounded(c,"startHp",1,100)/100d));
                body.setCustomNameVisible(!c.getBoolean("boss")&&c.getBoolean("showHp"));
                body.setCollidable(c.getBoolean("push",true));
                if(body.getAttribute(Attribute.ARMOR)!=null)body.getAttribute(Attribute.ARMOR).setBaseValue(bounded(c,"armor",0,30));
                if(body.getAttribute(Attribute.KNOCKBACK_RESISTANCE)!=null)body.getAttribute(Attribute.KNOCKBACK_RESISTANCE).setBaseValue(bounded(c,"resist",0,100)/100d);
                nextHeal=tick+20*bounded(c,"period",1,3600);
                if(guard||manualHostile)Bukkit.getMobGoals().removeAllGoals(body);
                if(c.getString("travel","land").equals("fly"))body.setGravity(false);
                body.getAttribute(Attribute.SCALE).setBaseValue(scale);
                if(hostile&&body.getAttribute(Attribute.ATTACK_DAMAGE)!=null)body.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(Math.clamp(c.getDouble("damage",3),0,100));
                switchVisual(life.baby()?models.getOrDefault(m.id+"__baby",models.getOrDefault(skin,m)):models.getOrDefault(skin,m));
                var speed=body.getAttribute(Attribute.MOVEMENT_SPEED);
                if(speed!=null)speed.setBaseValue(speed.getBaseValue()*bounded(c,"speed",0,300)/100d);
                var range=body.getAttribute(Attribute.FOLLOW_RANGE);
                if(range!=null)range.setBaseValue(bounded(c,"range",1,128));
                if(c.getBoolean("boss")){
                    bar=Bukkit.createBossBar(mobTitle(m.id),org.bukkit.boss.BarColor.PURPLE,org.bukkit.boss.BarStyle.SEGMENTED_10);
                    syncBar();
                }
                life.start();refreshTag();play("spawn");
            }catch(RuntimeException e){remove();throw e;}
        }
        void switchVisual(Model m){
            veiled=false;visual=m;
            displays.forEach(Entity::remove);displays.clear();
            crab=null;matrices=null;rendered=false;previousClip=null;
            var pos=body.getLocation();
                displayAnchor=pos.clone();
                if(m.crabRig)crab=new CrabMotion(m,pos.getYaw());
                else matrices=new org.joml.Matrix4f[m.parts.size()];
                var loc=pos.clone();loc.setYaw(0);loc.setPitch(0);
                for(var part:m.parts){
                    int index=displays.size();
                    if(index==m.items.size()){
                        var prototype=new ItemStack(Material.PAPER);
                        prototype.editMeta(meta->meta.setItemModel(new NamespacedKey("bobmob",part.key())));
                        m.items.add(prototype);
                    }
                    var item=m.items.get(index);
                    displays.add(pos.getWorld().spawn(loc,ItemDisplay.class,d->{
                        d.setPersistent(false);d.setItemStack(item);d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                        d.setTeleportDuration(2);d.setInterpolationDuration(2);
                        if(crab==null)d.setTransformationMatrix(matrices[index]=Model.pose(part,null,0,pos.getYaw(),scale));
                        else{
                            int i=displays.size();
                            var pose=crab.pose(i,part,null,0,scale);
                            d.setTransformation(pose);crab.previous[i]=pose;
                        }
                    }));
                    if(!displays.getLast().isValid())throw new IllegalStateException("ItemDisplay spawn cancelled");
                }
        }
        void bind(UUID player,UUID id){
            owner=player;petId=id;automatic=false;
            Bukkit.getMobGoals().removeAllGoals(body);
            body.getPathfinder().stopPathfinding();
        }
        void sound(String event){
            String sound=spec.getString("sounds."+event,"");
            if(sound.equals("mute"))return;
            if(!sound.isBlank()){last.getWorld().playSound(last,sound,SoundCategory.NEUTRAL,1,1);return;}
            if(model.id.equals(MUTANT)&&List.of("spawn","attack","hurt","death").contains(event))
                last.getWorld().playSound(last,"bobmob:entity.mutant_zombie."+event,SoundCategory.HOSTILE,.85f,1f);
            if(model.id.equals("crab")&&List.of("step","hurt","death").contains(event))last.getWorld().playSound(last,"bobmob:entity.crab."+event,SoundCategory.NEUTRAL,event.equals("step")?.28f:.75f,1f);
        }
        void play(String name){
            if(!name.equals("death")&&!name.equals("hurt"))sound(name);
            if(name.equals("attack"))attackClip=MobExtensions.choose(visual,spec.getString("extra.attackClips",""),spec.getString("clips.attack","attack"));
            var clip=visual.clips.get(name.equals("attack")?attackClip:spec.getString("clips."+name,name));
            if(clip==null)return;
            action=name;state=name;start=tick;end=tick+Math.max(2,(int)Math.ceil(clip.length*20/animationSpeed()));
        }
        float animationSpeed(){return Math.clamp(spec.getInt("animRate",100),25,300)/100f;}
        boolean update(){
            if(dead&&tick>end||!dead&&!body.isValid())return false;
            if(!apiAnnounced&&!dead&&!life.preview){apiAnnounced=true;Bukkit.getPluginManager().callEvent(new BobMobApi.MobEvent(BobMobApi.mob(this),BobMobApi.MobEvent.Kind.SPAWN));}
            if(!dead&&arena!=null&&!arenas.keepInside(this))return false;
            if(!dead&&pendingTarget!=null&&tick>=hitAt){var target=pendingTarget;pendingTarget=null;if(!extraSleeping&&!life.sleep)strikeNow(target,hitPower);}
            if(!dead&&(tick+stagger)%10==0){syncBar();healthTick();life.boss();}
            boolean flightControlled=false;
            if(!dead&&!life.preview&&Burrow.enabled(this)){if(burrow==null)burrow=new Burrow(BobMob.this,this);flightControlled=burrow.tick();}else if(burrow!=null){burrow.close();burrow=null;}
            if(!flightControlled&&!dead&&!life.preview&&Flight.enabled(this)){if(flight==null)flight=new Flight(BobMob.this,this);flightControlled=flight.tick();}
            if(!flightControlled&&!dead&&!life.preview&&!mounted()&&(tick+stagger)%(optimization.aiTicks()*(busy||distant?2:1))==0&&(arena!=null||!extra.behavior(this)&&!life.behavior())){
                if(guard||owner!=null)think();
                if(manualHostile){if(arenas.advanced.paused(this)||arenas.advanced.visual.locked(this))stopPath();else hunt();}
            }
            var loc=dead?last.clone():body.getLocation();
            if(loc.getWorld()!=last.getWorld())return false;
            double speed=loc.distanceSquared(last);
            if(crab!=null){
                crab.move(loc.getX()-last.getX(),loc.getZ()-last.getZ(),!dead&&body.isOnGround(),scale);
            }
            if(!dead&&!(Burrow.hidden(this)&&burrow!=null&&burrow.teleportMode())&&tick%8==0&&(crab!=null?crab.walking:speed>.0004&&body.isOnGround()))sound("step");
            last=loc.clone();
            String next=dead?"death":Burrow.enabled(this)&&burrow!=null&&!(burrow.state.equals("surface")&&!burrow.rooted()&&tick<end&&action.equals("attack"))?"burrow_"+burrow.state+"_"+burrow.attack:life.sleep?"sleep":tick<end?action:Flight.inAir(this)?"flight_"+flight.motion:!body.isOnGround()&&visual.clips.containsKey("fly")?"fly":
                crab!=null?(crab.running?"run":crab.walking?"walk":"idle"):
                speed>spec.getInt("extra.runThreshold",150)/1000d&&visual.clips.containsKey("run")?"run":speed>.0004&&visual.clips.containsKey("walk")?"walk":"idle";
            if(!next.equals(state)){state=next;start=tick;if(state.equals("idle"))idleClip=MobExtensions.choose(visual,spec.getString("extra.idleClips",""),spec.getString("clips.idle","idle"));}
            if(state.equals("idle")&&!spec.getString("extra.idleClips","").isBlank()&&(idleClip.isBlank()||visual.clips.get(idleClip)==null||tick-start>=Math.max(20,(int)(20*visual.clips.get(idleClip).length)))){idleClip=MobExtensions.choose(visual,spec.getString("extra.idleClips",""),spec.getString("clips.idle","idle"));start=tick;}
            var clip=visual.clips.get(life.preview&&!previewClip.isBlank()?previewClip:state.equals("attack")&&!attackClip.isBlank()?attackClip:state.equals("idle")&&!idleClip.isBlank()?idleClip:state.startsWith("burrow_")&&burrow!=null?burrow.clip():state.startsWith("flight_")&&flight!=null?flight.clip():spec.getString("clips."+state,state));
            float t=(state.startsWith("burrow_")&&burrow!=null?burrow.elapsed():tick-start)/20f*animationSpeed();
            if(clip!=null)t=dead||state.startsWith("burrow_")&&burrow!=null&&Set.of("dive","emerge","attack").contains(burrow.state)?Math.min(t,clip.length):t%clip.length;
            if(!life.preview&&crab!=null&&clip!=null&&tick>=end&&!dead&&(next.equals("walk")||next.equals("run")))t=(crab.phase*animationSpeed()%1)*clip.length;
            Location carrier=loc.clone();
            if(!dead)loc.subtract(0,Burrow.visualDepth(this),0);
            boolean relocate=displayAnchor.distanceSquared(loc)>.000064;
            if(relocate){
                displayAnchor=loc.clone();
                if(namePlate!=null&&namePlate.isValid()&&!namePlate.teleport(plateLocation(carrier))){
                    namePlate.remove();namePlate=null;
                }
            }
            float yaw=crab==null?loc.getYaw():crab.yaw;if(!dead&&tick<spinUntil)yaw+=360-(spinUntil-tick)*30;
            loc.setYaw(0);loc.setPitch(0);
            boolean hide=!dead&&(tick<veilUntil||Burrow.hidden(this));
            if(!dead)life.syncBox(carrier,Burrow.hidden(this));
            boolean hiddenTeleport=burrow!=null&&burrow.teleportMode();
            boolean reveal=hiddenTeleport&&veiled&&!hide;
            if(veiled!=hide&&!reveal){veiled=hide;for(var d:displays)d.setVisibleByDefault(!hide);if(namePlate!=null)namePlate.setVisibleByDefault(!hide);}
            var viewers=displays.getFirst().getTrackedBy();
            boolean watched=!viewers.isEmpty();
            if(!watched||!spec.getBoolean("occlusion"))life.hidden=false;
            else if((tick+stagger)%20==0){
                life.hidden=viewers.stream().noneMatch(p->p.getWorld()==loc.getWorld()&&p.hasLineOfSight(body));
            }
            watched=watched&&!life.hidden;
            boolean animate=reveal||watched&&poseDue(loc,viewers,clip);
            Model detailed=life.baby()?models.getOrDefault(model.id+"__baby",models.getOrDefault(life.skin,model)):models.getOrDefault(life.skin,model);
            var low=models.getOrDefault(detailed.id+"__lod",detailed.simplified);
            boolean useLow=!life.preview&&distant&&low!=null&&low.parts.size()<detailed.parts.size()&&spec.getBoolean("lod",true);
            if(!dead&&watched&&!hiddenTeleport&&visual!=(useLow?low:detailed)){
                float savedYaw=crab==null?yaw:crab.yaw;
                float savedPhase=crab==null?0:crab.phase;
                switchVisual(useLow?low:detailed);
                if(crab!=null){crab.phase=savedPhase;crab.yaw=savedYaw;}
                life.lod=useLow;return true;
            }
            boolean full=reveal||!rendered||previousClip!=clip||previousYaw!=yaw;
            rendered=watched;
            if(!animate&&!relocate&&(tick+stagger)%20!=0)return true;
            for(int i=0;i<displays.size();i++){
                var d=displays.get(i);
                if(!d.isValid())return false;
                if(relocate){if(hiddenTeleport&&hide)d.setTeleportDuration(0);if(!d.teleport(loc))return false;}
                if(reveal){d.setTeleportDuration(2);d.setInterpolationDuration(0);d.setInterpolationDelay(0);}
                if(!animate)continue;
                var part=visual.parts.get(i);
                if(!full&&(clip==null||!clip.animated.contains(part)))continue;
                if(crab!=null){
                    var pose=crab.pose(i,part,clip,t,scale);
                    if(pose.equals(crab.previous[i]))continue;
                    d.setTransformation(pose);
                    crab.previous[i]=pose;
                }else{
                    var pose=Model.pose(part,clip,t,yaw,scale);
                    if(pose.equals(matrices[i]))continue;
                    d.setTransformationMatrix(pose);
                    matrices[i]=pose;
                }
                d.setInterpolationDuration(reveal?0:Math.clamp(spec.getInt("blend",2),0,10));d.setInterpolationDelay(0);
            }
            if(reveal){veiled=false;for(var d:displays)d.setVisibleByDefault(true);if(namePlate!=null)namePlate.setVisibleByDefault(true);}
            if(animate){previousClip=clip;previousYaw=yaw;}
            return true;
        }
        boolean removed,apiAnnounced;
        void remove(){if(life.preview)bench.previews.values().remove(this);
            if(removed)return;
            if(burrow!=null)burrow.close();
            removed=true;if(apiAnnounced&&!dead&&body!=null&&body.isValid())Bukkit.getPluginManager().callEvent(new BobMobApi.MobEvent(BobMobApi.mob(this),BobMobApi.MobEvent.Kind.DESPAWN));life.clean();
            if(bar!=null)bar.removeAll();
            if(namePlate!=null)namePlate.remove();
            displays.forEach(Entity::remove);
            if(!dead&&body!=null&&body.isValid())body.remove();
        }
    }
    Actor sourceActor(Entity source){
        if(source instanceof Projectile proj&&proj.getShooter() instanceof Entity shooter)source=shooter;
        if(source instanceof EnderDragonPart part)source=part.getParent();
        return source==null?null:actors.get(source.getUniqueId());
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGH)
    public void playerDeath(PlayerDeathEvent e){
        var damage=e.getDamageSource();
        var killer=sourceActor(damage.getCausingEntity());
        if(killer==null)killer=sourceActor(damage.getDirectEntity());
        if(killer==null||killer.life.preview)return;
        String name=killer.nickname!=null&&!killer.nickname.isBlank()?killer.nickname:killer.spec.getString("extra.nameText","");if(name.isBlank())name=mobTitle(killer.model.id);
        // Use Minecraft's localized death message, not the invisible base entity's name.
        var message=Component.translatable("death.attack.mob",e.getEntity().displayName(),Component.text(name));
        if(e.deathMessage()!=null)e.deathMessage(message);
        // Paper sends a separate component for the victim's death screen.
        if(e.deathScreenMessageOverride()==null)
            e.deathScreenMessageOverride(Component.text(tr("killedByBobMob",name)));
    }
    @EventHandler(ignoreCancelled=true)
    public void target(EntityTargetLivingEntityEvent e){
        var a=actors.get(e.getEntity().getUniqueId());
        if(a!=null&&e.getTarget()!=null&&(a.manualHostile||!role(a.spec).equals("hostile")))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true)
    public void naturalAttack(EntityDamageByEntityEvent e){
        var a=sourceActor(e.getDamager());
        if(a!=null&&!a.attacking&&(a.manualHostile||!role(a.spec).equals("hostile")))e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true)
    public void prime(ExplosionPrimeEvent e){if(sourceActor(e.getEntity())!=null)e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true)
    public void blockEdit(EntityChangeBlockEvent e){if(sourceActor(e.getEntity())!=null)e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true)
    public void explode(EntityExplodeEvent e){if(sourceActor(e.getEntity())!=null)e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true)
    public void split(SlimeSplitEvent e){if(actors.containsKey(e.getEntity().getUniqueId()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true)
    public void fire(EntityDamageEvent e){
        var a=actors.get(e.getEntity().getUniqueId());
        if(a==null)return;
        if(a.life.preview||Burrow.immune(a)){e.setCancelled(true);return;}
        if(e.getCause()==EntityDamageEvent.DamageCause.FALL&&a.spec.getBoolean("fall")
            ||e.getCause()==EntityDamageEvent.DamageCause.DROWNING&&a.spec.getBoolean("drown"))e.setCancelled(true);
        if(a.owner!=null&&a.options().getBoolean("safe")&&e instanceof EntityDamageByEntityEvent hit){
            if(hit.getDamager() instanceof Player||hit.getDamager() instanceof Projectile proj&&proj.getShooter() instanceof Player)e.setCancelled(true);
        }
        if(a.immune)switch(e.getCause()){
            case FIRE,FIRE_TICK,LAVA,HOT_FLOOR -> {e.setCancelled(true);a.body.setFireTicks(0);}
            default -> {}
        }
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void damage(EntityDamageEvent e){
        var a=actors.get(e.getEntity().getUniqueId());if(a!=null){a.life.hit(e);if(a.flight!=null&&e.getFinalDamage()>0&&e.getFinalDamage()<a.body.getHealth())a.flight.damaged();combat.stagger(a,e.getFinalDamage());a.play("hurt");if(e.getFinalDamage()<a.body.getHealth())a.sound("hurt");a.nextHeal=tick+20*bounded(a.spec,"rest",0,3600);}
        if(e instanceof EntityDamageByEntityEvent hit){
            var attacker=actors.get(hit.getDamager().getUniqueId());if(attacker!=null&&attacker.spec.getInt("extra.hitTick",0)==0)attacker.play("attack");
        }
    }
    @EventHandler(ignoreCancelled=true)
    public void transform(EntityTransformEvent e){if(actors.containsKey(e.getEntity().getUniqueId()))e.setCancelled(true);}
    @EventHandler(ignoreCancelled=true,priority=EventPriority.HIGHEST)
    public void death(EntityDeathEvent e){
        var a=actors.get(e.getEntity().getUniqueId());if(a==null)return;
        if(a.dead)return;
        boolean intermediate=arenas.intermediate(a);
        boolean reward=!intermediate&&!a.arenaAdd&&a.owner==null&&(!a.killer||e.getEntity().getKiller()!=null);
        e.getDrops().clear();e.setDroppedExp(reward?a.xp:0);
        if(!a.arenaAdd&&!intermediate)rewards.death(a,e);
        if(reward&&!a.life.preview&&a.drop!=null&&a.drop.isItem()&&!a.drop.isAir()&&java.util.concurrent.ThreadLocalRandom.current().nextInt(100)<a.chance){
            int size=a.drop.getMaxStackSize();
            for(int left=a.amount;left>0;left-=size)e.getDrops().add(new ItemStack(a.drop,Math.min(left,size)));
        }
        if(a.arena!=null&&!intermediate)arenas.advanced.captureLoot(a,e);
    }
    @EventHandler(ignoreCancelled=true,priority=EventPriority.MONITOR)
    public void finishDeath(EntityDeathEvent e){
        var a=actors.get(e.getEntity().getUniqueId());
        if(a==null||a.dead)return;
        if(a.namePlate!=null)a.namePlate.remove();
        if(!a.life.preview)Bukkit.getPluginManager().callEvent(new BobMobApi.MobEvent(BobMobApi.mob(a),BobMobApi.MobEvent.Kind.DEATH));
        wild.erase(a);forget(a);a.dead=true;combat.death(a);a.end=tick;a.play("death");a.sound("death");
        if(a.automatic)delay(a.model.id);
        a.life.clean();if(!a.arenaAdd&&!arenas.intermediate(a)){if(arenas.advanced.deferLoot(a))arenas.advanced.delayLoot(a,e);else rewards.finish(a,e.getDroppedExp());}
        if(a.arena!=null)arenas.died(a);
        if(a.bar!=null)a.bar.removeAll();
    }
    void spawn(CommandSender sender,Model m,Location loc){
        if(m==null){hub.msg(sender,"missing",false);return;}
        try{
            Actor a=new Actor(m,loc,sim.variant(m,settings.get(m.id),loc),0);
            actors.put(a.body.getUniqueId(),a);wild.save(a,false);
            hub.msg(sender,"spawned",true,m.id,a.displays.size());
        }catch(Exception e){hub.msg(sender,"failed",false);getLogger().warning(e.toString());}
    }
    public boolean onCommand(CommandSender s,Command cmd,String label,String[] args){
        if(cmd.getName().equalsIgnoreCase("pet")){
            if(s instanceof Player p&&p.hasPermission("bobmob.pet"))hub.pets.list(p,0);
            return true;
        }
        String op=args.length==0?"":args[0].toLowerCase(Locale.ROOT);
        if(s instanceof Player player&&op.equals("rewards")&&player.hasPermission("bobmob.rewards")){arenas.advanced.claim(player,0);return true;}
        if(s instanceof Player player&&Set.of("enter","leave","watch").contains(op)&&args.length==2&&(player.hasPermission("bobmob.arena.play")||op.equals("leave")&&arenas.advanced.isWatching(player))){if(!arenas.advanced.travel(player,op,args[1]))player.sendMessage(arenas.advanced.l("Arena konumu kullanılamıyor.","Arena location unavailable."));return true;}
        if(!s.hasPermission("bobmob.admin")&&!s.hasPermission("bobmob."+switch(op){
            case "spawn","clear","reload","pack"->op;
            case "packcheck"->"admin";
            case "list","perf"->"view";
            default->"admin";
        })){hub.msg(s,"noAccess",false);return true;}
        if(op.equals("list"))hub.msg(s,"list",true,models.keySet(),actors.size());
        else if(op.equals("export")&&args.length==2)packs.export(s,args[1]);
        else if(op.equals("perf"))performance(s);
        else if(op.equals("packcheck"))extra.packCheck(s);
        else if(op.equals("reload")){refresh(s);}
        else if(op.equals("clear")){
            if(s instanceof Player p)hub.clear(p);
            else if(args.length==2&&args[1].equals("confirm"))clearWild(s);
            else s.sendMessage("bobmob clear confirm");
        }
        else if(op.equals("spawn")&&args.length>1){
            if(s instanceof Player p)spawn(s,models.get(args[1]),p.getLocation());
            else {
                var pos=Bukkit.getWorlds().getFirst().getSpawnLocation();
                var chunk=pos.getChunk();
                if(chunk.addPluginChunkTicket(this))
                    Bukkit.getScheduler().runTaskLater(this,()->chunk.removePluginChunkTicket(this),600);
                Bukkit.getScheduler().runTaskLater(this,()->spawn(s,models.get(args[1]),pos),10);
            }
        }
        else if(s instanceof Player p){
            if(op.equals("pack")){if(!send(p))hub.msg(p,"unavailable",false);}
            else if(op.equals("settings"))options(p); else if(op.equals("arenas")||op.equals("arena"))arenas.command(p,args);else hub.open(p);
        }else s.sendMessage("bobmob list | perf | reload | spawn <id> | clear");
        return true;
    }
    void clearWild(CommandSender s){
        for(var a:new ArrayList<>(actors.values()))if(a.owner==null&&a.arena==null&&!a.life.preview&&actors.remove(a.body.getUniqueId(),a)){wild.erase(a);a.remove();}
        hub.msg(s,"cleared",true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=false)
    public void boxAttack(io.papermc.paper.event.player.PrePlayerAttackEntityEvent e){
        Actor a=boxes.get(e.getAttacked().getUniqueId());
        if(a==null)return;
        // Paper pre-cancels attacks on entities that cannot take vanilla damage.
        // Only forward our own hitbox; respect cancellations of ordinary attacks.
        if(e.isCancelled()&&e.willAttack())return;
        e.setCancelled(true);
        Player player=e.getPlayer();
        if(a.dead||a.removed||a.life.preview||!a.body.isValid()||player.isDead()
            ||player.getGameMode()==GameMode.SPECTATOR||Burrow.hidden(a)||Burrow.immune(a))return;
        if(player.getWorld()!=a.body.getWorld())return;
        if(a.arena!=null&&!a.arena.on("outsideDamage",false)&&!a.arena.participant(player))return;
        // Keep the vanilla weapon/cooldown pipeline and the body damage events.
        player.attack(a.body);
    }
    void refresh(CommandSender sender){
        boolean previouslyRequired=requiredPack();
        events.close();extra.inputs.clear();reloadConfig();loadOptimization();languages.refresh();if(!arenas.reload())sender.sendMessage(arenas.advanced.l("Arena dosyası yenilenemedi; mevcut arenalar korundu.","Arena file could not be reloaded; current arenas retained."));force.set(true);
        if(previouslyRequired!=requiredPack())for(Player player:Bukkit.getOnlinePlayers()){
            if(requiredPack())offerPack(player);else clearPack(player);
        }
        hub.msg(sender,"queued",true);
    }
    static final int PAGE=21;
    // Keep each row mirrored about column 4, leaving the center free for even counts.
    static int slot(int index,int count){
        int rows=(count+6)/7;
        int base=count/rows, extra=count%rows;
        for(int r=0;r<rows;r++){
            int n=base+(rows==3?(extra==1&&r==1||extra==2&&r!=1?1:0):(r<extra?1:0));
            if(index<n){
                int col=4-n/2+index+(n%2==0&&index>=n/2?1:0);
                int row=rows==1?2:rows==2?1+2*r:1+r;
                return row*9+col;
            }
            index-=n;
        }
        throw new IllegalArgumentException("Slot outside grid");
    }
    static int last(int count){return Math.max(0,(count-1)/PAGE);}
    static final class Menu implements InventoryHolder {
        final Inventory inv;
        final Map<Integer,Runnable> actions=new HashMap<>();
        final Map<Integer,Runnable> shift=new HashMap<>();
        final Map<Integer,Runnable> rightActions=new HashMap<>();
        boolean queued,pet;
        Runnable refreshCatalog;
        String permission;
        Model model;
        YamlConfiguration snapshot;
        Menu(String title){
            inv=Bukkit.createInventory(this,54,line("BobMob",0x07546B).append(line("  ◆  ",0x996025)).append(line(title,0x25293B)));
            var glass=new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
            glass.editMeta(meta->meta.displayName(net.kyori.adventure.text.Component.empty()));
            for(int i=0;i<54;i++)inv.setItem(i,glass);
        }
        public Inventory getInventory(){return inv;}
        static net.kyori.adventure.text.Component line(String text,int color){
            return net.kyori.adventure.text.Component.text(text,net.kyori.adventure.text.format.TextColor.color(color))
                .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC,false);
        }
        void highlight(int slot,boolean enabled){
            var stack=inv.getItem(slot);
            stack.editMeta(meta->meta.setEnchantmentGlintOverride(enabled));
            inv.setItem(slot,stack);
        }
        void button(int i,Material mat,String name,Runnable action,String... lore){
            var stack=new ItemStack(mat);
            stack.editMeta(meta->{
                int color=switch(mat){
                    case RED_DYE,BARRIER -> 0xFF8787;
                    case LIME_DYE,EMERALD,ENCHANTED_BOOK -> 0x83E8AB;
                    case GOLD_INGOT,NETHER_STAR,CLOCK -> 0xFFD580;
                    default -> 0x78DEF2;
                };
                if(mat==Material.ENCHANTED_BOOK)meta.setEnchantmentGlintOverride(true);
                meta.displayName(line(name,color));
                meta.lore(Arrays.stream(lore).map(s->line(s,s.startsWith("✓")?MINT:s.startsWith("!")?CORAL:s.contains(" • ")?0xFFD894:0xBCC8D8)).toList());
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            });
            inv.setItem(i,stack);
            if(action!=null)actions.put(i,action);
        }
    }
    @EventHandler public void drag(InventoryDragEvent e){
        if(e.getView().getTopInventory().getHolder() instanceof Menu)e.setCancelled(true);
    }
    @EventHandler public void click(InventoryClickEvent e){
        if(!(e.getView().getTopInventory().getHolder() instanceof Menu menu))return;
        e.setCancelled(true);
        if(menu.queued||!(e.getWhoClicked() instanceof Player player))return;
        String node=menu.pet?"bobmob.pet":menu.permission!=null?menu.permission:"bobmob.admin";
        if(!player.hasPermission(node))return;
        int clicked=e.getRawSlot();
        boolean quick=e.getClick()==org.bukkit.event.inventory.ClickType.SHIFT_LEFT&&menu.shift.containsKey(clicked);
        if(!quick&&menu.rightActions.containsKey(clicked)&&e.getClick()!=org.bukkit.event.inventory.ClickType.LEFT&&e.getClick()!=org.bukkit.event.inventory.ClickType.RIGHT)return;
        var task=quick?menu.shift.get(clicked):menu.rightActions.containsKey(clicked)&&e.getClick()==org.bukkit.event.inventory.ClickType.RIGHT?menu.rightActions.get(clicked):menu.actions.get(clicked);
        if(task==null)return;
        menu.queued=true;
        Bukkit.getScheduler().runTask(this,()->{
            menu.queued=false;
            if(!player.isOnline()||player.isDead()||!player.hasPermission(node)||player.getOpenInventory().getTopInventory().getHolder()!=menu)return;
            if(menu.pet&&player.getGameMode()==GameMode.SPECTATOR){player.closeInventory();return;}
            if(menu.model!=null&&(models.get(menu.model.id)!=menu.model||settings.get(menu.model.id)!=menu.snapshot)){
                hub.msg(player,"staleMenu",false);home(player,0);return;
            }
            task.run();
        });
    }
    void navigation(Menu ui,int page,int count,java.util.function.IntConsumer visit){
        int end=last(count);
        if(end==0)return;
        ui.button(45,page>0?Material.ARROW:Material.GRAY_DYE,tr("previous"),page>0?()->visit.accept(page-1):null);
        ui.button(53,page<end?Material.ARROW:Material.GRAY_DYE,tr("next"),page<end?()->visit.accept(page+1):null);
    }
    Menu grid(String title,Material icon,int count,int page,java.util.function.IntConsumer visit){
        Menu ui=new Menu(title);
        ui.button(4,icon,title,null,tr("page",page+1,last(count)+1));
        navigation(ui,page,count,visit);
        return ui;
    }
    void home(Player p,int requested){bench.catalog(p,requested);}
    Optimization optimization=Optimization.STANDARD;
    void loadOptimization(){
        optimization=Optimization.read(getConfig(),getLogger()::warning);
    }
    void applyOptimization(Player p,Optimization next){
        if(!next.equals(optimization)){
            try{
                Path path=storage("config.yml");
                var disk=new YamlConfiguration();
                disk.load(path.toFile());
                next.write(disk);
                writeYaml(disk.saveToString(),path);
                next.write(getConfig());
                optimization=next;
                samples=writeIndex=0;
            }catch(Exception ex){
                getLogger().warning(ex.toString());
                hub.msg(p,"saveError",false);
            }
        }
        optimizationMenu(p);
    }
    String optValue(Optimization.Option opt,int value){
        return value==0?tr("off"):tr(opt.unit(),value);
    }
    void monitor(Player p){
        var ui=hub.panel(tr("optReport"),Material.CLOCK,()->optimizationMenu(p));
        p.openInventory(ui.inv);
        Bukkit.getScheduler().runTaskTimer(this,task->{
            if(!p.isOnline()||p.getOpenInventory().getTopInventory()!=ui.inv){task.cancel();return;}
            int parts=0,far=0,hidden=0;
            for(var a:actors.values()){parts+=a.displays.size();if(a.distant)far++;if(!a.rendered)hidden++;}
            ui.button(20,Material.CLOCK,String.format(Locale.ROOT,"%.2f TPS",Bukkit.getTPS()[0]),null,busy?"◆ "+tools.l("TPS koruması","TPS protection"):"✓");
            ui.button(22,Material.ARMOR_STAND,tr("allMobs")+" • "+actors.size(),null,"ItemDisplay • "+parts);
            ui.button(24,Material.SPYGLASS,"LOD • "+far,null,MobAbilities.l(this,"Görünmeyen","Unseen")+" • "+hidden);
        },1,20);
    }
    void optimizationMenu(Player p){
        var ui=new Menu(tr("optTitle"));
        var current=optimization;
        ui.button(4,Material.COMPARATOR,tr("optTitle")+" • "+tr(current.profile()),null,tr("optLive"));
        Material[] icons={Material.DIAMOND,Material.EMERALD,Material.FEATHER};
        for(int i=0;i<3;i++){
            var preset=Optimization.PRESETS.get(i);
            int slot=11+i*2;
            boolean active=current.equals(preset);
            var lore=new ArrayList<String>();
            int[] v=preset.values();
            for(int j=0;j<v.length;j++){
                var opt=Optimization.OPTIONS.get(j);
                lore.add(tr(opt.key())+" • "+optValue(opt,v[j]));
            }
            lore.add(tr(active?"optActive":"optSelect"));
            ui.button(slot,icons[i],(active?"✓ ":"")+tr(preset.profile()),()->applyOptimization(p,preset),lore.toArray(String[]::new));
            ui.highlight(slot,active);
        }
        int[] v=current.values();
        for(int i=0;i<v.length;i++){
            int index=i;
            var opt=Optimization.OPTIONS.get(i);
            ui.button(29+i,opt.icon(),tr(opt.key())+" • "+optValue(opt,v[i]),()->applyOptimization(p,optimization.next(index)),
                tr(opt.key()+"Hint"),tr("optNext",optValue(opt,current.next(i).values()[i])));
        }
        ui.button(49,Material.ARROW,tr("back"),()->options(p));
        ui.button(40,Material.WRITABLE_BOOK,tr("optReport"),()->monitor(p),tr("optReportHint"));
        p.openInventory(ui.inv);
    }
    void options(Player p){
        languages.refresh();
        var ui=new Menu(tr("settings"));
        ui.button(4,Material.COMPARATOR,tr("settings"),null);
        ui.button(10,Material.BOOK,tr("language")+" • "+languages.title(languages.current()),()->languageMenu(p,0),tr("choose"));
        ui.button(12,Material.BELL,tr("messageSettings"),()->messageOptions(p),tr("messageHint"));
        ui.button(14,Material.CLOCK,tr("optTitle")+" • "+tr(optimization.profile()),()->optimizationMenu(p),tr("optLive"));
        ui.button(34,Material.REPEATER,tr("reload"),()->{refresh(p);options(p);},tr("reloadHint"));
        ui.button(32,Material.ENDER_CHEST,tr("backupNow"),()->{hub.backup();hub.msg(p,"backupQueued",true);},tr("backupNowTip"));
        boolean adaptive=getConfig().getBoolean("adaptive",true);
        ui.button(16,Material.REDSTONE_LAMP,tr("autoPerf")+" • "+tr(adaptive?"on":"off"),()->{
            getConfig().set("adaptive",!adaptive);
            try{writeYaml(getConfig().saveToString(),storage("config.yml"));}
            catch(IOException ex){getConfig().set("adaptive",adaptive);hub.msg(p,"saveError",false);}
            options(p);
        },tr("autoPerfTip"));ui.highlight(16,adaptive);
        ui.button(20,Material.BUNDLE,tools.l("Paket yöneticisi","Package manager"),()->library.menu(p,"installed",0),"plugins/bobmob/packs/",packs.status);
        ui.button(24,Material.SPYGLASS,tr("statsTab"),()->hub.report(p,0),tr("statsTabTip"));
        ui.button(28,Material.CHEST,tr("pack"),()->{p.closeInventory();if(!send(p))hub.msg(p,"unavailable",false);});
        ui.button(30,Material.ENDER_EYE,extra.l("Resource pack bağlantı testi","Resource pack connection test"),()->{p.closeInventory();extra.packCheck(p);});
        ui.button(49,Material.ARROW,tr("back"),()->hub.open(p));
        p.openInventory(ui.inv);
    }
    void languageMenu(Player p,int requested){
        languages.refresh();
        var codes=languages.codes();
        int page=Math.min(requested,last(codes.size()));
        var ui=grid(tr("languages"),Material.BOOKSHELF,codes.size(),page,q->languageMenu(p,q));
        var visible=codes.stream().skip(page*PAGE).limit(PAGE).toList();
        int i=0;
        for(String id:visible){
            boolean current=id.equals(languages.current());
            ui.button(slot(i++,visible.size()),current?Material.ENCHANTED_BOOK:Material.BOOK,languages.title(id),()->{
                if(languages.select(id))hub.msg(p,"changed",true,languages.title(id));
                else hub.msg(p,"saveError",false);
                languageMenu(p,page);
            },id.toUpperCase(Locale.ROOT)+" • "+tr(current?"active":"choose"));
        }
        ui.button(49,Material.ARROW,tr("back"),()->options(p));
        p.openInventory(ui.inv);
    }
    void animations(Player p,Model m,int from,int page){
        if(models.get(m.id)!=m){home(p,from);return;}
        var ui=grid(tr("animations"),Material.CLOCK,m.clips.size(),page,q->animations(p,m,from,q));
        var visible=m.clips.keySet().stream().skip(page*PAGE).limit(PAGE).toList();
        int i=0;
        if(visible.isEmpty())ui.button(22,Material.PAPER,tr("noClips"),null);
        for(String name:visible){
            ui.button(slot(i++,visible.size()),Material.AMETHYST_SHARD,name,()->{
                p.closeInventory();
                actors.values().stream().filter(a->!a.dead&&a.model.id.equals(m.id)&&a.last.getWorld()==p.getWorld()&&a.last.distanceSquared(p.getLocation())<1024)
                    .min(Comparator.comparingDouble(a->a.last.distanceSquared(p.getLocation()))).ifPresentOrElse(a->a.play(name),()->hub.msg(p,"nearby",false));
            },tr("test",m.id));
        }
        ui.button(49,Material.ARROW,tr("back"),()->editor(p,m,from));
        p.openInventory(ui.inv);
    }
    // Compare values rather than YAML formatting, ordering or configuration section identity.
    static Map<String,Object> valuesOf(YamlConfiguration config){
        var values=new HashMap<String,Object>();
        config.getValues(true).forEach((key,value)->{
            if(value instanceof org.bukkit.configuration.ConfigurationSection)return;
            if(value instanceof Number number)value=number.doubleValue();
            if(key.equals("biomes"))value=new HashSet<>(config.getStringList(key));
            if(key.equals("baseMob"))value=BaseMob.configured(config);
            values.put(key,value);
        });
        return values;
    }
    final Map<UUID,UUID> pausedPets=new HashMap<>();
    int purgeModel(String id,CommandSender sender){
        wild.purge(id);
        int removed=0;
        for(Actor a:new ArrayList<>(actors.values())){
            if(!a.model.id.equals(id)||!actors.remove(a.body.getUniqueId(),a))continue;
            if(a.owner!=null&&!a.dead){
                persist(a,true);
                pausedPets.put(a.petId,a.owner);
            }
            a.remove();
            removed++;
        }
        triggered.remove(id);
        if(removed>0){
            delay(id);
            String message=tr("purged",id,removed);
            if(sender!=null)sender.sendMessage(Menu.line("BobMob • ",AQUA).append(Menu.line(message,GOLD)));
            getLogger().info(message);
        }
        return removed;
    }
    boolean saveChanges(Player p,Model m,Map<String,Object> changes){
        if(models.get(m.id)!=m)return false;
        var old=settings.get(m.id);
        var copy=new YamlConfiguration();
        try{
            copy.loadFromString(old.saveToString());
            changes.forEach((k,v)->{
                if(v instanceof Map<?,?> map)copy.createSection(k,map);
                else copy.set(k,v);
            });
            boolean link=Boolean.TRUE.equals(changes.get("tame"))||Boolean.TRUE.equals(changes.get("feed"))
                ||(changes.containsKey("bait")&&copy.getBoolean("tame"));
            if(link&&!changes.containsKey("interact"))copy.set("interact",true);
            if(valuesOf(old).equals(valuesOf(copy)))return true;
            validateConfig(copy);
            var dst=yaml(m.id).toPath();
            if(!Files.isRegularFile(dst,LinkOption.NOFOLLOW_LINKS)||!Arrays.equals(settingsHashes.get(m.id),configDigest(Files.readAllBytes(dst)))){
                if(p!=null)hub.msg(p,"diskChanged",false);
                getLogger().warning(m.id+" • "+tr("diskChanged"));
                return false;
            }
            hub.history(m.id,old,p,changes.keySet().toString());
            String content=copy.saveToString();
            writeYaml(content,dst);
            settingsHashes.put(m.id,configDigest(content.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        }catch(Exception ex){
            if(p!=null)hub.msg(p,"saveError",false);
            getLogger().warning(ex.toString());return false;
        }
        settings.put(m.id,copy);remember(m.id,copy);
        if(p!=null)hub.msg(p,"savedOk",true,m.id);
        if(p!=null&&!old.getBoolean("interact")&&copy.getBoolean("interact"))hub.msg(p,"rightClickEnabled",true);
        if(changes.containsKey("point")||changes.containsKey("mode"))readyAt.remove(m.id);
        if(changes.containsKey("cooldown")&&readyAt.containsKey(m.id))delay(m.id);
        if(!changes.keySet().stream().allMatch(k->k.startsWith(MobAbilities.PREFIX)||k.startsWith(MobSkillSettings.PREFIX)))purgeModel(m.id,p);
        return true;
    }
    static void writeConfigFile(YamlConfiguration c,Path dst)throws IOException{
        writeYaml(c.saveToString(),dst);
    }
    static void writeYaml(String content,Path dst)throws IOException{
        var tmp=dst.resolveSibling(dst.getFileName()+".tmp");
        Files.writeString(tmp,content);
        try{Files.move(tmp,dst,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
        catch(AtomicMoveNotSupportedException ex){Files.move(tmp,dst,StandardCopyOption.REPLACE_EXISTING);}
    }
    record Control(int slot,Material icon,String key,int min,int max,String hint){
        Control(int slot,Material icon,String key,int min,int max){this(slot,icon,key,min,max,"adjust");}
        Control(int slot,Material icon,String key,String hint){this(slot,icon,key,0,0,hint);}
    }
    static final List<Control> RULES=List.of(
        new Control(11,Material.SUNFLOWER,"day","switchHint"),
        new Control(15,Material.ENDER_PEARL,"night","switchHint"),
        new Control(20,Material.CLOCK,"cooldown",1,86400,"secondsHint"),
        new Control(22,Material.COMPASS,"radius",1,128),
        new Control(24,Material.ARMOR_STAND,"limit",1,20)
    );
    String coords(YamlConfiguration c){
        return c.contains("point.world")?tr("coordinates",c.getString("point.world"),(int)Math.floor(c.getDouble("point.x")),
            (int)Math.floor(c.getDouble("point.y")),(int)Math.floor(c.getDouble("point.z"))):tr("unset");
    }
    record Tab(int slot,Material icon,String key,List<Control> fields){}
    static final List<Tab> TABS=List.of(
        new Tab(11,Material.GLISTERING_MELON_SLICE,"vitals",List.of(
            new Control(11,Material.REDSTONE,"health",1,1024),
            new Control(13,Material.GOLDEN_APPLE,"startHp",1,100),
            new Control(15,Material.NAME_TAG,"showHp","switchHint"),
            new Control(29,Material.GHAST_TEAR,"regen",0,1024,"zeroOff"),
            new Control(31,Material.CLOCK,"period",1,3600),
            new Control(33,Material.SHIELD,"rest",0,3600))),
        new Tab(13,Material.SHIELD,"combat",List.of(
            new Control(11,Material.IRON_SWORD,"damage",0,100),
            new Control(15,Material.SPYGLASS,"range",1,128),
            new Control(30,Material.COMPASS,"guardRadius",2,32,"guardOnly"),
            new Control(32,Material.CLOCK,"strike",10,100,"guardOnly"))),
        new Tab(15,Material.FEATHER,"motion",List.of(
            new Control(20,Material.SUGAR,"speed",0,300),
            new Control(22,Material.SLIME_BALL,"scale",1,50),
            new Control(24,Material.PISTON,"push","switchHint"))),
        new Tab(20,Material.BELL,"social",List.of(
            new Control(11,Material.LEVER,"interact","enabledHint"),
            new Control(15,Material.PAPER,"info","switchHint"),
            new Control(22,Material.APPLE,"feed","feedLink"),
            new Control(32,Material.GLISTERING_MELON_SLICE,"healing",1,1024))),
        new Tab(22,Material.BONE,"pets",List.of(
            new Control(11,Material.BONE,"tame","tameLink"),
            new Control(22,Material.LEVER,"interact","enabledHint"),
            new Control(15,Material.RABBIT_FOOT,"odds",1,100),
            new Control(29,Material.SHIELD,"protect","switchHint"),
            new Control(31,Material.LEAD,"follow",1,12),
            new Control(33,Material.TOTEM_OF_UNDYING,"safe","noDamage"))),
        new Tab(24,Material.NETHER_STAR,"protection",List.of(
            new Control(11,Material.NETHER_STAR,"boss","bossHint"),
            new Control(13,Material.IRON_CHESTPLATE,"armor",0,30),
            new Control(15,Material.ANVIL,"resist",0,100),
            new Control(29,Material.MAGMA_CREAM,"immune","switchHint"),
            new Control(31,Material.FEATHER,"fall","switchHint"),
            new Control(33,Material.WATER_BUCKET,"drown","switchHint"))),
        new Tab(29,Material.EXPERIENCE_BOTTLE,"loot",List.of(
            new Control(11,Material.EXPERIENCE_BOTTLE,"xp",0,10000),
            new Control(13,Material.GOLD_INGOT,"amount",1,64),
            new Control(15,Material.RABBIT_FOOT,"chance",0,100),
            new Control(32,Material.PLAYER_HEAD,"killer","killerHint"))),
        new Tab(31,Material.SPAWNER,"rules",RULES),
        new Tab(33,Material.CLOCK,"animations",List.of())
    );
    String baseName(BaseMob base){
        String key="egg_"+base.id();
        String label=tr(key);
        return label.equals(key)?base.id().replace('_',' '):label;
    }
    String baseSummary(YamlConfiguration c){
        String label=baseName(BaseMob.resolve(c));
        return BaseMob.automatic(c)?tr("baseAuto")+" ("+label+")":label;
    }
    void selectBase(Player p,Model m,int page,String id){
        if(models.get(m.id)!=m){home(p,page);return;}
        if(saveChanges(p,m,Map.of("baseMob",id))){
            hub.msg(p,"baseSet",true,m.id,baseSummary(settings.get(m.id)));
        }
        editor(p,m,page);
    }
    void showModelMenu(Player p,Menu ui,Model m){
        ui.model=m;ui.snapshot=settings.get(m.id);
        p.openInventory(ui.inv);
    }
    void baseMenu(Player p,Model m,int page,int requested){
        if(models.get(m.id)!=m){home(p,page);return;}
        var c=settings.get(m.id);
        var current=BaseMob.resolve(c);
        boolean auto=BaseMob.automatic(c);
        var order=java.text.Collator.getInstance(Locale.forLanguageTag(languages.current().replace('_','-')));
        var entries=BaseMob.ALL.values().stream().sorted(Comparator.comparing(this::baseName,order)).toList();
        int activePage=Math.max(0,entries.indexOf(current)/PAGE);
        int pg=requested<0?activePage:Math.min(requested,last(entries.size()));
        var ui=grid(tr("baseTitle"),current.egg(),entries.size(),pg,q->baseMenu(p,m,page,q));
        var visible=entries.stream().skip(pg*PAGE).limit(PAGE).toList();
        int i=0;
        for(var option:visible){
            int pos=slot(i++,visible.size());
            boolean chosen=!auto&&option.equals(current);
            ui.button(pos,option.egg(),(chosen?"✓ ":"")+baseName(option),
                option.supported()?()->selectBase(p,m,page,option.id()):null,
                "minecraft:"+option.id(),tr(option.supported()?option.hint():"baseUnsupported"),
                chosen?tr("baseCurrent",baseName(option)):tr(option.supported()?"basePick":"baseUnsupported"));
            ui.highlight(pos,chosen);
        }
        ui.button(40,Material.NAME_TAG,tr("baseCurrent",baseSummary(c)),null,tr("resetNotice"));
        ui.button(47,Material.COMPARATOR,tr("baseAuto"),()->selectBase(p,m,page,"auto"),tr("baseAutoHint"),tr("baseReset"));
        ui.highlight(47,auto);
        ui.button(49,Material.ARROW,tr("back"),()->editor(p,m,page));
        ui.button(51,Material.COMPASS,tr("basePage"),()->baseMenu(p,m,page,activePage),baseName(current));
        showModelMenu(p,ui,m);
    }
    void editor(Player p,Model m,int page){
        if(models.get(m.id)!=m){home(p,page);return;}
        var ui=new Menu(m.id);
        var c=settings.get(m.id);
        ui.button(4,BaseMob.resolve(c).egg(),tr("baseTitle")+" • "+baseSummary(c),()->baseMenu(p,m,page,0),
            tr("baseOpen"),tr("resetNotice"),tr(role(c))+" • "+tr("parts",m.parts.size(),m.clips.size()));
        ui.highlight(4,!BaseMob.automatic(c));
        for(var tab:TABS){
            String hint=switch(tab.key()){
                case "vitals" -> tr("health")+" • "+c.getDouble("health");
                case "combat" -> tr(role(c));
                case "motion" -> tr("scale")+" • "+c.getDouble("scale");
                case "social" -> tr(c.getBoolean("interact")?"on":"off");
                case "pets" -> !c.getBoolean("tame")?tr("off"):!c.getBoolean("interact")?tr("interactionOff"):
                    c.getBoolean("boss")?tr("petHint2"):role(c).equals("hostile")?tr("hostileTame"):tr("hintBait",c.getString("bait"));
                case "protection" -> tr("boss")+" • "+tr(c.getBoolean("boss")?"on":"off");
                case "loot" -> tr("xp")+" • "+c.getInt("xp");
                case "rules" -> tr(c.getString("mode","off"));
                default -> tr("parts",m.parts.size(),m.clips.size());
            };
            ui.button(tab.slot(),tab.icon(),tr(tab.key()),()->{
                if(tab.key().equals("animations"))animations(p,m,page,0);
                else advanced(p,m,page,tab);
            },hint);
        }
        ui.button(45,Material.ARROW,tr("back"),()->home(p,page));
        boolean basic=bench.simple.contains(p.getUniqueId());
        ui.button(47,Material.NETHERITE_CHESTPLATE,tools.l("Savaş ayarları","Combat settings"),()->combat.menu(p,m,page));
        ui.button(53,Material.COMPARATOR,tools.l(basic?"Basit":"Gelişmiş",basic?"Basic":"Advanced"),()->{if(!bench.simple.add(p.getUniqueId()))bench.simple.remove(p.getUniqueId());editor(p,m,page);});
        ui.button(51,Material.WRITABLE_BOOK,tools.l("Ayarları kopyala","Copy settings"),()->bench.copy(p,m,page,0));
        ui.button(40,Material.CRAFTING_TABLE,tools.l("Ek mob ayarları","More mob settings"),()->hub.studio.open(p,m,page));
        if(!basic){
        ui.button(2,Material.DRAGON_HEAD,MobAbilities.l(this,"Evre görünümleri","Phase forms"),()->tools.forms(p,m,page,1));
        ui.button(6,Material.SADDLE,tools.l("Binek ve biyom","Mount and biome"),()->tools.wild(p,m,page));
        ui.button(38,Material.BUNDLE,MobAbilities.l(this,"ZIP olarak dışa aktar","Export ZIP"),()->packs.export(p,m.id),"bobmob/exports/");
        ui.button(42,Material.BLAZE_POWDER,MobAbilities.l(this,"Boss Yetenekleri","Boss Skills"),()->MobAbilities.menu(this,p,m,page));
        }
        ui.button(49,Material.EMERALD,tr("spawn"),()->{p.closeInventory();spawn(p,models.get(m.id),p.getLocation());});
        showModelMenu(p,ui,m);
    }
    String display(String key,int value){
        return key.equals("scale")?Double.toString(value/10d):Integer.toString(value);
    }
    static final Tab CONDITIONS=new Tab(33,Material.REDSTONE_LAMP,"conditions",List.of(
        new Control(11,Material.BLACK_DYE,"lightMin",0,15),
        new Control(13,Material.RABBIT_FOOT,"spawnChance",0,100,"chanceHint"),
        new Control(15,Material.GLOWSTONE_DUST,"lightMax",0,15),
        new Control(20,Material.DEEPSLATE,"heightMin",-2048,2047),
        new Control(24,Material.FEATHER,"heightMax",-2048,2047),
        new Control(29,Material.LEATHER_BOOTS,"nearMin",1,96,"aroundOnly"),
        new Control(33,Material.SPYGLASS,"nearMax",1,96,"aroundOnly")
    ));
    static final Map<String,String> PAIRS=Map.of("nearMin","nearMax","lightMin","lightMax","heightMin","heightMax");
    static boolean validBounds(YamlConfiguration c,String key,int v){
        for(var pair:PAIRS.entrySet()){
            String lo=pair.getKey(),hi=pair.getValue();
            int min=key.equals(lo)?v:c.getInt(lo),max=key.equals(hi)?v:c.getInt(hi);
            if((key.equals(lo)||key.equals(hi))&&(min>max||lo.equals("nearMin")&&min==max))return false;
        }
        return true;
    }
    String selectedLabel(YamlConfiguration c){
        var list=c.getStringList("biomes");
        return list.contains("*")?tr("biomeAny"):list.isEmpty()?tr("biomeNone"):tr("biomeCount",list.size());
    }
    String bioName(NamespacedKey id){
        if(!id.getNamespace().equals("minecraft"))return id.toString();
        String key="bio_"+id.getKey(),local=tr(key);
        return key.equals(local)?id.toString():local;
    }
    void chooseBiome(Player p,Model m,int page,Tab tab,int dim,int pg,String id,boolean addOnly){
        if(models.get(m.id)!=m){home(p,page);return;}
        var selection=new TreeSet<>(settings.get(m.id).getStringList("biomes"));
        selection.remove("*");
        if(!selection.add(id)&&!addOnly)selection.remove(id);
        saveChanges(p,m,Map.of("biomes",List.copyOf(selection)));
        biomeMenu(p,m,page,tab,dim,pg);
    }
    void biomeMenu(Player p,Model m,int page,Tab tab,int dim,int requested){
        if(models.get(m.id)!=m){home(p,page);return;}
        var c=settings.get(m.id);
        var selection=c.getStringList("biomes");
        String section=Habitats.DIMS[dim];
        var keys=Registry.BIOME.keyStream().filter(k->Habitats.group(k).equals(section))
            .sorted(Comparator.comparing(this::bioName,String.CASE_INSENSITIVE_ORDER)).toList();
        int pg=Math.min(requested,last(keys.size()));
        Menu ui=new Menu(tr("biomes")+" • "+tr(section));
        for(int i=0;i<3;i++){
            int idx=i;
            String key=Habitats.DIMS[i];
            ui.button(2+i*2,Habitats.ICONS[i],tr(key),()->biomeMenu(p,m,page,tab,idx,0),
                tr("biomeView"),tr(c.getBoolean(key)?"on":"biomeDisabled"));
            ui.highlight(2+i*2,i==dim);
        }
        var visible=keys.stream().skip(pg*PAGE).limit(PAGE).toList();
        int i=0;
        for(var k:visible){
            String id=k.toString();
            boolean chosen=selection.contains(id);
            int pos=slot(i++,visible.size());
            ui.button(pos,Habitats.icon(k),(chosen?"✓ ":"")+bioName(k),
                ()->chooseBiome(p,m,page,tab,dim,pg,id,false),
                id,tr(selection.contains("*")?"biomePick":chosen?"biomeRemove":"biomeAdd"));
            ui.highlight(pos,chosen);
        }
        ui.button(40,Material.PAPER,selectedLabel(c),null,tr("page",pg+1,last(keys.size())+1));
        navigation(ui,pg,keys.size(),next->biomeMenu(p,m,page,tab,dim,next));
        ui.button(47,Material.LIME_DYE,tr("biomeReset"),()->{
            saveChanges(p,m,Map.of("biomes",List.of("*")));biomeMenu(p,m,page,tab,dim,pg);
        },tr("biomeAny"));
        ui.highlight(47,selection.contains("*"));
        ui.button(49,Material.ARROW,tr("back"),()->advanced(p,m,page,tab));
        ui.button(51,Material.COMPASS,tr("biomeHere"),()->{
            String id=Habitats.biome(p.getLocation());
            int target=Arrays.asList(Habitats.DIMS).indexOf(Habitats.group(Objects.requireNonNull(NamespacedKey.fromString(id))));
            chooseBiome(p,m,page,tab,target,0,id,true);
        });
        showModelMenu(p,ui,m);
    }
    void cycleOption(Menu ui,Player p,Model m,int page,Tab tab,int slot,Material icon,String key,List<String> choices,String hint){
        String value=settings.get(m.id).getString(key,choices.getFirst());
        String next=choices.get((choices.indexOf(value)+1)%choices.size());
        ui.button(slot,icon,tr(key)+" • "+tr(value),()->{
            saveChanges(p,m,Map.of(key,next));advanced(p,m,page,tab);
        },tr("cycle"),tr(hint));
    }
    void advanced(Player p,Model m,int page,Tab tab){
        if(models.get(m.id)!=m){home(p,page);return;}
        var c=settings.get(m.id);
        var ui=new Menu(tr(tab.key()));
        boolean rules=tab.key().equals("rules");
        boolean social=tab.key().equals("social")||tab.key().equals("pets");
        ui.button(4,tab.icon(),m.id,null,rules?c.getString("mode","off").equals("around")?tr("aroundHint"):coords(c):tr("resetNotice"),tools.l("Sağ • varsayılan   Shift + sol • +5","Right • reset   Shift + left • +5"));
        for(var option:tab.fields()){
            String key=option.key();
            if(c.getBoolean("boss")&&key.equals("showHp"))continue;
            if(DEFAULTS.containsKey(key)&&!(key.equals("limit")&&c.getBoolean("boss"))){
                ui.rightActions.put(option.slot(),()->{saveChanges(p,m,Map.of(key,DEFAULTS.get(key)));advanced(p,m,page,tab);});
                if(option.max()>0)ui.shift.put(option.slot(),()->{
                    int v=key.equals("scale")?(int)Math.round(c.getDouble(key)*10):c.getInt(key);
                    numberMenu(p,m,page,tab,option,Math.clamp(v+5,option.min(),option.max()));
                });
            }
            if(option.max()==0){
                if(key.equals("tame")&&(c.getBoolean("boss")||role(c).equals("hostile"))){
                    ui.button(option.slot(),Material.BARRIER,tr("tame")+" • "+tr("blockedTame"),null,
                        tr(c.getBoolean("boss")?"petHint2":"hostileTame"),tr("tameStored",tr(c.getBoolean("tame")?"on":"off")));
                    continue;
                }
                boolean enabled=c.getBoolean(key);
                ui.button(option.slot(),option.icon(),tr(key)+" • "+tr(enabled?"on":"off"),()->{
                    saveChanges(p,m,Map.of(key,!enabled));advanced(p,m,page,tab);
                },tr(option.hint()));
            }else{
                boolean locked=key.equals("limit")&&c.getBoolean("boss");
                int value=key.equals("scale")?Math.clamp((int)Math.round(c.getDouble("scale",1)*10),1,50)
                    :locked?1:bounded(c,key,option.min(),option.max());
                ui.button(option.slot(),option.icon(),tr(key)+" • "+display(key,value),
                    locked?null:()->numberMenu(p,m,page,tab,option,value),key.equals("range")&&c.getBoolean("boss")?tools.l("Arena dışında geçerli; arenada tüm katılımcılar algılanır.","Outside arenas only; all arena participants are detected."):tr(locked?"bossLimit":option.hint()));
            }
        }
        if(tab.key().equals("combat")){
            String role=role(c);
            String next=switch(role){case "passive"->"hostile";case "hostile"->"guard";default->"passive";};
            ui.button(13,Material.IRON_BLOCK,tr("role")+" • "+tr(role),()->{
                saveChanges(p,m,Map.of("hostile",next.equals("hostile"),"guard",next.equals("guard")));
                advanced(p,m,page,tab);
            },tr("cycle"),tr("guardHint"));
        }
        if(social||tab.key().equals("loot")){
            boolean loot=!social,pet=tab.key().equals("pets");
            String field=loot?"drop":pet?"bait":"food";
            String type=c.getString(field,"AIR");
            Material icon=Catalog.custom(type)?null:Material.matchMaterial(type);
            if(icon==null||icon.isAir()||!icon.isItem())icon=Material.HOPPER;
            ui.button(pet?13:30,icon,tr(field)+" • "+("AIR".equals(type)?tr("none"):type),()->{
                var held=p.getInventory().getItemInMainHand().getType();
                if(held.isAir()&&!loot)hub.msg(p,"needItem",false);
                else {
                    var heldKey=Catalog.key(p.getInventory().getItemInMainHand());
                    if(Catalog.custom(heldKey)&&loot)hub.msg(p,"biUsePool",false);
                    else if(Catalog.custom(heldKey)&&catalog.resolve(heldKey)==null)hub.msg(p,"biMissing",false);
                    else saveChanges(p,m,Map.of(field,heldKey));
                }
                advanced(p,m,page,tab);
            },tr("chooseItem"),tr(loot?"clearHeld":pet?"tameOnly":"foodOnly"));
            if(loot)ui.button(40,Material.CHEST,tr("prizes"),()->hub.studio.loot(p,m,page),tr("prizesTip"));
            else{
                var current=catalog.resolve(type);
                if(current!=null)catalog.icon(ui,pet?13:30,current,type,tr(field)+" • "+tr("chooseItem"),true);
                catalog.pickButton(ui,40,"BobItem • "+tr(field),false,()->catalog.pick(p,m,field,false,0,()->advanced(p,m,page,tab)));
            }
        }
        if(rules){
            String mode=c.getString("mode","off");
            String next=switch(mode){case "off"->"timer";case "timer"->"approach";case "approach"->"around";default->"off";};
            String hint=!c.getBoolean("day")&&!c.getBoolean("night")?"noTime":mode.equals("approach")?"entry":mode.equals("around")?"areaHint":"timedHint";
            ui.button(13,Material.SPAWNER,tr("mode")+" • "+tr(mode),()->{
                saveChanges(p,m,Map.of("mode",next));advanced(p,m,page,tab);
            },tr("cycle"),tr(hint));
            ui.button(29,Material.OAK_SAPLING,tr("biomes"),()->biomeMenu(p,m,page,tab,0,0),selectedLabel(c),tr("biomeOpen"));
            ui.button(31,Material.LODESTONE,tr("point"),()->pointMenu(p,m,page,tab),coords(c),tr("pointOnly"));
            ui.button(33,Material.REDSTONE_LAMP,tr("conditions"),()->advanced(p,m,page,CONDITIONS),tr("adjust"));
            for(int i=0;i<3;i++){
                String key=Habitats.DIMS[i];
                boolean enabled=c.getBoolean(key);
                ui.button(38+2*i,Habitats.ICONS[i],tr(key)+" • "+tr(enabled?"on":"off"),()->{
                    saveChanges(p,m,Map.of(key,!enabled));advanced(p,m,page,tab);
                },tr("dimHint"));
                ui.highlight(38+2*i,enabled);
            }
        }
        if(tab==CONDITIONS){
            cycleOption(ui,p,m,page,tab,22,Material.WATER_BUCKET,"weather",List.of("anyWeather","clearSky","rainy","stormy"),"weatherHint");
            cycleOption(ui,p,m,page,tab,31,Material.MOSS_BLOCK,"ground",List.of("dryGround","animalGround","shallows","mixedGround"),"aroundOnly");
        }
        ui.button(49,Material.ARROW,tr("back"),()->{
            if(tab==CONDITIONS)advanced(p,m,page,TABS.stream().filter(t->t.key().equals("rules")).findFirst().orElseThrow());
            else editor(p,m,page);
        });
        showModelMenu(p,ui,m);
    }
    void pointMenu(Player p,Model m,int page,Tab tab){
        if(models.get(m.id)!=m){home(p,page);return;}
        var ui=new Menu(tr("point"));
        ui.button(4,Material.COMPASS,m.id,null,coords(settings.get(m.id)));
        ui.button(20,Material.LIME_DYE,tr("mark"),()->{
            Location pos=p.getLocation();
            saveChanges(p,m,Map.of("point",Map.of("world",pos.getWorld().getName(),"x",pos.getX(),"y",pos.getY(),"z",pos.getZ(),"yaw",pos.getYaw())));
            advanced(p,m,page,tab);
        },tr("setPoint"));
        ui.button(24,Material.RED_DYE,tr("resetPoint"),()->{
            var changes=new HashMap<String,Object>();changes.put("point",null);changes.put("mode","off");
            saveChanges(p,m,changes);advanced(p,m,page,tab);
        });
        ui.button(49,Material.ARROW,tr("back"),()->advanced(p,m,page,tab));
        showModelMenu(p,ui,m);
    }
    void numberMenu(Player p,Model m,int page,Tab tab,Control opt,int value){
        if(models.get(m.id)!=m){home(p,page);return;}
        var ui=new Menu(tr(opt.key()));
        ui.button(4,Material.NAME_TAG,m.id,null,tr("bounds",display(opt.key(),opt.min()),display(opt.key(),opt.max())));
        var cfg=settings.get(m.id);
        int old=opt.key().equals("scale")?(int)Math.round(cfg.getDouble("scale")*10):cfg.getInt(opt.key());
        ui.button(22,opt.icon(),(old!=value?"● ":"")+tr(opt.key())+" • "+display(opt.key(),value),null);
        int[] steps=opt.max()>=1000?new int[]{1,10,100,1000}:new int[]{1,5,10};
        for(int i=0;i<steps.length;i++)for(int sign:new int[]{-1,1}){
            int v=Math.clamp(value+steps[i]*sign,opt.min(),opt.max());
            ui.button(22+sign*(i+1),sign>0?Material.LIME_DYE:Material.RED_DYE,
                (sign>0?"+":"−")+display(opt.key(),steps[i]),()->numberMenu(p,m,page,tab,opt,v),tr("value",display(opt.key(),value),display(opt.key(),v)));
        }
        ui.button(39,Material.BARRIER,tr("cancel"),()->advanced(p,m,page,tab));
        ui.button(41,Material.EMERALD,tr("save"),()->{
            if(models.get(m.id)!=m){home(p,page);return;}
            if(tab==CONDITIONS&&!validBounds(settings.get(m.id),opt.key(),value)){
                hub.msg(p,opt.key().startsWith("near")?"distanceBounds":"invalidBounds",false);return;
            }
            Object number=value;if(opt.key().equals("scale"))number=value/10d;
            saveChanges(p,m,Map.of(opt.key(),number));advanced(p,m,page,tab);
        });
        showModelMenu(p,ui,m);
    }
}
