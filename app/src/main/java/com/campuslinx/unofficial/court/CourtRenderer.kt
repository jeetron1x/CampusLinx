package com.campuslinx.unofficial.court

import android.opengl.GLES20.*
import android.opengl.Matrix
import com.campuslinx.unofficial.archive.Mesh
import com.campuslinx.unofficial.archive.MeshRenderer
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

internal data class CourtFrame(val spot:Spot=spots.first(),val ball:Ball?=null,
    val age:Float=0f,val net:Float=0f,val lift:Float=0f,val motion:Boolean=true)

private const val COURT_SHADER="""precision highp float;
varying vec3 vP,albedo;
varying vec4 extra;
uniform vec3 eye;
void main(){
    vec3 ray=vP-eye;
    float d=length(ray);
    float spot=1./(1.+.022*dot(vP.xz-vec2(0.,7.),vP.xz-vec2(0.,7.)));
    float grain=fract(sin(dot(floor(extra.zw*120.),vec2(17.73,91.23)))*3214.13);
    vec3 color=albedo*(extra.x*(.57+.51*spot)+extra.y)*(.96+.08*grain);
    if(vP.y<.02){
        float reflection=pow(max(0.,cos(vP.x*1.53)),18.)*.15;
        color+=vec3(1.,.95,.79)*reflection*spot;
    }
    color*=1.-.4*smoothstep(5.,16.,d);
    gl_FragColor=vec4(color,1.);
}"""

internal class CourtRenderer:MeshRenderer(COURT_SHADER) {
    @Volatile var frame=CourtFrame()
    private lateinit var current:CourtFrame
    override fun onDrawFrame(gl:GL10?) {
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        current=frame
        renderScene()
    }
    override fun camera() {
        val s=current.spot
        val eyeZ=RIM_Z-s.depth
        val tilt=if(current.motion) sin((current.age/1.3f).coerceIn(0f,1f)*PI.toFloat())*.25f else 0f
        Matrix.setLookAtM(view,0,s.x,1.72f,-eyeZ,s.x-s.rightZ,1.89f+tilt,-eyeZ-s.rightX,0f,1f,0f)
        glUniform3f(uniform("eye"),s.x,1.72f,eyeZ)
    }
    override fun Mesh.buildRoom() {
        val ivory=0xfff0d0
        val ink=0x21201f
        val red=0xb23c22
        box(0f,-.1f,5f,25f,.16f,22f,ink)
        for(i in -42..42) for(j in -1..5) {
            box(i*.25f,-.04f,j*3f+i.mod(3),.246f,.08f,2.986f,0xb77844+(i*19+j*31).mod(6)*0x050503)
        }
        box(0f,.003f,7.2f,4.8f,.005f,5.6f,0x842f21)
        fun circle(radius:Float,z:Float,y:Float,color:Int,width:Float) {
            repeat(80) {
                val a=it*PI.toFloat()/40
                box(radius*sin(a),y,z+radius*cos(a),radius*.081f,.012f,width,color,yaw=a)
            }
        }
        circle(1.8f,4.42f,.012f,ivory,.05f)
        circle(6.7f,8f,.012f,ivory,.052f)
        box(0f,.012f,4.4f,4.85f,.012f,.06f,ivory)
        box(0f,.012f,10f,15f,.012f,.06f,ivory)
        box(0f,4f,12.5f,22f,8f,.24f,0x373534)
        box(0f,8f,5f,22f,.3f,16f,0x211e1b)
        for(i in -12..12) {
            box(i*.82f,1.24f,12.28f,.79f,2.48f,.18f,0x201f1d)
            box(i*.82f,2.6f,12.28f,.8f,.074f,.18f,ivory,.45f)
        }
        for(i in -5..5) {
            box(i*2f,5.5f,12.25f,.13f,6f,.16f,ink)
            box(i*2f,7.75f,5f,.14f,.26f,16f,0x473a32)
        }
        for(side in listOf(-1f,1f)) {
            box(2.4f*side,.012f,7.2f,.06f,.012f,5.6f,ivory)
            box(7.5f*side,.012f,4f,.06f,.012f,12f,ivory)
            box(10.4f*side,4f,5f,.2f,8f,16f,0x393532)
            for(i in 0..3) {
                box((8f+i*.55f)*side,.24f+i*.42f,5f,.62f,.52f,13f,0x3c3530)
                for(k in 0..19) box((8f+i*.55f)*side,.58f+i*.42f,k*.64f-1f,.55f,.16f,.59f,
                    if((i+k)%4==0) red else 0x171717)
                val x=side*(3f+i*2)
                box(x,4.95f,12.12f,1.34f,3.4f,.07f,if(i%2==0) red else ink)
                for(k in 0..2) box(x,3.44f+k*.105f,12.06f,1.34f,.046f,.04f,ivory)
                for(k in 0..i) box(x+(k-i*.5f)*.25f,5.15f,12.06f,.13f,1.15f,.04f,ivory)
                for(h in listOf(2.4f,6.3f)) {
                    box(side*h,7.48f,i*3f+1,.55f,.12f,2.4f,ivory,1.2f)
                    box(side*h,7.59f,i*3f+1,.71f,.08f,2.6f,ink)
                }
            }
        }
        box(0f,1.98f,10.8f,.46f,3.96f,.55f,ink)
        box(0f,.91f,10.6f,.81f,1.82f,.85f,red)
        box(0f,3.5f,9.65f,.27f,.23f,2.5f,ink)
        box(0f,3.46f,BOARD_Z+.05f,1.86f,1.12f,.10f,0xf9f6e8)
        for(i in listOf(-1f,1f)) {
            for(w in listOf(.29f,.89f)) {
                val h=if(w<.5f) .22f else .52f
                val y=if(w<.5f) 3.31f else 3.46f
                box(i*w,y,BOARD_Z-.01f,.034f,2*h,.014f,ink)
                box(0f,y+i*h,BOARD_Z-.01f,2*w,.034f,.014f,ink)
            }
        }
        box(0f,RIM_Y,8.32f,.15f,.06f,.16f,red)
        circle(RING,RIM_Z,RIM_Y,0xff4c12,.028f)
    }
    override fun Mesh.animate() {
        val s=current.spot
        val t=current.net
        val swing=if(t>0) sin(t*19f)*exp(-t*5)*.16f else 0f
        for(i in 0..15) {
            val a=i*PI.toFloat()/8
            for(k in 0..5) {
                val r=RING-k*.019f
                val b=a+if(k%2==0) 0f else .14f
                box(sin(b)*r,RIM_Y-.04f-k*.066f,RIM_Z+cos(b)*r+swing*k*.2f,
                    .011f,.081f,.011f,0xfffbee,.15f,b+1.57f,if(k%2==0) .38f else -.38f)
            }
        }
        val p=current.ball ?: Ball(s.x-.62f*s.rightZ+.17f*s.rightX,1.61f+current.lift*.16f,
            RIM_Z-s.depth+.62f*s.rightX+.17f*s.rightZ)
        if(current.ball!=null) box(p.x,.027f,p.z,.32f,.006f,.23f,0x43271a)
        basketball(p,current.age*6f)
    }

    private fun Mesh.basketball(p:Ball,spin:Float) {
        val c=cos(spin);val s=sin(spin)
        fun point(i:Int,j:Int) {
            val a=PI.toFloat()*i/32
            val b=PI.toFloat()*j/32
            val x=sin(a)*cos(b);val y=sin(b);val z=cos(a)*cos(b)
            val h=y*c-z*s;val d=z*c+y*s
            val seam=abs(y)<.025f || abs(x)<.025f || abs(z)<.025f || abs(abs(x)-.68f-.17f*y*y)<.043f
            val shade=(.74f+.25f*h-.23f*d-.13f*x).coerceIn(.3f,1f)
            buffer.put(p.x+x*BALL).put(p.y+h*BALL).put(p.z+d*BALL)
            if(seam) buffer.put(.13f).put(.073f).put(.05f) else buffer.put(.97f).put(.34f).put(.064f)
            buffer.put(shade).put(0f).put(a).put(b)
        }
        for(i in 0 until 64) for(j in -16 until 16) {
            point(i,j);point(i+1,j);point(i,j+1)
            point(i,j+1);point(i+1,j);point(i+1,j+1)
        }
    }
}
