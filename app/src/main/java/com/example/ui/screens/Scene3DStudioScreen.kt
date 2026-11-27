package com.example.ui.screens

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

enum class Scene3DModelPreset(val label: String) {
    QUANTUM_CORE("Quantum Core"),
    SATELLITE("Orbital Probe"),
    CRYSTAL_MONOLITH("Aether Prism")
}

@Composable
fun Scene3DStudioScreen(
    showMenuButton: Boolean,
    onOpenDrawer: () -> Unit,
    onBackToChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBackToChat() }

    var selectedPreset by remember { mutableStateOf(Scene3DModelPreset.QUANTUM_CORE) }
    var autoRotate by remember { mutableStateOf(true) }
    var wireframe by remember { mutableStateOf(false) }
    var glViewRef by remember { mutableStateOf<AetherGLSurfaceView?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, glViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> glViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> glViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF070B14))
    ) {
        AndroidView(
            factory = { ctx ->
                AetherGLSurfaceView(ctx).also { view ->
                    view.setPreset(selectedPreset)
                    view.setAutoRotate(autoRotate)
                    view.setWireframe(wireframe)
                    glViewRef = view
                }
            },
            update = { view ->
                view.setPreset(selectedPreset)
                view.setAutoRotate(autoRotate)
                view.setWireframe(wireframe)
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("scene_3d_gl_canvas")
        )

        // Minimal translucent top bar overlay
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showMenuButton) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xCC0F172A),
                        border = BorderStroke(1.dp, Color(0x4438BDF8))
                    ) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.testTag("scene_3d_drawer")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Menu,
                                contentDescription = "Open navigation drawer",
                                tint = Color.White
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xCC0F172A),
                    border = BorderStroke(1.dp, Color(0x4438BDF8))
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                        Text(
                            text = "3D Studio • OpenGL ES",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White
                        )
                        Text(
                            text = "Drag to orbit • Pinch to zoom",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF93C5FD)
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xCC0F172A),
                    border = BorderStroke(1.dp, Color(0x4438BDF8))
                ) {
                    IconButton(
                        onClick = { autoRotate = !autoRotate },
                        modifier = Modifier.testTag("scene_3d_rotate_toggle")
                    ) {
                        Icon(
                            imageVector = if (autoRotate) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (autoRotate) "Pause auto-orbit" else "Resume auto-orbit",
                            tint = if (autoRotate) Color(0xFF38BDF8) else Color.White
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xCC0F172A),
                    border = BorderStroke(1.dp, Color(0x4438BDF8))
                ) {
                    IconButton(
                        onClick = { wireframe = !wireframe },
                        modifier = Modifier.testTag("scene_3d_wireframe_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GridOn,
                            contentDescription = "Toggle wireframe",
                            tint = if (wireframe) Color(0xFF38BDF8) else Color.White
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xCC0F172A),
                    border = BorderStroke(1.dp, Color(0x4438BDF8))
                ) {
                    IconButton(
                        onClick = { glViewRef?.resetCamera() },
                        modifier = Modifier.testTag("scene_3d_reset_camera")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CenterFocusStrong,
                            contentDescription = "Reset camera",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        // Compact floating preset selector dock (well under 15% of viewport)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xD90F172A),
            border = BorderStroke(1.dp, Color(0x5538BDF8)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Scene3DModelPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = selectedPreset == preset,
                        onClick = { selectedPreset = preset },
                        label = {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF1D4ED8),
                            selectedLabelColor = Color.White,
                            labelColor = Color(0xFFCBD5E1)
                        ),
                        modifier = Modifier.testTag("scene_3d_preset_${preset.name.lowercase()}")
                    )
                }
            }
        }
    }
}

private class AetherGLSurfaceView(context: Context) : GLSurfaceView(context) {
    private val renderer: AetherSceneRenderer
    private var lastX = 0f
    private var lastY = 0f
    private var lastPinchDist = 0f

    init {
        setEGLContextClientVersion(2)
        renderer = AetherSceneRenderer()
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun setPreset(preset: Scene3DModelPreset) {
        queueEvent { renderer.currentPreset = preset }
    }

    fun setAutoRotate(enabled: Boolean) {
        queueEvent { renderer.autoRotate = enabled }
    }

    fun setWireframe(enabled: Boolean) {
        queueEvent { renderer.wireframeMode = enabled }
    }

    fun resetCamera() {
        queueEvent { renderer.resetCamera() }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) {
                    lastPinchDist = pointerDistance(event)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    val dist = pointerDistance(event)
                    if (lastPinchDist > 0f) {
                        val delta = (lastPinchDist - dist) * 0.015f
                        queueEvent { renderer.adjustDistance(delta) }
                    }
                    lastPinchDist = dist
                } else {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    lastX = event.x
                    lastY = event.y
                    queueEvent { renderer.addOrbitVelocity(dx * 0.35f, dy * 0.25f) }
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                lastPinchDist = 0f
            }
        }
        return true
    }

    private fun pointerDistance(event: MotionEvent): Float {
        val dx = event.getX(0) - event.getX(1)
        val dy = event.getY(0) - event.getY(1)
        return hypot(dx, dy)
    }
}

private data class MeshPart(
    val vertexBuffer: FloatBuffer,
    val vertexCount: Int,
    val baseColor: FloatArray,
    val emissiveFactor: Float = 0.0f
)

private class AetherSceneRenderer : GLSurfaceView.Renderer {
    @Volatile var currentPreset: Scene3DModelPreset = Scene3DModelPreset.QUANTUM_CORE
    @Volatile var autoRotate: Boolean = true
    @Volatile var wireframeMode: Boolean = false

    private var program = 0
    private var uMvpLoc = 0
    private var uModelLoc = 0
    private var uNormalMatLoc = 0
    private var uColorLoc = 0
    private var uEmissiveLoc = 0
    private var uCamPosLoc = 0
    private var aPosLoc = 0
    private var aNormalLoc = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val tempMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val normalMatrix = FloatArray(9)

    private var yawDeg = 28f
    private var pitchDeg = 18f
    private var distance = 5.4f
    private var yawVel = 0f
    private var pitchVel = 0f
    private var animPhase = 0f

    private lateinit var floorGridMesh: MeshPart
    private lateinit var coreSphereMesh: MeshPart
    private lateinit var ringTorusMesh: MeshPart
    private lateinit var ringTorus2Mesh: MeshPart
    private lateinit var hubBoxMesh: MeshPart
    private lateinit var solarPanelLeft: MeshPart
    private lateinit var solarPanelRight: MeshPart
    private lateinit var dishConeMesh: MeshPart
    private lateinit var crystalPrismMesh: MeshPart
    private lateinit var haloOrbitMesh: MeshPart

    fun resetCamera() {
        yawDeg = 28f
        pitchDeg = 18f
        distance = 5.4f
        yawVel = 0f
        pitchVel = 0f
    }

    fun addOrbitVelocity(dx: Float, dy: Float) {
        yawVel += dx
        pitchVel += dy
    }

    fun adjustDistance(delta: Float) {
        distance = (distance + delta).coerceIn(2.6f, 11.0f)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.028f, 0.043f, 0.078f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)

        program = buildShaderProgram()
        uMvpLoc = GLES20.glGetUniformLocation(program, "uMvp")
        uModelLoc = GLES20.glGetUniformLocation(program, "uModel")
        uNormalMatLoc = GLES20.glGetUniformLocation(program, "uNormalMat")
        uColorLoc = GLES20.glGetUniformLocation(program, "uBaseColor")
        uEmissiveLoc = GLES20.glGetUniformLocation(program, "uEmissive")
        uCamPosLoc = GLES20.glGetUniformLocation(program, "uCamPos")
        aPosLoc = GLES20.glGetAttribLocation(program, "aPos")
        aNormalLoc = GLES20.glGetAttribLocation(program, "aNormal")

        floorGridMesh = buildGroundDiskMesh(radius = 4.6f, segments = 36, color = floatArrayOf(0.11f, 0.16f, 0.25f))
        coreSphereMesh = buildSphereMesh(radius = 0.72f, stacks = 18, slices = 28, color = floatArrayOf(0.22f, 0.74f, 0.97f), emissive = 0.45f)
        ringTorusMesh = buildTorusMesh(majorR = 1.38f, minorR = 0.08f, majorSeg = 42, minorSeg = 14, color = floatArrayOf(0.55f, 0.36f, 0.96f), emissive = 0.2f)
        ringTorus2Mesh = buildTorusMesh(majorR = 1.75f, minorR = 0.06f, majorSeg = 42, minorSeg = 14, color = floatArrayOf(0.96f, 0.72f, 0.28f), emissive = 0.25f)
        hubBoxMesh = buildBoxMesh(sx = 0.78f, sy = 0.96f, sz = 0.78f, color = floatArrayOf(0.82f, 0.86f, 0.94f), emissive = 0.05f)
        solarPanelLeft = buildBoxMesh(sx = 1.45f, sy = 0.04f, sz = 0.62f, color = floatArrayOf(0.12f, 0.34f, 0.78f), emissive = 0.15f)
        solarPanelRight = buildBoxMesh(sx = 1.45f, sy = 0.04f, sz = 0.62f, color = floatArrayOf(0.12f, 0.34f, 0.78f), emissive = 0.15f)
        dishConeMesh = buildPyramidOrConeMesh(radius = 0.42f, height = 0.48f, sides = 20, color = floatArrayOf(0.95f, 0.96f, 1.0f), emissive = 0.1f)
        crystalPrismMesh = buildOctahedronCrystalMesh(radius = 0.95f, height = 1.65f, color = floatArrayOf(0.18f, 0.85f, 0.76f), emissive = 0.35f)
        haloOrbitMesh = buildTorusMesh(majorR = 1.35f, minorR = 0.045f, majorSeg = 36, minorSeg = 12, color = floatArrayOf(0.38f, 0.78f, 1.0f), emissive = 0.4f)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 48f, aspect, 0.1f, 60f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glUseProgram(program)

        yawDeg += yawVel
        pitchDeg = (pitchDeg + pitchVel).coerceIn(-68f, 75f)
        yawVel *= 0.86f
        pitchVel *= 0.86f
        if (autoRotate) {
            yawDeg += 0.32f
        }
        animPhase += 0.03f

        val radYaw = Math.toRadians(yawDeg.toDouble())
        val radPitch = Math.toRadians(pitchDeg.toDouble())
        val eyeX = (distance * cos(radPitch) * sin(radYaw)).toFloat()
        val eyeY = (distance * sin(radPitch)).toFloat()
        val eyeZ = (distance * cos(radPitch) * cos(radYaw)).toFloat()
        Matrix.setLookAtM(viewMatrix, 0, eyeX, eyeY, eyeZ, 0f, 0.1f, 0f, 0f, 1f, 0f)
        GLES20.glUniform3f(uCamPosLoc, eyeX, eyeY, eyeZ)

        // Draw grounded stage plinth underneath model
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, -1.65f, 0f)
        drawPart(floorGridMesh, forceLines = true)

        when (currentPreset) {
            Scene3DModelPreset.QUANTUM_CORE -> {
                val bob = sin(animPhase) * 0.08f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, 0f, bob, 0f)
                Matrix.rotateM(modelMatrix, 0, animPhase * 28f, 0f, 1f, 0f)
                drawPart(coreSphereMesh)

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, 0f, bob, 0f)
                Matrix.rotateM(modelMatrix, 0, animPhase * 45f, 1f, 0.4f, 0.2f)
                drawPart(ringTorusMesh)

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, 0f, bob, 0f)
                Matrix.rotateM(modelMatrix, 0, -animPhase * 34f, 0.3f, 1f, 0.7f)
                drawPart(ringTorus2Mesh)
            }

            Scene3DModelPreset.SATELLITE -> {
                val floatY = sin(animPhase * 0.9f) * 0.06f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, 0f, floatY, 0f)
                Matrix.rotateM(modelMatrix, 0, 14f, 0f, 0f, 1f)
                drawPart(hubBoxMesh)

                // Left & Right solar wings
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, 0f, floatY, 0f)
                Matrix.rotateM(modelMatrix, 0, 14f, 0f, 0f, 1f)
                Matrix.translateM(modelMatrix, 0, -1.32f, 0f, 0f)
                Matrix.rotateM(modelMatrix, 0, sin(animPhase * 0.6f) * 16f, 1f, 0f, 0f)
                drawPart(solarPanelLeft)

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, 0f, floatY, 0f)
                Matrix.rotateM(modelMatrix, 0, 14f, 0f, 0f, 1f)
                Matrix.translateM(modelMatrix, 0, 1.32f, 0f, 0f)
                Matrix.rotateM(modelMatrix, 0, sin(animPhase * 0.6f) * 16f, 1f, 0f, 0f)
                drawPart(solarPanelRight)

                // Top comms dish + glowing core beacon
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, 0f, floatY, 0f)
                Matrix.rotateM(modelMatrix, 0, 14f, 0f, 0f, 1f)
                Matrix.translateM(modelMatrix, 0, 0f, 0.72f, 0f)
                drawPart(dishConeMesh)

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, 0f, floatY - 0.65f, 0f)
                Matrix.scaleM(modelMatrix, 0, 0.35f, 0.35f, 0.35f)
                drawPart(coreSphereMesh)
            }

            Scene3DModelPreset.CRYSTAL_MONOLITH -> {
                val bob = sin(animPhase) * 0.09f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, 0f, bob, 0f)
                Matrix.rotateM(modelMatrix, 0, animPhase * 24f, 0f, 1f, 0f)
                drawPart(crystalPrismMesh)

                // 3 orbiting satellite nodes
                for (i in 0 until 3) {
                    val ang = animPhase * 1.4f + i * (2.094f)
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, cos(ang) * 1.45f, sin(animPhase + i) * 0.25f, sin(ang) * 1.45f)
                    Matrix.scaleM(modelMatrix, 0, 0.22f, 0.22f, 0.22f)
                    drawPart(coreSphereMesh)
                }

                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.rotateM(modelMatrix, 0, 72f, 1f, 0.2f, 0f)
                drawPart(haloOrbitMesh)
            }
        }
    }

    private fun drawPart(part: MeshPart, forceLines: Boolean = false) {
        Matrix.multiplyMM(tempMatrix, 0, viewMatrix, 0, modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projMatrix, 0, tempMatrix, 0)

        normalMatrix[0] = modelMatrix[0]; normalMatrix[1] = modelMatrix[1]; normalMatrix[2] = modelMatrix[2]
        normalMatrix[3] = modelMatrix[4]; normalMatrix[4] = modelMatrix[5]; normalMatrix[5] = modelMatrix[6]
        normalMatrix[6] = modelMatrix[8]; normalMatrix[7] = modelMatrix[9]; normalMatrix[8] = modelMatrix[10]

        GLES20.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix3fv(uNormalMatLoc, 1, false, normalMatrix, 0)
        GLES20.glUniform3fv(uColorLoc, 1, part.baseColor, 0)
        GLES20.glUniform1f(uEmissiveLoc, part.emissiveFactor)

        part.vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(aPosLoc)
        GLES20.glVertexAttribPointer(aPosLoc, 3, GLES20.GL_FLOAT, false, 24, part.vertexBuffer)

        part.vertexBuffer.position(3)
        GLES20.glEnableVertexAttribArray(aNormalLoc)
        GLES20.glVertexAttribPointer(aNormalLoc, 3, GLES20.GL_FLOAT, false, 24, part.vertexBuffer)

        val mode = if (forceLines || wireframeMode) GLES20.GL_LINES else GLES20.GL_TRIANGLES
        GLES20.glDrawArrays(mode, 0, part.vertexCount)

        GLES20.glDisableVertexAttribArray(aPosLoc)
        GLES20.glDisableVertexAttribArray(aNormalLoc)
    }

    private fun buildShaderProgram(): Int {
        val vsh = """
            uniform mat4 uMvp;
            uniform mat4 uModel;
            uniform mat3 uNormalMat;
            attribute vec3 aPos;
            attribute vec3 aNormal;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            void main() {
                vWorldPos = (uModel * vec4(aPos, 1.0)).xyz;
                vNormal = normalize(uNormalMat * aNormal);
                gl_Position = uMvp * vec4(aPos, 1.0);
            }
        """.trimIndent()
        val fsh = """
            precision mediump float;
            uniform vec3 uBaseColor;
            uniform float uEmissive;
            uniform vec3 uCamPos;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 lightDir = normalize(vec3(0.6, 0.9, 0.5));
                vec3 viewDir = normalize(uCamPos - vWorldPos);
                float diff = max(dot(n, lightDir), 0.0);
                float hemi = 0.5 + 0.5 * n.y;
                vec3 halfVec = normalize(lightDir + viewDir);
                float spec = pow(max(dot(n, halfVec), 0.0), 28.0) * 0.45;
                vec3 ambient = mix(vec3(0.06, 0.08, 0.14), vec3(0.22, 0.28, 0.42), hemi);
                vec3 lit = uBaseColor * (ambient + diff * 0.85 + uEmissive) + vec3(spec);
                float dist = length(uCamPos - vWorldPos);
                float fog = clamp((dist - 7.5) / 14.0, 0.0, 1.0);
                vec3 fogColor = vec3(0.028, 0.043, 0.078);
                gl_FragColor = vec4(mix(lit, fogColor, fog), 1.0);
            }
        """.trimIndent()
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsh)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsh)
        return GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
        }
    }

    private fun compileShader(type: Int, code: String): Int {
        return GLES20.glCreateShader(type).also { s ->
            GLES20.glShaderSource(s, code)
            GLES20.glCompileShader(s)
        }
    }

    private fun toMeshPart(data: FloatArray, color: FloatArray, emissive: Float): MeshPart {
        val buf = ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }
        return MeshPart(buf, data.size / 6, color, emissive)
    }

    private fun addTri(
        out: MutableList<Float>,
        ax: Float, ay: Float, az: Float, anx: Float, any: Float, anz: Float,
        bx: Float, by: Float, bz: Float, bnx: Float, bny: Float, bnz: Float,
        cx: Float, cy: Float, cz: Float, cnx: Float, cny: Float, cnz: Float
    ) {
        out.addAll(listOf(ax, ay, az, anx, any, anz, bx, by, bz, bnx, bny, bnz, cx, cy, cz, cnx, cny, cnz))
    }

    private fun buildSphereMesh(radius: Float, stacks: Int, slices: Int, color: FloatArray, emissive: Float): MeshPart {
        val verts = mutableListOf<Float>()
        for (i in 0 until stacks) {
            val lat0 = PI * (-0.5 + i.toDouble() / stacks)
            val lat1 = PI * (-0.5 + (i + 1).toDouble() / stacks)
            val y0 = sin(lat0).toFloat()
            val r0 = cos(lat0).toFloat()
            val y1 = sin(lat1).toFloat()
            val r1 = cos(lat1).toFloat()
            for (j in 0 until slices) {
                val lng0 = 2 * PI * j.toDouble() / slices
                val lng1 = 2 * PI * (j + 1).toDouble() / slices
                val x0 = cos(lng0).toFloat(); val z0 = sin(lng0).toFloat()
                val x1 = cos(lng1).toFloat(); val z1 = sin(lng1).toFloat()
                val ax = r0 * x0; val ay = y0; val az = r0 * z0
                val bx = r1 * x0; val by = y1; val bz = r1 * z0
                val cx = r1 * x1; val cy = y1; val cz = r1 * z1
                val dx = r0 * x1; val dy = y0; val dz = r0 * z1
                addTri(verts, ax * radius, ay * radius, az * radius, ax, ay, az, bx * radius, by * radius, bz * radius, bx, by, bz, cx * radius, cy * radius, cz * radius, cx, cy, cz)
                addTri(verts, ax * radius, ay * radius, az * radius, ax, ay, az, cx * radius, cy * radius, cz * radius, cx, cy, cz, dx * radius, dy * radius, dz * radius, dx, dy, dz)
            }
        }
        return toMeshPart(verts.toFloatArray(), color, emissive)
    }

    private fun buildTorusMesh(majorR: Float, minorR: Float, majorSeg: Int, minorSeg: Int, color: FloatArray, emissive: Float): MeshPart {
        val verts = mutableListOf<Float>()
        fun point(u: Double, v: Double): FloatArray {
            val cu = cos(u).toFloat(); val su = sin(u).toFloat()
            val cv = cos(v).toFloat(); val sv = sin(v).toFloat()
            val r = majorR + minorR * cv
            return floatArrayOf(r * cu, minorR * sv, r * su, cv * cu, sv, cv * su)
        }
        for (i in 0 until majorSeg) {
            val u0 = 2 * PI * i / majorSeg
            val u1 = 2 * PI * (i + 1) / majorSeg
            for (j in 0 until minorSeg) {
                val v0 = 2 * PI * j / minorSeg
                val v1 = 2 * PI * (j + 1) / minorSeg
                val p00 = point(u0, v0); val p10 = point(u1, v0)
                val p11 = point(u1, v1); val p01 = point(u0, v1)
                addTri(verts, p00[0], p00[1], p00[2], p00[3], p00[4], p00[5], p10[0], p10[1], p10[2], p10[3], p10[4], p10[5], p11[0], p11[1], p11[2], p11[3], p11[4], p11[5])
                addTri(verts, p00[0], p00[1], p00[2], p00[3], p00[4], p00[5], p11[0], p11[1], p11[2], p11[3], p11[4], p11[5], p01[0], p01[1], p01[2], p01[3], p01[4], p01[5])
            }
        }
        return toMeshPart(verts.toFloatArray(), color, emissive)
    }

    private fun buildBoxMesh(sx: Float, sy: Float, sz: Float, color: FloatArray, emissive: Float): MeshPart {
        val hx = sx / 2f; val hy = sy / 2f; val hz = sz / 2f
        val v = mutableListOf<Float>()
        fun quad(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float, dx: Float, dy: Float, dz: Float, nx: Float, ny: Float, nz: Float) {
            addTri(v, ax, ay, az, nx, ny, nz, bx, by, bz, nx, ny, nz, cx, cy, cz, nx, ny, nz)
            addTri(v, ax, ay, az, nx, ny, nz, cx, cy, cz, nx, ny, nz, dx, dy, dz, nx, ny, nz)
        }
        quad(-hx, -hy, hz, hx, -hy, hz, hx, hy, hz, -hx, hy, hz, 0f, 0f, 1f)
        quad(hx, -hy, -hz, -hx, -hy, -hz, -hx, hy, -hz, hx, hy, -hz, 0f, 0f, -1f)
        quad(-hx, hy, hz, hx, hy, hz, hx, hy, -hz, -hx, hy, -hz, 0f, 1f, 0f)
        quad(-hx, -hy, -hz, hx, -hy, -hz, hx, -hy, hz, -hx, -hy, hz, 0f, -1f, 0f)
        quad(hx, -hy, hz, hx, -hy, -hz, hx, hy, -hz, hx, hy, hz, 1f, 0f, 0f)
        quad(-hx, -hy, -hz, -hx, -hy, hz, -hx, hy, hz, -hx, hy, -hz, -1f, 0f, 0f)
        return toMeshPart(v.toFloatArray(), color, emissive)
    }

    private fun buildPyramidOrConeMesh(radius: Float, height: Float, sides: Int, color: FloatArray, emissive: Float): MeshPart {
        val v = mutableListOf<Float>()
        for (i in 0 until sides) {
            val a0 = 2 * PI * i / sides
            val a1 = 2 * PI * (i + 1) / sides
            val x0 = cos(a0).toFloat() * radius; val z0 = sin(a0).toFloat() * radius
            val x1 = cos(a1).toFloat() * radius; val z1 = sin(a1).toFloat() * radius
            val nx = cos((a0 + a1) * 0.5).toFloat(); val nz = sin((a0 + a1) * 0.5).toFloat()
            val len = sqrt(nx * nx + 0.35f * 0.35f + nz * nz)
            addTri(v, 0f, height * 0.5f, 0f, nx / len, 0.35f / len, nz / len, x0, -height * 0.5f, z0, nx / len, 0.35f / len, nz / len, x1, -height * 0.5f, z1, nx / len, 0.35f / len, nz / len)
            addTri(v, 0f, -height * 0.5f, 0f, 0f, -1f, 0f, x1, -height * 0.5f, z1, 0f, -1f, 0f, x0, -height * 0.5f, z0, 0f, -1f, 0f)
        }
        return toMeshPart(v.toFloatArray(), color, emissive)
    }

    private fun buildOctahedronCrystalMesh(radius: Float, height: Float, color: FloatArray, emissive: Float): MeshPart {
        val v = mutableListOf<Float>()
        val sides = 6
        for (i in 0 until sides) {
            val a0 = 2 * PI * i / sides
            val a1 = 2 * PI * (i + 1) / sides
            val x0 = cos(a0).toFloat() * radius; val z0 = sin(a0).toFloat() * radius
            val x1 = cos(a1).toFloat() * radius; val z1 = sin(a1).toFloat() * radius
            val nx = cos((a0 + a1) * 0.5).toFloat(); val nz = sin((a0 + a1) * 0.5).toFloat()
            addTri(v, 0f, height * 0.65f, 0f, nx, 0.45f, nz, x0, 0f, z0, nx, 0.45f, nz, x1, 0f, z1, nx, 0.45f, nz)
            addTri(v, 0f, -height * 0.65f, 0f, nx, -0.45f, nz, x1, 0f, z1, nx, -0.45f, nz, x0, 0f, z0, nx, -0.45f, nz)
        }
        return toMeshPart(v.toFloatArray(), color, emissive)
    }

    private fun buildGroundDiskMesh(radius: Float, segments: Int, color: FloatArray): MeshPart {
        val v = mutableListOf<Float>()
        for (i in 0 until segments) {
            val a0 = 2 * PI * i / segments
            val a1 = 2 * PI * (i + 1) / segments
            val x0 = cos(a0).toFloat() * radius; val z0 = sin(a0).toFloat() * radius
            val x1 = cos(a1).toFloat() * radius; val z1 = sin(a1).toFloat() * radius
            v.addAll(listOf(x0, 0f, z0, 0f, 1f, 0f, x1, 0f, z1, 0f, 1f, 0f))
            if (i % 3 == 0) {
                v.addAll(listOf(0f, 0f, 0f, 0f, 1f, 0f, x0, 0f, z0, 0f, 1f, 0f))
            }
        }
        return toMeshPart(v.toFloatArray(), color, 0.2f)
    }
}
