package ec.edu.yachaytech.arm4dof.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ec.edu.yachaytech.arm4dof.Features
import ec.edu.yachaytech.arm4dof.R

/** Mascot poses (PNG with transparent background in res/drawable-nodpi). */
enum class Pose(val res: Int, val desc: String) {
    SALUDO(R.drawable.avatar_saludo, "Mascot waving"),
    CARA(R.drawable.avatar_cara, "Mascot smiling"),
    IDEA(R.drawable.avatar_idea, "Mascot with an idea"),
    BUSCAR(R.drawable.avatar_buscar, "Mascot searching"),
    CELEBRAR(R.drawable.avatar_celebrar, "Mascot celebrating"),
    DUDA(R.drawable.avatar_duda, "Mascot with a question"),
}

/** The mascot alone, floating gently. */
@Composable
fun Avatar(pose: Pose, size: Dp = 96.dp, modifier: Modifier = Modifier) {
    if (!Features.AVATAR) return
    val t = rememberInfiniteTransition(label = "avatar")
    val dy by t.animateFloat(0f, -6f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "float")
    Image(
        painterResource(pose.res), pose.desc,
        modifier.size(size).graphicsLayer { translationY = dy * density },
    )
}

/**
 * Mascot with an RPG-style dialog box: the text is typed letter by letter, a ▼ blinks when it is done,
 * and tapping the box shows the whole text at once. If the avatar is turned off, only the box stays.
 */
@Composable
fun AvatarTip(pose: Pose, text: String, modifier: Modifier = Modifier, size: Dp = 84.dp) {
    var shown by remember(text) { mutableIntStateOf(0) }
    LaunchedEffect(text) {
        while (shown < text.length) { delay(if (text[shown] in ".,!?") 120 else 22); shown++ }
    }
    val pop = remember { Animatable(1f) }
    LaunchedEffect(pose) { pop.snapTo(0.75f); pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 400f)) }
    val blink = rememberInfiniteTransition(label = "blink")
    val arrow by blink.animateFloat(0f, 1f, infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "arrow")

    Row(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }) { Avatar(pose, size) }
        Box(Modifier.weight(1f)) {
            // window with a double border, like a classic RPG text box
            Surface(
                color = Q.Ink,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(2.dp, Q.Lime),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                    .clickable { shown = text.length },
            ) {
                Surface(
                    color = Q.SurfaceHigh,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, Q.Purple),
                    modifier = Modifier.padding(3.dp),
                ) {
                    Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 16.dp)) {
                        // full text kept invisible so the box does not change size while typing
                        Text(text, fontSize = 16.sp, color = Color.Transparent, fontFamily = Mono)
                        Text(text.take(shown), fontSize = 16.sp, color = Q.Text, fontFamily = Mono)
                    }
                }
            }
            Text(
                "ARMI", fontSize = 13.sp, fontWeight = FontWeight.Black, color = Q.Ink,
                modifier = Modifier.padding(start = 10.dp)
                    .background(Q.Lime, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 1.dp),
            )
            if (shown >= text.length) Text(
                "▼", fontSize = 14.sp, color = Q.Lime.copy(alpha = arrow),
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 4.dp),
            )
        }
    }
}

/** What a tab turned off in Features.kt shows. */
@Composable
fun UnavailableScreen(name: String) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Avatar(Pose.DUDA, 160.dp)
        Text("Not available", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Q.Lime,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
        Text("The \"$name\" section is turned off in this version of the app.", fontSize = 16.sp,
            color = Q.Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
    }
}

/** What a section (card) turned off in Features.kt shows. */
@Composable
fun UnavailableCard(title: String) {
    SectionCard(title) {
        Text("Not available in this version.", color = Q.Muted, fontSize = 15.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/** Red alert with the worried mascot, for out-of-range targets and errors. */
@Composable
fun AlertBox(title: String, message: String, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null) {
    Surface(
        color = Q.DangerDark.copy(alpha = 0.55f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(2.dp, Q.Danger),
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(Pose.DUDA, 72.dp)
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text("⚠ $title", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Q.Danger)
                Text(message, fontSize = 16.sp, color = Color.White, modifier = Modifier.padding(top = 2.dp))
            }
            if (onClose != null) Text("✕", fontSize = 20.sp, color = Q.Danger, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onClose).padding(8.dp))
        }
    }
}
