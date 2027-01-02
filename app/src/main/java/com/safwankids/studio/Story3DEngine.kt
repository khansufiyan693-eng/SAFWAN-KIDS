package com.safwankids.studio
import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.GLES20
import android.opengl.Matrix
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.*

/** Procedural OpenGL ES 2.0 3D renderer targeting the MP4 encoder surface. */
internal class Story3DEngine(private val target:Surface, private val width:Int, private val height:Int, private val characterNames:List<String> = emptyList()) {
 private var display:android.opengl.EGLDisplay?=null
 private var ctx:android.opengl.EGLContext?=null
 private var win:android.opengl.EGLSurface?=null
 private var program=0
 private var aPos=0; private var aNorm=0; private var uMvp=0; private var uModel=0; private var uColor=0
 private val projection=FloatArray(16); private val view=FloatArray(16); private val vp=FloatArray(16)
 private val model=FloatArray(16); private val mvp=FloatArray(16)
 private val sphere=makeSphere(); private val cube=makeCube()
 fun start(){
  display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); val d=display!!
  val ver=IntArray(2); check(EGL14.eglInitialize(d,ver,0,ver,1))
  // MediaRecorder input surfaces require an EGL config marked recordable.
  // Without EGL_RECORDABLE_ANDROID, some devices fail at surface creation or
  // produce an encoder surface that cannot accept rendered frames.
  val eglRecordableAndroid = 0x3142
  val attrs=intArrayOf(
   EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,
   EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,
   EGL14.EGL_SURFACE_TYPE,EGL14.EGL_WINDOW_BIT,
   eglRecordableAndroid,1,
   EGL14.EGL_NONE
  )
  val cfgs=arrayOfNulls<android.opengl.EGLConfig>(1); val n=IntArray(1)
  check(EGL14.eglChooseConfig(d,attrs,0,cfgs,0,1,n,0)&&n[0]>0) { "No recordable EGL config is available (0x" + Integer.toHexString(EGL14.eglGetError()) + ")." }
  ctx=EGL14.eglCreateContext(d,cfgs[0],EGL14.EGL_NO_CONTEXT,intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE),0)
  check(ctx!=null && ctx!=EGL14.EGL_NO_CONTEXT) { "Could not create the OpenGL encoder context (0x" + Integer.toHexString(EGL14.eglGetError()) + ")." }
  win=EGL14.eglCreateWindowSurface(d,cfgs[0],target,intArrayOf(EGL14.EGL_NONE),0)
  check(win!=null && win!=EGL14.EGL_NO_SURFACE) { "Could not attach the MediaRecorder surface to EGL (0x" + Integer.toHexString(EGL14.eglGetError()) + ")." }
  check(EGL14.eglMakeCurrent(d,win,win,ctx)) { "Could not activate the MediaRecorder EGL surface (0x" + Integer.toHexString(EGL14.eglGetError()) + ")." }
  GLES20.glViewport(0,0,width,height); GLES20.glEnable(GLES20.GL_DEPTH_TEST); GLES20.glDisable(GLES20.GL_CULL_FACE)
  program=link(VS,FS); aPos=GLES20.glGetAttribLocation(program,"aPos"); aNorm=GLES20.glGetAttribLocation(program,"aNorm")
  uMvp=GLES20.glGetUniformLocation(program,"uMvp");uModel=GLES20.glGetUniformLocation(program,"uModel");uColor=GLES20.glGetUniformLocation(program,"uColor")
  Matrix.perspectiveM(projection,0,45f,width.toFloat()/height,0.1f,80f)
  Matrix.setLookAtM(view,0,0f,4.1f,13f,0f,1.7f,0f,0f,1f,0f); Matrix.multiplyMM(vp,0,projection,0,view,0)
 }
 fun draw(frame:Int,scene:Int,presentationFrame:Int=frame,sceneText:String="",sceneCharacters:List<String> = characterNames){
  val t=frame/15f
  val description=sceneText.lowercase()
  GLES20.glClearColor(0.42f,0.67f,0.91f,1f); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT); GLES20.glUseProgram(program)
  shape(cube,0f,-0.25f,0f,18f,0.25f,18f,0.20f,0.58f,0.30f)
  shape(sphere,-4.8f,5.3f,-4f,0.9f,0.9f,0.9f,1f,0.83f,0.36f)
  when {
   listOf("garden","park","tree","forest","باغ","درخت","جنگل").any{description.contains(it)} -> {
    shape(cube,-4f,1.2f,-3f,0.3f,2.6f,0.3f,0.38f,0.22f,0.12f)
    shape(sphere,-4f,3f,-3f,1.5f,1.5f,1.4f,0.12f,0.48f,0.22f)
    shape(sphere,4.5f,2.6f,-4f,1.3f,1.3f,1.3f,0.18f,0.58f,0.25f)
   }
   listOf("home","house","room","family","گھر","کمرہ","خاندان").any{description.contains(it)} -> {
    shape(cube,4f,1.3f,-3.8f,2f,1.5f,1.4f,0.95f,0.62f,0.35f)
    shape(sphere,4f,3f,-3.8f,1.8f,0.8f,1.8f,0.68f,0.22f,0.25f)
   }
   listOf("school","classroom","madrasah","مدرسہ","اسکول","کلاس").any{description.contains(it)} -> {
    shape(cube,0f,1.3f,-4f,3.4f,1.6f,1.1f,0.95f,0.76f,0.42f)
    shape(cube,0f,3f,-4f,3.8f,0.15f,1.2f,0.72f,0.24f,0.22f)
    shape(cube,-1.4f,0.8f,-2.7f,0.35f,0.8f,0.15f,0.25f,0.42f,0.7f)
   }
   listOf("river","lake","water","sea","دریا","ندی","پانی","سمندر").any{description.contains(it)} -> {
    shape(cube,0f,0.05f,-4f,8f,0.12f,2f,0.12f,0.56f,0.78f)
    shape(cube,-4f,0.15f,-2f,2.8f,0.2f,2.2f,0.32f,0.62f,0.28f)
   }
   listOf("market","shop","store","bazaar","بازار","دکان","دوکان").any{description.contains(it)} -> {
    shape(cube,3f,1.3f,-3f,2f,1.5f,1.2f,0.95f,0.68f,0.32f)
    shape(cube,3f,2.8f,-3f,2.2f,0.22f,1.4f,0.72f,0.18f,0.2f)
   }
   else -> {
    shape(cube,3f,0.7f,-3f,1.2f,0.7f,1.2f,0.8f,0.62f,0.3f)
    shape(sphere,3f,1.7f,-3f,0.8f,1f,0.8f,0.18f,0.52f,0.24f)
   }
  }
  val visible=sceneCharacters.distinct().take(5).ifEmpty { characterNames.distinct().take(1) }
  val count=visible.size
  visible.forEachIndexed { index,name ->
   val x=if(count<=1) 0f else (index-(count-1)/2f)*2.35f
   val seed=name.hashCode().ushr(1)
   val r=0.32f+((seed and 255)/255f)*0.58f
   val g=0.32f+(((seed ushr 8) and 255)/255f)*0.58f
   val b=0.32f+(((seed ushr 16) and 255)/255f)*0.58f
   avatar(x,0.2f,t+index*0.35f,r,g,b)
  }
  EGLExt.eglPresentationTimeANDROID(display!!,win!!,presentationFrame*1_000_000_000L/15L)
  check(EGL14.eglSwapBuffers(display,win)){"3D frame encoding failed"}
 }
 private fun avatar(x:Float,z:Float,t:Float,r:Float,g:Float,b:Float){
  val bob=sin(t*3f)*0.12f
  shape(sphere,x,1.1f+bob,z,0.57f,0.72f,0.48f,r,g,b)
  shape(sphere,x,2.12f+bob,z,0.48f,0.5f,0.45f,0.96f,0.73f,0.58f)
  shape(sphere,x,2.42f+bob,z-0.02f,0.5f,0.27f,0.47f,0.22f,0.12f,0.08f)
  shape(sphere,x-0.17f,2.17f+bob,z-0.42f,0.055f,0.07f,0.04f,0.05f,0.04f,0.03f)
  shape(sphere,x+0.17f,2.17f+bob,z-0.42f,0.055f,0.07f,0.04f,0.05f,0.04f,0.03f)
  val swing=sin(t*2.5f)*0.32f
  shape(sphere,x-0.7f,0.85f+bob,z,0.18f,0.58f,0.18f,r*0.9f,g*0.9f,b*0.9f)
  shape(sphere,x+0.7f,0.85f+bob,z,0.18f,0.58f,0.18f,r*0.9f,g*0.9f,b*0.9f)
  shape(sphere,x-0.8f,0.42f+bob+swing,z,0.17f,0.18f,0.17f,0.96f,0.73f,0.58f)
  shape(sphere,x+0.8f,0.42f+bob-swing,z,0.17f,0.18f,0.17f,0.96f,0.73f,0.58f)
  shape(sphere,x-0.22f,0.18f,z,0.2f,0.4f,0.2f,0.12f,0.16f,0.28f);shape(sphere,x+0.22f,0.18f,z,0.2f,0.4f,0.2f,0.12f,0.16f,0.28f)
 }
 private fun shape(mesh:Mesh,x:Float,y:Float,z:Float,sx:Float,sy:Float,sz:Float,r:Float,g:Float,b:Float){
  Matrix.setIdentityM(model,0);Matrix.translateM(model,0,x,y,z);Matrix.scaleM(model,0,sx,sy,sz);Matrix.multiplyMM(mvp,0,vp,0,model,0)
  GLES20.glUniformMatrix4fv(uMvp,1,false,mvp,0);GLES20.glUniformMatrix4fv(uModel,1,false,model,0);GLES20.glUniform4f(uColor,r,g,b,1f)
  mesh.data.position(0);GLES20.glEnableVertexAttribArray(aPos);GLES20.glVertexAttribPointer(aPos,3,GLES20.GL_FLOAT,false,24,mesh.data)
  mesh.data.position(3);GLES20.glEnableVertexAttribArray(aNorm);GLES20.glVertexAttribPointer(aNorm,3,GLES20.GL_FLOAT,false,24,mesh.data)
  GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,mesh.count)
 }
 fun stop(){val d=display;if(d!=null){EGL14.eglMakeCurrent(d,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);win?.let{EGL14.eglDestroySurface(d,it)};ctx?.let{EGL14.eglDestroyContext(d,it)};EGL14.eglTerminate(d)};display=null;win=null;ctx=null}
 private data class Mesh(val data:FloatBuffer,val count:Int)
 private fun pack(v:List<Float>):Mesh{val f=FloatArray(v.size){v[it]};val b=ByteBuffer.allocateDirect(f.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer();b.put(f).position(0);return Mesh(b,f.size/6)}
 private fun makeSphere():Mesh{val a=ArrayList<Float>();fun v(p:Double,t:Double):FloatArray{val x=(sin(p)*cos(t)).toFloat();val y=cos(p).toFloat();val z=(sin(p)*sin(t)).toFloat();return floatArrayOf(x,y,z,x,y,z)};for(i in 0 until 16)for(j in 0 until 20){val p0=Math.PI*i/16;val p1=Math.PI*(i+1)/16;val t0=2*Math.PI*j/20;val t1=2*Math.PI*(j+1)/20;val q=arrayOf(v(p0,t0),v(p1,t0),v(p1,t1),v(p0,t0),v(p1,t1),v(p0,t1));q.forEach{it.forEach{n->a.add(n)}}};return pack(a)}
 private fun makeCube():Mesh{val a=ArrayList<Float>();val faces=arrayOf(floatArrayOf(0f,0f,1f,-1f,-1f,1f,1f,-1f,1f,1f,1f,1f,-1f,1f,1f),floatArrayOf(0f,0f,-1f,1f,-1f,-1f,-1f,-1f,-1f,-1f,1f,-1f,1f,1f,-1f),floatArrayOf(-1f,0f,0f,-1f,-1f,-1f,-1f,-1f,1f,-1f,1f,1f,-1f,1f,-1f),floatArrayOf(1f,0f,0f,1f,-1f,1f,1f,-1f,-1f,1f,1f,-1f,1f,1f,1f));faces.forEach{f->val n=f.copyOfRange(0,3);val pts=arrayOf(f.copyOfRange(3,6),f.copyOfRange(6,9),f.copyOfRange(9,12),f.copyOfRange(12,15));for(idx in intArrayOf(0,1,2,0,2,3)){pts[idx].forEach{a.add(it)};n.forEach{a.add(it)}}};return pack(a)}
 private fun shader(type:Int,s:String):Int{val id=GLES20.glCreateShader(type);GLES20.glShaderSource(id,s);GLES20.glCompileShader(id);val ok=IntArray(1);GLES20.glGetShaderiv(id,GLES20.GL_COMPILE_STATUS,ok,0);check(ok[0]==1){GLES20.glGetShaderInfoLog(id)};return id}
 private fun link(v:String,f:String):Int{val p=GLES20.glCreateProgram();GLES20.glAttachShader(p,shader(GLES20.GL_VERTEX_SHADER,v));GLES20.glAttachShader(p,shader(GLES20.GL_FRAGMENT_SHADER,f));GLES20.glLinkProgram(p);val ok=IntArray(1);GLES20.glGetProgramiv(p,GLES20.GL_LINK_STATUS,ok,0);check(ok[0]==1){GLES20.glGetProgramInfoLog(p)};return p}
 companion object{private const val VS="attribute vec3 aPos;attribute vec3 aNorm;uniform mat4 uMvp;uniform mat4 uModel;varying vec3 n;void main(){gl_Position=uMvp*vec4(aPos,1.0);n=mat3(uModel)*aNorm;}";private const val FS="precision mediump float;uniform vec4 uColor;varying vec3 n;void main(){float l=0.35+0.65*max(dot(normalize(n),normalize(vec3(-0.4,0.9,0.6))),0.0);gl_FragColor=vec4(uColor.rgb*l,uColor.a);}"} 
}
