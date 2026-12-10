package com.xlrr.roambendom.ui.loginScreen

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalClipboard
import com.xlrr.roambendom.LocalStringResStorage
import com.xlrr.roambendom.clipEntryOf
import com.xlrr.roambendom.data.MessageData
import com.xlrr.roambendom.manager.MessageManager
import com.xlrr.roambendom.nav.Routes
import com.xlrr.roambendom.utils.GlobalData
import com.xlrr.roambendom.utils.PixivTokenUtil
import com.xlrr.roambendom.utils.StringOrResource
import com.xlrr.roambendom.utils.orResource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import java.awt.Desktop

@Composable
actual fun AskConfirmButton(
    viewModel: LoginViewModel,
    dismiss: () -> Unit,
    cs: CoroutineScope
) {
    val clip = LocalClipboard.current
    val ss = rememberCoroutineScope()
    val sr = LocalStringResStorage.current
    TextButton({
        val n = Desktop.getDesktop()
        if (!n.isSupported(Desktop.Action.BROWSE)) return@TextButton
        PixivTokenUtil.genCodeChallenge()
        ss.launch {
            clip.setClipEntry(clipEntryOf(PixivTokenUtil.genPixivLoginUrl()))
            sr["copied_label"]?.let {
                MessageManager.addMessage(MessageData(
                    it.orResource(),
                    sr["message_turn_browser_login"]?.orResource() ?: StringOrResource.EMPTY
                ))
            }
        }
        //n.browse(URI(PixivTokenUtil.genPixivLoginUrl()))
        GlobalData.nav.push(Routes.Auth.Wait)
    }) {
        LocalStringResStorage.current["confirm"]?.let{ Text(stringResource(it)) }
    }
}