package com.framelock.app.capture

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import com.framelock.app.ui.*
import kotlinx.coroutines.*

import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import java.io.File

@Composable
internal fun GalleryGrid(files:List<File>,filter:Int,setFilter:(Int)->Unit,grid:LazyGridState,
                         back:()->Unit,load:(File)->android.graphics.Bitmap?,open:(Int)->Unit) {
    LightStatusBar()
    Column(Modifier.fillMaxSize().background(CanvasWhite).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            RoundAction(Glyph.Back,"Back",onClick=back)
            Text("Gallery",Modifier.weight(1f),color=Graphite,fontWeight=FontWeight.Bold,fontSize=30.sp,letterSpacing=(-1).sp)
            Text(files.size.toString(),Modifier.background(Orange,RoundedCornerShape(20.dp)).padding(horizontal=14.dp,vertical=7.dp),
                color=Graphite,fontWeight=FontWeight.Bold)
        }
        Row(Modifier.padding(horizontal=16.dp).fillMaxWidth().background(Outline,RoundedCornerShape(18.dp)).padding(4.dp)) {
            listOf("All","Photos","Videos").forEachIndexed { i,name ->
                Box(Modifier.weight(1f).clip(RoundedCornerShape(15.dp)).background(if(i==filter) Graphite else Color.Transparent)
                    .clickable { setFilter(i) }.heightIn(min=48.dp),contentAlignment=Alignment.Center) {
                    Text(name,color=if(i==filter) Color.White else Graphite,fontWeight=FontWeight.SemiBold,fontSize=14.sp)
                }
            }
        }
        if(files.isEmpty()) Column(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.Center,
            horizontalAlignment=Alignment.CenterHorizontally) {
            Symbol(Glyph.Gallery,40.dp,Graphite)
            Spacer(Modifier.height(14.dp))
            Text(listOf("Your first shot starts here","No photos yet","No videos yet")[filter],color=Graphite,fontSize=20.sp,fontWeight=FontWeight.Bold)
            Text("Use Camera below to capture a shot.",color=Graphite,fontSize=14.sp)
        } else LazyVerticalGrid(GridCells.Adaptive(110.dp),state=grid,modifier=Modifier.weight(1f),
                contentPadding=PaddingValues(14.dp),horizontalArrangement=Arrangement.spacedBy(6.dp),
                verticalArrangement=Arrangement.spacedBy(6.dp)) {
            items(files.size,key={ files[it].name }) { index ->
                val file=files[index]
                val video=file.extension=="mp4"
                var image by remember(file) { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(file) {
                    image=withContext(Dispatchers.IO) { runCatching { load(file)?.asImageBitmap() }.getOrNull() }
                }
                Box(Modifier.aspectRatio(.82f).clip(RoundedCornerShape(15.dp)).background(Outline)
                    .clickable(onClickLabel=if(video) "Open video" else "Open photo") { open(index) }) {
                    image?.let { Image(it,file.name,Modifier.fillMaxSize(),contentScale=ContentScale.Crop) }
                    if(video || image==null) Box(Modifier.align(Alignment.BottomStart).padding(7.dp)
                        .background(Graphite.copy(.8f),RoundedCornerShape(12.dp)).padding(7.dp)) {
                        Symbol(if(video) Glyph.Play else Glyph.Gallery,14.dp,Color.White)
                    }
                }
            }
        }
        StudioDock(true)
    }
}
