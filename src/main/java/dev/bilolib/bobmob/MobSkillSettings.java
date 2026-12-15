package dev.bilolib.bobmob;

import java.util.*;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import static dev.bilolib.bobmob.BobMob.*;

/** Per-mob, per-asset settings. Legacy particle settings are not consulted. */
final class MobSkillSettings {
    static final String PREFIX="bossSkillSettings.";
    private record Field(String key,String tr,String en,int def,int min,int max){}
    private static final Field[] FIELDS={new Field("damage","Hasar","Damage",10,0,100),new Field("range","Menzil (blok)","Range (blocks)",6,1,64),new Field("height","Dikey hasar sınırı (± blok)","Vertical hit limit (± blocks)",5,1,32),new Field("cooldown","Bekleme (sn)","Cooldown (s)",10,1,120),new Field("chance","İhtimal %","Chance %",100,0,100),new Field("windup","Hazırlık (tick)","Windup (ticks)",40,0,200),new Field("priority","Öncelik","Priority",0,0,100),new Field("phase","Evre (0 = tümü)","Phase (0 = all)",0,0,8),new Field("minHp","Asgari boss canı %","Minimum boss HP %",0,0,100),new Field("maxHp","Azami boss canı %","Maximum boss HP %",100,0,100),new Field("minPlayers","Asgari oyuncu","Minimum players",1,1,100)};
    static String key(String type,String field){return PREFIX+type+"."+field;}
    static Object value(YamlConfiguration c,String type,String field){
        return c==null?null:c.get(key(type,field));
    }
    static int number(YamlConfiguration c,String type,String field,int fallback,int min,int max){
        Object v=value(c,type,field);return v instanceof Number n?Math.clamp(n.intValue(),min,max):fallback;
    }
    static boolean flag(YamlConfiguration c,String type,String field,boolean fallback){
        Object v=value(c,type,field);return v instanceof Boolean bool?bool:fallback;
    }
    static String text(YamlConfiguration c,String type,String field,String fallback){
        Object v=value(c,type,field);return v instanceof String s?s:fallback;
    }
    static boolean conditions(ArenaAdvanced ad,BobMob.Actor actor,String type,String id,int playerCount){
        int phase=ad.effective(actor.spec,type,id,"phase",0,0,8);
        double hp=actor.body.getHealth()*100/actor.maximum();
        return (phase==0||phase==actor.life.phase)
            &&hp>=ad.effective(actor.spec,type,id,"minHp",0,0,100)
            &&hp<=ad.effective(actor.spec,type,id,"maxHp",100,0,100)
            &&playerCount>=ad.effective(actor.spec,type,id,"minPlayers",1,1,100);
    }
    static boolean integer(Object v,int min,int max){return v instanceof Number n&&n.doubleValue()==n.intValue()&&n.intValue()>=min&&n.intValue()<=max;}
    static boolean valid(String type,String field,Object v){
        for(var f:FIELDS)if(f.key().equals(field))return integer(v,f.min(),f.max());
        
        if(field.equals("animation"))return v instanceof String s&&s.length()<=128&&!s.contains("\n");
        if(field.equals("sound"))return v instanceof String s&&VisualSkills.valid("startSound",s);
        if(field.equals("type"))return v instanceof String s&&VisualSkills.TYPES.contains(s);
        
        if(field.equals("assetScale"))return integer(v,10,1000);
        return VisualSkills.valid(field,v);
    }
    static void validate(YamlConfiguration c){
        if(!c.contains("bossSkillSettings"))return;
        var root=c.getConfigurationSection("bossSkillSettings");if(root==null)throw new IllegalArgumentException("bossSkillSettings");
        for(String type:root.getKeys(false)){
            var sec=root.getConfigurationSection(type);
            if(sec==null||!MobAbilities.id(type))throw new IllegalArgumentException(PREFIX+type);
            for(String k:sec.getKeys(false))if(!valid(type,k,sec.get(k)))throw new IllegalArgumentException(key(type,k));
            if(sec.getInt("minHp",0)>sec.getInt("maxHp",100))throw new IllegalArgumentException(key(type,"minHp/maxHp"));
        }
    }
    static String l(BobMob b,String tr,String en){return MobAbilities.l(b,tr,en);}
    record Option(String field,String tr,String en,int min,int max,boolean toggle){}
    static final List<String> MODES=List.of("leap","slam","projectile","dash","melee","laser","tornado","shockwave","spikes","meteor");
    static String modeName(BobMob b,String mode){return switch(mode){
        case "leap"->l(b,"Hedefe sıçra","Leap to target");
        case "slam"->l(b,"Zıpla ve yere vur","Jump and slam");
        case "projectile"->l(b,"Büyü fırlat","Cast a spell");
        case "dash"->l(b,"İleri atıl (Dash)","Dash forward");
        case "melee"->l(b,"Normal saldırı isabetinde","On melee hit");
        case "laser"->l(b,"Işın gönder","Beam");case "tornado"->l(b,"Hortum gönder","Vortex");case "shockwave"->l(b,"Şok dalgası yay","Shockwave");case "spikes"->l(b,"Zeminden yükselt","Ground spikes");case "meteor"->l(b,"Gökten düşür","Meteor");default->mode;};}
    static Material modeIcon(String mode){return switch(mode){case "leap"->Material.RABBIT_FOOT;case "slam"->Material.ANVIL;case "dash"->Material.FEATHER;case "melee"->Material.IRON_SWORD;case "laser"->Material.END_ROD;case "tornado"->Material.MAGMA_CREAM;case "shockwave"->Material.WIND_CHARGE;case "spikes"->Material.PACKED_ICE;case "meteor"->Material.FIRE_CHARGE;default->Material.BLAZE_ROD;};}
    static Material icon(String field){return switch(field){
        case "shotCount"->Material.ARROW;case "spreadAngle"->Material.CROSSBOW;
        case "burstCount"->Material.REPEATER;case "burstInterval"->Material.CLOCK;
        case "sweepAngle"->Material.COMPASS;case "homing"->Material.ENDER_EYE;case "turnRate"->Material.FEATHER;
        case "piercePlayers"->Material.CROSSBOW;case "damage"->Material.IRON_SWORD;case "range","travelRange"->Material.TARGET;case "hitDiameter"->Material.ENDER_PEARL;case "groundSize"->Material.MAP;case "visualYaw"->Material.COMPASS;case "visualOffsetY"->Material.SCAFFOLDING;case "cooldown"->Material.CLOCK;case "chance"->Material.GOLD_INGOT;
        case "windup"->Material.REPEATER;case "animation"->Material.ARMOR_STAND;case "assetScale"->Material.SLIME_BALL;case "effectTicks"->Material.RECOVERY_COMPASS;
        case "visualWidth","visualHeight"->Material.SLIME_BALL;case "activationRange"->Material.SPYGLASS;case "pulseTicks"->Material.REPEATER;case "groundFlat"->Material.ITEM_FRAME;case "height","effectHeight","jumpHeight"->Material.RABBIT_FOOT;case "airTicks"->Material.PHANTOM_MEMBRANE;case "fallSpeed"->Material.ANVIL;
        case "launchPower"->Material.FIREWORK_ROCKET;case "pushPower"->Material.PISTON;case "pullPower"->Material.LEAD;case "moveSpeed"->Material.FEATHER;
        case "spinSpeed"->Material.COMPASS;case "effectWidth"->Material.TARGET;case "blockCount","beamSegments"->Material.BRICKS;case "preventFall"->Material.LEATHER_BOOTS;
        case "freezeMovement"->Material.LEVER;case "syncAnimation"->Material.ARMOR_STAND;case "effectDelay"->Material.REPEATER;
        case "priority"->Material.NETHER_STAR;case "phase"->Material.ENDER_EYE;case "minHp","maxHp"->Material.GOLDEN_APPLE;case "minPlayers"->Material.PLAYER_HEAD;
        case "startSound"->Material.NOTE_BLOCK;case "endSound"->Material.JUKEBOX;default->Material.COMPARATOR;};}
    static Option option(String field){
        for(var f:FIELDS)if(f.key().equals(field))return new Option(field,f.tr(),f.en(),f.min(),f.max(),false);
        for(var f:VisualSkills.OPTIONS)if(f.key().equals(field))return new Option(field,f.tr(),f.en(),f.min(),f.max(),false);
        return switch(field){case "assetScale"->new Option(field,"Model boyutu (%)","Model size (%)",10,1000,false);
            case "animation"->new Option(field,"Boss animasyonu","Boss animation",0,0,false);
            case "freezeMovement"->new Option(field,"Saldırıda hareketi durdur","Stop movement during cast",0,0,true);
            case "preventFall"->new Option(field,"Düşme hasarını engelle","Prevent fall damage",0,0,true);
            case "homing"->new Option(field,"Oyuncuyu takip et","Track player",0,0,true);
            case "piercePlayers"->new Option(field,"Delip geçme","Pierce players",0,0,true);
            case "groundFlat"->new Option(field,"PNG zemine yatık","PNG lies flat on ground",0,0,true);
            case "syncAnimation"->new Option(field,"Animasyonla eşleştir","Sync animation",0,0,true);
            case "startSound"->new Option(field,"Başlangıç sesi","Start sound",0,0,false);
            case "endSound"->new Option(field,"Bitiş sesi","End sound",0,0,false);default->throw new IllegalArgumentException(field);};
    }
    static List<Option> options(String type,boolean advanced){
        var fields=new ArrayList<String>();
        if(advanced){fields.addAll(List.of("priority","phase","minHp","maxHp","minPlayers","startSound","endSound","effectDelay","syncAnimation","visualYaw","visualOffsetY","activationRange","visualWidth","visualHeight"));if(Set.of("leap","slam","shockwave").contains(type))fields.add("groundFlat");if(!Set.of("dash","slam","leap").contains(type))fields.add("freezeMovement");if(Set.of("leap","slam","dash","shockwave","spikes","meteor","projectile","melee").contains(type))fields.add("preventFall");}
        else{fields.addAll(List.of("damage","range","cooldown","chance","windup","animation","assetScale","effectTicks"));
            fields.addAll(switch(type){
                case "leap","slam"->List.of("hitDiameter","groundSize","jumpHeight","airTicks","fallSpeed","height","launchPower","pushPower");
                case "dash"->List.of("moveSpeed","hitDiameter","height","launchPower","pushPower","spinSpeed");
                case "melee"->List.of("hitDiameter","height","launchPower","pushPower","spinSpeed");
                case "projectile"->List.of("moveSpeed","hitDiameter","height","piercePlayers","spinSpeed","launchPower","pushPower");
                case "tornado"->List.of("travelRange","moveSpeed","spinSpeed","hitDiameter","height","piercePlayers","pullPower","pulseTicks");
                case "laser"->List.of("effectWidth","pulseTicks","beamSegments");case "shockwave"->List.of("effectWidth","groundSize","height","launchPower","pushPower");
                case "spikes"->List.of("blockCount","hitDiameter","height","launchPower","pushPower");
                case "meteor"->List.of("effectHeight","hitDiameter","height","launchPower","pushPower","spinSpeed");default->List.of();});}
        if(Set.of("tornado","slam","meteor").contains(type))fields.remove("range");
        if(Set.of("leap","slam","shockwave").contains(type))fields.remove("assetScale");
        return fields.stream().map(MobSkillSettings::option).toList();
    }
    static boolean current(BobMob b,Player p,Model m,int page,String id){if(b.models.get(m.id)!=m){b.home(p,page);return false;}if(!b.skillAssets.containsKey(id)){MobAbilities.menu(b,p,m,page);return false;}return true;}
    static void modes(BobMob b,Player p,Model m,int page,String id){
        if(!current(b,p,m,page,id))return;var c=b.settings.get(m.id);String selected=MobAbilities.type(c,id);
        var ui=b.grid(l(b,"Saldırı davranışı","Attack behavior"),Material.COMPASS,MODES.size(),0,n->{});
        for(int i=0;i<MODES.size();i++){String mode=MODES.get(i);int pos=slot(i,MODES.size());
            ui.button(pos,modeIcon(mode),modeName(b,mode),()->{b.saveChanges(p,m,Map.of(key(id,"type"),mode));menu(b,p,m,page,id,0);},
                l(b,mode.equals("melee")?"Başarılı normal vuruştan sonra modeli gösterir.":"Boss bu hareketle seçili modeli kullanır.",mode.equals("melee")?"Shows the model after a successful normal hit.":"Boss uses the selected model with this action."),l(b,mode.equals(selected)?"✓ Seçili":"Tıkla: seç",mode.equals(selected)?"✓ Selected":"Click: select"));ui.highlight(pos,mode.equals(selected));}
        ui.button(49,Material.ARROW,b.tr("back"),()->menu(b,p,m,page,id,0));b.showModelMenu(p,ui,m);
    }
    static final List<String> PATTERN=List.of("shotCount","spreadAngle","burstCount","burstInterval","sweepAngle","homing","turnRate");
    static String hint(BobMob b,String key){
        return switch(key){
            case "shotCount"->l(b,"Bir seferde çıkan büyü sayısı","Spells fired at once");
            case "spreadAngle"->l(b,"En soldan en sağa toplam açı","Total angle from left to right");
            case "burstCount"->l(b,"Bir yetenekte kaç kez ateş edilir?","Number of rounds per cast");
            case "burstInterval"->l(b,"20 tick = 1 saniye","20 ticks = 1 second");
            case "sweepAngle"->l(b,"Seri atışta soldan sağa tarama","Left to right sweep across rounds");
            case "homing"->l(b,"İlk hedefi izler. Hedef ayrılırsa düz gider.","Tracks the original target until it leaves.");
            default->l(b,"Takip açıkken her tick için en fazla dönüş","Turn limit per tick while tracking");
        };
    }
    static void preset(BobMob b,Player p,Model m,String id,Runnable back,Object... values){
        Map<String,Object> changes=new LinkedHashMap<>();
        for(int i=0;i<PATTERN.size();i++)changes.put(key(id,PATTERN.get(i)),values[i]);
        b.saveChanges(p,m,changes);back.run();
    }

    static void menu(BobMob b,Player p,Model m,int modelPage,String id,int requested){
        if(!current(b,p,m,modelPage,id))return;
        var c=b.settings.get(m.id);String mode=MobAbilities.type(c,id);boolean advanced=requested==1;boolean pattern=requested==2&&mode.equals("projectile");
        var fields=pattern?PATTERN.stream().map(MobSkillSettings::option).toList():options(mode,advanced);
        Runnable back=()->menu(b,p,m,modelPage,id,requested);
        var ui=b.grid(pattern?l(b,"Atış düzeni","Firing pattern"):id+(advanced?l(b," • Gelişmiş"," • Advanced"):""),modeIcon(mode),fields.size(),0,n->{});
        for(int i=0;i<fields.size();i++){
            var f=fields.get(i);String k=key(id,f.field());Object v=c.get(k);int pos=slot(i,fields.size());
            Object def=defaultValue(c,id,mode,f.field());Object shown=v==null?def:v;
            String display=f.toggle()?l(b,Boolean.TRUE.equals(shown)?"Açık":"Kapalı",Boolean.TRUE.equals(shown)?"On":"Off"):String.valueOf(shown);
            if(display.isBlank())display=l(b,"Varsayılan","Default");
            String title=f.field().equals("range")&&Set.of("projectile","dash").contains(mode)?l(b,"İlerleme mesafesi (blok)","Travel distance (blocks)"):f.field().equals("range")&&mode.equals("shockwave")?l(b,"Dalga yayılma yarıçapı (blok)","Wave travel radius (blocks)"):f.field().equals("damage")&&mode.equals("melee")?l(b,"Ek hasar","Bonus damage"):f.field().equals("effectTicks")&&Set.of("tornado","projectile","dash").contains(mode)?l(b,"Sabit efekt süresi (tick)","Stationary effect duration (ticks)"):l(b,f.tr(),f.en());
            ui.button(pos,icon(f.field()),title+" • "+display,()->{
                if(f.toggle()){b.saveChanges(p,m,Map.of(k,!Boolean.TRUE.equals(shown)));back.run();return;}
                b.extra.prompt(p,s->{if(b.settings.get(m.id)!=c||!b.skillAssets.containsKey(id))throw new IllegalStateException("stale");Object next=f.max()>0?Integer.valueOf(s):s;
                    if(!valid(id,f.field(),next))throw new IllegalArgumentException(f.field());
                    if(f.field().equals("animation")&&!s.isBlank()&&!m.clips.containsKey(s))throw new IllegalArgumentException("animation");
                    b.saveChanges(p,m,Map.of(k,next));},back,f.max()>0?f.min()+" – "+f.max():f.field().equals("animation")?String.join(", ",m.clips.keySet()):l(b,"Ses kimliği yaz (mute: sessiz)","Enter sound ID (mute: silent)"));
            },l(b,"Sol tık: düzenle","Left click: edit"),l(b,"Sağ tık: varsayılana dön","Right click: reset"),pattern?hint(b,f.field()):f.field().equals("activationRange")?l(b,"Ek üst sınır • Yakın saldırı en fazla 4 blok","Extra cap • Close attacks up to 4 blocks"):f.field().equals("travelRange")||f.field().equals("range")&&Set.of("projectile","dash").contains(mode)?l(b,"Hedef bu menzile girince kullanılır; duvar ve arena sınırı geçilemez.","Casts when a target is in range; walls and arena bounds stop travel."):f.field().equals("effectTicks")&&Set.of("tornado","projectile","dash").contains(mode)?l(b,"Yalnızca hız 0 iken kullanılır.","Only used when speed is 0."):f.field().equals("hitDiameter")?l(b,"Tam çap: 12 blok = merkezden 6 blok. Görsel boyutundan bağımsız.","Full diameter: 12 blocks = 6-block radius. Independent of model size."):f.field().equals("groundSize")?l(b,"Görsel ölçeği; hasar alanını değiştirmez.","Visual scale; does not change hit area."):f.field().equals("piercePlayers")?l(b,"Açık: oyunculardan geçer. Kapalı: ilk oyuncuda durur.","On: passes through players. Off: stops on first player."):f.field().equals("groundFlat")?l(b,"Sadece PNG modellerine uygulanır; bbmodel kendi yönünü korur.","Applies to PNG only; bbmodel uses its own orientation."):"");
            ui.rightActions.put(pos,()->{b.saveChanges(p,m,Collections.singletonMap(k,null));back.run();});if(f.toggle())ui.highlight(pos,Boolean.TRUE.equals(shown));
        }
        if(pattern){
            ui.button(12,Material.CROSSBOW,l(b,"Yaylı atış","Fan"),()->preset(b,p,m,id,back,5,60,1,5,0,false,4),l(b,"5 büyü • 60°","5 spells • 60°"));
            ui.button(13,Material.ENDER_EYE,l(b,"Takipli atış","Homing fan"),()->preset(b,p,m,id,back,3,70,1,5,0,true,3),l(b,"3 büyü • 70° • takip","3 spells • 70° • tracking"));
            ui.button(14,Material.DISPENSER,l(b,"Taramalı atış","Sweeping burst"),()->preset(b,p,m,id,back,1,50,7,4,60,false,4),l(b,"7 atış • 4 tick • 60°","7 rounds • 4 ticks • 60°"));
            ui.button(31,Material.BOOK,l(b,"Atış bilgisi","Firing details"),null,
                l(b,"Üstteki hazır ayarlar 7 değeri değiştirir.","Presets above replace all seven fields."),
                l(b,"Hareket için büyü hızı 0'dan büyük olmalı.","Travel requires positive speed."),
                l(b,"Görsel sınırı dolarsa daha az büyü çıkar.","The display limit may reduce shots."));
            ui.button(49,Material.ARROW,b.tr("back"),()->menu(b,p,m,modelPage,id,0));
        }else{
        if(mode.equals("projectile"))ui.button(40,Material.CROSSBOW,l(b,"Atış düzeni","Firing pattern"),()->menu(b,p,m,modelPage,id,2),
            l(b,"Yaylı atış • Takip • Seri atış","Fan • Homing • Burst"));
        ui.button(4,modeIcon(mode),modeName(b,mode),()->modes(b,p,m,modelPage,id),l(b,"Tıkla: saldırı şeklini seç","Click: choose attack behavior"));
        ui.button(49,Material.ARROW,b.tr("back"),advanced?()->menu(b,p,m,modelPage,id,0):()->MobAbilities.menu(b,p,m,modelPage));
        ui.button(47,Material.COMPARATOR,advanced?l(b,"Temel ayarlar","Basic settings"):l(b,"Gelişmiş ayarlar","Advanced settings"),()->menu(b,p,m,modelPage,id,advanced?0:1));
        }
        ui.button(48,Material.SPYGLASS,l(b,"Görsel test","Visual preview"),()->{
            var a=b.arenas.all.values().stream().filter(x->(x.alive()?x.boss.model.id:x.model()).equals(m.id)&&x.inside(p.getLocation())&&x.ready()&&x.enabled()).findFirst().orElse(null);
            if(a==null){p.sendMessage(l(b,"Önizleme için bu mobun hazır arenasında dur.","Stand inside a ready arena for this mob to preview."));return;}
            b.arenas.advanced.visual.preview(p,a,id,mode);
        },l(b,"Hasarsız • hazır arena gerekli","No damage • ready arena required"));
        if(!pattern)ui.button(51,Material.NETHER_STAR,l(b,"Ek güçler ve kombo","Powers and combo"),()->b.tools.effects(p,m,modelPage,id));
        if(pattern)ui.button(50,Material.RED_DYE,l(b,"Tek atışa dön","Restore single shot"),()->preset(b,p,m,id,back,1,50,1,5,0,false,4));
        else ui.button(50,Material.RED_DYE,l(b,"Yetenek ayarlarını sıfırla","Reset skill settings"),()->b.hub.confirm(p,l(b,"Yetenek ayarları sıfırlansın mı?","Reset skill settings?"),()->{Map<String,Object> changes=new HashMap<>();for(String root:List.of(PREFIX,"combos.","powers."))changes.put(root+id,null);b.saveChanges(p,m,changes);back.run();},back,false));
        b.showModelMenu(p,ui,m);
    }
    static int visualDefault(YamlConfiguration c,String id,String type,VisualSkills.Option o){
        int range=c==null?6:Math.clamp(c.getInt(key(id,"range"),6),1,64);
        int width=c==null?(type.equals("tornado")?3:2):Math.clamp(c.getInt(key(id,"effectWidth"),type.equals("tornado")?3:2),1,12);
        return switch(o.key()){
            case "groundSize"->Math.clamp(range*2*(c==null?100:Math.clamp(c.getInt(key(id,"assetScale"),100),10,1000)),10,6400);
            case "hitDiameter"->switch(type){case "slam"->range*2;case "melee"->Math.min(2,range)*2;case "tornado"->width+2;case "meteor"->width*2;case "spikes"->width+1;default->width;};
            default->VisualSkills.def(type,o);};
    }
    static int heightDefault(YamlConfiguration c,String id,String type,int fallback){return type.equals("tornado")?(c==null?6:Math.clamp(c.getInt(key(id,"effectHeight"),6),1,32)):fallback;}
    static Object defaultValue(YamlConfiguration c,String id,String type,String field){
        if(field.equals("height"))return heightDefault(c,id,type,5);
        for(var f:FIELDS)if(f.key().equals(field))return type.equals("melee")&&(field.equals("damage")||field.equals("windup"))?0:f.def();
        for(var f:VisualSkills.OPTIONS)if(f.key().equals(field))return visualDefault(c,id,type,f);
        if(VisualSkills.FLAGS.contains(field))return VisualSkills.flagDefault(type,field);
        if(field.equals("assetScale"))return 100;
        if(field.equals("animation")||field.equals("sound"))return "";
        return VisualSkills.textDefault(type,field);
    }
}
