package com.ghostrun.editor.launcher

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun OobeProgressBar(step: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().height(4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        repeat(OobeTokens.StepCount) { index ->
            val active = index == step - 1
            val done = index < step - 1
            val weight by animateFloatAsState(
                targetValue = if (active) OobeTokens.ActiveWeight else 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 220f),
                label = "segWeight$index",
            )
            val alpha by animateFloatAsState(
                targetValue = when {
                    active -> 1f
                    done -> OobeTokens.DoneAlpha
                    else -> OobeTokens.FutureAlpha
                },
                animationSpec = tween(OobeTokens.ProgressColorMs, easing = OobeTokens.EaseEmphasized),
                label = "segAlpha$index",
            )
            Box(
                Modifier
                    .weight(weight)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(OobePalette.Accent.copy(alpha = alpha)),
            )
        }
    }
}

@Composable
fun OptionChips(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { index, label ->
            val isSelected = index == selected
            Box(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) OobePalette.Accent.copy(alpha = 0.16f) else OobePalette.Field)
                    .border(
                        1.dp,
                        if (isSelected) OobePalette.Accent.copy(alpha = 0.55f) else OobePalette.Border,
                        RoundedCornerShape(12.dp),
                    )
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (isSelected) OobePalette.Accent else OobePalette.Muted,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
fun ToggleChips(
    options: List<String>,
    selected: List<Boolean>,
    onToggle: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { index, label ->
            val isSelected = selected.getOrElse(index) { false }
            Box(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) OobePalette.Accent.copy(alpha = 0.16f) else OobePalette.Field)
                    .border(
                        1.dp,
                        if (isSelected) OobePalette.Accent.copy(alpha = 0.55f) else OobePalette.Border,
                        RoundedCornerShape(12.dp),
                    )
                    .clickable { onToggle(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (isSelected) OobePalette.Accent else OobePalette.Muted,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = OobePalette.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(3.dp))
            Text(description, color = OobePalette.Muted, fontSize = 11.sp, lineHeight = 15.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun FieldLabel(text: String) {
    Text(text, color = OobePalette.Muted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
}

@Composable
fun LabeledField(
    label: String,
    value: String,
    placeholder: String,
    onValue: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        FieldLabel(label)
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(OobePalette.Field)
                .border(1.dp, OobePalette.Border, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(placeholder, color = OobePalette.Muted.copy(alpha = 0.7f), fontSize = 12.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onValue,
                singleLine = true,
                textStyle = TextStyle(color = OobePalette.Text, fontSize = 13.sp),
                cursorBrush = SolidColor(OobePalette.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun PortField(
    value: String,
    onValue: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .height(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(OobePalette.Field)
            .border(1.dp, OobePalette.Border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = value,
            onValueChange = { raw -> onValue(raw.filter { it.isDigit() }.take(5)) },
            singleLine = true,
            textStyle = TextStyle(color = OobePalette.Text, fontSize = 13.sp),
            cursorBrush = SolidColor(OobePalette.Accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun CheckRow(checked: Boolean, text: String, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onToggle() }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (checked) OobePalette.Accent else Color.Transparent)
                .border(1.dp, if (checked) OobePalette.Accent else OobePalette.Border, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(text, color = if (checked) OobePalette.Text else OobePalette.Muted, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

@Composable
fun CardDivider() {
    top.yukonga.miuix.kmp.basic.HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        thickness = 1.dp,
        color = OobePalette.Border,
    )
}

