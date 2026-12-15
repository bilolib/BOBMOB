package dev.bilolib.bobmob;

import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
import org.joml.Vector3f;
import org.joml.Matrix4f;

class Model {
    record Bone(String id, Vector3f pivot, Vector3f rotation) {}
    record Part(String key, List<Bone> chain, Vector3f center, float size) {}
    record Key(float time,Vector3f value,boolean step) {}
    static class Clip {
        float length;
        // Each clip belongs to one model. Matrices are read only after creation on the tick thread.
        final Set<Part> animated=Collections.newSetFromMap(new IdentityHashMap<>());
        final Map<Part,Matrix4f> local=new IdentityHashMap<>();
        float lastTime=Float.NaN;
        void index(List<Part> parts){
            for(Part part:parts)for(Bone b:part.chain){
                if(tracks.containsKey(b.id+"rotation")||tracks.containsKey(b.id+"position")||tracks.containsKey(b.id+"scale")){
                    animated.add(part);break;
                }
            }
        }
        Matrix4f matrix(Part part,float time){
            if(time!=lastTime){local.clear();lastTime=time;}
            var cached=local.get(part);
            if(cached==null){cached=localPose(part,this,time);local.put(part,cached);}
            return cached;
        }
        Map<String,List<Key>> tracks=new HashMap<>();
        Vector3f sample(String track,float time,float initial) {
            var keys=tracks.get(track);
            if(keys==null)return new Vector3f(initial);
            if(time<=keys.getFirst().time)return keys.getFirst().value;
            if(time>=keys.getLast().time)return keys.getLast().value;
            int lo=0,hi=keys.size()-1;
            while(hi-lo>1){
                int mid=(lo+hi)>>>1;
                if(keys.get(mid).time<=time)lo=mid;else hi=mid;
            }
            Key prev=keys.get(lo),next=keys.get(hi);
            return prev.step?prev.value:new Vector3f(prev.value).lerp(next.value,(time-prev.time)/(next.time-prev.time));
        }
    }
    final String id,digest;
    final List<org.bukkit.inventory.ItemStack> items=new ArrayList<>();
    final boolean crabRig, compensateItemTurn;
    final List<Part> parts=new ArrayList<>();
    final Map<String,Clip> clips=new TreeMap<>();
    final Map<String,byte[]> assets=new TreeMap<>();
    private final Map<String,JsonObject> cubes=new LinkedHashMap<>(),groups=new HashMap<>();
    private final List<float[]> uvSizes=new ArrayList<>();
    static JsonArray array(JsonObject o,String key){return o.has(key)?o.getAsJsonArray(key):new JsonArray();}
    static String str(JsonObject o,String key,String fallback){return o.has(key)&&!o.get(key).isJsonNull()?o.get(key).getAsString():fallback;}
    static float number(JsonObject o,String key,float fallback){
        String s=str(o,key,"").trim();
        float f=s.isEmpty()?fallback:Float.parseFloat(s);
        if(!Float.isFinite(f)||Math.abs(f)>100000)throw new IllegalArgumentException(key);
        return f;
    }
    static float coordinate(JsonArray a,int index){
        float value=a.get(index).getAsFloat();
        if(!Float.isFinite(value)||Math.abs(value)>100000)throw new IllegalArgumentException("Invalid model coordinate");
        return value;
    }
    static void checkTexture(byte[] image)throws java.io.IOException{
        if(image.length<33||java.nio.ByteBuffer.wrap(image).getLong()!=0x89504e470d0a1a0aL)
            throw new java.io.IOException("Invalid PNG");
        try(var input=new javax.imageio.stream.MemoryCacheImageInputStream(new java.io.ByteArrayInputStream(image))){
            var reader=javax.imageio.ImageIO.getImageReadersByFormatName("png").next();
            try{
                reader.setInput(input,true,true);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if(w<1||h<1||w>8192||h>8192||(long)w*h>16777216)throw new java.io.IOException("Invalid texture size");
                reader.read(0).flush();
            }finally{reader.dispose();}
        }
    }
    static Vector3f vec(JsonObject o,String key){
        var a=array(o,key);
        return a.isEmpty()?new Vector3f():new Vector3f(coordinate(a,0),coordinate(a,1),coordinate(a,2));
    }
    static String idFor(Path path){return path.getFileName().toString().toLowerCase(Locale.ROOT).replaceFirst("[.]bbmodel$","").replaceAll("[^a-z0-9_-]","_");
    }
    Model(Path path) throws Exception {this(path,idFor(path));}
    Model(Path path,String modelId) throws Exception {
        id=modelId;
        if(id.isEmpty()||Files.size(path)>16777216)throw new IllegalArgumentException("Dosya adı veya boyutu (16 MB)");
        byte[] raw=Files.readAllBytes(path);
        digest=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(raw));
        var root=JsonParser.parseString(new String(raw,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        // The 1.5.2 sample predates the explicit export flag. Preserve existing installations.
        compensateItemTurn=digest.equals("cd1376f21b1f133bc24951286f77e1b42fbbfb07a1deba4779e53db207f0c21c")
            ||root.has("meta")&&"true".equals(str(root.getAsJsonObject("meta"),"bobmob_item_half_turn",""));
        crabRig=id.equals("crab")&&root.has("meta")&&number(root.getAsJsonObject("meta"),"bobmob_crab",0)==2;
        var res=root.has("resolution")?root.getAsJsonObject("resolution"):new JsonObject();
        for(var item:array(root,"textures")){
            var t=item.getAsJsonObject();
            String src=str(t,"source","");
            if(!src.startsWith("data:image/png;base64,"))throw new IllegalArgumentException("PNG dokusunu modele gömün");
            byte[] image=Base64.getDecoder().decode(src.substring(src.indexOf(',')+1));
            checkTexture(image);
            assets.put("textures/item/"+id+"/t"+uvSizes.size()+".png",image);
            uvSizes.add(new float[]{Math.max(1,number(t,"uv_width",number(res,"width",16))),Math.max(1,number(t,"uv_height",number(res,"height",16)))});
        }
        for(var e:array(root,"elements")){
            var o=e.getAsJsonObject();
            String type=str(o,"type","cube");
            if(type.equals("mesh"))throw new IllegalArgumentException("Mesh desteklenmiyor");
            if(type.equals("cube")&&!str(o,"export","true").equals("false"))cubes.put(o.get("uuid").getAsString(),o);
        }
        for(var e:array(root,"groups"))groups.put(e.getAsJsonObject().get("uuid").getAsString(),e.getAsJsonObject());
        walk(array(root,"outliner"),List.of());
        for(var cube:cubes.values())part(cube,List.of());
        if(parts.isEmpty()||parts.size()>256)throw new IllegalArgumentException("1–256 dokulu küp gerekli");
        groups.clear();cubes.clear();
        for(var e:array(root,"animations")){
            var a=e.getAsJsonObject();
            var clip=new Clip();
            clip.length=Math.max(.05f,number(a,"length",0));
            if(!a.has("animators"))continue;
            for(var entry:a.getAsJsonObject("animators").entrySet()){
                for(var frame:array(entry.getValue().getAsJsonObject(),"keyframes")){
                    var k=frame.getAsJsonObject();
                    String channel=str(k,"channel","");
                    if(!Set.of("rotation","position","scale").contains(channel))continue;
                    var p=array(k,"data_points").get(0).getAsJsonObject();
                    float d=channel.equals("scale")?1:0;
                    float x=number(p,"x",d),y=number(p,"y",d),z=number(p,"z",d);
                    if(channel.equals("rotation")){x=-x;y=-y;}
                    if(channel.equals("position"))x=-x;
                    float time=number(k,"time",0);
                    clip.length=Math.max(clip.length,time);
                    clip.tracks.computeIfAbsent(entry.getKey()+channel,v->new ArrayList<>()).add(new Key(time,new Vector3f(x,y,z),"step".equals(str(k,"interpolation",""))));
                }
            }
            clip.tracks.values().forEach(list->list.sort(Comparator.comparingDouble(Key::time)));
            clip.index(parts);
            clips.put(str(a,"name","").toLowerCase(Locale.ROOT).replaceFirst("^.*[.]",""),clip);
        }
        if(crabRig&&parts.stream().allMatch(p->p.chain.size()>1&&p.chain.getLast().rotation.lengthSquared()==0))
            simplified=new Model(this);
    }
    Model simplified;
    // Merge rigid siblings of the supplied crab. Each moving joint keeps its own transform.
    private Model(Model source){
        id=source.id;digest=source.digest;crabRig=true;compensateItemTurn=false;
        Map<List<Bone>,List<Part>> sets=new LinkedHashMap<>();
        for(var p:source.parts){
            var key=p.chain.subList(0,p.chain.size()-1);
            sets.computeIfAbsent(key,k->new ArrayList<>()).add(p);
        }
        for(var group:sets.entrySet()){
            var cluster=group.getValue();
            if(cluster.size()==1){parts.add(cluster.getFirst());continue;}
            Vector3f center=new Vector3f();
            for(var p:cluster)center.add(p.center);
            center.div(cluster.size());
            float scale=1;
            for(var p:cluster){
                var offset=new Vector3f(p.center).sub(center).absolute();
                scale=Math.max(scale,p.size+offset.get(offset.maxComponent())/7.9f);
            }
            var elements=new JsonArray();var textures=new JsonObject();
            for(var p:cluster){
                var json=JsonParser.parseString(new String(source.assets.get("models/item/"+p.key+".json"),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                json.getAsJsonObject("textures").entrySet().forEach(e->textures.add(e.getKey(),e.getValue()));
                var shape=json.getAsJsonArray("elements").get(0).getAsJsonObject();
                for(String key:List.of("from","to")){
                    var xyz=shape.getAsJsonArray(key);
                    for(int i=0;i<3;i++)xyz.set(i,new JsonPrimitive(8+(p.center.get(i)-center.get(i)+(xyz.get(i).getAsFloat()-8)*p.size)/scale));
                }
                elements.add(shape);
            }
            String name=id+"/distant"+parts.size();
            source.json("models/item/"+name+".json",Map.of("textures",textures,"elements",elements));
            source.json("items/"+name+".json",Map.of("model",Map.of("type","minecraft:model","model","bobmob:item/"+name)));
            parts.add(new Part(name,group.getKey(),center,scale));
        }
        source.clips.forEach((key,orig)->{
            var clip=new Clip();clip.tracks=orig.tracks;clip.length=orig.length;clip.index(parts);clips.put(key,clip);
        });
    }
    void walk(JsonArray nodes,List<Bone> chain){
        if(chain.size()>64)throw new IllegalArgumentException("Grup derinliği");
        for(var n:nodes){
            if(n.isJsonPrimitive()){
                var cube=cubes.remove(n.getAsString());
                if(cube!=null)part(cube,chain);
            }else{
                var o=n.getAsJsonObject();
                String uuid=str(o,"uuid","");
                walk(array(o,"children"),append(chain,groups.getOrDefault(uuid,o)));
            }
        }
    }
    List<Bone> append(List<Bone> chain,JsonObject node){
        var copy=new ArrayList<>(chain);
        copy.add(new Bone(str(node,"uuid",""),vec(node,"origin"),vec(node,"rotation")));
        return copy;
    }
    void part(JsonObject o,List<Bone> chain){
        var lo=vec(o,"from");var hi=vec(o,"to");
        var center=new Vector3f(lo).add(hi).mul(.5f);
        var half=hi.sub(lo).mul(.5f).add(new Vector3f(number(o,"inflate",0)));
        float size=Math.max(1,half.get(half.maxComponent())/7.9f);
        half.div(size);
        var faces=new JsonObject();
        Map<String,String> textures=new TreeMap<>();
        for(var entry:o.getAsJsonObject("faces").entrySet()){
            var f=entry.getValue().getAsJsonObject();
            String tex=str(f,"texture","");
            if(tex.isEmpty()||tex.equals("false"))continue;
            int i=Integer.parseInt(tex.replace("#",""));
            var dims=uvSizes.get(i);
            textures.put("t"+i,"bobmob:item/"+id+"/t"+i);
            var uv=array(f,"uv");
            for(int j=0;j<4;j++)uv.set(j,new JsonPrimitive(coordinate(uv,j)*16/dims[j%2]));
            var face=new JsonObject();
            face.add("uv",uv);face.addProperty("texture","#t"+i);
            String side=entry.getKey();
            int rotation=(int)number(f,"rotation",0);
            // ItemDisplayRenderer rotates the item locally by PI after the bone transform.
            // Remap faces in the pack so joint pivots, motion and world yaw stay unchanged.
            if(compensateItemTurn){
                if(side.equals("up")||side.equals("down"))rotation=(rotation+180)%360;
                side=switch(side){
                    case "north"->"south";case "south"->"north";
                    case "east"->"west";case "west"->"east";default->side;
                };
            }
            face.addProperty("rotation",rotation);
            faces.add(side,face);
        }
        if(faces.size()==0)return;
        if(parts.size()>=256)throw new IllegalArgumentException("256 cube limit");
        String name=id+"/p"+parts.size();
        var element=Map.of("from",List.of(8-half.x,8-half.y,8-half.z),"to",List.of(8+half.x,8+half.y,8+half.z),"faces",faces);
        json("models/item/"+name+".json",Map.of("textures",textures,"elements",List.of(element)));
        json("items/"+name+".json",Map.of("model",Map.of("type","minecraft:model","model","bobmob:item/"+name)));
        parts.add(new Part(name,append(chain,o),center,size));
    }
    void json(String path,Object data){assets.put(path,new Gson().toJson(data).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    static Matrix4f pose(Part part,Clip clip,float t,float yaw,float scale){
        Matrix4f local=clip!=null&&clip.animated.contains(part)?clip.matrix(part,t):localPose(part,null,0);
        return new Matrix4f().rotateY((float)Math.toRadians(180-yaw)).scale(scale/16).mul(local);
    }
    private static Matrix4f localPose(Part part,Clip clip,float t){
        Matrix4f m=new Matrix4f();
        for(var bone:part.chain){
            var p=bone.pivot;
            var r=new Vector3f(bone.rotation);
            m.translate(p);
            if(clip!=null){
                m.translate(clip.sample(bone.id+"position",t,0));
                r.add(clip.sample(bone.id+"rotation",t,0));
            }
            r.mul((float)Math.PI/180);
            m.rotateZYX(r.z,r.y,r.x);
            if(clip!=null)m.scale(clip.sample(bone.id+"scale",t,1));
            m.translate(-p.x,-p.y,-p.z);
        }
        return m.translate(part.center).scale(16*part.size);
    }
}
