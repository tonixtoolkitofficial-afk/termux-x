package com.tonix.termuxx

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.*

object C {
    var accentName by mutableStateOf("mono")
    val bg = Color(0xFF000000)
    val panel = Color(0xFF000000)
    val panel2 = Color(0xFF0D0D0D)
    /** The single theme color: pure white in B&W, otherwise the chosen accent. */
    val red: Color get() = when (accentName) {
        "red" -> Color(0xFFFF2A2A)
        "purple" -> Color(0xFFB66DFF)
        "cyan" -> Color(0xFF00E5FF)
        "green" -> Color(0xFF39FF14)
        "amber" -> Color(0xFFFFB020)
        else -> Color(0xFFFFFFFF)
    }
    val redDim: Color get() = when (accentName) {
        "red" -> Color(0xFF7A0F0F)
        "purple" -> Color(0xFF4B2A75)
        "cyan" -> Color(0xFF006B77)
        "green" -> Color(0xFF1B6B0A)
        "amber" -> Color(0xFF7A5200)
        else -> Color(0xFF6A6A6A)
    }
    // Everything below derives from the accent so one theme change recolors the whole app.
    val white: Color get() = red
    val muted: Color get() = red.copy(alpha = 0.6f)
    val green: Color get() = red
    val amber: Color get() = red.copy(alpha = 0.85f)
    val purple: Color get() = red
}

fun toast(ctx: Context, msg: String) { Sfx.info(); Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show() }

@Composable
fun TermuxXTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.red, onPrimary = Color.Black, secondary = C.purple,
            background = C.bg, onBackground = C.white, surface = C.panel, onSurface = C.white,
            surfaceVariant = C.panel2, onSurfaceVariant = C.muted, outline = C.redDim
        ),
        content = content
    )
}

@Composable
fun Logo(size: Dp, modifier: Modifier = Modifier, alpha: Float = 1f, tint: Color? = null) {
    val mono = C.accentName == "mono"
    val k = 1.9f
    val bw = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        .30f * k, .59f * k, .11f * k, 0f, 0f,
        .30f * k, .59f * k, .11f * k, 0f, 0f,
        .30f * k, .59f * k, .11f * k, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )))
    Image(painterResource(R.drawable.logo), null, modifier.size(size).alpha(alpha), colorFilter = if (tint != null) ColorFilter.tint(tint, BlendMode.SrcIn) else if (mono) bw else null)
}

val HudShape = CutCornerShape(topEnd = 12.dp, bottomStart = 12.dp)
val KeyShape = CutCornerShape(topEnd = 7.dp, bottomStart = 7.dp)

@Composable
fun HudCard(
    modifier: Modifier = Modifier,
    accent: Color = C.red,
    pad: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier
            .clip(HudShape)
            .background(C.bg)
            .rBorder(HudShape, Brush.linearGradient(listOf(accent.copy(alpha = .95f), accent.copy(alpha = .3f), accent.copy(alpha = .75f))), 1.dp, 1.7f, 0.5f)
            .padding(pad)
            .rAlpha(2.9f, 0.6f),
        content = content
    )
}

@Composable
fun HudButton(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = C.red,
    filled: Boolean = false,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    val fg = if (filled) Color.Black else C.white
    Row(
        modifier
            .heightIn(min = 44.dp)
            .clip(KeyShape)
            .rBg(if (filled) accent else Color.Transparent, 2.4f)
            .rBorder(KeyShape, SolidColor(accent.copy(alpha = if (filled) 1f else .6f)), 1.dp, 1.8f, 0.5f)
            .clickable { Sfx.click(); onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .rAlpha(2.9f, 0.6f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (filled) Color.Black else accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp)
    }
}

@Composable
fun Sect(text: String, accent: Color = C.red) {
    Text(
        text.uppercase(), color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        letterSpacing = 2.sp, modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
fun SwitchRow(title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = C.white, fontSize = 15.sp)
            Text(desc, color = C.muted, fontSize = 12.sp)
        }
        Switch(
            checked = checked, onCheckedChange = { Sfx.toggle(it); onChange(it) },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black, checkedTrackColor = C.red, checkedBorderColor = C.red,
                uncheckedThumbColor = C.muted, uncheckedTrackColor = C.bg, uncheckedBorderColor = C.muted
            )
        )
    }
}

@Composable
fun ChoiceRow(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label) -> HudButton(label, filled = key == selected) { onSelect(key) } }
    }
}

@Composable
fun NameDialog(
    title: String, initial: String, hint: String = "", password: Boolean = false,
    onOk: (String) -> Unit, onCancel: () -> Unit
) {
    var t by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = C.panel, titleContentColor = C.white, textContentColor = C.white,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = t, onValueChange = { t = it }, singleLine = true,
                placeholder = { Text(hint) },
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.NumberPassword else KeyboardType.Text)
            )
        },
        confirmButton = { TextButton(onClick = { onOk(t) }) { Text("OK", color = C.red) } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel", color = C.muted) } }
    )
}

@Composable
fun ConfirmDialog(title: String, msg: String, onYes: () -> Unit, onNo: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNo,
        containerColor = C.panel, titleContentColor = C.white, textContentColor = C.muted,
        title = { Text(title) }, text = { Text(msg) },
        confirmButton = { TextButton(onClick = onYes) { Text("Yes", color = C.red) } },
        dismissButton = { TextButton(onClick = onNo) { Text("No", color = C.muted) } }
    )
}
