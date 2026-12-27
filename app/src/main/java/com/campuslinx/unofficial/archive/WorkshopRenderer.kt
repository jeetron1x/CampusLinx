package com.campuslinx.unofficial.archive

import android.opengl.GLES20.*
import android.opengl.Matrix
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

// After Hours gets its own shader paths: "mode" 1 = the retired procedural street circuit, 2 = the
// night-time Expressway, 3 = the Shanghai International Circuit in daylight (face normals from screen
// derivatives, sun and sky ambient, dry tarmac, kerbs, back-lit foliage, horizon haze and a procedural
// day sky dome). Every other mode keeps the original path.
// Material ids arrive in "glow" as glow + 10*mat (see DistrictArt.rbox); mat = floor(extra.y/10 + .5).
// Clip each shaft to the visible eye-to-surface segment, including when a set piece blocks it.
private const val STAGE_SHAFT="""
float shaft(vec3 ray,vec2 lamp) {
    float u=dot(lamp-eye.xz,ray.xz)/max(.001,dot(ray.xz,ray.xz));
    vec3 at=eye+ray*clamp(u,0.,1.);
    float width=max(.14,1.28-.268*at.y);
    float offset=length(at.xz-lamp)/width;
    return (1.-smoothstep(.35,1.,offset))*smoothstep(0.,.12,u)
        *(1.-smoothstep(.95,1.08,u))*(1.-smoothstep(3.85,4.,at.y));
}
vec3 haze(vec3 ray) {
    float fog=shaft(ray,vec2(spots.x,5.5))+shaft(ray,vec2(spots.y,10.1))+shaft(ray,vec2(spots.z,14.7));
    return vec3(.154,.124,.082)*min(1.5,fog);
}
"""
private const val ROOM_RACE="""#extension GL_OES_standard_derivatives : enable
precision highp float;
varying vec3 vP,albedo;
varying vec4 extra;
uniform vec3 eye,look;
uniform vec4 power;
uniform vec3 spots;
$STAGE_SHAFT
uniform float mode;
// Circuit floodlights: the eight masts nearest the player car, (x, y, z, radius) each. Separate
// uniforms because GLSL ES 1.00 cannot index a uniform array with a non-constant expression.
uniform vec4 lamp0;
uniform vec4 lamp1;
uniform vec4 lamp2;
uniform vec4 lamp3;
uniform vec4 lamp4;
uniform vec4 lamp5;
uniform vec4 lamp6;
uniform vec4 lamp7;
uniform vec4 vehiclePose;
uniform vec2 carLights;
// Transform into car space so the beams continue along the road during an orbit.
vec2 lensPosition(vec3 p){
    vec2 q=p.xz-vehiclePose.xy;
    return vec2(abs(dot(q,vec2(vehiclePose.w,-vehiclePose.z))),dot(q,vehiclePose.zw));
}
float headlights(vec3 p){
    vec2 q=lensPosition(p);
    float z=q.y-1.92;
    float spread=.48+.19*z;
    float l=abs(q.x-.68);
    float field=1.-smoothstep(.21,max(.28,spread),l);
    return carLights.x*field*smoothstep(0.,2.8,z)*(1.-smoothstep(.6,1.7,p.y))/(1.+.0023*z*z);
}
vec3 rearGlow(vec3 p){
    vec2 q=lensPosition(p);
    float z=-q.y-2.;
    float x=q.x-.62;
    return vec3(.81,.038,.012)*(.22*carLights.x+.8*carLights.y)*smoothstep(-.18,.4,z)/(1.+z*z*.73+x*x*8.);
}

float hash21(vec2 p) {
    return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453);
}
// Clear daytime sky seen along direction d: blue zenith, pale horizon haze and a high sun. Also used for reflections.
vec3 daySky(vec3 d) {
    float h=d.y;
    vec3 c=mix(vec3(.66,.80,.92),vec3(.16,.38,.76),pow(clamp(h,0.,1.),.55));
    vec3 sn=normalize(vec3(-.35,.78,.52));
    float sd=max(dot(d,sn),0.);
    c+=vec3(1.,.95,.8)*pow(sd,220.)*1.8;
    c+=vec3(1.,.92,.72)*pow(sd,14.)*.2;
    if(h<0.) c=mix(c,vec3(.58,.64,.68),smoothstep(0.,-.2,h));
    return c;
}
// Night sky seen along direction d: horizon city glow, stars and a moon. Also used for reflections.
vec3 sky(vec3 d) {
    if(mode>2.5) return daySky(d);
    float h=d.y;
    vec3 c=mix(vec3(.17,.115,.125),vec3(.012,.018,.048),sqrt(clamp(h,0.,1.)));
    float k=1.-clamp(abs(h),0.,1.);
    float k2=k*k;float k4=k2*k2;float k8=k4*k4;
    c+=vec3(.46,.21,.09)*(k8*k2);
    vec3 m=normalize(vec3(-.34,.33,.88));
    float md=max(dot(d,m),0.);
    float m2=md*md;float m4=m2*m2;float m8=m4*m4;float m16=m8*m8;float m32=m16*m16;float m64=m32*m32;
    c+=vec3(.95,.9,.8)*smoothstep(.9991,.99955,md)*2.1;
    c+=vec3(.2,.22,.28)*(m64*m16)*.8;
    vec2 sp=d.xz/(abs(h)+.42)*44.;
    vec2 cell=floor(sp);
    float r=hash21(cell);
    float star=step(.972,r)*(1.-smoothstep(.04,.46,length(fract(sp)-.5)));
    c+=vec3(.85,.9,1.)*star*smoothstep(.03,.32,h)*(.35+.65*hash21(cell+7.3));
    if(h<0.) c=mix(vec3(.055,.045,.05),vec3(.014,.016,.024),clamp(-h*2.5,0.,1.));
    return c;
}
// One point light: diffuse, a mid gloss lobe and a tight clearcoat/flake lobe.
void lamp(vec3 P,vec3 N,vec3 V,vec3 lp,vec3 lc,float rad,inout vec3 dif,inout vec3 spc,inout vec3 sharp) {
    vec3 L=lp-P;
    float d2=dot(L,L);
    if(d2>rad*rad) return;
    float att=(1.4/(1.+d2*.0032))*(1.-smoothstep(rad*rad*.3,rad*rad,d2));
    vec3 l=L*inversesqrt(max(d2,.001));
    vec3 h=normalize(l+V);
    float nh=max(dot(N,h),0.);
    float n2=nh*nh;float n4=n2*n2;float n8=n4*n4;float n16=n8*n8;float n32=n16*n16;float n64=n32*n32;
    float n128=n64*n64;
    dif+=lc*att*max(dot(N,l),0.);
    spc+=lc*att*(n16*n8);            // nh^24 gloss lobe
    sharp+=lc*att*(n128*n32);        // nh^160 clearcoat / wet highlight
}
void main() {
    if(mode<.5) {
        vec3 ray=vP-eye;
        float d=length(ray);
        float cone=smoothstep(.79,.967,dot(ray/max(.01,d),look))*power.z;
        vec2 grid=vec2(abs(vP.x)-3.,mod(vP.z,4.)-2.);
        float pool=4./(4.+dot(grid,grid)+pow(abs(vP.y-2.)*.6,2.));
        float grain=fract(sin(dot(floor(extra.zw*70.),vec2(34.7,81.5)))*4867.23);
        vec3 night=vec3(.19,.20,.21)+vec3(.84,.29,.09)*pool*(.53+.09*sin(power.x*3.));
        vec3 light=mix(night,vec3(.51,.49,.47)+vec3(.83,.78,.65)*pool,power.y);
        light+=cone*vec3(.85,.82,.71)/(1.+.026*d*d);
        if(power.w>0.) {
            float rad=1.28*clamp(1.-vP.y/4.6,.13,1.);
            float sd=min(length(vP.xz-vec2(spots.x,5.5)),min(length(vP.xz-vec2(spots.y,10.1)),length(vP.xz-vec2(spots.z,14.7))));
            light+=vec3(1.9,1.8,1.44)*(1.-smoothstep(.6*rad,rad,sd));
        }
        vec3 col=albedo*(extra.x*light+extra.y)*(.97+.055*grain);
        if(vP.y<.04) {
            col+=vec3(.095,.08,.06)*pow(pool,3.)*(power.y+.35);
            col*=.71+.29*smoothstep(.0,.5,abs(grid.x));
        }
        vec3 normal=normalize(cross(dFdx(vP),dFdy(vP)));
        float rim=pow(1.-clamp(abs(dot(normal,ray/max(d,.01))),0.,1.),3.);
        col+=vec3(.19,.16,.13)*pool*rim;
        col*=.78+.22*clamp(vP.y*2.,0.,1.);
        col=mix(col,vec3(.039,.039,.044),smoothstep(5.,24.,d)*.64);
    if(power.w>0.) col+=haze(ray);
        gl_FragColor=vec4(col,1.);
        return;
    }
    // ---- After Hours night circuit ----
    float t=power.x;
    float mat=floor(extra.y/10.+.5);
    float glow=extra.y-mat*10.;
    if(mat>8.5) {
        // Sky dome: painted purely by view direction, never fogged.
        gl_FragColor=vec4(sky(normalize(vP-eye)),1.);
        return;
    }
    if(mode>2.5) {
        // ---- Shanghai International Circuit in daylight: high sun, dry tarmac, kerbs, walls and green infield ----
        vec3 P=vP;
        vec3 cr=cross(dFdx(P),dFdy(P));
        vec3 N=cr*inversesqrt(max(dot(cr,cr),1e-12));
        vec3 V=eye-P;
        float dist=length(V);
        V/=max(dist,.0001);
        if(dot(N,V)<0.) N=-N;
        vec3 sun=normalize(vec3(-.35,.78,.52));
        vec3 dif=vec3(1.,.96,.87)*max(dot(N,sun),0.)*1.05;
        float cone=headlights(P);
        dif+=vec3(.9,.9,.86)*cone*.2;
        vec3 amb=mix(vec3(.33,.35,.38),vec3(.44,.5,.58),clamp(N.y*.5+.5,0.,1.));
        float ndv=clamp(dot(N,V),0.,1.);
        float fres=pow(1.-ndv,4.);
        vec3 R=reflect(-V,N);
        vec3 alb=albedo;
        vec3 col;
        if(mat>4.5 && mat<5.5) {
            // Dry asphalt: aggregate grain, a faint grazing sheen and lane rubber.
            float gr=hash21(floor(P.xz*26.));
            col=alb*(dif+amb)*(.82+.34*gr)+sky(R)*fres*.08+rearGlow(P)+vec3(.12)*cone;
        } else if(mat>.5 && mat<4.5) {
            // Cockpit and fallback karts from DistrictArt, drawn only when the imported car models failed to load.
            if(mat<1.5) col=alb*(dif+amb*1.1);
            else if(mat<2.5) col=alb*(dif*.4+amb)+sky(R)*(.14+.66*fres);
            else if(mat<3.5) col=alb*(dif*.55+amb*.8)+sky(R)*(.4+.4*fres);
            else col=alb*(dif*.72+amb)+alb*glow*(1.+.14*glow);
        } else if(mat>5.5 && mat<6.5) {
            // Kerbs, painted lines, barrier panels, lamp faces and the start gantry.
            col=alb*(dif*.9+amb*1.05)+sky(R)*(.04+.3*fres)+alb*glow+alb*glow*glow*.25;
        } else if(mat>6.5 && mat<7.5) {
            // Infield grass and outfield ground.
            float gr=hash21(floor(P.xz*7.));
            col=alb*(dif*.85+amb)*(.78+.32*gr);
        } else if(mat>7.5 && mat<8.5) {
            // Foliage: leaf hash, wrap diffuse and back-lit translucency from the sun.
            float lf=hash21(floor(P.xz*9.+P.y*5.));
            float back=max(dot(-N,V),0.);
            vec3 tr=vec3(.62,1.,.32);
            col=alb*(dif*.6+amb*1.35*(.65+.6*lf))*(.72+.56*lf);
            col+=alb*tr*dif*(.25+.5*back)+alb*tr*glow*.2;
        } else {
            // Grandstands, masts, towers and the city backdrop.
            col=alb*(dif*.95+amb*1.05)*(.85+.15*extra.x)+alb*glow*(1.+.12*glow)+alb*glow*glow*.25;
        }
        // Distance haze into the pale horizon; far towers fade back into the sky colour.
        col=mix(col,mix(vec3(.66,.76,.86),vec3(.58,.68,.8),clamp(R.y*.5+.5,0.,1.)),smoothstep(90.,420.,dist)*.88);
        // Gentle shoulder tone map so bright paint and sunlit kerbs do not clip hard.
        col=col/(1.+max(vec3(0.),col-.85)*.6);
        gl_FragColor=vec4(col,1.);
        return;
    }
    if(mode>1.5) {
        vec3 ray=vP-eye;
        float d=length(ray);
        float z=vP.z+power.y;
        float pool=abs(mod(z+12.,24.)-12.);
        float warm=1./(1.+.035*pool*pool);
        float beam=headlights(vP);
        vec3 light=vec3(.46,.49,.58)+vec3(.84,.58,.33)*warm+vec3(.71,.7,.62)*beam;
        vec3 c=albedo*(light*extra.x+glow);
        if(mat>6.5 && mat<7.5) {
            vec2 wall=vec2(vP.x+z,vP.y)*vec2(.7,.59);
            vec2 uv=abs(fract(wall)-.5);
            float lit=hash21(floor(wall));
            if(uv.x<.28 && uv.y<.19 && lit>.70)
                c+=mix(vec3(.9,.53,.22),vec3(.92,.91,.8),lit*.72)*lit;
        } else if(abs(mat-5.)<.5) {
            float grain=hash21(floor(vec2(vP.x*44.,z*7.)));
            float stripe=abs(abs(vP.x)-5.82);
            c*=.62+grain*.24;
            c+=vec3(.73,.43,.17)*warm*(.32+grain*.48)/(1.+stripe*stripe*3.);
            c+=vec3(.25,.255,.25)*beam+rearGlow(vP);
            c*=.44+.56*smoothstep(.8,2.75,length(vec2(vP.x-power.w,vP.z*.61)));
        } else if(mat>.5 && mat<3.5) {
            vec3 normal=normalize(cross(dFdx(vP),dFdy(vP)));
            vec3 r=reflect(normalize(ray),normal);
            float k=1.-abs(dot(normal,normalize(ray)));
            c+=sky(r)*(.1+.57*k*k)+vec3(1.,.75,.48)*warm*pow(max(0.,r.y),14.)*.48;
        }
        gl_FragColor=vec4(mix(c,vec3(.45,.24,.16),smoothstep(28.,109.,d)*.88),1.);
        return;
    }
    vec3 P=vP;
    vec3 cr=cross(dFdx(P),dFdy(P));
    vec3 N=cr*inversesqrt(max(dot(cr,cr),1e-12));
    vec3 V=eye-P;
    float dist=length(V);
    V/=max(dist,.0001);
    if(dot(N,V)<0.) N=-N;
    // Five lamps: four infield light masts and the start/finish gantry.
    vec3 dif=vec3(0.),spc=vec3(0.),sharp=vec3(0.);
    vec3 warm=vec3(1.,.8,.58)*5.6;
    vec3 cool=vec3(.9,.93,1.)*7.;
    lamp(P,N,V,vec3(4.,8.8,-2.),warm,46.,dif,spc,sharp);
    lamp(P,N,V,vec3(-12.,8.8,-6.),warm,46.,dif,spc,sharp);
    lamp(P,N,V,vec3(24.,8.8,-2.),warm,46.,dif,spc,sharp);
    lamp(P,N,V,vec3(0.,8.8,10.),warm,46.,dif,spc,sharp);
    lamp(P,N,V,vec3(-9.,5.2,-29.),cool,24.,dif,spc,sharp);
    float cone=headlights(P);
    dif+=vec3(.95,.95,.91)*cone*1.25;
    vec3 amb=vec3(.075,.085,.115)+vec3(.05,.04,.032)*max(-N.y,0.)+vec3(.03,.028,.026)*max(N.y,0.);
    float ndv=clamp(dot(N,V),0.,1.);
    float fres=pow(1.-ndv,4.);
    vec3 R=reflect(-V,N);
    vec3 alb=albedo;
    vec3 col;
    if(mat>4.5 && mat<5.5) {
        // Wet asphalt: dark aggregate, smooth puddle patches that mirror the sky and lamps, rain ripples.
        float gr=hash21(floor(P.xz*26.));
        float pn=sin(P.x*.51+sin(P.z*.43)*1.6)*sin(P.z*.47+sin(P.x*.37)*1.4);
        float pud=smoothstep(.2,.62,pn);
        vec3 rp=vec3(sin(P.x*9.+P.z*4.+t*3.1)+sin(P.z*13.-P.x*5.-t*2.3),
                      sin(P.z*8.-P.x*6.+t*2.7),
                      cos(P.x*11.+P.z*7.-t*3.6))*pud;
        vec3 Nr=normalize(N+vec3(rp.x,0.,rp.z)*.055);
        float fw=pow(1.-clamp(dot(Nr,V),0.,1.),3.);
        vec3 envW=sky(reflect(-V,Nr));
        float wet=.45+.55*pud;
        col=alb*(dif+amb)*(.8+.4*gr);
        col=mix(col,envW*(.16+.72*fw)+envW*.08,wet*.72);
        col+=spc*pud*vec3(1.,.86,.7)*.55+sharp*pud*1.6;
        col+=rp.x*.015*vec3(.5,.6,.8)+rearGlow(P)+vec3(.21)*cone;
    } else if(mat>.5 && mat<1.5) {
        // Metallic clearcoat paint with flake sparkle under the lamps.
        vec3 fl=floor(P*70.);
        float flake=hash21(fl.xz+fl.y*17.3);
        vec3 body=alb*(dif+amb*1.15);
        body+=alb*(spc*1.1+sharp*(.6+1.5*flake));
        float coat=.05+.82*fres;
        col=body*(1.-.42*fres)+sky(R)*coat+sharp*.55;
    } else if(mat>1.5 && mat<2.5) {
        // Dark tinted glass: mostly reflection at grazing angles.
        col=alb*(dif*.4+amb)+sky(R)*(.16+.72*fres)+sharp*.9;
    } else if(mat>2.5 && mat<3.5) {
        // Polished chrome / alloy.
        col=alb*(dif*.5+amb*.7)+sky(R)*mix(vec3(1.),alb*1.8+.25,.55)*(.5+.42*fres)+sharp*1.15;
    } else if(mat>3.5 && mat<4.5) {
        // Rubber, plastic trim and the lamp housings (emissive when glow is set).
        col=alb*(dif*.72+amb)+spc*.14+alb*glow*(1.+.14*glow);
    } else if(mat>5.5 && mat<6.5) {
        // Glossy paintwork, kerbs, barriers and lit trims.
        col=alb*(dif*.85+amb)+sky(R)*(.05+.4*fres)+spc*.35+sharp*.5+alb*glow;
        col+=alb*glow*glow*.25;
    } else if(mat>7.5 && mat<8.5) {
        // Foliage: leaf hash, wrap diffuse and back-lit translucency from the lamps in front of it.
        float lf=hash21(floor(P.xz*9.+P.y*5.));
        float back=max(dot(-N,V),0.);
        vec3 tr=vec3(.6,1.,.32);
        col=alb*(dif*.55+amb*1.6*(.65+.6*lf))*(.72+.56*lf);
        col+=alb*tr*(dif*.55+amb*.8)*(.35+.65*back)+alb*tr*glow*.2;
    } else {
        // Untyped architecture: plain diffuse with the lamp highlights and emissive strips.
        col=alb*(dif+amb)*(.85+.15*extra.x)+spc*.22+sharp*.3+alb*glow*(1.+.12*glow);
    }
    // Distance fog into the warm city haze; far towers fade back and pick up the sky glow.
    float fg=smoothstep(22.,105.,dist);
    col=mix(col,vec3(.085,.062,.07)+vec3(.1,.06,.035)*clamp(R.y*.5+.5,0.,1.),fg*.88);
    // Soft shoulder tone map so lamp pools and lamps bloom without clipping hard.
    col=col/(1.+max(vec3(0.),col-.68)*.85);
    gl_FragColor=vec4(col,1.);
}"""

// Pre-2.20 room shader, kept as an automatic fallback: if ROOM_RACE does not compile on a device GPU
// (or on the test program that feeds it "mode" as an unknown uniform = -1) the old look is used instead.
private const val ROOM_OLD="""precision highp float;
varying vec3 vP,albedo;
varying vec4 extra;
uniform vec3 eye,look;
uniform vec4 power;
uniform vec3 spots;
$STAGE_SHAFT
void main() {
    vec3 ray=vP-eye;
    float d=length(ray);
    float cone=smoothstep(.79,.967,dot(ray/max(.01,d),look))*power.z;
    vec2 grid=vec2(abs(vP.x)-3.,mod(vP.z,4.)-2.);
    float pool=4./(4.+dot(grid,grid)+pow(abs(vP.y-2.)*.6,2.));
    float grain=fract(sin(dot(floor(extra.zw*70.),vec2(34.7,81.5)))*4867.23);
    vec3 night=vec3(.19,.20,.21)+vec3(.84,.29,.09)*pool*(.53+.09*sin(power.x*3.));
    vec3 light=mix(night,vec3(.51,.49,.47)+vec3(.83,.78,.65)*pool,power.y);
    light+=cone*vec3(.85,.82,.71)/(1.+.026*d*d);
    if(power.w>0.) {
        float rad=1.28*clamp(1.-vP.y/4.6,.13,1.);
        float sd=min(length(vP.xz-vec2(spots.x,5.5)),min(length(vP.xz-vec2(spots.y,10.1)),length(vP.xz-vec2(spots.z,14.7))));
        light+=vec3(1.9,1.8,1.44)*(1.-smoothstep(.6*rad,rad,sd));
    }
    vec3 col=albedo*(extra.x*light+extra.y)*(.97+.055*grain);
    if(vP.y<.04) {
        col+=vec3(.095,.08,.06)*pow(pool,3.)*(power.y+.35);
        col*=.71+.29*smoothstep(.0,.5,abs(grid.x));
    }
    col=mix(col,vec3(.046,.04,.034),smoothstep(5.,22.,d)*.73);
    if(power.w>0.) col+=haze(ray);
    gl_FragColor=vec4(col,1.);
}"""

internal class WorkshopRenderer(private val floor:Floor,private val assets:android.content.res.AssetManager?=null):MeshRenderer(ROOM_RACE) {
    private var fleet:FleetRenderer?=null
    private var flames:BoostFlames?=null
    private var circuit:CircuitScene?=null
    private val lampBuf=FloatArray(32)
    // True while the player is driving the Shanghai circuit (RACE without the Expressway street).
    private fun circuitOn()=::snap.isInitialized && !snap.lobby && floor.level==Mission.RACE && snap.scene.work?.street==null
    // The circuit needs a wider view range than the small rooms; everything else keeps the defaults.
    override fun nearPlane()=if(circuitOn()) .1f else .055f
    override fun farPlane()=if(circuitOn()) 480f else 110f
    // A narrower lens for the circuit chase views keeps the sense of speed calm; cockpit, drag-orbit
    // and rear view keep the wider 63 degree lens so there is more to see around the car.
    override fun fov()=if(circuitOn() && (snap.camera==1 || snap.camera==2) && abs(snap.orbit)<.001f) 54f else 63f
    override fun prepareModels() {
        fleet=null
        flames=null
        circuit=null
        if(floor.level!=Mission.RACE || assets==null) return
        val scene=CircuitScene()
        scene.load(assets,"circuit/circuit.bin")
        if(scene.ok) circuit=scene
        val shader=linkProgram(FLEET_VERT,FLEET_FRAG,listOf("point","normal","uv","pivot"))
        val driver=linkProgram(CAR_VERT,CAR_FRAG,listOf("point","normal","uv","tangent","uv1"))
        if(shader!=0 && driver!=0) fleet=FleetRenderer(shader,assets,PlayerCars(driver,assets))
        // Exhaust fire only makes sense on the imported cars; without them nothing is drawn.
        if(fleet!=null) {
            val fire=linkProgram(FLAME_VERT,FLAME_FRAG,listOf("radial","along"))
            if(fire!=0) flames=BoostFlames(fire)
        }
    }
    override fun drawModels() {
        if(!snap.lobby) {
            fleet?.render(snap,me,pv,view)
            flames?.draw(snap,me,pv)
            val cs=circuit
            if(cs!=null && circuitOn()) {
                useMainProgram()
                cs.nearestLamps(me.pos.x,me.pos.z,lampBuf,8)
                for(i in 0 until 8) glUniform4f(uniform("lamp$i"),lampBuf[i*4],lampBuf[i*4+1],lampBuf[i*4+2],lampBuf[i*4+3])
                cs.draw(pv)
            }
        }
    }
    override val fallbackFragment:String=ROOM_OLD
    // No full-screen post pass at all: the old speed blur and heat-haze wobble made the circuit
    // uncomfortable to drive, and skipping the off-screen pass also saves heat on the phone.
    private lateinit var snap:Shot
    // Smoothed chase camera state for the circuit: the heading eases toward the car's yaw (the eye
    // itself is always placed from the car's real position); camX/camZ only remember the last car
    // position so a respawn or reset snaps the camera straight behind instead of swinging round.
    private var camYaw=0f
    private var camX=0f
    private var camZ=0f
    private var camReady=false
    private var lastCamNs=0L
    // Most the chase view may trail the car's heading (about 17 degrees), so tight corners never leave
    // the car far off to one side of the screen.
    private val camLagLimit=.30f
    private lateinit var me:Explorer
    private var distance=0f
    private val lab=floor.lab
    private val metal=0x686967
    private val black=0x222326
    private val cream=0xeee4cf
    private val orange=0xe68021
    override fun onDrawFrame(gl:GL10?) {
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        snap=shot ?: return
        me=snap.scene.players.find { it.id==snap.me } ?: return
        renderScene()
    }
    // The packed circuit scene replaces the static street mesh for RACE; Expressway keeps its own
    // generated town and every other room keeps its static mesh.
    override fun staticVisible()=snap.lobby || floor.level!=Mission.RACE || snap.scene.work?.street!=null
    override fun Mesh.sky() {
        // After Hours sky dome: one big box around the camera car, drawn before the opaque world with
        // depth writes off so every building, tree and car stays in front of it. It wraps both the
        // Expressway street (night sky) and the Shanghai circuit (day sky, picked by the shader mode).
        if(!snap.lobby && floor.level==Mission.RACE) {
            val p=snap.scene.players.find { it.id==snap.me } ?: return
            rbox(p.pos.x,-20f,p.pos.z,104f,104f,104f,0x000000,mat=MAT_SKY)
        }
    }
    override fun camera() {
        // Only After Hours takes the new night-shader path; every other mode (and the lobby) stays on the old one.
        glUniform1f(uniform("mode"),0f)
        if(!snap.lobby && floor.level==Mission.RACE) {
            glUniform4f(uniform("vehiclePose"),me.pos.x,me.pos.z,sin(me.yaw),cos(me.yaw))
            glUniform2f(uniform("carLights"),if(snap.lamp) 1f else 0f,if(snap.braking) 1f else 0f)
            if(abs(snap.orbit)>.0009f || snap.camera==3) {
                camReady=false
                val street=snap.scene.work?.street!=null
                val angle=me.yaw+snap.orbit
                val dir=forward(angle)
                val wide=snap.camera==2
                // On the circuit the orbit ring matches the Close/Wide chase cameras so letting go of a
                // drag lands back on the chase view without a jump.
                val radius=if(wide) (if(street) 6.65f else 7.2f) else (if(street) 4.5f else 5.8f)
                val eye=me.pos-dir*radius
                // Rear-facing blend: 0 from the side, 1 at the Rear view position (orbit = PI). Near the
                // rear the camera lifts a little and looks back along the road past the car instead of
                // staring at the car's own body, so Rear view and a drag round to it actually show
                // what is behind.
                val rn=((abs(snap.orbit)-2.05f)/.70f).coerceIn(0f,1f)
                val rear=rn*rn*(3f-2f*rn)
                val base=if(wide) (if(street) 2.66f else 2.5f) else (if(street) 1.68f else 1.95f)
                val h=base+.38f*abs(sin(snap.orbit))+.55f*rear
                val look=13f*rear
                val tx=me.pos.x+dir.x*look
                val tz=me.pos.z+dir.z*look
                val ty=1.1f-.55f*rear
                val lift=if(street && abs(eye.x)>7f) 1.3f else 0f
                Matrix.setLookAtM(view,0,eye.x,h+lift,-eye.z,tx,ty,-tz,0f,1f,0f)
                val lead=radius+look
                glUniform3f(uniform("eye"),eye.x,h+lift,eye.z)
                glUniform3f(uniform("look"),dir.x,(ty-h-lift)/lead,dir.z)
                glUniform4f(uniform("power"),snap.scene.clock,if(street) me.travel else .56f,1f,me.pos.x)
                glUniform1f(uniform("mode"),if(street) 2f else 3f)
                distance=1f
                return
            }
        }
        if(!snap.lobby && snap.scene.work?.street!=null) {
            val seat=snap.camera==0
            val chase=when(snap.camera){0->-.16f;1->4.32f;else->6.65f}
            val jolt=if(snap.motion) max(0f,me.grace-.82f)*.41f*sin(88f*snap.scene.clock) else 0f
            val x=me.pos.x-(if(seat) 0f else me.lane*.074f)
            val h=(if(seat) 1.15f else if(snap.camera==1) 1.72f else 2.66f)+jolt
            val lead=if(seat) 20f else if(snap.camera==1) 3.35f else 10f
            val tx=me.pos.x+me.yaw*(if(seat) 10f else 4.5f)
            Matrix.setLookAtM(view,0,x,h,chase,tx,.82f,-lead,0f,1f,0f)
            glUniform3f(uniform("eye"),x,h,-chase)
            glUniform3f(uniform("look"),me.yaw*.4f,-.08f,1f)
            glUniform4f(uniform("power"),snap.scene.clock,me.travel,1f,me.pos.x)
            glUniform1f(uniform("mode"),2f)
            return
        }
        if(snap.lobby) {
            camReady=false
            Matrix.setLookAtM(view,0,-1.47f,1.22f,-.45f,-1.47f,1.21f,-1.45f,0f,1f,0f)
            glUniform3f(uniform("eye"),-1.47f,1.22f,.45f)
            glUniform3f(uniform("look"),0f,0f,1f)
            glUniform4f(uniform("power"),0f,.62f,0f,0f)
            return
        }
        val m=floor.level
        val f=forward(me.yaw)
        if(m==Mission.RACE) {
            // Circuit cameras. Cockpit sits at the nose; Close and Wide trail the car's own heading
            // (not the circuit) at fixed distances so slides and spins read clearly. The eye is placed
            // from the car's real position every frame, so the distance to the car never changes with
            // speed; only the chase heading eases after the car, with its trailing angle capped so the
            // view never swings far off to the side in a tight corner.
            val now=System.nanoTime()
            val dt=if(lastCamNs==0L) 0f else ((now-lastCamNs)*1e-9f).coerceIn(0f,.1f)
            lastCamNs=now
            if(snap.camera==0) {
                camReady=false
                // Seated in the procedural cockpit art (CarArt.kartInterior): 0.16 m ahead of the car
                // origin, 1.03 m above the road, looking level. That keeps the windscreen and road in
                // the upper two thirds while the dash top, lit binnacle and steering wheel sit in the
                // lower third, with the A-pillars framing the outer top corners.
                val eye=Pos(me.pos.x+f.x*.16f,me.pos.z+f.z*.16f)
                val h=1.03f;val lead=24f;val ty=.82f
                val tx=eye.x+f.x*lead;val tz=eye.z+f.z*lead
                Matrix.setLookAtM(view,0,eye.x,h,-eye.z,tx,ty,-tz,0f,1f,0f)
                glUniform3f(uniform("eye"),eye.x,h,eye.z)
                glUniform3f(uniform("look"),f.x,(ty-h)/lead,f.z)
                // power.x = race clock (drives ripples/animation), power.z = forward headlight cone strength.
                glUniform4f(uniform("power"),if(snap.motion) snap.scene.clock else 0f,.56f,1.25f,0f)
                glUniform1f(uniform("mode"),3f)
                distance=0f
                return
            }
            // Fresh start, reset or respawn (the car jumped): snap straight behind it.
            if(!camReady || hypot(me.pos.x-camX,me.pos.z-camZ)>8f) {
                camYaw=me.yaw;camReady=true
            } else if(dt>0f) {
                var dy=me.yaw-camYaw
                while(dy>PI.toFloat()) dy-=2f*PI.toFloat()
                while(dy<-PI.toFloat()) dy+=2f*PI.toFloat()
                camYaw+=dy*(1f-exp(-dt*7.5f))
                var lag=me.yaw-camYaw
                while(lag>PI.toFloat()) lag-=2f*PI.toFloat()
                while(lag<-PI.toFloat()) lag+=2f*PI.toFloat()
                if(lag>camLagLimit) camYaw=me.yaw-camLagLimit else if(lag<-camLagLimit) camYaw=me.yaw+camLagLimit
            }
            camX=me.pos.x;camZ=me.pos.z
            val cf=forward(camYaw)
            val close=snap.camera==1
            val chase=if(close) 5.8f else 7.2f
            val h=if(close) 1.95f else 2.5f
            val ahead=if(close) 4.2f else 6.5f
            val ty=.85f
            val eye=Pos(me.pos.x-cf.x*chase,me.pos.z-cf.z*chase)
            val tx=me.pos.x+cf.x*ahead;val tz=me.pos.z+cf.z*ahead
            Matrix.setLookAtM(view,0,eye.x,h,-eye.z,tx,ty,-tz,0f,1f,0f)
            glUniform3f(uniform("eye"),eye.x,h,eye.z)
            glUniform3f(uniform("look"),cf.x,(ty-h)/(chase+ahead),cf.z)
            glUniform4f(uniform("power"),if(snap.motion) snap.scene.clock else 0f,.56f,1.25f,0f)
            glUniform1f(uniform("mode"),3f)
            distance=1f
            return
        }
        val desired=if(lab || snap.camera==0) 0f else if(snap.camera==1) 2.35f else 4.2f
        val arm=f*(-desired)+Pos(f.z,-f.x)*(.19f*desired)
        val limit=if(m==Mission.ORBIT || m==Mission.RESCUE || m==Mission.FORT) desired else floor.solids(snap.scene.gate>=1).minOf { it.clip(me.pos,arm,.21f) }*desired
        distance=if(snap.motion) min(limit,distance+.13f) else limit
        val eye=me.pos+arm*(distance/desired.coerceAtLeast(.01f))
        val height=1.62f-me.crouch*.66f+me.altitude*.66f+distance*(if(m==Mission.ORBIT) .59f else if(m==Mission.FORT) .49f else .32f)+if(snap.motion) sin(me.stride*2)*min(.026f,me.pace*.008f) else 0f
        val pitch=snap.pitch-min(1f,distance)*(if(m==Mission.FORT) .31f else .22f)
        val dir=f*cos(pitch)
        Matrix.setLookAtM(view,0,eye.x,height,-eye.z,eye.x+dir.x,height+sin(pitch),-eye.z-dir.z,0f,1f,0f)
        glUniform3f(uniform("eye"),eye.x,height,eye.z)
        glUniform3f(uniform("look"),dir.x,sin(pitch),dir.z)
        val w=snap.scene.work!!
        val lights=when(m) {
            Mission.NIGHT -> .015f
            Mission.STAGE,Mission.FLOOR7 -> .18f
            Mission.ORBIT,Mission.RESCUE,Mission.FORT -> .82f
            Mission.SYSTEM,Mission.ANOMALY -> .59f
            else -> if(floor.echo) .58f else if(lab) w.progress.countOneBits()*.34f else if(w.fault) .16f else 1f
        }
        if(m==Mission.STAGE) glUniform3f(uniform("spots"),w.spot(0).x,w.spot(1).x,w.spot(2).x)
        glUniform4f(uniform("power"),if(snap.motion) snap.scene.clock else 0f,lights,if(!snap.lamp) 0f else if(lab || m==Mission.NIGHT) 1f else .23f,if(m==Mission.STAGE) 1f else 0f)
    }
    override fun Mesh.buildRoom() {
        // The Shanghai circuit is drawn from its own packed scene (CircuitScene); the old procedural
        // street only remains for the Expressway-style fallback and the lobby-free test rooms.
        if(floor.level!=null) {
            if(floor.level!=Mission.RACE || assets==null) district(floor)
            return
        }
        if(floor.echo) { roboticsLab(floor);return }
        box(0f,-.09f,9f,14f,.14f,19f,black)
        box(0f,4.75f,9f,14f,.2f,19f,if(lab) black else 0x765b45)
        for(x in -6..6) for(z in 0..17) {
            box(x.toFloat(),-.03f,z+.5f,.985f,.06f,.985f,
                if(lab) 0x4e4d47 else if((x+z)%2==0) 0xcbbca6 else 0x93816d)
        }
        for(s in floor.solids(true)) {
            val x=s.x;val z=s.z
            if(s.kind=="wall") {
                box(x,2.4f,z,s.width,4.8f,s.depth,if(lab) 0x535356 else 0xeadabe)
                box(x,.7f,z,s.width+.035f,1.4f,s.depth+.035f,if(lab) black else 0x863e2a)
                for(y in listOf(.13f,1.41f,3.83f))
                    box(x,y,z,s.width+.09f,.11f,s.depth+.09f,if(lab) orange else 0x442f22)
            } else {
                box(x,.51f,z,s.width-.09f,1.02f,s.depth-.08f,if(lab) 0x3c4343 else 0x754329)
                box(x,1.03f,z,s.width,.09f,s.depth,if(lab) metal else 0xd4c6a7)
                for(i in -1..1) {
                    box(x+i*.5f,.56f,z-s.depth*.5f,.46f,.78f,.022f,if(lab) black else 0x925733)
                    box(x+i*.5f,.86f,z-s.depth*.5f-.03f,.27f,.044f,.05f,metal)
                }
            }
        }
        for(side in listOf(-1f,1f)) {
            for(k in 0..4) {
                val z=1.8f+3.75f*k
                box(side*3,4.37f,z,2.24f,.16f,.55f,black)
                box(side*3,4.27f,z,2.01f,.052f,.32f,cream,if(lab) .45f else 1.2f)
                box(side*6.41f,2.34f,z,.14f,4.6f,.27f,if(lab) metal else 0x6c4434)
                if(lab) {
                    for(h in 0..2) box(side*6.32f,3.24f+h*.17f,z,.12f,.13f,3.8f,if(h==1) orange else black)
                    for(h in 0..3) box(side*6.38f,2.12f+h*.15f,z+1,.18f,.092f,1.12f,black)
                } else {
                    box(side*6.39f,2.67f,z+1.55f,.12f,1.72f,2.75f,0x543a28)
                    for(h in 0..1) for(j in 0..2)
                        box(side*6.31f,2.26f+h*.82f,z+.66f+j*.88f,.05f,.74f,.79f,0xfcd28d,.35f)
                }
            }
            if(lab) {
                for(z in 0..29) box(side*1.58f,.012f,z*.5f,.085f,.01f,.31f,orange,.32f)
                box(side*1.66f,2.26f,6.59f,.18f,4.5f,.52f,metal)
                box(side*1.55f,2.2f,6.34f,.065f,4.32f,.08f,0xffab35,1f)
            } else {
                for(j in 0..6) {
                    val x=side*(3.3f+j*.45f)
                    box(x,1.25f,7.5f,.22f,.41f,.22f,if(j%2==0) 0x92412e else 0x4d693a)
                    box(x,1.48f,7.5f,.19f,.06f,.19f,cream)
                }
                box(side*3.5f,3.9f,10.4f,2.6f,.82f,1.42f,metal)
            }
        }
        if(lab) {
            for(i in 2..8) {
                val p=floor.stations[i]
                box(p.x,1.58f,p.z,1.22f,1.05f,.42f,black)
                box(p.x,1.61f,p.z-.22f,1.01f,.83f,.04f,0x404343)
                if(i in 4..6) repeat(i-3) { n ->
                    box(p.x+(n-(i-4)*.5f)*.24f,1.61f,p.z-.26f,.102f,.56f,.038f,cream,1.15f)
                }
                if(i in 2..3) box(p.x,1.57f,p.z-.245f,.5f,.66f,.03f,black)
            }
        } else {
            for(i in 0..1) {
                val p=floor.stations[i]
                for(k in -2..2) for(j in -1..1) produce(p.x+k*.26f,1.21f,p.z+j*.26f,i)
            }
            box(-2f,1.11f,6.2f,1.28f,.07f,.67f,0xb7743b)
            box(-2.12f,1.19f,6.22f,.55f,.04f,.16f,metal)
            box(-1.71f,1.19f,6.22f,.28f,.06f,.1f,black)
            for(k in 0..6) box(-3.8f,1.1f+.048f*k,10.4f,.68f,.035f,.68f,cream,yaw=k*.05f)
            box(2f,1.43f,6.2f,.72f,.8f,.36f,metal)
            box(2f,1.5f,6f,.25f,.29f,.06f,0xbd3321)
            for(side in listOf(-1f,1f)) box(side*.94f,1.93f,14.5f,.09f,2.4f,.09f,black)
            box(0f,3.16f,14.5f,2.3f,.29f,.74f,0xa23b1b)
            box(0f,3f,14.5f,1.88f,.05f,.42f,cream,1.15f)
        }
    }
    private fun Mesh.produce(x:Float,y:Float,z:Float,kind:Int) {
        box(x,y,z,.24f,if(kind==0) .21f else .26f,.24f,if(kind==0) 0xd1381b else 0xf58d1d,yaw=.43f)
        box(x,y+.13f,z,.12f,.07f,.09f,0x527632)
    }
    private fun Mesh.cell(x:Float,y:Float,z:Float,i:Int) {
        box(x,y,z,.34f,.49f,.32f,if(i==0) orange else cream,.18f)
        for(k in listOf(-1f,1f)) box(x,y+k*.23f,z,.36f,.085f,.34f,black)
        for(k in 0..i) box(x+k*.1f-i*.05f,y,z-.168f,.052f,.23f,.02f,black)
        box(x,y+.3f,z,.16f,.06f,.16f,cream,1f)
    }
    override fun Mesh.animate() {
        val scene=snap.scene
        val w=scene.work!!
        val t=if(snap.motion) scene.clock else 0f
        if(snap.lobby) {
            scene.players.forEachIndexed { i,p ->
                val x=.10f+.79f*i
                actor(p.copy(pos=Pos(x,4.65f),yaw=PI.toFloat()+.31f),t)
                if(w.ready(p.id)) box(x,2.17f,4.65f,.28f,.045f,.06f,cream,1f)
            }
            return
        }
        if(floor.level!=null) {
            if(w.street!=null) expressway(scene,me,snap.interior,fleet!=null) else liveDistrict(scene,me,distance>.85f,snap.motion,fleet!=null)
            return
        }
        val target=if(snap.lobby) -1 else w.target(me)
        if(target>=0) {
            val p=floor.stations[target]
            val y=2.55f+.08f*sin(t*3)
            for(k in 0..3) box(p.x,y+k*.067f,p.z,.065f+k*.11f,.067f,.08f,cream,1f,t)
        }
        if(w.echo) robots(w,t)
        else if(lab) {
            box(0f,2.3f+scene.gate*4.8f,15.4f,3.2f,4.6f,.3f,0x555451)
            for(k in -3..3) box(k*.42f,2.3f+scene.gate*4.8f,15.23f,.06f,4.5f,.045f,black)
            for(i in 0..1) {
                val plugged=w.progress and (1 shl i)!=0
                val p=floor.stations[if(plugged) i+2 else i]
                if(i+1 !in w.hands) cell(p.x,if(plugged) 1.55f else 1.39f,p.z-if(plugged) .33f else 0f,i)
                val relay=floor.stations[7+i]
                val on=w.lever==7+i || w.sequence>=4
                box(relay.x,1.59f,relay.z-.34f,.18f,.68f,.15f,if(on) cream else orange,.55f,bend=if(on) .7f else -.7f)
            }
        } else {
            box(3.8f,1.12f,10.4f,.95f,.12f,.81f,if(w.timer>0f) 0xf14f17 else black,if(w.timer>0) 1f else 0f)
            box(3.8f,1.25f,10.4f,.77f,.17f,.69f,black)
            box(3.2f,1.26f,10.4f,.54f,.086f,.09f,metal)
            if(w.timer>0) {
                box(3.8f,1.34f,10.4f,.61f,.01f,.57f,orange)
                repeat(12) { i ->
                    val u=(t*.95f+i*.17f)%1
                    box(3.8f+sin(i*2f+t)*.21f,1.4f+u*.9f,10.4f+cos(i*3f)*.19f,.041f,.072f,.04f,cream,.23f)
                }
            }
            for(i in 0..3) box(-.57f+i*.38f,3.16f,14.11f,.26f,.14f,.05f,if(w.progress>i) cream else black,.65f)
            actor(Explorer(2,Pos(0f,15.6f),PI.toFloat()),t)
        }
        for(p in scene.players) {
            val pov=p.id==snap.me && distance<.85f
            if(!pov) actor(p,t)
            val item=w.hands[p.id]
            if(item==0) continue
            val dir=forward(p.yaw)
            val q=p.pos+dir*(if(pov) 1.17f else .42f)+Pos(dir.z,-dir.x)*(if(pov) .63f else .37f)
            val y=(if(pov) 1.08f else 1.04f)+.022f*sin(p.stride)
            if(w.echo) {
                box(q.x,y,q.z,.29f,.36f,.22f,black)
                box(q.x,y,q.z,.2f,.22f,.25f,orange,.78f,yaw=p.yaw)
            } else if(lab) cell(q.x,y,q.z,item-1)
            else if(item==1) produce(q.x,y,q.z,w.recipe)
            else {
                box(q.x,y,q.z,.42f,.067f,.39f,if(item==3) black else cream)
                box(q.x,y+.075f,q.z,.32f,.085f,.31f,if(w.recipe==0) 0xd1381b else orange)
            }
        }
    }
}
