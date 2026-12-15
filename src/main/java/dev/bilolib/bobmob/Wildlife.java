package dev.bilolib.bobmob;

import dev.bilolib.bobmob.BobMob.Actor;
import java.util.*;
import java.nio.file.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import static dev.bilolib.bobmob.BobMob.*;

import java.sql.*;
import java.util.concurrent.*;

final class Wildlife {
    record Row(UUID id,String model,String world,double x,double y,double z,float yaw,double hp,String name,boolean auto,String skin,long grown,double ax,double ay,double az,int level,long breed) {}
    final BobMob b;
    final LinkedHashMap<UUID,Row> waiting=new LinkedHashMap<>();
    final Map<UUID,Long> retry=new HashMap<>();
    final ExecutorService worker=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("BobMob-SQL").factory());
    final Connection db;
    Wildlife(BobMob b)throws Exception{
        this.b=b;
        Class.forName("org.sqlite.JDBC");
        db=DriverManager.getConnection("jdbc:sqlite:"+b.storage("wildlife.db"));
        try(var s=db.createStatement()){
            s.execute("PRAGMA journal_mode=WAL");
            s.execute("CREATE TABLE IF NOT EXISTS wild (id TEXT PRIMARY KEY, model TEXT, world TEXT, x REAL,y REAL,z REAL,yaw REAL,hp REAL,name TEXT,automatic INTEGER,skin TEXT,grown INTEGER,ax REAL,ay REAL,az REAL)");
            var columns=new HashSet<String>();try(var r=s.executeQuery("PRAGMA table_info(wild)")){while(r.next())columns.add(r.getString("name"));}
            if(!columns.contains("level"))s.execute("ALTER TABLE wild ADD COLUMN level INTEGER NOT NULL DEFAULT 1");
            if(!columns.contains("breed"))s.execute("ALTER TABLE wild ADD COLUMN breed INTEGER NOT NULL DEFAULT 0");
            try(var r=s.executeQuery("SELECT * FROM wild")){
                while(r.next()){
                    var id=UUID.fromString(r.getString(1));
                    waiting.put(id,new Row(id,r.getString(2),r.getString(3),r.getDouble(4),r.getDouble(5),r.getDouble(6),r.getFloat(7),r.getDouble(8),r.getString(9),r.getBoolean(10),r.getString(11),r.getLong(12),r.getDouble(13),r.getDouble(14),r.getDouble(15),r.getInt("level"),r.getLong("breed")));
                }
            }
        }
    }
    interface Work{void run()throws Exception;}
    void queue(Work w){
        worker.execute(()->{try{w.run();}catch(Exception e){b.getLogger().severe("SQLite • "+e);}});
    }
    void sql(String query,String value){
        queue(()->{try(var s=db.prepareStatement(query)){s.setString(1,value);s.executeUpdate();}});
    }
    void erase(Actor a){
        waiting.remove(a.life.id);retry.remove(a.life.id);
        if(a.life.saved){sql("DELETE FROM wild WHERE id=?",a.life.id.toString());a.life.saved=false;}
    }
    void purge(String id){
        waiting.values().removeIf(r->r.model.equals(id));retry.keySet().retainAll(waiting.keySet());
        sql("DELETE FROM wild WHERE model=?",id);
    }
    void save(Actor a,boolean sleep){
        if(a.arena!=null||a.dead||a.owner!=null||a.life.preview||(!a.spec.getBoolean("persistent",true)&&a.nickname==null))return;
        var l=a.body.isValid()?a.body.getLocation():a.last;
        if(l.getWorld()!=a.anchor.getWorld())l=a.last;
        var row=new Row(a.life.id,a.model.id,l.getWorld().getName(),l.getX(),l.getY(),l.getZ(),l.getYaw(),Math.max(1,a.body.getHealth()),a.nickname,a.automatic,a.life.skin,a.life.grown,a.anchor.getX(),a.anchor.getY(),a.anchor.getZ(),a.mobLevel,a.life.breedTime);
        if(sleep)waiting.put(row.id,row);
        if(row.equals(a.life.previous)&&a.life.saved)return;
        a.life.previous=row;a.life.saved=true;
        queue(()->{try(var s=db.prepareStatement("INSERT OR REPLACE INTO wild(id,model,world,x,y,z,yaw,hp,name,automatic,skin,grown,ax,ay,az,level,breed) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)")){
            Object[] args={row.id.toString(),row.model,row.world,row.x,row.y,row.z,row.yaw,row.hp,row.name,row.auto,row.skin,row.grown,row.ax,row.ay,row.az,row.level,row.breed};
            for(int i=0;i<args.length;i++)s.setObject(i+1,args[i]);
            s.executeUpdate();
        }});
    }
    void restore(){
        if(waiting.isEmpty())return;
        var assigned=b.arenas.assignedModels();
        int budget=b.optimization.petBatch();
        for(int n=Math.min(128,waiting.size());n>0&&budget>0;n--){
            var r=waiting.firstEntry().getValue();waiting.putLast(r.id,r);
            var m=b.models.get(r.model);var w=Bukkit.getWorld(r.world);
            if(m==null||w==null||assigned.contains(r.model)||retry.getOrDefault(r.id,0L)>System.currentTimeMillis())continue;
            var pos=new Location(w,r.x,r.y,r.z,r.yaw,0);
            if(!w.isChunkLoaded(pos.getBlockX()>>4,pos.getBlockZ()>>4)||!w.getChunkAt(pos).isEntitiesLoaded())continue;
            var c=b.settings.get(r.model);
            if(role(c).equals("hostile")&&w.getDifficulty()==Difficulty.PEACEFUL)continue;
            if(c.getBoolean("boss")&&b.actors.values().stream().anyMatch(a->a.model==m&&!a.dead))continue;
            budget--;Actor a=null;
            try{
                a=b.new Actor(m,pos,r.skin,r.grown);
                a.level(r.level);a.life.breedTime=r.breed;
                a.life.id=r.id;a.life.saved=true;a.automatic=r.auto;
                a.anchor=new Location(w,r.ax,r.ay,r.az);
                a.body.setHealth(Math.clamp(r.hp,1,a.maximum()));
                a.nickname=r.name;a.refreshTag();
                b.actors.put(a.body.getUniqueId(),a);waiting.remove(r.id);retry.remove(r.id);
            }catch(Exception ex){if(a!=null)a.remove();retry.put(r.id,System.currentTimeMillis()+30000);b.getLogger().warning(r.model+" • "+ex);}
        }
    }
    void backup(){
        queue(()->{
            var path=Files.createDirectories(b.storage("backups")).resolve("wildlife-next.db");
            Files.deleteIfExists(path);
            try(var st=db.createStatement()){st.execute("VACUUM INTO '"+path.toString().replace("'","''")+"'");}
            Files.move(path,path.resolveSibling("wildlife-"+(System.currentTimeMillis()/3600000%24)+".db"),StandardCopyOption.REPLACE_EXISTING);
        });
    }
    void close(){
        queue(db::close);worker.shutdown();
        try{if(!worker.awaitTermination(30,TimeUnit.SECONDS))b.getLogger().warning("SQLite • pending writes");}
        catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
}
