package com.yuzaas.iptvplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.G_ALL
import com.yuzaas.iptvplayer.R

@Composable
fun SearchScreen(vm: AppViewModel, onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val results = remember(q, vm.channels) {
        val t = q.trim()
        if (t.isEmpty()) emptyList() else vm.channels.filter { it.name.contains(t, ignoreCase = true) }.take(300)
    }
    BackHandler { onClose() }

    Box(Modifier.fillMaxSize().background(Palette.bg)) {
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .width(760.dp)
                .padding(top = 32.dp),
        ) {
            PanelTitle(stringResource(R.string.search_title))
            TvTextField(
                label = stringResource(R.string.search_hint),
                value = q,
                onValueChange = { q = it },
                modifier = Modifier.fillMaxWidth(),
                startEditing = true,
            )
            if (q.isNotBlank() && results.isEmpty()) {
                Text(
                    stringResource(R.string.search_empty),
                    color = Palette.sub,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
            LazyColumn(
                modifier = Modifier.padding(top = 12.dp),
                contentPadding = PaddingValues(bottom = 32.dp),
            ) {
                items(results, key = { it.id }) { ch ->
                    TvRow(
                        modifier = Modifier.fillMaxWidth().height(54.dp).padding(vertical = 2.dp),
                        onClick = {
                            vm.play(ch, G_ALL)
                            onClose()
                        },
                    ) { f ->
                        Text(
                            "${ch.number}",
                            color = if (f) Color.White else Palette.sub,
                            fontSize = 14.sp,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.width(56.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Logo(ch.logo, ch.name, Modifier.size(width = 52.dp, height = 36.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            ch.name,
                            color = Color.White,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            groupLabel(ch.group),
                            color = if (f) Color(0xE6FFFFFF) else Palette.dim,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp).width(200.dp),
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }
        }
    }
}
