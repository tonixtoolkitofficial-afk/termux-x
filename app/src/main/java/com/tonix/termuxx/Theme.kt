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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.*

object C {
    val bg = Color(0xFF000000)
    val panel = Color(0xFF0B0B10)
    val panel2 = Color(0xFF15151D)
    val red = Color(0xFFFF2A2A)
    val redText = Color(0xFFFF4D4D)
    val redDim = Color(0xFF7A0F0F)
    val purple = Color(0xFFB66DFF)
    val white = Color(0xFFF2F2F2)
    val muted = Color(0xFF8A8A96)
    val green = Color(0xFF3DDC84)
    val amber = Color(0xFFFFB020)
}

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

@Composable
fun TermuxXTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.red, onPrimary = Color.White, secondary = C.purple,
            background = C.bg, onBackground = C.white, surface = C.panel, onSurface = C.white,
            surfaceVariant = C.panel2, outline = C.redDim
        ),
        content = content
    )
}

@Composable
fun HudCard(
    modifier: Modifier = Modifier,
    accent: Color = C.red,
    pad: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(C.panel2, C.panel)))
            .border(1.dp, Brush.linearGradient(listOf(accent.copy(alpha = .9f), accent.copy(alpha = .15f), accent.copy(alpha = .6f))), shape)
            .padding(pad),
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
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(if (filled) accent.copy(alpha = .25f) else Color.Transparent)
            .border(1.dp, accent.copy(alpha = if (filled) .9f else .5f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = C.white, fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = C.red,
                uncheckedThumbColor = C.muted, uncheckedTrackColor = C.panel2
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
