package com.xlrr.roambendom.ui.loginScreen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xlrr.roambendom.config.ConfigUtil
import com.xlrr.roambendom.data.MessageData
import com.xlrr.roambendom.manager.MessageManager
import com.xlrr.roambendom.utils.GlobalData
import com.xlrr.roambendom.utils.PixivTokenUtil
import com.xlrr.roambendom.utils.StringOrResource
import com.xlrr.roambendom.utils.orResource
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import roambendom.composeapp.generated.resources.Res
import roambendom.composeapp.generated.resources.confirm
import roambendom.composeapp.generated.resources.desktop_login_info
import roambendom.composeapp.generated.resources.message_login_current_user
import roambendom.composeapp.generated.resources.message_login_failed
import roambendom.composeapp.generated.resources.message_login_succeeded

@Composable
fun DesktopWaitScreen() {
    val txt = rememberTextFieldState()
    val ss = rememberCoroutineScope()
    var load by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 524.dp)) {
            Text(stringResource(Res.string.desktop_login_info))
            OutlinedTextField(
                txt,
                label = {Text("code or url...")},
                lineLimits = TextFieldLineLimits.SingleLine,
                enabled = !load,
            )
            TextButton({
                ss.launch {
                    val mt = "code=([^&]+)".toRegex().find(txt.text.toString())
                    val final = if (mt != null && mt.groups[1]?.value?.isNotEmpty() == true) {
                        mt.groups[1]?.value!!
                    } else {
                        txt.text.toString()
                    }
                    load = true
                    PixivTokenUtil.handleCode(final)
                    val flag = ConfigUtil.pixivRToken.value.isNotEmpty()
                            && PixivTokenUtil.verifyToken(ConfigUtil.getPRToken())
                    if (flag) {
                        GlobalData.nav.defaultBack()
                        PixivTokenUtil.awaitCurrentUserOnline()?.let {
                            MessageManager.addMessage(MessageData(
                                Res.string.message_login_succeeded.orResource(),
                                Res.string.message_login_current_user.orResource(it.name),
                            ))
                        }
                    } else {
                        MessageManager.addMessage(MessageData(
                            Res.string.message_login_failed.orResource(),
                            StringOrResource.EMPTY
                        ))
                    }
                    GlobalData.nav.defaultBack()
                }
            }, enabled = txt.text.isNotEmpty()) {
                Text(stringResource(Res.string.confirm))
            }
        }
    }
}