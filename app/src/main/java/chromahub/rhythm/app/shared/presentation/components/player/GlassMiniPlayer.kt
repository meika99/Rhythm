/*
 * Mini reproductor y barra inferior de cristal (estilo Spatial): translucidos, la app y las portadas se ven por detras.
 */

package chromahub.rhythm.app.shared.presentation.components.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import chromahub.rhythm.app.shared.data.model.Song
import chromahub.rhythm.app.shared.presentation.components.icons.Icon
import chromahub.rhythm.app.shared.presentation.components.icons.RhythmIcons
import chromahub.rhythm.app.util.HapticType
import chromahub.rhythm.app.util.HapticUtils
import chromahub.rhythm.app.util.M3ImageUtils

/** true = mini reproductor de cristal. false = vuelven los mini reproductores Material/Expressive de siempre. */
const val USE_GLASS_MINI_PLAYER = true

/** false = sin degradado de color detras de la barra inferior: el contenido pasa por detras de la barra y del mini reproductor. */
const val GLASS_BOTTOM_SCRIM = false

/** Que tan opaco es el cristal (0 = invisible, 1 = solido). Subir si el texto se lee mal sobre portadas claras. */
const val GLASS_FILL_ALPHA_MINI = 0.52f
const val GLASS_FILL_ALPHA_NAV = 0.46f

/** Alto total que reserva el mini reproductor de cristal (la pastilla visible mide 60 dp). */
val GlassMiniPlayerHeight = 68.dp
private val GlassMiniPillHeight = 60.dp

fun miniPlayerHeightFor(themeId: String, materialHeight: Dp): Dp =
    if (USE_GLASS_MINI_PLAYER) GlassMiniPlayerHeight
    else if (themeId == "EXPRESSIVE") 84.dp
    else materialHeight

/**
 * Efecto cristal sin desenfoque en vivo: relleno translucido del color del tema, brillo suave arriba y borde luminoso
 * diagonal. Deja ver lo que hay detras.
 */
@Composable
fun Modifier.liquidGlass(
    shape: Shape,
    tint: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    fillAlpha: Float = GLASS_FILL_ALPHA_NAV
): Modifier {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val rim = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (dark) 0.38f else 0.80f),
            Color.White.copy(alpha = if (dark) 0.05f else 0.12f),
            Color.White.copy(alpha = if (dark) 0.18f else 0.45f)
        )
    )
    val sheen = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (dark) 0.12f else 0.40f),
            Color.Transparent
        )
    )
    return this
        .clip(shape)
        .background(tint.copy(alpha = fillAlpha))
        .background(sheen)
        .border(width = 1.dp, brush = rim, shape = shape)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassMiniPlayer(
    song: Song?,
    isPlaying: Boolean,
    progress: () -> Float,
    onPlayPause: () -> Unit,
    onPlayerClick: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier,
    onSkipPrevious: () -> Unit = {},
    isMediaLoading: Boolean = false
) {
    val current = song ?: return
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val pillShape = RoundedCornerShape(percent = 50)

    var dragX by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val shift by animateFloatAsState(
        targetValue = if (dragging) (dragX * 0.25f).coerceIn(-48f, 48f) else 0f,
        label = "glass_mini_shift"
    )
    val thresholdPx = with(LocalDensity.current) { 64.dp.toPx() }

    Box(
        modifier = modifier.padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(GlassMiniPillHeight)
                .graphicsLayer { translationX = shift }
                .liquidGlass(pillShape, colors.surfaceContainerHigh, GLASS_FILL_ALPHA_MINI)
                .pointerInput(onSkipNext, onSkipPrevious, thresholdPx) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragging = true
                            dragX = 0f
                        },
                        onDragEnd = {
                            if (dragX < -thresholdPx) {
                                HapticUtils.performHapticFeedback(context, haptic, HapticType.HEAVY)
                                onSkipNext()
                            } else if (dragX > thresholdPx) {
                                HapticUtils.performHapticFeedback(context, haptic, HapticType.HEAVY)
                                onSkipPrevious()
                            }
                            dragging = false
                            dragX = 0f
                        },
                        onDragCancel = {
                            dragging = false
                            dragX = 0f
                        },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            dragX += amount
                        }
                    )
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onPlayerClick() }
        ) {
            // Letra grande del sistema: tope 1.1x para que el texto no desborde la pastilla
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = baseDensity.fontScale.coerceAtMost(1.1f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 7.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedContent(
                        targetState = current,
                        contentKey = { it.id },
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) },
                        modifier = Modifier.weight(1f),
                        label = "glass_mini_song"
                    ) { shown ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(17.dp))
                                    .background(colors.surfaceVariant)
                            ) {
                                M3ImageUtils.TrackImage(
                                    imageUrl = shown.artworkUri,
                                    trackName = shown.title,
                                    modifier = Modifier.fillMaxSize(),
                                    applyExpressiveShape = false
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = shown.title,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                    fontSize = 14.sp,
                                    lineHeight = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface,
                                    modifier = Modifier.basicMarquee()
                                )
                                Text(
                                    text = shown.artist,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.basicMarquee()
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isMediaLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(46.dp),
                                color = colors.primary,
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            CircularProgressIndicator(
                                progress = { progress().coerceIn(0f, 1f) },
                                modifier = Modifier.size(46.dp),
                                color = colors.primary,
                                strokeWidth = 2.5.dp,
                                trackColor = colors.onSurface.copy(alpha = 0.14f),
                                strokeCap = StrokeCap.Round
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(colors.primary)
                                .clickable {
                                    HapticUtils.performHapticFeedback(context, haptic, HapticType.HEAVY)
                                    onPlayPause()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) RhythmIcons.Pause else RhythmIcons.Play,
                                contentDescription = null,
                                tint = colors.onPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable {
                                HapticUtils.performHapticFeedback(context, haptic, HapticType.HEAVY)
                                onSkipNext()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = RhythmIcons.SkipNext,
                            contentDescription = null,
                            tint = colors.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}
