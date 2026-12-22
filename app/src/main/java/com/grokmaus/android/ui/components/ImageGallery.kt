package com.grokmaus.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grokmaus.android.data.WireAttachment
import com.grokmaus.android.ui.theme.MausDimens

/**
 * 多图画廊：横向滑动的图片带，边缘露出下一张、右上角计数、底部圆点指示
 * （对照 MyMaus image_gallery.dart 的 ImageStrip 结构与行为）。
 *
 * 布局组件不加载图片：每张瓦片由调用方用既有附件管线渲染（tile 内容），点击
 * 瓦片经 onOpen(index) 走调用方已有的全屏预览。
 */
@Composable
fun ChatImageGallery(
    items: List<WireAttachment>,
    counterColor: Color,
    dotActiveColor: Color,
    dotInactiveColor: Color,
    tile: @Composable (WireAttachment) -> Unit,
    onOpen: (Int) -> Unit
) {
    if (items.size < 2) return
    val listState = rememberLazyListState()
    val current by remember(items.size) {
        derivedStateOf { listState.firstVisibleItemIndex }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Box {
            LazyRow(
                state = listState,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(end = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(MausDimens.RadiusContainer))
            ) {
                items(items.size) { index ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        tile(items[index])
                    }
                }
            }
            Text(
                text = "${current + 1}/${items.size}",
                color = counterColor,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            )
        }
        Row(
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
        ) {
            repeat(items.size) { index ->
                Box(
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .size(width = if (index == current) 14.dp else 6.dp, height = 6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (index == current) dotActiveColor else dotInactiveColor)
                )
            }
        }
    }
}
