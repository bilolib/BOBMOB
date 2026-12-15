package dev.bilolib.bobmob;

import java.util.*;
import java.lang.reflect.Method;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import net.kyori.adventure.text.Component;
import static dev.bilolib.bobmob.BobMob.*;

final class Catalog {
    static final String ITEM="bobitem:",BLOCK="bobblock:";
    static final NamespacedKey ITEM_KEY=new NamespacedKey("bobitem","custom_item_id");
    static final NamespacedKey BLOCK_KEY=new NamespacedKey("bobitem","custom_block_id");
    final BobMob b;
    Catalog(BobMob b){this.b=b;}
    String t(String k,Object...args){return b.tr(k,args);}

    // No BobItem classes are linked when the optional plugin is absent.
    private static final class Api {
        final Class<?> type;
        final Object item,block;
        final Method entries,preview,id;
        Method definition,blockId;
        Object engine;
        Api(Plugin plugin)throws ReflectiveOperationException{
            type=plugin.getClass().getClassLoader().loadClass("dev.bilolib.bobitem.api.ContentApi");
            Class<?> kind=type.getClassLoader().loadClass(type.getName()+"$Kind");
            item=kind.getField("ITEM").get(null);block=kind.getField("BLOCK").get(null);
            entries=type.getMethod("entries",kind);
            preview=type.getMethod("preview",kind,String.class);
            id=type.getClassLoader().loadClass(type.getName()+"$Entry").getMethod("id");
            // ContentApi v2 does not expose the identity of a placed block.
            var cmd=Bukkit.getPluginCommand("bobblock");
            if(cmd!=null&&cmd.getPlugin()==plugin)try{
                engine=cmd.getExecutor();
                var lookup=engine.getClass().getDeclaredMethod("definition",Block.class);
                blockId=lookup.getReturnType().getMethod("id");
                if(lookup.trySetAccessible())definition=lookup;
            }catch(ReflectiveOperationException|RuntimeException ignored){}
        }
        Object service(){return Bukkit.getServicesManager().load(type);}
    }
    private Api api;
    private Plugin last;
    private Api api(){
        var plugin=Bukkit.getPluginManager().getPlugin("bobitem");
        if(plugin==null||!plugin.isEnabled()){api=null;last=null;return null;}
        if(last!=plugin){
            last=plugin;api=null;
            try{
                api=new Api(plugin);
                if(api.definition==null)b.getLogger().warning(t("biFloorUnavailable"));
            }catch(ReflectiveOperationException|RuntimeException|LinkageError ex){b.getLogger().warning("BobItem API • "+ex);}
        }
        return api;
    }
    boolean enabled(){var link=api();return link!=null&&link.service()!=null;}
    boolean floors(){return enabled()&&api.definition!=null;}
    static boolean custom(String key){return key!=null&&(key.startsWith(ITEM)||key.startsWith(BLOCK));}
    static String key(ItemStack stack){
        if(stack==null||stack.getType().isAir())return "AIR";
        var data=stack.getPersistentDataContainer();
        String id=data.get(ITEM_KEY,PersistentDataType.STRING);
        if(id!=null)return ITEM+id;
        id=data.get(BLOCK_KEY,PersistentDataType.STRING);
        return id==null?stack.getType().name():BLOCK+id;
    }
    List<String> keys(boolean blocks){
        if(!enabled())return List.of();
        var result=new ArrayList<String>();
        try{
            var entries=(List<?>)api.entries.invoke(api.service(),blocks?api.block:api.item);
            for(Object entry:entries)result.add((blocks?BLOCK:ITEM)+api.id.invoke(entry));
            Collections.sort(result);
        }catch(ReflectiveOperationException|RuntimeException ex){return List.of();}
        return result;
    }
    ItemStack resolve(String key){
        if(!custom(key)||!enabled())return null;
        try{
            Object kind=key.startsWith(BLOCK)?api.block:api.item;
            var stack=(ItemStack)api.preview.invoke(api.service(),kind,key.substring(key.indexOf(':')+1));
            return stack==null||stack.getType().isAir()||!key.equals(key(stack))?null:stack.asOne();
        }catch(ReflectiveOperationException|RuntimeException ex){return null;}
    }
    ItemStack prize(YamlConfiguration c,String root){
        return c.contains(root+"source")?resolve(c.getString(root+"source")):c.getItemStack(root+"item");
    }
    boolean matches(String required,ItemStack stack){
        if(stack==null||stack.getType().isAir())return false;
        String actual=key(stack);
        if(custom(required))return required.equals(actual)&&resolve(required)!=null;
        return !custom(actual)&&stack.getType()==Material.matchMaterial(required);
    }
    Component hint(String key,String id){
        if(!custom(id))return b.itemHint(key,Material.matchMaterial(id));
        var stack=resolve(id);
        Component label=stack==null?Menu.line(t("biMissing"),CORAL):stack.getItemMeta().displayName();
        if(label==null)label=Menu.line(id,GOLD);
        return Menu.line(t(key)+" ",0xCFD9E7).append(label);
    }
    boolean floor(List<String> accepted,Block floor){
        if(accepted.isEmpty())return true;
        if(floor.getType()!=Material.NOTE_BLOCK)return accepted.contains(floor.getType().name());
        if(floors())try{
            var def=api.definition.invoke(api.engine,floor);
            if(def!=null)return accepted.contains(BLOCK+api.blockId.invoke(def));
        }catch(ReflectiveOperationException|RuntimeException ex){return false;}
        return accepted.contains("NOTE_BLOCK");
    }
    void pickButton(Menu ui,int pos,String title,boolean floor,Runnable open){
        boolean ready=floor?floors():enabled();
        ui.button(pos,ready?Material.AMETHYST_SHARD:Material.GRAY_DYE,title,ready?open:null,
            t(ready?"biPick":enabled()?"biFloorUnavailable":"biOffline"));
    }
    void icon(Menu ui,int slot,ItemStack source,String key,String line,boolean selected){
        ItemStack stack=source.asOne();
        stack.editMeta(meta->{
            var name=meta.displayName();
            if(name==null)name=Menu.line(key,AQUA);
            meta.displayName(selected?Menu.line("✓ ",MINT).append(name):name);
            meta.lore(List.of(Menu.line(key,0x9BB2CA),Menu.line(line,selected?MINT:GOLD)));
            if(selected)meta.setEnchantmentGlintOverride(true);
        });
        ui.inv.setItem(slot,stack);
    }
    record View(List<String> entries,List<ItemStack> icons){}
    View view(boolean blocks,int pg){
        var keys=keys(blocks);
        var stacks=keys.stream().skip((long)pg*PAGE).limit(PAGE).map(this::resolve).toList();
        return new View(keys,stacks);
    }
    void pick(Player p,Model m,String field,boolean blocks,int pg,Runnable back){
        if(b.models.get(m.id)!=m){b.hub.open(p);return;}
        boolean floor=field.equals("floors"),legacy=field.equals("bobItem");
        var c=b.settings.get(m.id);
        var view=view(blocks,pg);
        if(pg>last(view.entries.size())){pick(p,m,field,blocks,0,back);return;}
        var selected=floor?c.getStringList(field):List.of((legacy?ITEM:"")+c.getString(field,""));
        var ui=b.grid(t(blocks?"biBlocks":"biItems"),blocks?Material.GRASS_BLOCK:Material.DIAMOND,view.entries.size(),pg,n->pick(p,m,field,blocks,n,back));
        int count=view.icons.size();
        for(int i=0;i<count;i++){
            String id=view.entries.get(pg*PAGE+i);ItemStack stack=view.icons.get(i);int pos=slot(i,count);
            if(stack==null){ui.button(pos,Material.BARRIER,id,null,t("biMissing"));continue;}
            boolean active=selected.contains(id);
            ui.actions.put(pos,()->{
                if(resolve(id)==null||floor&&!floors()){b.hub.msg(p,"biMissing",false);back.run();return;}
                if(floor){
                    var set=new TreeSet<>(selected);
                    if(!set.add(id))set.remove(id);
                    b.saveChanges(p,m,Map.of(field,List.copyOf(set)));
                    pick(p,m,field,blocks,pg,back);return;
                }
                Map<String,Object> changes=new HashMap<>();
                changes.put(field,legacy?id.substring(ITEM.length()):id);
                if(field.endsWith(".source"))changes.put(field.substring(0,field.length()-6)+"item",null);
                b.saveChanges(p,m,changes);back.run();
            });
            icon(ui,pos,stack,id,t(floor&&active?"biRemove":active?"active":"biUse"),active);
        }
        if(count==0)ui.button(22,Material.PAPER,t("biEmpty"),null);
        if(!floor&&!legacy){
            ui.button(38,Material.DIAMOND,t("biItems"),()->pick(p,m,field,false,0,back));
            ui.button(42,Material.GRASS_BLOCK,t("biBlocks"),()->pick(p,m,field,true,0,back));
            ui.highlight(blocks?42:38,true);
        }
        ui.button(floor||legacy?42:40,Material.REPEATER,t("biRefresh"),()->pick(p,m,field,blocks,pg,back),t("resetNotice"));
        if(floor||legacy)ui.button(38,Material.RED_DYE,t("biReset"),()->{
            if(floor)b.saveChanges(p,m,Map.of(field,selected.stream().filter(k->!k.startsWith(BLOCK)).toList()));
            else b.saveChanges(p,m,Collections.singletonMap(field,null));
            back.run();
        });
        ui.button(49,Material.ARROW,t("back"),back);
        ui.refreshCatalog=()->{
            if(!view.equals(view(blocks,pg)))pick(p,m,field,blocks,pg,back);
        };
        b.showModelMenu(p,ui,m);
    }
    void refresh(){
        for(Player p:Bukkit.getOnlinePlayers()){
            if(p.getOpenInventory().getTopInventory().getHolder() instanceof Menu menu&&menu.refreshCatalog!=null&&!menu.queued
                &&p.hasPermission("bobmob.admin")&&b.settings.get(menu.model.id)==menu.snapshot&&b.models.get(menu.model.id)==menu.model)
                menu.refreshCatalog.run();
        }
    }
}
