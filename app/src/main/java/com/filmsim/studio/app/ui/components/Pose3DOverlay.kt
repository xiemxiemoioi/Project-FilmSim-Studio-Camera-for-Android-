package com.filmsim.studio.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filmsim.studio.app.data.BodyFacing360
import com.filmsim.studio.app.data.Pose3DFrame
import com.filmsim.studio.app.i18n.LocalAppStrings
import com.filmsim.studio.app.ui.theme.OledMonoStyle
import com.google.mlkit.vision.pose.PoseLandmark
import kotlin.math.roundToInt

private val SKELETON_CONNECTIONS: List<Pair<Int, Int>> = listOf(
    // Torso
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.RIGHT_SHOULDER,
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_HIP,
    PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_HIP,
    PoseLandmark.LEFT_HIP to PoseLandmark.RIGHT_HIP,
    // Left arm
    PoseLandmark.LEFT_SHOULDER to PoseLandmark.LEFT_ELBOW,
    PoseLandmark.LEFT_ELBOW to PoseLandmark.LEFT_WRIST,
    // Right arm
    PoseLandmark.RIGHT_SHOULDER to PoseLandmark.RIGHT_ELBOW,
    PoseLandmark.RIGHT_ELBOW to PoseLandmark.RIGHT_WRIST,
    // Left leg
    PoseLandmark.LEFT_HIP to PoseLandmark.LEFT_KNEE,
    PoseLandmark.LEFT_KNEE to PoseLandmark.LEFT_ANKLE,
    // Right leg
    PoseLandmark.RIGHT_HIP to PoseLandmark.RIGHT_KNEE,
    PoseLandmark.RIGHT_KNEE to PoseLandmark.RIGHT_ANKLE,
    // Head / face reference
    PoseLandmark.NOSE to PoseLandmark.LEFT_EYE,
    PoseLandmark.NOSE to PoseLandmark.RIGHT_EYE,
    PoseLandmark.LEFT_EYE to PoseLandmark.LEFT_EAR,
    PoseLandmark.RIGHT_EYE to PoseLandmark.RIGHT_EAR
)

/**
 * Minimalist real-time 3D 360-degree skeleton overlay rendered strictly inside the live viewfinder
 * ONLY when the user turns on "Khung xương 3D" inside the Menu.
 */
@Composable
fun Pose3DOverlay(
    pose: Pose3DFrame,
    modifier: Modifier = Modifier
) {
    if (!pose.detected || pose.joints.isEmpty()) return
    val strings = LocalAppStrings.current

    val facingLabel = when (pose.facing) {
        BodyFacing360.FRONT -> strings.facingFrontLabel
        BodyFacing360.SIDE_LEFT -> strings.facingSideLeftLabel
        BodyFacing360.SIDE_RIGHT -> strings.facingSideRightLabel
        BodyFacing360.BACK -> strings.facingBackLabel
    }

    val nearColor = Color(0xFFFFD100) // Nikon Z luminous gold for near-camera joints
    val midColor = Color(0xFF42E8E0)  // Clean teal-cyan for mid-plane torso
    val farColor = Color(0xFF7B93B8)  // Soft cool slate for occluded/far joints

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("pose_3d_skeleton_overlay")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas

            val jointMap = pose.joints.associateBy { it.type }

            // 1. Draw subtle glowing skeletal links
            SKELETON_CONNECTIONS.forEach { (startType, endType) ->
                val a = jointMap[startType] ?: return@forEach
                val b = jointMap[endType] ?: return@forEach
                if (a.confidence < 0.35f || b.confidence < 0.35f) return@forEach

                val avgZ = ((a.z + b.z) * 0.5f).coerceIn(-0.45f, 0.45f)
                val depthT = ((avgZ + 0.45f) / 0.90f).coerceIn(0f, 1f)
                val boneColor = if (depthT < 0.5f) {
                    lerp(nearColor, midColor, depthT * 2f)
                } else {
                    lerp(midColor, farColor, (depthT - 0.5f) * 2f)
                }
                val alpha = (minOf(a.confidence, b.confidence) * 0.78f).coerceIn(0.25f, 0.85f)

                val p1 = Offset(a.x * w, a.y * h)
                val p2 = Offset(b.x * w, b.y * h)

                drawLine(
                    color = boneColor.copy(alpha = alpha * 0.25f),
                    start = p1,
                    end = p2,
                    strokeWidth = 5.5f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = boneColor.copy(alpha = alpha),
                    start = p1,
                    end = p2,
                    strokeWidth = 2.2f,
                    cap = StrokeCap.Round
                )
            }

            // 2. Draw depth-shaded 3D joint nodes
            pose.joints.forEach { j ->
                if (j.confidence < 0.38f) return@forEach
                val depthT = ((j.z.coerceIn(-0.45f, 0.45f) + 0.45f) / 0.90f).coerceIn(0f, 1f)
                val nodeColor = if (depthT < 0.5f) {
                    lerp(nearColor, midColor, depthT * 2f)
                } else {
                    lerp(midColor, farColor, (depthT - 0.5f) * 2f)
                }
                val radius = (5.2f - depthT * 1.8f).coerceIn(2.6f, 5.4f)
                val center = Offset(j.x * w, j.y * h)
                drawCircle(
                    color = nodeColor.copy(alpha = 0.28f),
                    radius = radius * 1.85f,
                    center = center
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.92f),
                    radius = radius * 0.55f,
                    center = center
                )
                drawCircle(
                    color = nodeColor.copy(alpha = 0.92f),
                    radius = radius,
                    center = center
                )
            }
        }

        // 3. Compact 360° Yaw & Facing badge
        val yawInt = ((pose.yawDegrees360.roundToInt() % 360) + 360) % 360
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.48f))
                .border(0.8.dp, midColor.copy(alpha = 0.48f), RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(nearColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "3D • $facingLabel • ${yawInt}°",
                style = OledMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White.copy(alpha = 0.94f),
                maxLines = 1
            )
        }
    }
}
