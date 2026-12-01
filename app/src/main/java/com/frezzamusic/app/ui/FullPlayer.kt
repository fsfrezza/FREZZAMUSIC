package com.frezzamusic.app.ui

import com.frezzamusic.app.links.SharedContent
import com.frezzamusic.app.cast.WifiCast
import com.frezzamusic.app.tv.LanTvServer
import com.frezzamusic.app.tv.ShareSeeServer
import com.frezzamusic.app.tv.DlnaDevice
import com.frezzamusic.app.tv.DlnaDiscovery
import com.frezzamusic.app.tv.DlnaTransport
import android.widget.Toast
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import com.frezzamusic.app.data.LrcParser
import com.frezzamusic.app.model.Track
import com.frezzamusic.app.player.PlaybackController
import com.frezzamusic.app.player.PlaybackService
import com.frezzamusic.app.support.SupportPricing
import kotlinx.coroutines.delay

@Composable fun FullPlayer(track:Track?,pc:PlaybackController,user:com.frezzamusic.app.data.UserLibraryRepository,requestVisualizerAccess:((Boolean)->Unit)->Unit,onPageChanged:(Int)->Unit,onClose:()->Unit){
 val shareContext = androidx.compose.ui.platform.LocalContext.current
 var followTv by remember { mutableStateOf(true) }
 var shareSee by remember { mutableStateOf<ShareSeeServer?>(null) }
 val activeShareSee=shareSee
 DisposableEffect(activeShareSee) { onDispose { activeShareSee?.stop() } }
 LaunchedEffect(shareSee,pc.controller?.mediaItemCount) {
   val player=pc.controller
   if(player!=null) shareSee?.update((0 until player.mediaItemCount).map { player.getMediaItemAt(it) })
 }
 var dlnaDevices by remember { mutableStateOf<List<DlnaDevice>>(emptyList()) }
 var dlnaScanning by remember { mutableStateOf(false) }
 var showDlnaPicker by remember { mutableStateOf(false) }
 var activeDlna by remember { mutableStateOf<DlnaDevice?>(null) }
 var lanTv by remember { mutableStateOf<LanTvServer?>(null) }
 var lastLanPage by remember { mutableIntStateOf(0) }
 var showLanTv by remember { mutableStateOf(false) }
 var sendAudioToTv by remember { mutableStateOf(false) }
 var tvAudioPaused by remember { mutableStateOf(false) }
 val serverForLifecycle = lanTv
 DisposableEffect(serverForLifecycle) { onDispose { serverForLifecycle?.stop() } }
 val p=pc.controller; var page by remember{mutableIntStateOf(0)}; LaunchedEffect(page){onPageChanged(page)}; var pos by remember{mutableLongStateOf(p?.currentPosition?:0L)}; var support by remember{mutableStateOf(false)}; var playlistPicker by remember{mutableStateOf(false)}
 LaunchedEffect(p?.isPlaying,p?.currentMediaItemIndex){while(true){pos=p?.currentPosition?:0L;delay(100)}}
 val dur=(p?.duration?:0L).coerceAtLeast(0L)
  LaunchedEffect(lanTv,track?.id,p?.currentMediaItem?.localConfiguration?.uri) {
    lanTv?.setAudioSource(p?.currentMediaItem?.localConfiguration?.uri?.toString())
  }

 LaunchedEffect(page, followTv) { if (followTv) lastLanPage = page }
 LaunchedEffect(lanTv, track?.id, lastLanPage, pos, p?.isPlaying, sendAudioToTv, tvAudioPaused) {
   if (track != null) {
     lanTv?.publish(lastLanPage, track.title, track.artist, track.album, track.lrc, pos, p?.isPlaying==true, sendAudioToTv && !tvAudioPaused)
   }
 }
 LaunchedEffect(page,followTv,track?.id) {
   if(track!=null && followTv && page in 0..1) {
     WifiCast.syncScreen(shareContext,page,true,track.lrc,track.title,track.artist)
   }
 }
 PlayerBackdrop(track) {
 Column(Modifier.fillMaxSize().padding(horizontal=16.dp,vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally){
  var favoriteRevision by remember{mutableIntStateOf(0)};val favorite=track?.id?.let{user.favorites().contains(it)}==true
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){IconButton(onClose){Icon(Icons.Default.KeyboardArrowDown,"Fechar")};track?.let { song -> SharedContent.trackUrl(song)?.let { link -> IconButton(onClick = { SharedContent.share(shareContext, song.artist + " — " + song.title, link) }) { Icon(Icons.Default.Share, "Compartilhar música") } } };Text("Tocando agora",Modifier.weight(1f),fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis);IconButton(onClick={track?.let{user.toggleFavorite(it.id);favoriteRevision++}},enabled=track!=null){Icon(if(favorite)Icons.Default.Favorite else Icons.Default.FavoriteBorder,"Favorita")};IconButton(onClick={playlistPicker=true},enabled=track!=null){Icon(Icons.Default.PlaylistAdd,"Adicionar à playlist")};if(track?.remote==true)IconButton(onClick={support=true}){Icon(Icons.Default.Download,"Apoiar e baixar")}}
  TabRow(page, containerColor = Color.Transparent){Tab(page==0,{page=0},text={Text("Tocar",maxLines=1)});Tab(page==1,{page=1},text={Text("Letras")});Tab(page==2,{page=2},text={Text("Fila")});Tab(page==3,{page=3},text={Text("Áudio")})}
  Box(Modifier.weight(1f).fillMaxWidth()) {
   when(page){0->PlayerPage(track);1->LyricsPage(track,pos, { pc.audioUri(it) });2->QueuePage(pc);else->AudioPage(pc,requestVisualizerAccess)}
  }
  ExpandedPlayerFooter(track, pc, pos, dur)
 }
 }
 if(showDlnaPicker) AlertDialog(
   onDismissRequest={showDlnaPicker=false},
   title={Text("TVs disponíveis no Wi-Fi")},
   text={Column {
     if(dlnaScanning) CircularProgressIndicator()
     else if(dlnaDevices.isEmpty()) Text("Nenhuma TV DLNA encontrada. Verifique se TV e celular estão no mesmo Wi-Fi e se a TV oferece reprodução por rede (DLNA/UPnP).")
     else dlnaDevices.forEach { device ->
       TextButton(onClick={
         showDlnaPicker=false
         val server = lanTv ?: LanTvServer(shareContext.applicationContext).also { if(it.start())lanTv=it }
         val uri = p?.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty()
         server.setAudioSource(uri)
         val url = server.address
         if(url==null || uri.isBlank()) Toast.makeText(shareContext,"Não foi possível preparar o áudio para a TV",Toast.LENGTH_LONG).show()
         else DlnaTransport.play(device,"${url}/audio?code=${server.pairingCode}",track?.title.orEmpty()) { ok,message ->
           Toast.makeText(shareContext,message,Toast.LENGTH_LONG).show()
           if(ok){activeDlna=device;p?.pause()}
         }
       }) { Text(device.name) }
     }
   }},
   confirmButton={TextButton(onClick={showDlnaPicker=false}){Text("Fechar")}}
 )
 if(showLanTv && lanTv!=null) AlertDialog(onDismissRequest={showLanTv=false},
   title={Text("Conectar TV pelo Wi-Fi")},
   text={Column {
     Text("Na TV, abra o navegador e digite:")
     Text(lanTv?.address ?: "Wi-Fi indisponível",fontWeight=FontWeight.Bold)
     Text("Código de pareamento: ${lanTv?.pairingCode}")
     Text("O celular e a TV precisam estar na mesma rede. O áudio continua no celular nesta fase; a TV mostra o estado do player.")
   }},
   confirmButton={TextButton(onClick={showLanTv=false}){Text("Concluído")}},
   dismissButton={TextButton(onClick={lanTv?.stop();lanTv=null;showLanTv=false}){Text("Desconectar")}})
 if(playlistPicker&&track!=null)AlertDialog(onDismissRequest={playlistPicker=false},title={Text("Adicionar à lista")},text={Column{val playlists=user.playlists();if(playlists.isEmpty())Text("Nenhuma lista criada.") else playlists.forEach{pl->TextButton(onClick={user.addToPlaylist(pl.id,track.id);playlistPicker=false},modifier=Modifier.fillMaxWidth()){Text(pl.name)}}}},confirmButton={TextButton({playlistPicker=false}){Text("Fechar")}})
 if(support)AlertDialog(onDismissRequest={support=false},icon={Icon(Icons.Default.Favorite,null)},title={Text("Gostou desta música? Apoie o projeto")},text={Text("Todas as músicas podem ser ouvidas gratuitamente. Sua contribuição ajuda a manter o aplicativo e a produção de novas músicas. Como agradecimento, o download em alta qualidade será liberado quando o sistema de contribuições estiver ativo.\n\nFaixa: ${SupportPricing.formatBrl(track?.downloadPriceBrl ?: SupportPricing.TRACK_PRICE_BRL)}. Álbuns: ${SupportPricing.formatBrl(SupportPricing.albumPrice(8))} a ${SupportPricing.formatBrl(SupportPricing.albumPrice(17))}, conforme a quantidade de faixas.")},confirmButton={TextButton({support=false}){Text("Entendi")}},dismissButton={TextButton({support=false}){Text("Agora não")}})
}
@Composable private fun PlayerPage(t:Track?) {
 Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
  Spacer(Modifier.height(20.dp))
  if (!t?.artwork.isNullOrBlank()) Card(Modifier.fillMaxWidth().heightIn(max = 340.dp).aspectRatio(1f)) {
   AsyncImage(model = t?.artwork, contentDescription = "Capa de ${t?.album.orEmpty()}", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
  } else Icon(Icons.Default.Album, null, Modifier.size(180.dp), tint = MaterialTheme.colorScheme.primary)
  Spacer(Modifier.height(16.dp)); VisualizerView()
  Text(t?.album.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
 }
}
@Composable internal fun LocalLyricsPage(t: Track?, pos: Long, audioUri: suspend (Track) -> String) {
 val lrc = t?.lrc
 if (t != null && !lrc.isNullOrBlank()) {
  val lines = remember(lrc) { LrcParser.parse(lrc) }
  val cues = remember(lines) {
   lines.mapIndexed { index, line ->
    com.frezzamusic.app.data.SubtitleCue(line.timeMs, lines.getOrNull(index + 1)?.timeMs ?: Long.MAX_VALUE, line.text)
   }
  }
  Column(Modifier.fillMaxSize()) {
   LyricsPlaybackPosition(t, "embedded", pos, cues, audioUri) { activeCues, adjustedPosition, edit ->
    TextButton(onClick = edit, modifier = Modifier.align(Alignment.End)) { Text("Sincronizar letra") }
    val current = activeCues.indexOfLast { it.startMs <= adjustedPosition }
    key(t.id, lrc) { Box(Modifier.weight(1f)) { SyncedLyricsView(lines.map { it.text }, current) } }
   }
  }
 } else Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
  Text(t?.lyrics ?: "Nenhuma letra disponível para esta faixa.", Modifier.padding(24.dp))
 }
}
@Composable private fun QueuePage(pc:PlaybackController){val p=pc.controller;val entries=(0 until (p?.mediaItemCount?:0)).toList();LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(vertical=12.dp)){items(entries){i->val item=p?.getMediaItemAt(i);ListItem(headlineContent={Text(item?.mediaMetadata?.title?.toString()?:"Faixa")},supportingContent={Text(item?.mediaMetadata?.artist?.toString().orEmpty())},leadingContent={Text((i+1).toString())},trailingContent={if(i==p?.currentMediaItemIndex)Icon(Icons.Default.GraphicEq,"Tocando")},modifier=Modifier.clickable{p?.seekToDefaultPosition(i);p?.play()})};if(entries.isEmpty())item{Text("A fila está vazia.",Modifier.padding(24.dp))}}}
@Composable private fun VisualizerView(){
 var values by remember{mutableStateOf(emptyList<Int>())};var enabled by remember{mutableStateOf(PlaybackService.visualizerEnabled)}
 LaunchedEffect(Unit){while(true){enabled=PlaybackService.visualizerEnabled;values=PlaybackService.spectrum;delay(35)}}
 if(enabled) Row(Modifier.fillMaxWidth().height(58.dp),horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.Bottom){
  val bars=if(values.isNotEmpty())values else List(24){0}
  bars.forEach{v->val level=(v.coerceIn(0,128)/128f);Box(Modifier.weight(1f).height((4f+level*52f).dp).background(MaterialTheme.colorScheme.primary))}
 }
}
@Composable private fun AudioPage(pc:PlaybackController,requestVisualizerAccess:((Boolean)->Unit)->Unit){
 var refresh by remember{mutableIntStateOf(0)}; val available=PlaybackService.equalizerAvailable; val presets=PlaybackService.presetNames;val player=pc.controller;var volume by remember{mutableFloatStateOf(player?.volume?:1f)};var visualizerEnabled by remember{mutableStateOf(PlaybackService.visualizerEnabled)}
 LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(vertical=16.dp)){
  item{Text("Volume",fontWeight=FontWeight.Bold);Row(verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.VolumeDown,null);Slider(volume,{volume=it;player?.volume=it},Modifier.weight(1f),valueRange=0f..1f);Icon(Icons.Default.VolumeUp,null)};Text("Velocidade",fontWeight=FontWeight.Bold);Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf(.75f,1f,1.25f,1.5f).forEach{s->FilterChip(selected=kotlin.math.abs((player?.playbackParameters?.speed?:1f)-s)<.01f,onClick={pc.setSpeed(s);refresh++},label={Text("${s}x")})}};Text("Timer",fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=8.dp));Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf(15,30,60).forEach{m->AssistChip(onClick={pc.sleepTimer(m)},label={Text("$m min")})}};Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("Espectro em tempo real",fontWeight=FontWeight.Bold);Text("Ao ativar pela primeira vez, o Android pedirá permissão de áudio. Ela é usada somente para analisar a música reproduzida e animar o espectro; o FREZZAMUSIC não grava pelo microfone.",style=MaterialTheme.typography.bodySmall)};Switch(checked=visualizerEnabled,onCheckedChange={enabled->
 if(!enabled){visualizerEnabled=false;PlaybackService.setVisualizerEnabled(false);refresh++}
 else requestVisualizerAccess{granted->visualizerEnabled=granted;PlaybackService.setVisualizerEnabled(granted);refresh++}
})};HorizontalDivider();Spacer(Modifier.height(12.dp));Text("Equalizador",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold);Text(if(available)"Ligado à sessão de áudio atual." else "O equalizador será disponibilizado quando o dispositivo abrir uma sessão de áudio compatível.",style=MaterialTheme.typography.bodyMedium);Spacer(Modifier.height(12.dp))}
  if(available)items(presets.indices.toList()){i->ListItem(headlineContent={Text(presets[i])},leadingContent={Icon(Icons.Default.Equalizer,null)},trailingContent={if(PlaybackService.currentPreset.toInt()==i)Icon(Icons.Default.Check,null)},modifier=Modifier.clickable{PlaybackService.setEqualizerPreset(i);refresh++})}
  item{TextButton(onClick={PlaybackService.disableEqualizer();refresh++},enabled=available){Text("Desativar equalizador")}}
 }
}
private fun fmt(ms:Long):String{val s=ms.coerceAtLeast(0)/1000;return "%d:%02d".format(s/60,s%60)}
