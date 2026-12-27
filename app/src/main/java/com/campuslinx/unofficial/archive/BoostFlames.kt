package com.campuslinx.unofficial.archive

import android.opengl.GLES20.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

// Exhaust fire for the Expressway boost. An afterburner plume trails from every boosting car's
// tailpipes: one small cone per pipe, shaded procedurally with a blue-white core at the nozzle, a
// turbulent yellow-orange body and a ragged orange tail, drawn additively on top of the scene so
// it reads as glowing fire from any camera angle (chase, look-back, orbit).
internal const val FLAME_VERT="""
attribute vec3 radial;
attribute float along;
uniform mat4 pv;
uniform vec3 origin,axis,side,lift;
uniform vec2 shape;
varying vec2 ring;
varying float t;
void main(){
    // Axial position along the plume: 0 at the pipe mouth, 1 at the tip. The varying t is only
    // an output, so the shaping must read the attribute directly.
    float u=along;
    // Plume radius: small at the pipe mouth, a quick flare behind it, then a taper to the tip.
    float r=shape.y*(.42+.95*sqrt(u))*(1.-.78*u*u)+.014;
    vec3 p=origin+axis*(u*shape.x)+(side*radial.x+lift*radial.y)*r;
    ring=radial.xy;
    t=u;
    gl_Position=pv*vec4(p.x,p.y,-p.z,1.);
}"""

internal const val FLAME_FRAG="""
precision mediump float;
varying vec2 ring;
varying float t;
uniform float clock,seed,gain;
void main(){
    float rho=length(ring);
    if(rho>1.0) discard;
    float ang=atan(ring.y,ring.x);
    // Scrolling turbulence wrapping the plume: lobes that drift backward and break the edge.
    float w1=sin(ang*3.+t*7.-clock*23.+seed)*.5+.5;
    float w2=sin(ang*2.-t*11.+clock*31.+seed*1.7)*.5+.5;
    float w3=sin(t*19.-clock*43.+seed*.7)*.5+.5;
    float turb=w1*.45+w2*.35+w3*.20;
    float pulse=sin(t*24.-clock*57.+seed*3.)*.5+.5;
    // Jet cross-section: bright core on the axis, ragged translucent fringe at the silhouette.
    float body=1.-smoothstep(.28+.14*turb,1.04+.18*turb,rho+.14*turb*t);
    float core=(1.-smoothstep(.02,.60,rho))*(1.-smoothstep(.10,.72,t));
    float tail=1.-smoothstep(.46+.20*turb,.98,t);
    float tip=1.-smoothstep(.60+.24*pulse,1.,t);
    vec3 deep=vec3(1.00,.24,.025);
    vec3 mid=vec3(1.00,.60,.11);
    vec3 hot=vec3(1.00,.90,.62);
    vec3 blue=vec3(.42,.66,1.00);
    vec3 col=mix(deep,mid,1.-smoothstep(.30,1.,rho+.22*(1.-t)));
    col=mix(col,hot,core*(.55+.45*turb));
    col+=blue*core*(1.-smoothstep(.02,.34,t))*(.55+.45*pulse);
    float a=body*tail*tip*(.62+.48*turb);
    gl_FragColor=vec4(col*a*gain,1.);
}"""

// Per-garage tailpipe layout in car-local metres: each pipe's x offset and height, measured from
// the car meshes (cars: 720S, M4, 911 GT3, Centenario, F8, Mustang GTD), and how far forward of
// the rear-most bodywork each pipe's mouth sits. Lists are actual pipe positions, not mirrored:
// twin, quad, twin-centre, triple-centre, twin-wide and twin-outer square outlets respectively.
private val flamePipes=arrayOf(
    floatArrayOf(-.293f,.677f, .293f,.677f),
    floatArrayOf(-.34f,.28f, -.21f,.28f, .21f,.28f, .34f,.28f),
    floatArrayOf(-.07f,.27f, .07f,.27f),
    floatArrayOf(-.14f,.31f, -.01f,.345f, .13f,.31f),
    floatArrayOf(-.36f,.35f, .36f,.35f),
    floatArrayOf(-.373f,.27f, .373f,.27f))
private val flameRecess=floatArrayOf(.085f,.045f,.02f,.17f,.05f,.08f)
// Plume width per car, matched to each pipe's bore: slimmer jets from the smaller round tips
// (720S, M4, Centenario, Mustang) and a wider plume from the big twin outlets (911, F8).
private val flameRadius=floatArrayOf(.056f,.070f,.092f,.070f,.092f,.066f)

internal class BoostFlames(private val program:Int) {
    private val vbo=IntArray(1)
    private val ibo=IntArray(1)
    private val indices:Int
    private val matrix=glGetUniformLocation(program,"pv")
    private val origin=glGetUniformLocation(program,"origin")
    private val axis=glGetUniformLocation(program,"axis")
    private val side=glGetUniformLocation(program,"side")
    private val lift=glGetUniformLocation(program,"lift")
    private val shape=glGetUniformLocation(program,"shape")
    private val clock=glGetUniformLocation(program,"clock")
    private val seed=glGetUniformLocation(program,"seed")
    private val gain=glGetUniformLocation(program,"gain")

    init {
        // Unit tube: radial (x, y on the unit circle) + axial t in 0..1. The vertex shader shapes it.
        val rings=10
        val spokes=12
        val verts=(rings+1)*(spokes+1)
        val vb=ByteBuffer.allocateDirect(verts*16).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for(j in 0..rings) {
            val t=j.toFloat()/rings
            for(i in 0..spokes) {
                val a=i*2f*PI.toFloat()/spokes
                vb.put(cos(a)).put(sin(a)).put(0f).put(t)
            }
        }
        vb.position(0)
        val ib=ByteBuffer.allocateDirect(rings*spokes*6*2).order(ByteOrder.nativeOrder()).asShortBuffer()
        for(j in 0 until rings) for(i in 0 until spokes) {
            val a=(j*(spokes+1)+i).toShort()
            val b=(a+1).toShort()
            val c=((j+1)*(spokes+1)+i).toShort()
            val d=(c+1).toShort()
            ib.put(a).put(c).put(b).put(b).put(c).put(d)
        }
        ib.position(0)
        indices=rings*spokes*6
        glGenBuffers(1,vbo,0)
        glBindBuffer(GL_ARRAY_BUFFER,vbo[0])
        glBufferData(GL_ARRAY_BUFFER,verts*16,vb,GL_STATIC_DRAW)
        glGenBuffers(1,ibo,0)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,ibo[0])
        glBufferData(GL_ELEMENT_ARRAY_BUFFER,indices*2,ib,GL_STATIC_DRAW)
        glBindBuffer(GL_ARRAY_BUFFER,0)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,0)
    }

    fun draw(snap:Shot,me:Explorer,pv:FloatArray) {
        val w=snap.scene.work ?: return
        val street=w.street ?: return
        if(snap.lobby) return
        val t=if(snap.motion) snap.scene.clock else 0f
        var live=false
        fun plume(px:Float,pz:Float,yaw:Float,ex:Float,ey:Float,ez:Float,pipe:Int,style:Int,radius:Float) {
            // Pipe mouth in world space (game coordinates: +z forward, yaw turns +z toward +x).
            val c=cos(yaw);val s=sin(yaw)
            val ox=px+c*ex+s*ez
            val oz=pz-s*ex+c*ez
            val sd=style*1.37f+pipe*.93f
            // Backward jet, curled upward so the flame stays in view from the chase camera.
            var ax=-s;var ay=.13f;var az=-c
            val al=sqrt(ax*ax+ay*ay+az*az);ax/=al;ay/=al;az/=al
            // Orthonormal ring basis around the jet axis.
            var sx=-az;var sz=ax
            val sl=sqrt(sx*sx+sz*sz).coerceAtLeast(1e-4f);sx/=sl;sz/=sl
            if(!live) {
                live=true
                glUseProgram(program)
                glUniformMatrix4fv(matrix,1,false,pv,0)
                glEnable(GL_BLEND)
                glBlendFunc(GL_ONE,GL_ONE)
                glDepthMask(false)
                glDepthFunc(GL_LEQUAL)
                glBindBuffer(GL_ARRAY_BUFFER,vbo[0])
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,ibo[0])
                glVertexAttribPointer(0,3,GL_FLOAT,false,16,0)
                glVertexAttribPointer(1,1,GL_FLOAT,false,16,12)
                glUniform1f(clock,t)
            }
            // Flicker: two beating waves lengthen and shorten the flame faster than the eye tracks.
            val f1=.5f+.5f*sin(t*41f+sd*5.1f)
            val f2=.5f+.5f*sin(t*67f+sd*2.3f)
            val len=.34f+.30f*(.62f*f1+.38f*f2)
            glUniform3f(origin,ox,ey,oz)
            glUniform3f(axis,ax,ay,az)
            glUniform3f(side,sx,0f,sz)
            // lift = side x axis
            glUniform3f(lift,-sz*ay,sz*ax-sx*az,sx*ay)
            glUniform2f(shape,len,radius)
            glUniform1f(seed,sd)
            glUniform1f(gain,2.2f)
            glDrawElements(GL_TRIANGLES,indices,GL_UNSIGNED_SHORT,0)
        }
        for(p in snap.scene.players) {
            val sc=street.scores[p.id] ?: continue
            if(!sc.boosting) continue
            if(p.id==me.id && snap.interior) continue
            val z=p.travel-me.travel
            if(z !in -104f..104f) continue
            if(p.id!=me.id && abs(z)<4.7f && abs(p.pos.x-me.pos.x)<2.05f) continue
            val style=(if(p.id==me.id) raceCarStyle else p.checkpoint).coerceIn(0,CAR_STYLES-1)
            val ez=-(fleetLength[23+style]*.5f)+flameRecess[style]
            val pipes=flamePipes[style]
            val radius=flameRadius[style]
            for(i in 0 until pipes.size/2) plume(p.pos.x,z,p.yaw,pipes[2*i],pipes[2*i+1],ez,i,style,radius)
        }
        if(live) {
            glDepthMask(true)
            glDepthFunc(GL_LESS)
            glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA)
            glDisable(GL_BLEND)
            glBindBuffer(GL_ARRAY_BUFFER,0)
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,0)
        }
    }
}
