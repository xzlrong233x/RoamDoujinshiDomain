package com.xlrr.roambendom.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.xlrr.roambendom.config.CalUI
import com.xlrr.roambendom.config.ConfigUtil
import com.xlrr.roambendom.getFormatVersionString
import com.xlrr.roambendom.manager.SearchTokenManager
import com.xlrr.roambendom.nav.Routes
import com.xlrr.roambendom.utils.AskUrlWayDialog
import com.xlrr.roambendom.utils.CenterFlowRow
import com.xlrr.roambendom.utils.GlobalData
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import roambendom.composeapp.generated.resources.*

@Composable
fun SettingScreen(modifier: Modifier) {
    var clickUrl: String? by remember { mutableStateOf(null) }
    Box(modifier.fillMaxSize(), Alignment.Center) {
        Column(Modifier.widthIn(0.dp, 712.dp).fillMaxSize()
            .padding(6.dp, 0.dp).verticalScroll(rememberScrollState()),
            Arrangement.spacedBy(6.dp)) {
            Text(stringResource(Res.string.setting_title), style = MaterialTheme.typography.headlineMedium)
            CalUI(ConfigUtil.forceGrid)
            CalUI(ConfigUtil.useMultithread)
            CalUI(ConfigUtil.streamDisplay)
            CalUI(ConfigUtil.disableHistoryRecord)
            CalUI(ConfigUtil.enableVolumeTurn)
            Spacer(Modifier.height(16.dp))
            CalUI(ConfigUtil.pixivLanguage)
            CenterFlowRow(Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.pixiv_login))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button({ GlobalData.nav.push(Routes.Auth.Choose())}) {
                        Text(stringResource(Res.string.pixiv_login_btn))
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            var size by remember {
                mutableStateOf(SearchTokenManager.requestHistory("").size)
            }
            CenterFlowRow(Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.search_key_history))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(stringResource(Res.string.search_key_count).format(size), style = MaterialTheme.typography.labelMedium)
                    Button({ SearchTokenManager.clear(); size = 0}, enabled = size > 0) {
                        Text(stringResource(Res.string.clear_all))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            CalUI(ConfigUtil.fastSafeMode)
            Spacer(Modifier.height(12.dp))
            CenterFlowRow(Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.version))
                Text(getFormatVersionString())
            }
            CenterFlowRow(Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.related_link))
                FlowRow() {
                    IconButton({clickUrl = "https://github.com/xzlrong233x/RoamDoujinshiDomain"}) {
                        Icon(painterResource(Res.drawable.github_icon), contentDescription = null)
                    }
                }
            }
        }
    }
    AskUrlWayDialog(clickUrl) { clickUrl = it }
}

@Composable
@Preview
fun SetTest() {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text("233")
                Button({}) {Text("456")}
            }
        }
    }
}