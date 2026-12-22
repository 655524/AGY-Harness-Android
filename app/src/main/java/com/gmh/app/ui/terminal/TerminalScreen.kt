package com.gmh.app.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gmh.app.core.runtime.RuntimeState
import com.gmh.app.data.remote.BridgeClient
import com.sakana.liquidglass.controls.LiquidGlassSegmentedControl
import com.sakana.liquidglass.primitives.AppleGlassTextField
import com.sakana.liquidglass.primitives.ApplePrimaryButton
import com.sakana.liquidglass.primitives.AppleSecondaryButton
import com.sakana.liquidglass.primitives.AppleSectionCard
import com.sakana.liquidglass.theme.LiquidGlassTheme
import com.sakana.liquidglass.theme.LocalStableStatusBarTop

@Composable
fun TerminalScreen(
    runtimeState: RuntimeState,
    modifier: Modifier = Modifier
) {
    val colors = LiquidGlassTheme.colors
    val statusBarTop = LocalStableStatusBarTop.current
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val bottomPadding = if (imeBottom > navBarBottom) imeBottom + 10.dp else navBarBottom + 100.dp

    val terminalOutput by BridgeClient.terminalOutput.collectAsState()
    val isConnected by BridgeClient.connected.collectAsState()
    var commandInput by remember { mutableStateOf("") }
    var tabIndex by remember { mutableIntStateOf(0) }

    val displayText = if (tabIndex == 0) {
        terminalOutput.ifEmpty { "[GMH 终端] 等待本地 Bridge 连接..." }
    } else {
        runtimeState.prootLogs.joinToString("\n").ifEmpty { "[Proot 日志] 暂无输出" }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                top = statusBarTop + 12.dp,
                start = 16.dp,
                end = 16.dp,
                bottom = bottomPadding
            ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "终端与诊断",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = colors.labelPrimary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppleSecondaryButton(
                    text = "Ctrl+C",
                    verticalPadding = 7.dp,
                    onClick = { BridgeClient.sendTerminalInterrupt() }
                )
                AppleSecondaryButton(
                    text = "清屏",
                    verticalPadding = 7.dp,
                    onClick = { BridgeClient.clearTerminalOutput() }
                )
            }
        }

        LiquidGlassSegmentedControl(
            items = listOf("容器终端", "Proot 日志"),
            selectedIndex = tabIndex,
            onSelect = { tabIndex = it },
            accentPill = true,
            modifier = Modifier.fillMaxWidth()
        )

        AppleSectionCard(
            cornerRadius = 18.dp,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0A0C0F), RoundedCornerShape(18.dp))
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = displayText,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF9BE9A8)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppleGlassTextField(
                value = commandInput,
                onValueChange = { commandInput = it },
                placeholder = "输入 Shell 命令...",
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            ApplePrimaryButton(
                text = "执行",
                enabled = isConnected && commandInput.isNotBlank(),
                verticalPadding = 11.dp,
                onClick = {
                    BridgeClient.sendTerminalInput(commandInput + "\n")
                    commandInput = ""
                    tabIndex = 0
                }
            )
        }
    }
}
