package dev.bilolib.bobmob;

import java.util.*;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.ConfigurationSection;

/** Flight options share the existing transactional mob settings and admin chat input. */
final class FlightMenu {
    record Field(String key,Material icon,String tr,String en,Object def,int min,int max){}
    static Field num(String k,Material i,String t,String e,int d,int min,int max){return new Field(k,i,t,e,d,min,max);}
    static Field toggle(String k,Material i,String t,String e,boolean d){return new Field(k,i,t,e,d,0,0);}
    static final Field[] MOVE={
        toggle("enabled",Material.ELYTRA,"Gelişmiş uçuş","Advanced flight",false),
        num("minHeight",Material.LADDER,"Minimum uçuş yüksekliği","Minimum flight height",4,1,32),
        num("maxHeight",Material.SCAFFOLDING,"Maksimum uçuş yüksekliği","Maximum flight height",8,1,48),
        num("horizontalSpeed",Material.FEATHER,"Yatay hız (blok/sn)","Horizontal speed (blocks/s)",5,1,16),
        num("verticalSpeed",Material.PHANTOM_MEMBRANE,"Dikey hız (blok/sn)","Vertical speed (blocks/s)",4,1,16),
        num("radius",Material.COMPASS,"Takip / yörünge yarıçapı","Follow / orbit radius",6,2,24),
        new Field("mode",Material.ENDER_PEARL,"Uçuş biçimi","Flight mode","orbit",0,0),
        toggle("holdCast",Material.CLOCK,"Yetenekte havada bekle","Hover while casting",true),
        num("landBelow",Material.GOLDEN_APPLE,"Bu can yüzdesinde in (0: kapalı)","Land at HP percent (0: off)",0,0,100),
        num("fallTicks",Material.ANVIL,"Hasarda iniş süresi (tick; 0: kapalı)","Hit grounding time (ticks; 0: off)",0,0,200)
    };
    static final Field[] FIGHT={
        toggle("ranged",Material.BLAZE_ROD,"Havadan büyü","Aerial spellcasting",true),
        toggle("dive",Material.TRIDENT,"Dalış saldırısı (leap)","Dive attack (leap)",true),
        toggle("slam",Material.MACE,"Havadan yere vurma (slam)","Aerial ground slam",true),
        toggle("melee",Material.IRON_SWORD,"Havada yakın dövüş","Aerial melee",false),
        toggle("bombard",Material.FIRE_CHARGE,"Bombardıman (meteor)","Bombardment (meteor)",true)
    };
    static final String[] CLIPS={"fly","wings","hover","dive","takeoff","land"};
    static void validate(YamlConfiguration c){
        for(Field[] group:new Field[][]{MOVE,FIGHT})for(Field f:group){String key=Flight.ROOT+f.key();if(!c.contains(key))continue;Object v=c.get(key);
            boolean valid=f.def() instanceof Boolean?v instanceof Boolean:f.def() instanceof Integer?v instanceof Number n&&n.doubleValue()==n.intValue()&&n.intValue()>=f.min()&&n.intValue()<=f.max():v instanceof String s&&Flight.MODES.contains(s);
            if(!valid)throw new IllegalArgumentException(key);
        }
        if(c.getInt("flight.minHeight",4)>c.getInt("flight.maxHeight",8))throw new IllegalArgumentException("flight.minHeight > maxHeight");
        ConfigurationSection phases=c.getConfigurationSection("flight.phase");if(phases!=null)for(String k:phases.getKeys(false)){if(!k.matches("[1-8]")||!validMode(phases.getString(k)))throw new IllegalArgumentException("flight.phase."+k);}
        ConfigurationSection clips=c.getConfigurationSection("flight.clip");if(clips!=null)for(String k:clips.getKeys(false)){String value=clips.getString(k);if(!List.of(CLIPS).contains(k)||value==null||value.length()>128||value.contains("\n"))throw new IllegalArgumentException("flight.clip."+k);}
    }
    static boolean validMode(String v){return "inherit".equals(v)||v!=null&&Flight.MODES.contains(v);}
    final BobMob b;FlightMenu(BobMob b){this.b=b;}
    String l(String tr,String en){return b.tools.l(tr,en);}
    String mode(String mode){return switch(mode){case "hover"->l("Sabit / takip","Hover / follow");case "orbit"->l("Dairesel","Orbit");case "zigzag"->"Zigzag";case "land"->l("Kara","Ground");default->l("Varsayılan","Inherit");};}
    void open(Player p,Model m,int pg,int page){
        if(b.models.get(m.id)!=m)return;var c=b.settings.get(m.id);Runnable back=()->open(p,m,pg,page);
        var ui=b.hub.panel(l("Uçan boss ayarları","Flying boss settings"),Material.ELYTRA,()->b.hub.studio.open(p,m,pg));
        ui.button(4,Material.ELYTRA,m.id,null,l("Sadece arena bossları","Arena bosses only"),l("Yeni görsel eklemez","No built-in skill assets"));
        if(page==0||page==1){Field[] fields=page==0?MOVE:FIGHT;int[] slots={10,11,12,13,14,15,16,19,20,21};
            for(int i=0;i<fields.length;i++){Field f=fields[i];String key=Flight.ROOT+f.key();Object value=c.get(key,f.def());int slot=slots[i];
                String shown=value instanceof Boolean on?l(on?"Açık":"Kapalı",on?"On":"Off"):value instanceof String s?mode(s):String.valueOf(value);
                ui.button(slot,f.icon(),l(f.tr(),f.en())+" • "+shown,()->{
                    if(value instanceof Boolean on){if(f.key().equals("enabled")&&!on)b.saveChanges(p,m,Map.of(key,true,"burrow.enabled",false));else b.saveChanges(p,m,Map.of(key,!on));back.run();}
                    else if(value instanceof String s){b.saveChanges(p,m,Map.of(key,Flight.MODES.get((Flight.MODES.indexOf(s)+1)%Flight.MODES.size())));back.run();}
                    else b.extra.prompt(p,text->{int n=Integer.parseInt(text);if(n<f.min()||n>f.max())throw new IllegalArgumentException(f.min()+"–"+f.max());if(!b.saveChanges(p,m,Map.of(key,n)))throw new IllegalArgumentException(key);},back,f.min()+" – "+f.max());
                });if(value instanceof Boolean on)ui.highlight(slot,on);
            }
            if(page==0)ui.button(23,Material.SHIELD,l("Çarpışma ve arena sınırı","Collision and arena bounds"),null,l("Her zaman açık","Always enabled"));
            else ui.button(23,Material.BOOK,l("Yetenekler mob-skill klasöründen","Skills from mob-skill"),null,l("Mobun yetenek menüsünden etkinleştir","Enable in the mob's skill menu"));
        }else if(page==2){
            String[] tr={"Uçuş","Kanat çırpma","Süzülme","Dalış","Kalkış","İniş"},en={"Flight","Wing flap","Hover","Dive","Takeoff","Landing"};
            Material[] icons={Material.ELYTRA,Material.FEATHER,Material.PHANTOM_MEMBRANE,Material.TRIDENT,Material.FIREWORK_ROCKET,Material.HAY_BLOCK};
            for(int i=0;i<CLIPS.length;i++){String clip=CLIPS[i],key=Flight.ROOT+"clip."+clip;ui.button(10+i,icons[i],l(tr[i],en[i])+" • "+c.getString(key,clip),()->clips(p,m,pg,key,0),l("Model animasyonunu seç","Select model animation"));}
        }else{for(int i=1;i<=8;i++){int phase=i;String key=Flight.ROOT+"phase."+i;String current=c.getString(key,"inherit");List<String> modes=new ArrayList<>(Flight.MODES);modes.addFirst("inherit");ui.button(9+i,Material.BLAZE_POWDER,l("Evre ","Phase ")+i+" • "+mode(current),()->{b.saveChanges(p,m,Map.of(key,modes.get((modes.indexOf(current)+1)%modes.size())));back.run();});}}
        ui.button(37,Material.ELYTRA,l("Hareket","Movement"),()->open(p,m,pg,0));ui.button(39,Material.IRON_SWORD,l("Hava savaşı","Air combat"),()->open(p,m,pg,1));ui.button(41,Material.CLOCK,l("Animasyonlar","Animations"),()->open(p,m,pg,2));ui.button(43,Material.BLAZE_POWDER,l("Evreler","Phases"),()->open(p,m,pg,3));b.showModelMenu(p,ui,m);
    }
    void clips(Player p,Model m,int pg,String key,int page){var names=new ArrayList<>(m.clips.keySet());var ui=b.grid(l("Animasyon seç","Select animation"),Material.CLOCK,names.size(),page,n->clips(p,m,pg,key,n));var view=names.stream().skip((long)page*BobMob.PAGE).limit(BobMob.PAGE).toList();for(int i=0;i<view.size();i++){String clip=view.get(i);ui.button(BobMob.slot(i,view.size()),Material.AMETHYST_SHARD,clip,()->{b.saveChanges(p,m,Map.of(key,clip));open(p,m,pg,2);});}ui.button(49,Material.ARROW,b.tr("back"),()->open(p,m,pg,2));b.showModelMenu(p,ui,m);}
}
