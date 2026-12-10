package com.xlrr.roambendom.ui.detailScreen

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.xlrr.roambendom.data.ArtworkTag
import com.xlrr.roambendom.utils.CommandBox
import com.xlrr.roambendom.utils.CommandData
import com.xlrr.roambendom.utils.orResource
import roambendom.composeapp.generated.resources.Res
import roambendom.composeapp.generated.resources.copy
import roambendom.composeapp.generated.resources.jump

@Composable
fun ArtworkTagChip(
    tag: ArtworkTag,
    onJump: () -> Unit,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CommandBox(
        modifier,
        listOf(
            CommandData(Res.string.copy.orResource(), onCopy),
            CommandData(Res.string.jump.orResource(), onJump)
        )
    ) {
        TagChipBody(tag, onJump, onCopy)
    }
}

@Composable
private fun TagChipBody(
    tag: ArtworkTag,
    onJump: () -> Unit,
    onCopy: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val hasCount = tag.count > 0
    val outerShape = RoundedCornerShape(8.dp)
    val innerShape = if (hasCount) RoundedCornerShape(
        topStart = 8.dp, topEnd = 5.dp, bottomEnd = 5.dp, bottomStart = 8.dp
    ) else outerShape

    Row(
        Modifier.height(28.dp)
            .clip(outerShape)
            .background(cs.surfaceContainerHighest)
            .combinedClickable(
                onClick = onJump,
                onLongClick = onCopy
            )
            .padding(end = if (hasCount) 3.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.fillMaxHeight()
                .clip(innerShape)
                .background(cs.primaryContainer)
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                tag.tag,
                color = cs.onPrimaryContainer,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1
            )
        }
        if (hasCount) {
            Text(
                formatTagCount(tag.count),
                Modifier.padding(start = 2.dp, end = 6.dp),
                color = cs.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1
            )
        }
    }
}

/** 数量展示：不足 1000 直接显示，否则保留一位小数并加 k。 */
fun formatTagCount(count: Int): String {
    if (count < 1000) return count.toString()
    val tenths = count.toLong() * 10 / 1000
    return "${tenths / 10}.${tenths % 10}k"
}
