package dev.bilolib.bobmob;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Stable logical names for pack entries, separate from the server layout. */
final class StorageLayout {
    private static final Map<String,String> routes=new LinkedHashMap<>();
    static {
        for(String key:List.of("models","mobs","mob-skill","sounds","languages","arenas.yml"))
            routes.put(key,"content/"+key);
        for(String key:List.of("pets","history","resourcepack","wildlife.db","wildlife.db-wal",
                "wildlife.db-shm","wildlife.db-journal","arena-rewards.yml","arena-watch.yml",
                ".crab-installed",".mutant-zombie-installed"))
            routes.put(key,"data/"+key);
        routes.put("installed","packs/installed");
        routes.put("arena-exports","exports/arenas");
    }
    static Path resolve(Path root,String logical){
        int slash=logical.indexOf('/');
        String key=slash<0?logical:logical.substring(0,slash);
        Path base=root.resolve(routes.getOrDefault(key,key));
        return slash<0?base:base.resolve(logical.substring(slash+1));
    }
    private record Move(Path old,Path target){}
    private static void plan(Path old,Path target,List<Move> moves,List<Path> empty)throws IOException{
        if(Files.isSymbolicLink(old)||Files.isSymbolicLink(target))
            throw new IOException("Symbolic link / Sembolik bağlantı: "+old+" -> "+target);
        if(Files.notExists(target,NOFOLLOW_LINKS)){moves.add(new Move(old,target));return;}
        if(!Files.isDirectory(old,NOFOLLOW_LINKS)||!Files.isDirectory(target,NOFOLLOW_LINKS))
            throw new IOException("Conflict / Çakışma: "+old+" -> "+target);
        try(var children=Files.list(old)){
            for(Path child:children.toList())plan(child,target.resolve(child.getFileName()),moves,empty);
        }
        empty.add(old);
    }
    static int prepare(Path root)throws IOException{
        var moves=new ArrayList<Move>();var empty=new ArrayList<Path>();
        for(String key:routes.keySet()){
            Path old=root.resolve(key),target=resolve(root,key);
            if(Files.isSymbolicLink(target.getParent())||Files.isSymbolicLink(target))
                throw new IOException("Invalid storage path: "+target);
            if(!Files.notExists(old,NOFOLLOW_LINKS))plan(old,target,moves,empty);
        }
        // Never attach a leftover SQLite sidecar to a different database.
        boolean legacy=false,current=false;
        for(String key:routes.keySet())if(key.startsWith("wildlife.db")){
            legacy|=Files.exists(root.resolve(key),NOFOLLOW_LINKS);
            current|=Files.exists(resolve(root,key),NOFOLLOW_LINKS);
        }
        if(legacy&&current)throw new IOException("Two wildlife.db locations: "+root);
        for(String parent:List.of("content","data","packs","exports","backups"))
            Files.createDirectories(root.resolve(parent));
        var done=new ArrayList<Move>();
        try{
            for(var move:moves){
                Files.move(move.old(),move.target());
                done.add(move);
            }
        }catch(IOException ex){
            for(var move:done.reversed())try{Files.move(move.target(),move.old());}
            catch(IOException rollback){ex.addSuppressed(rollback);}
            throw ex;
        }
        for(Path dir:empty)Files.delete(dir);
        return done.size();
    }
}
