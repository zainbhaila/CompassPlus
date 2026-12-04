package com.zainb.compassplus.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.ArcPaddingValues
import androidx.wear.compose.foundation.CurvedDirection
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedModifier
import androidx.wear.compose.foundation.padding
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeTextDefaults
import androidx.wear.compose.material3.curvedText
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import com.zainb.compassplus.R
import com.zainb.compassplus.math.shortestTurn
import com.zainb.compassplus.presentation.theme.CompassColors
import com.zainb.compassplus.presentation.theme.CompassPlusTheme
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun CompassFace(
    headingProvider: () -> Float?,
    target: Int?,
    canCompare: Boolean,
    compassAvailable: Boolean,
    modifier: Modifier = Modifier,
    showTime: Boolean = true,
    coordinates: Pair<String, String>? = null,
    pressure: String? = null,
    altitude: String? = null,
) {
    val hasBorderItems =
        showTime || coordinates != null || pressure != null || altitude != null
    val dialInset = if (hasBorderItems) 17.dp else 5.dp
    val scheme = MaterialTheme.colorScheme

    Box(
        modifier = modifier.background(scheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(dialInset)
                .aspectRatio(1f),
            contentAlignment = Alignment.Center,
        ) {
            CompassDial(
                headingProvider = headingProvider,
                target = target,
                canCompare = canCompare,
                modifier = Modifier.fillMaxSize(),
            )
            CompassCenterReadout(
                headingProvider = headingProvider,
                target = target,
                canCompare = canCompare,
                compassAvailable = compassAvailable,
            )
        }

        if (showTime) {
            val timeText =
                TimeTextDefaults.rememberTimeSource(TimeTextDefaults.timeFormat()).currentTime()
            val timeStyle = TimeTextDefaults.timeTextStyle(color = scheme.onBackground)
            CurvedLayout(
                modifier = Modifier.fillMaxSize(),
                anchor = 90f,
                angularDirection = CurvedDirection.Angular.CounterClockwise,
            ) {
                curvedText(
                    text = timeText,
                    modifier = CurvedModifier.padding(ArcPaddingValues(radial = 0.dp)),
                    style = timeStyle,
                    maxSweepAngle = 38f,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (coordinates != null) {
            BorderComplication(
                text = coordinates.first,
                anchor = 228f,
                direction = CurvedDirection.Angular.Clockwise,
                maxSweepAngle = 76f,
            )
            BorderComplication(
                text = coordinates.second,
                anchor = 312f,
                direction = CurvedDirection.Angular.Clockwise,
                maxSweepAngle = 76f,
            )
        }

        if (pressure != null) {
            BorderComplication(
                text = pressure,
                anchor = 150f,
                direction = CurvedDirection.Angular.CounterClockwise,
                maxSweepAngle = 90f,
            )
        }

        if (altitude != null) {
            BorderComplication(
                text = altitude,
                anchor = 30f,
                direction = CurvedDirection.Angular.CounterClockwise,
                maxSweepAngle = 76f,
            )
        }
    }
}

@Composable
private fun CompassCenterReadout(
    headingProvider: () -> Float?,
    target: Int?,
    canCompare: Boolean,
    compassAvailable: Boolean,
) {
    val currentProvider = rememberUpdatedState(headingProvider)
    val state by remember(target, canCompare) {
        derivedStateOf {
            val heading = currentProvider.value()
            if (heading == null) {
                null
            } else if (target == null) {
                Pair(heading.roundToInt().mod(360), 0)
            } else if (!canCompare) {
                Pair(null, 0)
            } else {
                val delta = shortestTurn(heading, target.toFloat())
                Pair(abs(delta).roundToInt(), delta.compareTo(0f))
            }
        }
    }

    val degreesValue = state?.first
    val turnSign = state?.second ?: 0
    val readout = if (degreesValue != null) {
        stringResource(R.string.degrees, degreesValue)
    } else {
        stringResource(R.string.no_reading)
    }
    val accessibilityLabel = when {
        !compassAvailable -> stringResource(R.string.compass_unavailable)
        target == null && degreesValue != null ->
            stringResource(R.string.heading_accessibility, degreesValue)
        target != null && !canCompare -> stringResource(R.string.waiting_true_north)
        target != null && degreesValue == 0 -> stringResource(R.string.on_bearing, target)
        target != null && degreesValue != null && turnSign > 0 ->
            stringResource(R.string.turn_right, degreesValue, target)
        target != null && degreesValue != null ->
            stringResource(R.string.turn_left, degreesValue, target)
        else -> readout
    }

    val scheme = MaterialTheme.colorScheme
    Text(
        text = readout,
        modifier = Modifier.semantics { contentDescription = accessibilityLabel },
        color = if (target != null && degreesValue != null) {
            scheme.primary
        } else {
            scheme.onBackground
        },
        style = MaterialTheme.typography.numeralExtraSmall,
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
}

@Composable
private fun BorderComplication(
    text: String,
    anchor: Float,
    direction: CurvedDirection.Angular,
    maxSweepAngle: Float,
) {
    val style = MaterialTheme.typography.arcSmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    CurvedLayout(
        modifier = Modifier.fillMaxSize(),
        anchor = anchor,
        angularDirection = direction,
    ) {
        curvedText(
            text = text,
            modifier = CurvedModifier.padding(ArcPaddingValues(radial = 2.dp)),
            style = style,
            color = color,
            maxSweepAngle = maxSweepAngle,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CompassDial(
    headingProvider: () -> Float?,
    target: Int?,
    canCompare: Boolean,
    modifier: Modifier,
) {
    val currentProvider = rememberUpdatedState(headingProvider)
    val currentTarget = rememberUpdatedState(target)
    val currentCanCompare = rememberUpdatedState(canCompare)
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val scheme = MaterialTheme.colorScheme
    val scaleStyle = MaterialTheme.typography.labelSmall.copy(
        color = scheme.onSurfaceVariant,
    )
    val cardinalStyle = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
    val north = stringResource(R.string.cardinal_north)
    val east = stringResource(R.string.cardinal_east)
    val south = stringResource(R.string.cardinal_south)
    val west = stringResource(R.string.cardinal_west)

    Spacer(
        modifier = modifier.drawWithCache {
            val degreeLabels = (0 until 360 step 30).map { angle ->
                measurer.measure(angle.toString(), style = scaleStyle)
            }
            val cardinalLabels = listOf(north, east, south, west).mapIndexed { index, text ->
                val color = when (index) {
                    0 -> CompassColors.North
                    2 -> CompassColors.South
                    else -> scheme.onBackground
                }
                measurer.measure(text, style = cardinalStyle.copy(color = color))
            }
            val radius = size.minDimension / 2f
            val degreeScale =
                (radius * 0.21f / degreeLabels.maxOf { it.size.width }).coerceAtMost(1f)
            val cardinalScale =
                (radius * 0.18f / cardinalLabels.maxOf { it.size.width }).coerceAtMost(1f)
            val origin = Offset(size.width / 2f, size.height / 2f)

            fun point(angle: Float, distance: Float): Offset {
                val radians = Math.toRadians(angle.toDouble())
                return origin +
                    Offset(sin(radians).toFloat(), -cos(radians).toFloat()) * (radius * distance)
            }

            // Fixed straight-up red compass arrow and straight-down white compass arrow.
            val northLeftHalf = Path().apply {
                moveTo(origin.x, origin.y - (radius * 0.51f))
                lineTo(origin.x - (radius * 0.082f), origin.y - (radius * 0.205f))
                lineTo(origin.x, origin.y - (radius * 0.24f))
                close()
            }
            val northRightHalf = Path().apply {
                moveTo(origin.x, origin.y - (radius * 0.51f))
                lineTo(origin.x, origin.y - (radius * 0.24f))
                lineTo(origin.x + (radius * 0.082f), origin.y - (radius * 0.205f))
                close()
            }
            val southLeftHalf = Path().apply {
                moveTo(origin.x, origin.y + (radius * 0.51f))
                lineTo(origin.x - (radius * 0.082f), origin.y + (radius * 0.205f))
                lineTo(origin.x, origin.y + (radius * 0.24f))
                close()
            }
            val southRightHalf = Path().apply {
                moveTo(origin.x, origin.y + (radius * 0.51f))
                lineTo(origin.x, origin.y + (radius * 0.24f))
                lineTo(origin.x + (radius * 0.082f), origin.y + (radius * 0.205f))
                close()
            }

            onDrawBehind {
                val heading = currentProvider.value()
                val rotation = -(heading ?: 0f)
                val ringRadius = radius * 0.97f

                drawCircle(scheme.background, ringRadius)
                drawCircle(scheme.outlineVariant, ringRadius, style = Stroke(1.dp.toPx()))

                for (angle in 0 until 360 step 5) {
                    val major = angle % 30 == 0
                    val medium = angle % 10 == 0
                    val position = angle + rotation
                    val inner = when {
                        major -> 0.885f
                        medium -> 0.915f
                        else -> 0.935f
                    }
                    val tickColor = when {
                        angle == 0 -> CompassColors.North
                        angle == 180 -> CompassColors.South
                        major -> scheme.onBackground
                        medium -> scheme.onSurfaceVariant
                        else -> scheme.outlineVariant
                    }
                    drawLine(
                        color = tickColor,
                        start = point(position, inner),
                        end = point(position, 0.97f),
                        strokeWidth = if (major) 1.7.dp.toPx() else 1.dp.toPx(),
                    )
                }

                degreeLabels.forEachIndexed { index, label ->
                    val pivot = point(index * 30 + rotation, 0.79f)
                    scale(degreeScale, pivot = pivot) {
                        drawText(
                            label,
                            topLeft = pivot - Offset(label.size.width / 2f, label.size.height / 2f),
                        )
                    }
                }

                cardinalLabels.forEachIndexed { index, label ->
                    val pivot = point(index * 90 + rotation, 0.62f)
                    scale(cardinalScale, pivot = pivot) {
                        drawText(
                            label,
                            topLeft = pivot - Offset(label.size.width / 2f, label.size.height / 2f),
                        )
                    }
                }

                drawPath(northLeftHalf, CompassColors.North)
                drawPath(northRightHalf, CompassColors.NorthShade)
                drawPath(southLeftHalf, CompassColors.NeedleTail)
                drawPath(southRightHalf, CompassColors.NeedleTailShade)

                val lockedTarget = currentTarget.value
                if (heading != null && lockedTarget != null && currentCanCompare.value) {
                    val delta = shortestTurn(heading, lockedTarget.toFloat())
                    val arcDiameter = ringRadius * 2f
                    drawArc(
                        color = scheme.primary,
                        startAngle = -90f,
                        sweepAngle = delta,
                        useCenter = false,
                        topLeft = Offset(origin.x - ringRadius, origin.y - ringRadius),
                        size = Size(arcDiameter, arcDiameter),
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawCircle(scheme.primary, radius * 0.042f, center = point(delta, 0.97f))
                }

                drawLine(
                    color = CompassColors.North,
                    start = point(0f, 0.94f),
                    end = point(0f, 1f),
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        },
    )
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun CompassFacePreview() {
    CompassPlusTheme {
        CompassFace(
            headingProvider = { 42f },
            target = null,
            canCompare = true,
            compassAvailable = true,
            modifier = Modifier.fillMaxSize(),
            showTime = true,
            coordinates = Pair("37.4122°N", "122.0184°W"),
            pressure = "2900.93 mmHg",
            altitude = "1402 ft",
        )
    }
}
