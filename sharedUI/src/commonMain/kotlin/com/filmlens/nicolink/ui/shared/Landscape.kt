package com.filmlens.nicolink.ui.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** 横屏判定：屏幕宽 > 高。竖屏布局保持原样。 */
@Composable
fun isLandscape(): Boolean {
    val configuration = LocalConfiguration.current
    return configuration.screenWidthDp > configuration.screenHeightDp
}

/**
 * 中文逐字竖排文字：一个字一行，用于横屏侧边按钮 / Tab。
 * 与「整段旋转 90°」不同，这里保持每个字正立。
 */
@Composable
fun VerticalText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 14.sp,
    fontWeight: FontWeight = FontWeight.Normal,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        text.forEach { ch ->
            Text(
                text = ch.toString(),
                color = color,
                fontSize = fontSize,
                fontWeight = fontWeight,
            )
        }
    }
}
