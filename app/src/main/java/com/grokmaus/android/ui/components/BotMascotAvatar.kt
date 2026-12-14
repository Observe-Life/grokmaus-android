package com.grokmaus.android.ui.components

import android.graphics.Matrix
import android.util.Base64
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.PathParser
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.grokmaus.android.data.WireBot
import com.grokmaus.android.ui.theme.MausColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

enum class MascotShape(val wireId: String, val displayName: String) {
    CURSOR("cursor", "指针怪"),
    BLOB("blob", "云朵团"),
    CIRCLE("circle", "圆球"),
    SQUIRCLE("squircle", "超椭圆"),
    CAPSULE("capsule", "胶囊"),
    DROP("drop", "水滴"),
    SHIELD("shield", "盾牌"),
    HEXAGON("hexagon", "六边形"),
    DIAMOND("diamond", "菱形"),
    STAR("star", "星芒")
}

// Official OpenMausBot MAUS_COLORS + black fallback
val MAUS_COLOR_PALETTE: List<Pair<String, Color>> = listOf(
    "black" to Color(0xFF18181B),
    "purple" to Color(0xFF8057C8),
    "blue" to Color(0xFF377FE6),
    "green" to Color(0xFF009957),
    "teal" to Color(0xFF01A492),
    "cyan" to Color(0xFF0EA5C6),
    "orange" to Color(0xFFE78531),
    "yellow" to Color(0xFFD8A729),
    "coral" to Color(0xFFE5634E),
    "pink" to Color(0xFFD84F8B),
    "red" to Color(0xFFD94B52),
    "silver" to Color(0xFFA8ADB4),
    "chrome" to Color(0xFFB3BAC4)
)

private val CHROME_GRADIENT_COLORS = listOf(
    Color(0xFFF1F4F7),
    Color(0xFFAEB8C3),
    Color(0xFF66717E)
)
private val CHROME_EYE_INK = Color(0xFF1E2833)

private val cachedFittedBodyPaths = HashMap<String, Path>()
private var cachedBangBarPath: Path? = null

private fun getFittedBodyPath(spec: OfficialBodySpec): Path {
    return cachedFittedBodyPaths.getOrPut(spec.id) {
        val raw = PathParser.createPathFromPathData(spec.pathData)
        val matrix = Matrix().apply {
            postScale(spec.fitScale, spec.fitScale)
            postTranslate(spec.fitTx, spec.fitTy)
        }
        raw.transform(matrix)
        raw.asComposePath()
    }
}

private fun getBangBarPath(): Path {
    return cachedBangBarPath ?: PathParser.createPathFromPathData(OFFICIAL_BANG_BAR_PATH)
        .asComposePath()
        .also { cachedBangBarPath = it }
}

@Composable
fun BotMascotAvatar(
    bot: WireBot,
    size: Dp,
    modifier: Modifier = Modifier,
    baseUrl: String? = null,
    authToken: String? = null,
    showStarBadge: Boolean = false,
    showUnreadDot: Boolean = false,
    forceThinking: Boolean = false,
    isAlerting: Boolean = false,
    isNotifying: Boolean = false
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sizePx = with(density) { size.toPx() }
    val rawColorStr = bot.effectiveMascotColor()
    val isChrome = rawColorStr.equals("chrome", ignoreCase = true)
    val resolvedColor = parseBotColor(rawColorStr, bot.id)
    val shape = resolveMascotShape(bot.effectiveMascotBody(), bot.id)
    val expressionRaw = bot.effectiveMascotExpression()
    val animState = resolveMascotAnimState(
        isRunning = bot.isRunning(),
        isAlerting = isAlerting,
        isNotifying = isNotifying,
        forceThinking = forceThinking
    )

    val faceColorStr = bot.effectiveMascotFaceColor()
    val eyeColor = when {
        faceColorStr.equals("black", ignoreCase = true) -> Color(0xFF141418)
        faceColorStr.equals("white", ignoreCase = true) -> Color.White
        isChrome -> CHROME_EYE_INK
        else -> Color.White
    }

    // Official blink curve (~260ms closure)
    val blinkAnim = remember(bot.id) { Animatable(0f) }
    LaunchedEffect(bot.id, animState) {
        blinkAnim.snapTo(0f)
        val staggerMs = (abs(bot.id.hashCode()) % 2200) + 1200L
        delay(staggerMs)
        while (true) {
            blinkAnim.animateTo(1f, tween(90, easing = FastOutSlowInEasing))
            delay(33L)
            blinkAnim.animateTo(0f, tween(137, easing = FastOutSlowInEasing))
            val interval = when (animState) {
                MascotAnimState.WORKING -> 2800L
                MascotAnimState.NOTIFYING -> 2600L
                MascotAnimState.ALERTING -> 3200L
                MascotAnimState.IDLE -> 4400L + (abs((bot.id + System.currentTimeMillis() / 1000).hashCode()) % 2400L)
            }
            delay(interval)
        }
    }

    var tx = 0f
    var ty = 0f
    var sx = 1f
    var sy = 1f
    var tiltDeg = 0f
    var glanceX = 0f
    var glanceY = 0f
    var glyphAmount = 0f
    var glyphJump = 0f
    var glyphTurnDeg = 0f

    when (animState) {
        MascotAnimState.IDLE -> Unit
        MascotAnimState.WORKING -> {
            val trans = rememberInfiniteTransition(label = "maus_working")
            val yNorm by trans.animateFloat(
                initialValue = 0f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(
                    animation = keyframes {
                        durationMillis = 820
                        0f at 0 using FastOutSlowInEasing
                        0.16f at 110 using FastOutSlowInEasing
                        -1f at 380 using FastOutSlowInEasing
                        0.12f at 650 using FastOutSlowInEasing
                        0f at 820 using FastOutSlowInEasing
                    },
                    repeatMode = RepeatMode.Restart
                ),
                label = "work_hop"
            )
            val squashX by trans.animateFloat(
                initialValue = 1f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = keyframes {
                        durationMillis = 820
                        1f at 0
                        1.07f at 110
                        0.95f at 380
                        1.05f at 650
                        1f at 820
                    },
                    repeatMode = RepeatMode.Restart
                ),
                label = "work_sx"
            )
            val squashY by trans.animateFloat(
                initialValue = 1f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = keyframes {
                        durationMillis = 820
                        1f at 0
                        0.92f at 110
                        1.06f at 380
                        0.94f at 650
                        1f at 820
                    },
                    repeatMode = RepeatMode.Restart
                ),
                label = "work_sy"
            )
            val sway by trans.animateFloat(
                initialValue = -6f,
                targetValue = 6f,
                animationSpec = infiniteRepeatable(
                    animation = tween(820, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "work_sway"
            )
            val look by trans.animateFloat(
                initialValue = -6.5f,
                targetValue = 6.5f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "work_glance"
            )
            ty = yNorm * (sizePx * 0.13f)
            sx = squashX
            sy = squashY
            tiltDeg = sway
            glanceX = look
            glanceY = (yNorm * 3.5f).coerceIn(-4f, 2f)
        }
        MascotAnimState.NOTIFYING -> {
            // Official MOTION.notifying: bob: [4, 700], sway: [2.5, 700]
            val trans = rememberInfiniteTransition(label = "maus_notifying")
            val bob by trans.animateFloat(
                initialValue = -1f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(700, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "notify_bob"
            )
            val sway by trans.animateFloat(
                initialValue = -2.6f,
                targetValue = 2.6f,
                animationSpec = infiniteRepeatable(
                    animation = tween(700, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "notify_sway"
            )
            ty = -bob * (sizePx * 0.042f)
            tiltDeg = sway
        }
        MascotAnimState.ALERTING -> {
            // Official MOTION.alerting jitter: [2.6, 85] + EFFECTS.alerting GLYPH_BANG (2600ms period, 1100ms hold)
            var clockMs by remember(bot.id) { mutableFloatStateOf(0f) }
            LaunchedEffect(bot.id, animState) {
                var startNanos = -1L
                val phaseOffsetMs = (abs(bot.id.hashCode()) % 700).toFloat()
                while (true) {
                    withFrameNanos { frameNanos ->
                        if (startNanos < 0L) startNanos = frameNanos
                        clockMs = ((frameNanos - startNanos) / 1_000_000f) + phaseOffsetMs
                    }
                }
            }
            val periodMs = 2600f
            val holdMs = 1100f
            val easeMs = 200f
            val pos = clockMs % periodMs
            val start = periodMs - holdMs
            if (pos >= start) {
                val into = pos - start
                val remaining = holdMs - into
                glyphAmount = (minOf(into, remaining) / easeMs).coerceIn(0f, 1f)
                val alarm = (into / holdMs).coerceIn(0f, 1f)
                glyphJump = sin(PI * alarm).toFloat()
                glyphTurnDeg = (11.5f * sin(2f * PI * 2.5f * alarm) * (1f - alarm)).toFloat()
            }
            // High-frequency official jitter when body is showing
            val jitterAmp = sizePx * 0.026f * (1f - glyphAmount * 0.65f)
            tx = jitterAmp * sin((clockMs / 85f) * 2f * PI).toFloat()
            ty = jitterAmp * sin((clockMs / (85f * 0.63f)) * 2f * PI + 1.1).toFloat()
        }
    }

    val rawAvatar = bot.effectiveAvatarUrl()
    val decodedDataBytes: ByteArray? = remember(rawAvatar) {
        if (rawAvatar != null && rawAvatar.startsWith("data:image", ignoreCase = true)) {
            val commaIdx = rawAvatar.indexOf(',')
            if (commaIdx > 0 && commaIdx + 1 < rawAvatar.length) {
                runCatching { Base64.decode(rawAvatar.substring(commaIdx + 1), Base64.DEFAULT) }.getOrNull()
            } else null
        } else null
    }

    val avatarUrl: String? = remember(rawAvatar, baseUrl) {
        if (rawAvatar == null || rawAvatar.startsWith("data:image", ignoreCase = true)) null
        else {
            val trimmed = rawAvatar.trim()
            when {
                trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                !baseUrl.isNullOrBlank() && trimmed.startsWith("/") ->
                    "${baseUrl.trimEnd('/')}$trimmed"
                !baseUrl.isNullOrBlank() && !trimmed.contains("/") ->
                    "${baseUrl.trimEnd('/')}/api/attachments/$trimmed"
                !baseUrl.isNullOrBlank() ->
                    "${baseUrl.trimEnd('/')}/${trimmed.trimStart('/')}"
                else -> null
            }
        }
    }

    var retryWithQueryToken by remember(avatarUrl, authToken, bot.updatedAt) { mutableStateOf(false) }
    var imageLoadFailed by remember(avatarUrl, decodedDataBytes, bot.updatedAt) { mutableStateOf(false) }

    val exprIndex = remember(expressionRaw, animState) {
        selectOfficialExpressionIndex(expressionRaw, animState)
    }
    val faceGeom = remember(exprIndex) {
        buildOfficialFaceGeometry(exprIndex)
    }

    Box(
        modifier = modifier
            .size(size)
            .let { mod ->
                if (animState != MascotAnimState.IDLE) {
                    mod.graphicsLayer {
                        translationX = tx
                        translationY = ty
                        scaleX = sx
                        scaleY = sy
                        rotationZ = tiltDeg
                        clip = false
                    }
                } else {
                    mod
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val hasImageSource = decodedDataBytes != null || avatarUrl != null
        if (hasImageSource && !imageLoadFailed) {
            val cropShape: Shape = when (bot.avatarCrop?.lowercase()) {
                "rounded" -> RoundedCornerShape((size.value * 0.22f).dp)
                "square" -> RoundedCornerShape(4.dp)
                else -> CircleShape
            }
            val effectiveUrl = if (retryWithQueryToken && avatarUrl != null && !authToken.isNullOrBlank()) {
                val sep = if (avatarUrl.contains("?")) "&" else "?"
                "$avatarUrl${sep}token=$authToken"
            } else {
                avatarUrl
            }
            val cacheStamp = "${bot.id}_${rawAvatar.orEmpty()}_${bot.updatedAt ?: 0L}_q$retryWithQueryToken"
            val requestData: Any = decodedDataBytes ?: effectiveUrl.orEmpty()
            val request = remember(requestData, authToken, cacheStamp) {
                ImageRequest.Builder(context)
                    .data(requestData)
                    .memoryCacheKey(cacheStamp)
                    .diskCacheKey(cacheStamp)
                    .apply {
                        if (decodedDataBytes == null && !authToken.isNullOrBlank()) {
                            addHeader("Authorization", "Bearer $authToken")
                        }
                    }
                    .crossfade(160)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = "${bot.name} 头像",
                contentScale = ContentScale.Crop,
                onError = {
                    val canRetryQuery = decodedDataBytes == null &&
                        !retryWithQueryToken &&
                        !authToken.isNullOrBlank() &&
                        !baseUrl.isNullOrBlank() &&
                        avatarUrl?.startsWith(baseUrl.trimEnd('/'), ignoreCase = true) == true
                    if (canRetryQuery) {
                        retryWithQueryToken = true
                    } else {
                        imageLoadFailed = true
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .clip(cropShape)
            )
        } else {
            val blinkProgress = blinkAnim.value
            val bodySpec = remember(shape) {
                OFFICIAL_MASCOT_BODIES[shape.wireId] ?: OFFICIAL_MASCOT_BODIES.getValue("cursor")
            }
            val bodyPath = remember(bodySpec.id) { getFittedBodyPath(bodySpec) }
            val bangBarPath = remember { getBangBarPath() }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val viewScale = this.size.minDimension / OFFICIAL_VIEW_SPAN
                val originX = (this.size.width - OFFICIAL_VIEW_SPAN * viewScale) * 0.5f + OFFICIAL_VIEW_MARGIN * viewScale
                val originY = (this.size.height - OFFICIAL_VIEW_SPAN * viewScale) * 0.5f + OFFICIAL_VIEW_MARGIN * viewScale

                val gradBrush = buildOfficialGradientBrush(
                    baseColor = resolvedColor,
                    isChrome = isChrome
                )

                withTransform({
                    translate(left = originX, top = originY)
                    scale(scaleX = viewScale, scaleY = viewScale, pivot = Offset.Zero)
                }) {
                    val bodyAlpha = (1f - glyphAmount).coerceIn(0f, 1f)
                    if (bodyAlpha > 0.01f) {
                        drawPath(path = bodyPath, brush = gradBrush, alpha = bodyAlpha)
                        drawOfficialFace(
                            geom = faceGeom,
                            spec = bodySpec,
                            eyeColor = eyeColor.copy(alpha = eyeColor.alpha * bodyAlpha),
                            blinkProgress = blinkProgress,
                            gazeX = glanceX,
                            gazeY = glanceY
                        )
                    }

                    if (glyphAmount > 0.01f) {
                        val glyphScale = 0.72f + 0.28f * glyphAmount
                        val cx = OFFICIAL_FACE_BOX * 0.5f
                        val cy = OFFICIAL_FACE_BOX * 0.5f
                        val liftUnits = -14f * glyphJump
                        withTransform({
                            translate(left = 0f, top = liftUnits)
                            rotate(degrees = glyphTurnDeg, pivot = Offset(cx, cy))
                            scale(scaleX = glyphScale, scaleY = glyphScale, pivot = Offset(cx, cy))
                        }) {
                            drawPath(path = bangBarPath, brush = gradBrush, alpha = glyphAmount)
                            drawCircle(
                                brush = gradBrush,
                                radius = OFFICIAL_BANG_DOT_R,
                                center = Offset(OFFICIAL_BANG_DOT_CX, OFFICIAL_BANG_DOT_CY),
                                alpha = glyphAmount
                            )
                        }
                    }
                }
            }
        }

        if (showStarBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 2.dp, y = 2.dp)
                    .size((size.value * 0.34f).dp.coerceIn(16.dp, 26.dp))
                    .clip(CircleShape)
                    .background(Color.White)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(MausColors.StarBadge),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = "首席置顶 Bot",
                    tint = Color.White,
                    modifier = Modifier.fillMaxSize(0.72f)
                )
            }
        } else if (showUnreadDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(MausColors.AccentRed)
                    .border(1.5.dp, Color.White, CircleShape)
            )
        }
    }
}

private fun buildOfficialGradientBrush(
    baseColor: Color,
    isChrome: Boolean
): Brush {
    val stops = if (isChrome) {
        CHROME_GRADIENT_COLORS
    } else {
        // Exact official Avatar.tsx gradientFor formula:
        // [mix(fill, #ffffff, 0.55), fill, mix(fill, #000000, 0.42)]
        listOf(
            lerp(baseColor, Color.White, 0.55f),
            baseColor,
            lerp(baseColor, Color.Black, 0.42f)
        )
    }
    // Official CursorAvatar.tsx linearGradient x1="1" y1="0" x2="0" y2="1" in [0..OFFICIAL_FACE_BOX]
    return Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to stops[0],
            0.55f to stops[1],
            1.00f to stops[2]
        ),
        start = Offset(OFFICIAL_FACE_BOX, 0f),
        end = Offset(0f, OFFICIAL_FACE_BOX)
    )
}

private fun DrawScope.drawOfficialFace(
    geom: OfficialFaceGeometry,
    spec: OfficialBodySpec,
    eyeColor: Color,
    blinkProgress: Float,
    gazeX: Float,
    gazeY: Float
) {
    val faceScale = spec.anchorScale * OFFICIAL_EYE_SCALE
    fun mapPt(px: Float, py: Float): Offset {
        val x = spec.anchorX + (px - OFFICIAL_FACE_CENTRE_X + gazeX) * faceScale
        val y = spec.anchorY + (py - OFFICIAL_FACE_CENTRE_Y + gazeY) * faceScale
        return Offset(x, y)
    }

    val openScaleY = (1f - blinkProgress * 0.94f).coerceIn(0.06f, 1f)
    fun buildEyePath(ring: List<Pair<Float, Float>>, center: Pair<Float, Float>): Path {
        val cy = center.second
        val p = Path()
        ring.forEachIndexed { idx, pt ->
            val blinkedY = cy + (pt.second - cy) * openScaleY
            val mapped = mapPt(pt.first, blinkedY)
            if (idx == 0) p.moveTo(mapped.x, mapped.y) else p.lineTo(mapped.x, mapped.y)
        }
        p.close()
        return p
    }

    drawPath(buildEyePath(geom.leftEye, geom.leftCenter), color = eyeColor)
    drawPath(buildEyePath(geom.rightEye, geom.rightCenter), color = eyeColor)

    val mStart = mapPt(geom.mouthStart.first, geom.mouthStart.second)
    val mCtrl = mapPt(geom.mouthCtrl.first, geom.mouthCtrl.second)
    val mEnd = mapPt(geom.mouthEnd.first, geom.mouthEnd.second)
    val mouthPath = Path().apply {
        moveTo(mStart.x, mStart.y)
        quadraticTo(mCtrl.x, mCtrl.y, mEnd.x, mEnd.y)
    }
    drawPath(
        path = mouthPath,
        color = eyeColor,
        style = Stroke(width = OFFICIAL_MOUTH_WEIGHT * faceScale, cap = StrokeCap.Round)
    )
}

fun resolveMascotShape(rawBody: String?, botId: String): MascotShape {
    return when (rawBody?.lowercase()?.trim()) {
        null, "", "cursor", "cat", "laddu" -> MascotShape.CURSOR
        "blob", "cloud", "fluffy", "ghost" -> MascotShape.BLOB
        "circle", "sphere", "round" -> MascotShape.CIRCLE
        "squircle" -> MascotShape.SQUIRCLE
        "capsule", "pill", "bean" -> MascotShape.CAPSULE
        "drop", "teardrop", "pear", "vampire" -> MascotShape.DROP
        "shield" -> MascotShape.SHIELD
        "hexagon" -> MascotShape.HEXAGON
        "diamond", "square", "cube" -> MascotShape.DIAMOND
        "star", "star4", "spark" -> MascotShape.STAR
        else -> MascotShape.CURSOR
    }
}

fun parseBotColor(raw: String?, botId: String): Color {
    if (!raw.isNullOrBlank()) {
        val hex = raw.trim()
        if (hex.startsWith("#")) {
            val expanded = if (hex.length == 4) {
                "#${hex[1]}${hex[1]}${hex[2]}${hex[2]}${hex[3]}${hex[3]}"
            } else hex
            if (expanded.length == 7 || expanded.length == 9) {
                runCatching {
                    return Color(android.graphics.Color.parseColor(expanded))
                }
            }
        }
        when (hex.lowercase()) {
            "black", "obsidian", "charcoal" -> return Color(0xFF18181B)
            "blue", "azure" -> return Color(0xFF377FE6)
            "green", "emerald" -> return Color(0xFF009957)
            "teal" -> return Color(0xFF01A492)
            "cyan" -> return Color(0xFF0EA5C6)
            "brown", "umber" -> return Color(0xFF8B5E3C)
            "amber", "yellow", "gold" -> return Color(0xFFD8A729)
            "orange" -> return Color(0xFFE78531)
            "coral" -> return Color(0xFFE5634E)
            "pink", "magenta", "rose" -> return Color(0xFFD84F8B)
            "purple", "violet", "indigo" -> return Color(0xFF8057C8)
            "red" -> return Color(0xFFD94B52)
            "silver", "gray", "grey", "slate" -> return Color(0xFFA8ADB4)
            "chrome" -> return Color(0xFFB3BAC4)
        }
    }
    val palette = listOf(
        Color(0xFF18181B),
        Color(0xFF8057C8),
        Color(0xFF377FE6),
        Color(0xFF009957),
        Color(0xFF01A492),
        Color(0xFFE78531),
        Color(0xFFD84F8B),
        Color(0xFFE5634E),
        Color(0xFF0EA5C6)
    )
    return palette[abs(botId.hashCode()) % palette.size]
}

fun Modifier.pressScaleClickable(
    enabled: Boolean = true,
    scaleTarget: Float = 0.95f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) scaleTarget else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "press_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.pressScaleCombinedClickable(
    scaleTarget: Float = 0.96f,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) scaleTarget else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "press_combined_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick
        )
}
