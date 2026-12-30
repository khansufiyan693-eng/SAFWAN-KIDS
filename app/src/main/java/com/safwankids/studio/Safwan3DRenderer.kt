package com.safwankids.studio

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Procedural low-poly 3D scene renderer. All characters and props are real
 * depth-tested 3D meshes rendered through OpenGL ES 2.0 into an off-screen
 * EGL surface, then composited with the story's Urdu/Hindi captions.
 */
internal class Safwan3DRenderer(private val width: Int, private val height: Int) : AutoCloseable {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var surface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var positionHandle = 0
    private var normalHandle = 0
    private var mvpHandle = 0
    private var modelHandle = 0
    private var colorHandle = 0
    private var lightHandle = 0
    private val projection = FloatArray(16)
    private val view = FloatArray(16)
    private val viewProjection = FloatArray(16)
    private val model = FloatArray(16)
    private val mvp = FloatArray(16)
    private val pixels = IntArray(width * height)
    private val rgba = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder())
    private val sphere = makeSphere(18, 24)
    private val cube = makeCube()
    private val colors = intArrayOf(0xFFE9AFC4.toInt(), 0xFF55BBD5.toInt(), 0xFFF0C45C.toInt(), 0xFF71C69A.toInt())
    private val skin = floatArrayOf(0.98f, 0.73f, 0.58f, 1f)
    private val shirts = arrayOf(
        floatArrayOf(0.91f, 0.35f, 0.57f, 1f),
        floatArrayOf(0.12f, 0.62f, 0.78f, 1f),
        floatArrayOf(0.96f, 0.67f, 0.16f, 1f),
        floatArrayOf(0.20f, 0.66f, 0.43f, 1f)
    )
    private val hair = floatArrayOf(0.19f, 0.12f, 0.10f, 1f)
    private val white = floatArrayOf(1f, 1f, 0.97f, 1f)
    private val dark = floatArrayOf(0.10f, 0.08f, 0.12f, 1f)
    private val mouth = floatArrayOf(0.42f, 0.08f, 0.12f, 1f)
    private val green = floatArrayOf(0.16f, 0.48f, 0.25f, 1f)
    private val skyProps = floatArrayOf(0.52f, 0.78f, 0.96f, 1f)

    init {
        createEgl()
        program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        positionHandle = GLES20.glGetAttribLocation(program, "aPosition")
        normalHandle = GLES20.glGetAttribLocation(program, "aNormal")
        mvpHandle = GLES20.glGetUniformLocation(program, "uMvp")
        modelHandle = GLES20.glGetUniformLocation(program, "uModel")
        colorHandle = GLES20.glGetUniformLocation(program, "uColor")
        lightHandle = GLES20.glGetUniformLocation(program, "uLight")
        GLES20.glViewport(0, 0, width, height)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        Matrix.perspectiveM(projection, 0, 43f, width.toFloat() / height.toFloat(), 0.1f, 100f)
    }

    private fun createEgl() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY) { "3D graphics display is unavailable." }
        val versions = IntArray(2)
        check(EGL14.eglInitialize(display, versions, 0, versions, 1)) { "Could not initialize 3D graphics." }
        val attrs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 16, EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) && count[0] > 0) {
            "This phone does not support the required 3D graphics mode."
        }
        val contextAttrs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, contextAttrs, 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "Could not create the 3D graphics context." }
        val surfaceAttrs = intArrayOf(EGL14.EGL_WIDTH, width, EGL14.EGL_HEIGHT, height, EGL14.EGL_NONE)
        surface = EGL14.eglCreatePbufferSurface(display, configs[0], surfaceAttrs, 0)
        check(surface != EGL14.EGL_NO_SURFACE) { "Could not create the 3D render surface." }
        check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "Could not activate the 3D render surface." }
    }

    fun renderFrame(scene: Int, frame: Int, description: String): IntArray {
        val t = frame / 15f
        val orbit = sin(t * 0.22f + scene * 0.7f) * 0.75f
        Matrix.setLookAtM(view, 0, orbit, 4.0f + sin(t * 0.3f) * 0.18f, 14.5f, 0f, 1.35f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)
        // Scene markers are generated by the story AI so the 3D world follows the selected story.
        val space = description.contains("🚀") || description.contains("🪐")
        val sea = description.contains("🌊") || description.contains("🏖️")
        val snow = description.contains("❄️") || description.contains("☃️")
        val school = description.contains("🏫") || description.contains("🚌")
        val forest = description.contains("🌲") || description.contains("🌳")
        val rain = description.contains("🌧️") || description.contains("⛈️")
        val night = description.contains("🌙") || space
        val sky = when {
            space -> floatArrayOf(0.025f, 0.035f, 0.12f, 1f)
            night -> floatArrayOf(0.06f, 0.09f, 0.20f, 1f)
            rain -> floatArrayOf(0.30f, 0.39f, 0.50f, 1f)
            snow -> floatArrayOf(0.66f, 0.82f, 0.92f, 1f)
            sea -> floatArrayOf(0.36f, 0.72f, 0.91f, 1f)
            else -> floatArrayOf(0.40f, 0.72f, 0.94f, 1f)
        }
        GLES20.glClearColor(sky[0], sky[1], sky[2], 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)
        GLES20.glUniform3f(lightHandle, -0.35f, 0.8f, 0.6f)

        val ground = when {
            space -> floatArrayOf(0.16f, 0.15f, 0.28f, 1f)
            sea -> floatArrayOf(0.08f, 0.38f, 0.67f, 1f)
            snow -> floatArrayOf(0.88f, 0.93f, 0.97f, 1f)
            school -> floatArrayOf(0.42f, 0.52f, 0.39f, 1f)
            else -> green
        }
        drawSphere(0f, -0.30f, -0.6f, 8.5f, 0.28f, 8f, ground)
        if (!space) {
            drawSphere(-4.5f, 5.0f, -5f, 1.3f, 0.42f, 0.55f, white)
            drawSphere(4.2f, 5.7f, -5f, 1.55f, 0.48f, 0.62f, white)
            drawSphere(5.7f, 5.2f, -5f, 0.9f, 0.35f, 0.5f, white)
            if (!rain && !night) drawSphere(5.1f, 6.5f, -4.5f, 0.7f, 0.7f, 0.7f, floatArrayOf(1f,0.83f,0.30f,1f))
        } else {
            drawSphere(-4.5f, 5.0f, -5f, 1.3f, 0.42f, 0.55f, floatArrayOf(0.92f,0.92f,1f,1f))
            drawSphere(4.2f, 5.7f, -5f, 1.55f, 0.48f, 0.62f, floatArrayOf(0.42f,0.55f,0.92f,1f))
            for (i in 0..7) drawSphere(-6.2f + i * 1.75f, 6.0f + (i % 3) * 0.6f, -7f, 0.055f, 0.055f, 0.055f, white)
        }
        if (forest || (!school && !sea && !snow && !space)) {
            drawTree(-5.2f, -2.8f); drawTree(5.5f, -3.5f); drawTree(-6.4f, -5.0f)
        }
        if (snow) {
            drawSphere(-4.8f, 1.3f, -5.8f, 2.3f, 2.4f, 1.1f, floatArrayOf(0.93f,0.96f,1f,1f))
            drawSphere(4.9f, 1.5f, -6.2f, 2.6f, 2.8f, 1.2f, floatArrayOf(0.82f,0.90f,0.98f,1f))
        }
        if (school) {
            drawBox(-4.2f, 1.1f, -5.0f, 3.2f, 2.4f, 1.5f, floatArrayOf(0.96f,0.77f,0.42f,1f))
            drawBox(-4.2f, 2.55f, -4.2f, 1.1f, 0.65f, 0.12f, floatArrayOf(0.72f,0.22f,0.20f,1f))
            for (w in 0..2) drawBox(-5.2f + w * 0.95f, 1.45f, -4.18f, 0.48f, 0.62f, 0.10f, floatArrayOf(0.28f,0.65f,0.86f,1f))
        }
        if (sea) {
            for (i in 0..5) drawSphere(-5.0f + i * 2.0f, 0.05f + sin(t * 2f + i) * 0.08f, -4.2f, 0.85f, 0.055f, 0.10f, floatArrayOf(0.65f,0.88f,0.98f,1f))
        }
        if (rain) {
            for (i in 0..17) drawSphere(-6.0f + (i * 1.37f), 4.7f - ((t * 3f + i) % 5f), -1.8f, 0.025f, 0.18f, 0.025f, floatArrayOf(0.72f,0.84f,0.98f,1f))
        }

        // School bus appears only in scenes whose AI-selected environment marker requests it.
        if (school) {
            drawBox(0f, 0.65f, -3.8f, 3.4f, 1.25f, 1.15f, floatArrayOf(1f,0.69f,0.10f,1f))
            drawBox(-0.15f, 1.45f, -3.8f, 2.15f, 0.65f, 1.05f, floatArrayOf(1f,0.75f,0.18f,1f))
            drawBox(-0.15f, 1.48f, -2.68f, 1.6f, 0.43f, 0.06f, floatArrayOf(0.25f,0.67f,0.86f,1f))
            drawSphere(-1.05f, 0.0f, -2.9f, 0.43f, 0.43f, 0.35f, dark)
            drawSphere(1.05f, 0.0f, -2.9f, 0.43f, 0.43f, 0.35f, dark)
            drawSphere(-1.05f, 0.0f, -2.52f, 0.18f, 0.18f, 0.13f, floatArrayOf(0.72f,0.74f,0.76f,1f))
            drawSphere(1.05f, 0.0f, -2.52f, 0.18f, 0.18f, 0.13f, floatArrayOf(0.72f,0.74f,0.76f,1f))
        }

        val xPositions = floatArrayOf(-2.75f, -0.92f, 0.92f, 2.75f)
        for (i in 0..3) drawCharacter(i, xPositions[i], t, scene, snow, sea, space, school)
        GLES20.glFinish()
        rgba.position(0)
        GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, rgba)
        rgba.position(0)
        for (y in 0 until height) {
            val destY = height - 1 - y
            for (x in 0 until width) {
                val index = (y * width + x) * 4
                val r = rgba.get(index).toInt() and 0xff
                val g = rgba.get(index + 1).toInt() and 0xff
                val b = rgba.get(index + 2).toInt() and 0xff
                val a = rgba.get(index + 3).toInt() and 0xff
                pixels[destY * width + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return pixels
    }

    private fun drawTree(x: Float, z: Float) {
        drawBox(x, 0.75f, z, 0.30f, 1.8f, 0.34f, floatArrayOf(0.43f,0.25f,0.13f,1f))
        drawSphere(x, 2.05f, z, 0.95f, 1.05f, 0.88f, floatArrayOf(0.13f,0.49f,0.23f,1f))
        drawSphere(x - 0.55f, 1.75f, z + 0.12f, 0.58f, 0.68f, 0.60f, floatArrayOf(0.18f,0.58f,0.27f,1f))
        drawSphere(x + 0.52f, 1.83f, z - 0.08f, 0.60f, 0.70f, 0.62f, floatArrayOf(0.16f,0.53f,0.24f,1f))
    }

    private fun drawCharacter(index: Int, x: Float, time: Float, scene: Int, snow: Boolean, sea: Boolean, space: Boolean, school: Boolean) {
        val phase = time * 5.2f + index * 1.3f
        val action = scene % 5
        val walk = if (action == 1 || action == 3) sin(phase) * 0.52f else sin(phase) * 0.10f
        val bounce = (sin(phase * 2f) + 1f) * if (action == 3) 0.12f else 0.045f
        val wave = sin(time * 3.1f + index) * 18f
        val leftArm = when (action) { 0 -> -62f - wave; 1 -> -28f - walk * 34f; 2 -> 48f; 3 -> -72f; else -> -18f }
        val rightArm = when (action) { 0 -> 62f + wave; 1 -> 28f + walk * 34f; 2 -> -68f; 3 -> 72f; else -> 18f }
        val skinColor = skin
        val shirt = when { snow -> floatArrayOf(0.88f, 0.92f, 0.98f, 1f); sea -> floatArrayOf(0.18f, 0.72f, 0.88f, 1f); space -> floatArrayOf(0.40f, 0.38f, 0.82f, 1f); school -> floatArrayOf(0.22f, 0.38f, 0.82f, 1f); else -> shirts[index] }
        // Feet and legs swing independently to create a visible walk cycle.
        drawSphere(x - 0.23f, 0.34f, 0.03f, 0.19f, 0.24f, 0.30f, dark, 0f, 0f, walk * 24f)
        drawSphere(x + 0.23f, 0.34f, 0.03f, 0.19f, 0.24f, 0.30f, dark, 0f, 0f, -walk * 24f)
        drawSphere(x - 0.22f, 0.72f + bounce, 0f, 0.17f, 0.52f, 0.18f, skinColor, 0f, 0f, walk * 28f)
        drawSphere(x + 0.22f, 0.72f + bounce, 0f, 0.17f, 0.52f, 0.18f, skinColor, 0f, 0f, -walk * 28f)
        drawSphere(x, 1.48f + bounce, 0f, 0.53f, 0.75f, 0.34f, shirt)
        // Arms lift and wave; every child has a slightly different rhythm.
        drawSphere(x - 0.67f, 1.52f + bounce, 0f, 0.18f, 0.60f, 0.19f, skinColor, 0f, 0f, leftArm)
        drawSphere(x + 0.67f, 1.52f + bounce, 0f, 0.18f, 0.60f, 0.19f, skinColor, 0f, 0f, rightArm)
        drawSphere(x - 0.70f, 1.03f + bounce, 0f, 0.20f, 0.20f, 0.20f, skinColor)
        drawSphere(x + 0.70f, 1.03f + bounce, 0f, 0.20f, 0.20f, 0.20f, skinColor)
        // Head, hair, eyes, pupils, cheeks and a mouth that opens during speech.
        drawSphere(x, 2.63f + bounce, 0.03f, 0.64f, 0.68f, 0.56f, skinColor)
        drawSphere(x, 2.99f + bounce, -0.02f, 0.66f, 0.40f, 0.58f, hair)
        drawSphere(x - 0.25f, 2.68f + bounce, 0.52f, 0.105f, 0.14f, 0.07f, white)
        drawSphere(x + 0.25f, 2.68f + bounce, 0.52f, 0.105f, 0.14f, 0.07f, white)
        drawSphere(x - 0.24f, 2.68f + bounce, 0.585f, 0.052f, 0.075f, 0.035f, dark)
        drawSphere(x + 0.24f, 2.68f + bounce, 0.585f, 0.052f, 0.075f, 0.035f, dark)
        drawSphere(x - 0.39f, 2.45f + bounce, 0.49f, 0.10f, 0.07f, 0.035f, floatArrayOf(1f,0.48f,0.51f,1f))
        drawSphere(x + 0.39f, 2.45f + bounce, 0.49f, 0.10f, 0.07f, 0.035f, floatArrayOf(1f,0.48f,0.51f,1f))
        val talking = if ((time * 3.8f + index * 0.7f) % 1f > 0.48f) 0.10f else 0.035f
        drawSphere(x, 2.39f + bounce, 0.555f, 0.12f, talking, 0.035f, mouth)
        if (index == 0) {
            // Hania's signature pink hair bows.
            drawSphere(x - 0.43f, 3.18f + bounce, 0.08f, 0.18f, 0.12f, 0.13f, floatArrayOf(1f,0.35f,0.58f,1f))
            drawSphere(x - 0.28f, 3.20f + bounce, 0.08f, 0.12f, 0.12f, 0.13f, floatArrayOf(1f,0.58f,0.72f,1f))
        } else if (index == 1) {
            drawSphere(x + 0.18f, 3.19f + bounce, 0.32f, 0.20f, 0.17f, 0.18f, hair)
        } else if (index == 2) {
            // Safwan's small curled baby-hair tuft.
            drawSphere(x, 3.27f + bounce, 0.04f, 0.14f, 0.19f, 0.14f, hair)
        } else {
            drawSphere(x, 2.98f + bounce, 0.52f, 0.48f, 0.09f, 0.07f, floatArrayOf(0.16f,0.55f,0.36f,1f))
        }
    }

    private fun drawSphere(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, color: FloatArray,
                           rx: Float = 0f, ry: Float = 0f, rz: Float = 0f) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        if (rx != 0f) Matrix.rotateM(model, 0, rx, 1f, 0f, 0f)
        if (ry != 0f) Matrix.rotateM(model, 0, ry, 0f, 1f, 0f)
        if (rz != 0f) Matrix.rotateM(model, 0, rz, 0f, 0f, 1f)
        Matrix.scaleM(model, 0, sx, sy, sz)
        drawMesh(sphere, model, color)
    }

    private fun drawBox(x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, color: FloatArray) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        Matrix.scaleM(model, 0, sx, sy, sz)
        drawMesh(cube, model, color)
    }

    private fun drawMesh(mesh: Mesh, transform: FloatArray, color: FloatArray) {
        Matrix.multiplyMM(mvp, 0, viewProjection, 0, transform, 0)
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(modelHandle, 1, false, transform, 0)
        GLES20.glUniform4fv(colorHandle, 1, color, 0)
        mesh.positions.position(0)
        GLES20.glEnableVertexAttribArray(positionHandle)
        GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 24, mesh.positions)
        mesh.normals.position(0)
        GLES20.glEnableVertexAttribArray(normalHandle)
        GLES20.glVertexAttribPointer(normalHandle, 3, GLES20.GL_FLOAT, false, 24, mesh.normals)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.vertexCount)
    }

    private data class Mesh(val positions: FloatBuffer, val normals: FloatBuffer, val vertexCount: Int)

    private fun makeSphere(latitudes: Int, longitudes: Int): Mesh {
        val values = ArrayList<Float>()
        fun vertex(lat: Int, lon: Int) {
            val phi = PI * lat.toDouble() / latitudes
            val theta = 2.0 * PI * lon.toDouble() / longitudes
            val x = (sin(phi) * cos(theta)).toFloat()
            val y = cos(phi).toFloat()
            val z = (sin(phi) * sin(theta)).toFloat()
            values.add(x); values.add(y); values.add(z)
            values.add(x); values.add(y); values.add(z)
        }
        for (lat in 0 until latitudes) for (lon in 0 until longitudes) {
            vertex(lat, lon); vertex(lat + 1, lon); vertex(lat, lon + 1)
            vertex(lat, lon + 1); vertex(lat + 1, lon); vertex(lat + 1, lon + 1)
        }
        return mesh(values)
    }

    private fun makeCube(): Mesh {
        val v = ArrayList<Float>()
        fun face(nx: Float, ny: Float, nz: Float, points: Array<FloatArray>) {
            val order = intArrayOf(0,1,2,0,2,3)
            for (i in order) {
                val p = points[i]
                v.add(p[0]); v.add(p[1]); v.add(p[2]); v.add(nx); v.add(ny); v.add(nz)
            }
        }
        face(0f,0f,1f, arrayOf(floatArrayOf(-.5f,-.5f,.5f),floatArrayOf(.5f,-.5f,.5f),floatArrayOf(.5f,.5f,.5f),floatArrayOf(-.5f,.5f,.5f)))
        face(0f,0f,-1f, arrayOf(floatArrayOf(.5f,-.5f,-.5f),floatArrayOf(-.5f,-.5f,-.5f),floatArrayOf(-.5f,.5f,-.5f),floatArrayOf(.5f,.5f,-.5f)))
        face(1f,0f,0f, arrayOf(floatArrayOf(.5f,-.5f,.5f),floatArrayOf(.5f,-.5f,-.5f),floatArrayOf(.5f,.5f,-.5f),floatArrayOf(.5f,.5f,.5f)))
        face(-1f,0f,0f, arrayOf(floatArrayOf(-.5f,-.5f,-.5f),floatArrayOf(-.5f,-.5f,.5f),floatArrayOf(-.5f,.5f,.5f),floatArrayOf(-.5f,.5f,-.5f)))
        face(0f,1f,0f, arrayOf(floatArrayOf(-.5f,.5f,.5f),floatArrayOf(.5f,.5f,.5f),floatArrayOf(.5f,.5f,-.5f),floatArrayOf(-.5f,.5f,-.5f)))
        face(0f,-1f,0f, arrayOf(floatArrayOf(-.5f,-.5f,-.5f),floatArrayOf(.5f,-.5f,-.5f),floatArrayOf(.5f,-.5f,.5f),floatArrayOf(-.5f,-.5f,.5f)))
        return mesh(v)
    }

    private fun mesh(values: List<Float>): Mesh {
        val packed = FloatArray(values.size) { values[it] }
        val positions = ByteBuffer.allocateDirect(packed.size / 2 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val normals = ByteBuffer.allocateDirect(packed.size / 2 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        var i = 0
        while (i < packed.size) {
            positions.put(packed[i]); positions.put(packed[i + 1]); positions.put(packed[i + 2])
            normals.put(packed[i + 3]); normals.put(packed[i + 4]); normals.put(packed[i + 5])
            i += 6
        }
        positions.position(0); normals.position(0)
        return Mesh(positions, normals, packed.size / 6)
    }

    private fun createProgram(vertex: String, fragment: String): Int {
        fun compile(type: Int, source: String): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            val status = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
            if (status[0] == 0) {
                val log = GLES20.glGetShaderInfoLog(shader)
                GLES20.glDeleteShader(shader)
                throw IllegalStateException("3D shader error: $log")
            }
            return shader
        }
        val vs = compile(GLES20.GL_VERTEX_SHADER, vertex)
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, fragment)
        val linked = GLES20.glCreateProgram()
        GLES20.glAttachShader(linked, vs); GLES20.glAttachShader(linked, fs)
        GLES20.glLinkProgram(linked)
        val status = IntArray(1)
        GLES20.glGetProgramiv(linked, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vs); GLES20.glDeleteShader(fs)
        if (status[0] == 0) throw IllegalStateException("Could not link 3D shaders: " + GLES20.glGetProgramInfoLog(linked))
        return linked
    }

    override fun close() {
        if (display != EGL14.EGL_NO_DISPLAY) {
            try { GLES20.glDeleteProgram(program) } catch (_: Exception) {}
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            EGL14.eglTerminate(display)
        }
        display = EGL14.EGL_NO_DISPLAY
        surface = EGL14.EGL_NO_SURFACE
        context = EGL14.EGL_NO_CONTEXT
    }

    private companion object {
        const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec3 aNormal;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            varying vec3 vNormal;
            void main() {
                gl_Position = uMvp * aPosition;
                vNormal = normalize(mat3(uModel) * aNormal);
            }
        """
        const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec4 uColor;
            uniform vec3 uLight;
            varying vec3 vNormal;
            void main() {
                float diffuse = max(dot(normalize(vNormal), normalize(uLight)), 0.0);
                float shade = 0.48 + diffuse * 0.52;
                gl_FragColor = vec4(uColor.rgb * shade, uColor.a);
            }
        """
    }
}
