package com.udav2.mobile.ui.components

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.udav2.mobile.model.ReliefMaterial
import com.udav2.mobile.ui.theme.StudioBorder
import com.udav2.mobile.ui.theme.StudioSurface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun Relief3DView(
    heightMap: FloatArray,
    mapWidth: Int,
    mapHeight: Int,
    material: ReliefMaterial,
    lightAngleDeg: Float,
    reliefDepthRatio: Float, // e.g., reliefDepthMm / widthMm
    versionKey: Int,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(StudioSurface)
            .border(1.dp, StudioBorder, RoundedCornerShape(16.dp))
    ) {
        AndroidView(
            factory = { ctx ->
                ReliefGLSurfaceView(ctx).apply {
                    updateRelief(heightMap, mapWidth, mapHeight, material, lightAngleDeg, reliefDepthRatio, versionKey)
                }
            },
            update = { view ->
                view.updateRelief(heightMap, mapWidth, mapHeight, material, lightAngleDeg, reliefDepthRatio, versionKey)
            },
            modifier = Modifier.fillMaxSize()
        )

        Text(
            text = "3D ORBIT • DRAG TO ROTATE • PINCH TO ZOOM",
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

private class ReliefGLSurfaceView(context: Context) : GLSurfaceView(context) {
    private val renderer = ReliefRenderer()
    private var prevX = 0f
    private var prevY = 0f
    private var isScaling = false
    private var lastTapMs = 0L

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                isScaling = true
                return true
            }
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                renderer.zoom = (renderer.zoom * detector.scaleFactor).coerceIn(0.65f, 2.8f)
                requestRender()
                return true
            }
            override fun onScaleEnd(detector: ScaleGestureDetector) {
                isScaling = false
            }
        }
    )

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun updateRelief(
        heightMap: FloatArray,
        w: Int,
        h: Int,
        material: ReliefMaterial,
        lightAngleDeg: Float,
        depthRatio: Float,
        versionKey: Int
    ) {
        val matChanged = renderer.material != material ||
            renderer.lightAngleDeg != lightAngleDeg ||
            renderer.depthRatio != depthRatio
        renderer.material = material
        renderer.lightAngleDeg = lightAngleDeg
        renderer.depthRatio = depthRatio
        if (renderer.lastVersionKey != versionKey) {
            renderer.lastVersionKey = versionKey
            val copy = heightMap.copyOf()
            queueEvent {
                renderer.uploadMesh(copy, w, h, depthRatio)
                requestRender()
            }
        } else if (matChanged) {
            queueEvent {
                renderer.rebuildZScaleIfNeeded(depthRatio)
                requestRender()
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                prevX = event.x
                prevY = event.y
                val now = System.currentTimeMillis()
                if (now - lastTapMs < 280L) {
                    // Double-tap resets orbit camera
                    renderer.rotX = -22f
                    renderer.rotY = 18f
                    renderer.zoom = 1.0f
                    requestRender()
                }
                lastTapMs = now
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isScaling && event.pointerCount == 1) {
                    val dx = event.x - prevX
                    val dy = event.y - prevY
                    renderer.rotY = (renderer.rotY + dx * 0.42f).coerceIn(-75f, 75f)
                    renderer.rotX = (renderer.rotX + dy * 0.42f).coerceIn(-75f, 75f)
                    prevX = event.x
                    prevY = event.y
                    requestRender()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
}

private class ReliefRenderer : GLSurfaceView.Renderer {

    @Volatile var rotX = -22f
    @Volatile var rotY = 18f
    @Volatile var zoom = 1.0f
    @Volatile var material = ReliefMaterial.WALNUT
    @Volatile var lightAngleDeg = 38f
    @Volatile var depthRatio = 0.08f
    @Volatile var lastVersionKey = -1

    private var program = 0
    private var posHandle = 0
    private var normHandle = 0
    private var heightHandle = 0
    private var mvpHandle = 0
    private var mvHandle = 0
    private var lightDirHandle = 0
    private var baseColorHandle = 0
    private var specHandle = 0
    private var woodGrainHandle = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var vertexBuffer: FloatBuffer? = null
    private var indexBuffer: ShortBuffer? = null
    private var indexCount = 0

    // Keep last mesh data so changing reliefDepthMm updates 3D extrusion instantaneously
    private var cachedHeightMap: FloatArray? = null
    private var cachedW = 0
    private var cachedH = 0
    private var builtDepthRatio = -1f

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.055f, 0.065f, 0.095f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)

        val vs = """
            uniform mat4 uMVP;
            uniform mat4 uMV;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute float aHeight;
            varying vec3 vNormal;
            varying vec3 vPos;
            varying vec2 vUv;
            varying float vHeight;
            void main() {
                gl_Position = uMVP * vec4(aPosition, 1.0);
                vPos = (uMV * vec4(aPosition, 1.0)).xyz;
                vNormal = normalize(mat3(uMV) * aNormal);
                vUv = aPosition.xy;
                vHeight = aHeight;
            }
        """.trimIndent()

        val fs = """
            precision mediump float;
            uniform vec3 uLightDir;
            uniform vec3 uBaseColor;
            uniform vec2 uSpecParams;
            uniform float uWoodGrain;
            varying vec3 vNormal;
            varying vec3 vPos;
            varying vec2 vUv;
            varying float vHeight;
            void main() {
                vec3 N = normalize(vNormal);
                if (!gl_FrontFacing) N = -N;
                vec3 L = normalize(uLightDir);
                vec3 V = normalize(-vPos);
                vec3 H = normalize(L + V);

                float ndotl = max(dot(N, L), 0.0);
                float fill = max(dot(N, normalize(vec3(-L.x, -L.y * 0.5, 0.55))), 0.0) * 0.22;
                float spec = pow(max(dot(N, H), 0.0), uSpecParams.y) * uSpecParams.x * step(0.01, ndotl);
                float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0) * 0.14;

                vec3 albedo = uBaseColor;
                if (uWoodGrain > 0.5) {
                    float grain = sin(vUv.y * 55.0 + sin(vUv.x * 7.0 + vHeight * 14.0) * 2.2) * 0.5 + 0.5;
                    albedo *= (0.88 + 0.20 * grain);
                }

                float ao = 0.65 + 0.35 * vHeight;
                vec3 color = albedo * (0.20 * ao + (ndotl * 0.85 + fill) * ao) + vec3(spec) + albedo * rim;
                gl_FragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
            }
        """.trimIndent()

        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vs)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fs)
        program = GLES20.glCreateProgram().also { p ->
            GLES20.glAttachShader(p, vShader)
            GLES20.glAttachShader(p, fShader)
            GLES20.glLinkProgram(p)
        }

        posHandle = GLES20.glGetAttribLocation(program, "aPosition")
        normHandle = GLES20.glGetAttribLocation(program, "aNormal")
        heightHandle = GLES20.glGetAttribLocation(program, "aHeight")
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVP")
        mvHandle = GLES20.glGetUniformLocation(program, "uMV")
        lightDirHandle = GLES20.glGetUniformLocation(program, "uLightDir")
        baseColorHandle = GLES20.glGetUniformLocation(program, "uBaseColor")
        specHandle = GLES20.glGetUniformLocation(program, "uSpecParams")
        woodGrainHandle = GLES20.glGetUniformLocation(program, "uWoodGrain")

        cachedHeightMap?.let { uploadMesh(it, cachedW, cachedH, depthRatio) }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 38f, aspect, 0.1f, 20f)
    }

    fun rebuildZScaleIfNeeded(newDepthRatio: Float) {
        if (kotlin.math.abs(newDepthRatio - builtDepthRatio) > 0.004f) {
            cachedHeightMap?.let { uploadMesh(it, cachedW, cachedH, newDepthRatio) }
        }
    }

    fun uploadMesh(heightMap: FloatArray, srcW: Int, srcH: Int, ratio: Float) {
        cachedHeightMap = heightMap
        cachedW = srcW
        cachedH = srcH
        builtDepthRatio = ratio

        // Keep vertex count <= 32,400 so indices stay strictly positive signed Shorts (0..32767)
        val maxGrid = 176
        val aspect = srcW.toFloat() / srcH.coerceAtLeast(1).toFloat()
        val gx: Int
        val gy: Int
        if (aspect >= 1f) {
            gx = min(srcW, maxGrid).coerceAtLeast(16)
            gy = (gx / aspect).roundToInt().coerceIn(16, maxGrid)
        } else {
            gy = min(srcH, maxGrid).coerceAtLeast(16)
            gx = (gy * aspect).roundToInt().coerceIn(16, maxGrid)
        }

        val halfW = if (aspect >= 1f) 1.0f else aspect
        val halfH = if (aspect >= 1f) 1.0f / aspect else 1.0f
        // Exaggerate visual Z slightly for clear CNC inspection while staying proportional to mm ratio
        val zAmplitude = (ratio * 2.4f).coerceIn(0.10f, 0.55f)

        val gridZ = FloatArray(gx * gy)
        val scaleX = (srcW - 1).toFloat() / (gx - 1)
        val scaleY = (srcH - 1).toFloat() / (gy - 1)
        for (y in 0 until gy) {
            val sy = (y * scaleY).toInt().coerceIn(0, srcH - 1)
            val sRow = sy * srcW
            val dRow = y * gx
            for (x in 0 until gx) {
                val sx = (x * scaleX).toInt().coerceIn(0, srcW - 1)
                gridZ[dRow + x] = heightMap[sRow + sx]
            }
        }

        // Interleaved vertex buffer: pos(3) + norm(3) + height(1) = 7 floats per vertex
        val floatsPerVert = 7
        val verts = FloatArray(gx * gy * floatsPerVert)
        val stepX = (2f * halfW) / (gx - 1)
        val stepY = (2f * halfH) / (gy - 1)

        var vOff = 0
        for (y in 0 until gy) {
            val py = halfH - y * stepY
            val ym = max(0, y - 1) * gx
            val y0 = y * gx
            val yp = min(gy - 1, y + 1) * gx
            for (x in 0 until gx) {
                val px = -halfW + x * stepX
                val hVal = gridZ[y0 + x]
                val pz = hVal * zAmplitude

                val xm = max(0, x - 1)
                val xp = min(gx - 1, x + 1)
                val dzdx = (gridZ[y0 + xp] - gridZ[y0 + xm]) * zAmplitude / (2f * stepX)
                val dzdy = (gridZ[ym + x] - gridZ[yp + x]) * zAmplitude / (2f * stepY)

                var nx = -dzdx
                var ny = -dzdy
                var nz = 1f
                val invLen = 1f / sqrt(nx * nx + ny * ny + nz * nz)
                nx *= invLen; ny *= invLen; nz *= invLen

                verts[vOff++] = px
                verts[vOff++] = py
                verts[vOff++] = pz
                verts[vOff++] = nx
                verts[vOff++] = ny
                verts[vOff++] = nz
                verts[vOff++] = hVal
            }
        }

        val triCount = (gx - 1) * (gy - 1) * 2
        val indices = ShortArray(triCount * 3)
        var iOff = 0
        for (y in 0 until gy - 1) {
            val r0 = y * gx
            val r1 = (y + 1) * gx
            for (x in 0 until gx - 1) {
                val tl = (r0 + x).toShort()
                val tr = (r0 + x + 1).toShort()
                val bl = (r1 + x).toShort()
                val br = (r1 + x + 1).toShort()
                indices[iOff++] = tl
                indices[iOff++] = bl
                indices[iOff++] = tr
                indices[iOff++] = tr
                indices[iOff++] = bl
                indices[iOff++] = br
            }
        }

        vertexBuffer = ByteBuffer.allocateDirect(verts.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(verts); position(0) }

        indexBuffer = ByteBuffer.allocateDirect(indices.size * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()
            .apply { put(indices); position(0) }
        indexCount = indices.size
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val vb = vertexBuffer ?: return
        val ib = indexBuffer ?: return
        if (program == 0 || indexCount == 0) return

        GLES20.glUseProgram(program)

        val camDist = 3.25f / zoom
        Matrix.setLookAtM(viewMatrix, 0, 0f, 0f, camDist, 0f, 0f, 0f, 0f, 1f, 0f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.rotateM(modelMatrix, 0, rotX, 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, rotY, 0f, 1f, 0f)
        Matrix.multiplyMM(mvMatrix, 0, viewMatrix, 0, modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, mvMatrix, 0)

        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(mvHandle, 1, false, mvMatrix, 0)

        val rad = lightAngleDeg * (PI / 180.0)
        val lx = (cos(rad) * 0.80).toFloat()
        val ly = (sin(rad) * 0.80).toFloat()
        val lz = 0.60f
        GLES20.glUniform3f(lightDirHandle, lx, ly, lz)

        val mat = material
        GLES20.glUniform3f(baseColorHandle, mat.baseR, mat.baseG, mat.baseB)
        GLES20.glUniform2f(specHandle, mat.specStrength, mat.shininess)
        val isWood = if (mat == ReliefMaterial.WALNUT || mat == ReliefMaterial.OAK) 1f else 0f
        GLES20.glUniform1f(woodGrainHandle, isWood)

        val stride = 7 * 4
        vb.position(0)
        GLES20.glEnableVertexAttribArray(posHandle)
        GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, stride, vb)

        vb.position(3)
        GLES20.glEnableVertexAttribArray(normHandle)
        GLES20.glVertexAttribPointer(normHandle, 3, GLES20.GL_FLOAT, false, stride, vb)

        vb.position(6)
        GLES20.glEnableVertexAttribArray(heightHandle)
        GLES20.glVertexAttribPointer(heightHandle, 1, GLES20.GL_FLOAT, false, stride, vb)

        ib.position(0)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, ib)

        GLES20.glDisableVertexAttribArray(posHandle)
        GLES20.glDisableVertexAttribArray(normHandle)
        GLES20.glDisableVertexAttribArray(heightHandle)
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }
}
