package dev.bilolib.bobmob;

import org.bukkit.util.Transformation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

// Sampled every two server ticks. Only the bundled rigid crab rig uses this path.
final class CrabMotion {
    float yaw, phase;
    boolean walking, running;
    private double travel;
    final Transformation[] previous;
    final boolean[] legs;
    CrabMotion(Model model,float yaw){
        this.yaw=yaw;
        previous=new Transformation[model.parts.size()];
        legs=new boolean[previous.length];
        var walk=model.clips.get("walk");
        var idle=model.clips.get("idle");
        for(int i=0;i<legs.length;i++){
            String root=model.parts.get(i).chain().getFirst().id();
            legs[i]=walk!=null&&walk.tracks.containsKey(root+"rotation")
                &&(idle==null||idle.tracks.keySet().stream().noneMatch(k->k.startsWith(root)));
        }
    }
    static float delta(float degrees){
        return degrees-360f*(float)Math.floor((degrees+180f)/360f);
    }
    void move(double dx,double dz,boolean grounded,float scale){
        travel=Math.hypot(dx,dz);
        boolean active=grounded&&travel>(walking?.017:.048)&&travel<4;
        walking=active;
        running=active&&travel>(running?.31:.40);
        if(!active)return;
        float target=(float)Math.toDegrees(Math.atan2(-dx,dz));
        float turn=delta(target-yaw);
        if(Math.abs(turn)>1.25f)yaw+=Math.clamp(turn*.62f,-42f,42f);
        // A shared distance-based clock keeps the same feet planted when speed changes.
        phase=(float)((phase+Math.min(.24,travel/Math.max(.55,1.45*scale)))%1);
    }
    Transformation pose(int index,Model.Part part,Model.Clip clip,float t,float scale){
        Matrix4f matrix=Model.pose(part,clip,t,yaw,scale);
        // ItemDisplayRenderer applies a local half-turn AFTER the display transform.
        // Undo that rotation in place, leaving origins and the walking direction intact.
        Quaternionf rotation=matrix.getUnnormalizedRotation(new Quaternionf()).normalize().rotateY((float)Math.PI);
        var prior=previous[index];
        if(prior!=null&&rotation.dot(prior.getLeftRotation())<0)rotation.mul(-1);
        return new Transformation(matrix.getTranslation(new Vector3f()),rotation,
            new Vector3f(scale*part.size()),new Quaternionf());
    }
}
