package com.triggstech.tream

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.view.ViewGroup
import android.widget.*
import android.text.TextWatcher
import android.text.Editable
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.MediaItem
import androidx.media3.ui.PlayerView
import androidx.media3.ui.AspectRatioFrameLayout
import org.json.JSONArray
import org.json.JSONObject
import android.graphics.drawable.GradientDrawable
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.util.Base64
import java.security.KeyStore
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.DefaultLoadControl
import java.net.URL
import java.net.URLEncoder

 data class Channel(val name:String,val group:String,val url:String,val kind:String="Live TV",val seriesId:String="",val logo:String="",val epgId:String="",val description:String="",val archiveDays:Int=0)
class MainActivity: Activity() {
 private var accent="#B91C1C"
 private var panel="#242424"
 private var background="#101010"
 private var surfaceElevated="#353535"
 private var glow="#F87171"
 private var guide=emptyMap<String,List<Programme>>()
 private data class Programme(val title:String,val start:Long,val end:Long)
 private fun theme(){ when(prefs.getString("theme","Fire TV Obsidian")){"TriggsTech Magenta"->{accent="#D946EF";panel="#261A2E";background="#110C16";surfaceElevated="#32223D";glow="#F0ABFC"};"Burgundy"->{accent="#BE185D";panel="#2D1522";background="#12090E";surfaceElevated="#3F1D2F";glow="#F472B6"};"Black & Gold"->{accent="#D97706";panel="#241E14";background="#0C0A08";surfaceElevated="#332A1C";glow="#FBBF24"};"Slate"->{accent="#475569";panel="#353535";background="#0B111E";surfaceElevated="#293548";glow="#B0B0B0"};"Violet"->{accent="#7C3AED";panel="#221938";background="#0D0917";surfaceElevated="#30234D";glow="#C4B5FD"};"Emerald"->{accent="#059669";panel="#112A24";background="#081411";surfaceElevated="#183A32";glow="#6EE7B7"};else->{accent="#B91C1C";panel="#242424";background="#101010";surfaceElevated="#353535";glow="#F87171"}} }
 private var channels = listOf<Channel>()
 private var channelIndex = emptyMap<String,Channel>()
 private var catalogWarnings = emptyList<String>()
 private fun trimHistory(){val max=prefs.getString("historyLimit","100")?.toIntOrNull()?:100;val removed=history.sortedByDescending{prefs.getLong("seen_"+it,0L)}.drop(max);if(removed.isNotEmpty()){history.removeAll(removed.toSet());val e=prefs.edit().putStringSet("history",history.toSet());removed.forEach{e.remove("seen_"+it)};e.apply()}}
 private fun rememberHistory(c:Channel){val k=key(c);history.add(k);prefs.edit().putStringSet("history",history.toSet()).putLong("seen_"+k,System.currentTimeMillis()).apply();trimHistory()}
 private fun playbackEvent(message:String){val am=getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager;val mem=android.app.ActivityManager.MemoryInfo();am.getMemoryInfo(mem);val line=java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss",java.util.Locale.US).format(java.util.Date())+" | "+message+" | available RAM "+(mem.availMem/1048576)+" MB";val old=prefs.getString("playbackEvents","").orEmpty();prefs.edit().putString("playbackEvents",(old.lines().filter{it.isNotBlank()}+line).takeLast(30).joinToString("\n")).apply()}
 private fun playbackDiagnostics(){screen("Playback Diagnostics");back={settings()};val report="TRIGGS TV 3.0.0\nAndroid "+android.os.Build.VERSION.RELEASE+" / "+android.os.Build.MODEL+"\nMedia3 1.5.1\n"+deviceSummary()+"\n"+prefs.getString("playbackEvents","No events captured yet.");val outer=root;val scroll=ScrollView(this);outer.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));root=LinearLayout(this).apply{orientation=1};scroll.addView(root);label(report,13f);button("Copy diagnostic report"){(getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Playback diagnostics",report));Toast.makeText(this,"Report copied",Toast.LENGTH_SHORT).show()};button("Clear diagnostic events"){prefs.edit().remove("playbackEvents").apply();playbackDiagnostics()};button("Back"){settings()};root=outer}

 private fun indexed(ids:Set<String>)=ids.mapNotNull{channelIndex[it]}
 private fun classify(url:String,group:String):String {
  val path=runCatching{URL(url).path.lowercase()}.getOrDefault("")
  val g=group.lowercase();val query=runCatching{URL(url).query.orEmpty().lowercase()}.getOrDefault("")
  return when {Regex("(^|&)(type|stream_type)=(movie|vod)(&|$)").containsMatchIn(query)->"Movies";path.contains("/movie/") || path.contains("/vod/")->"Movies";path.contains("/series/")->"Series";path.contains("/live/")->"Live TV"; Regex("(^|[^a-z])(series|tv shows|episodes)([^a-z]|$)").containsMatchIn(g)->"Series";path.contains("/movie/") || path.contains("/vod/") || Regex("(^|[^a-z])(movies?|films?|vod|cinema)([^a-z]|$)").containsMatchIn(g) || path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".avi") || path.endsWith(".mov") || path.endsWith(".webm")->"Movies";else->"Live TV"}
 }

 private var player:ExoPlayer?=null
 private var current:Channel?=null
 private fun savePosition(){ val c=current; val p=player; if(c!=null&&p!=null&&c.kind!="Live TV")prefs.edit().putLong("resume_"+key(c),p.currentPosition).apply() }
 private lateinit var root:LinearLayout
 private var generation=0
 private var catalogGeneration=0
 @Volatile private var pendingCatalogWrite: java.util.concurrent.Future<*>? = null
 private val prefs by lazy { getSharedPreferences("tream",0) }
 private var favorites=mutableSetOf<String>()
 private var scale=1f
 private var section="Live TV"
 private var provider:JSONObject?=null
 private var history=mutableSetOf<String>()
 private var back:()->Unit={home()}
 private fun color(hex:String)=Color.parseColor(hex)
 private fun bg(hex:String,r:Int=14)=GradientDrawable().apply { setColor(color(hex)); cornerRadius=dp(r).toFloat() }
 private fun gradientBg(topHex:String,bottomHex:String,r:Int=16,strokeHex:String?=null,strokeDp:Int=1)=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(color(topHex),color(bottomHex))).apply { cornerRadius=dp(r).toFloat(); if(strokeHex!=null) setStroke(dp(strokeDp),color(strokeHex)) }
 private fun pillBg(fillHex:String,strokeHex:String?=null)=GradientDrawable().apply { setColor(color(fillHex)); cornerRadius=dp(999).toFloat(); if(strokeHex!=null) setStroke(dp(1),color(strokeHex)) }
 private fun secretKey():SecretKey { val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; (ks.getKey("tream_profiles",null) as? SecretKey)?.let { return it }; return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder("tream_profiles",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()) }.generateKey() }
 private fun readProfiles():JSONArray { val raw=prefs.getString("profiles",null)?:return JSONArray(); val parts=raw.split(":"); val c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE,secretKey(),GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP))); return JSONArray(String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),Charsets.UTF_8)) }
 private fun profiles():JSONArray=runCatching { readProfiles() }.getOrDefault(JSONArray())
 private fun encryptedProfiles(a:JSONArray):String { val c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE,secretKey()); return Base64.encodeToString(c.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(a.toString().toByteArray(Charsets.UTF_8)),Base64.NO_WRAP) }
 private fun store(a:JSONArray) { prefs.edit().putString("profiles",encryptedProfiles(a)).apply() }
 private fun saveProfile(o:JSONObject) { runCatching { val a=profiles(); val b=JSONArray(); for(i in 0 until a.length()) if(a.getJSONObject(i).optString("name")!=o.optString("name")) b.put(a.getJSONObject(i)); b.put(o); store(b) }.onFailure { Toast.makeText(this,"Could not save provider securely",Toast.LENGTH_LONG).show() } }
 private fun providers() { screen("Providers"); val a=profiles(); for(i in 0 until a.length()) { val o=a.getJSONObject(i); button(o.optString("name")) { connect(o) }; button("Edit • "+o.optString("name")){editProvider(i,o)}; button("Remove • "+o.optString("name")) { android.app.AlertDialog.Builder(this).setMessage("Remove saved provider?").setPositiveButton("Remove") { _,_-> val b=JSONArray(); for(j in 0 until a.length()) if(j!=i)b.put(a.getJSONObject(j)); runCatching { store(b) }; providers() }.setNegativeButton("Cancel",null).show() } }; button("Add Xtream provider"){xtream()}; button("Add M3U URL"){m3u()}; button("Home"){home()} }
 private fun editProvider(index:Int,old:JSONObject){
 screen("Edit provider");back={providers()};val n=field("Provider name");n.setText(old.optString("name"));val xt=old.optString("type")=="xtream";val address=field(if(xt)"Server URL" else "Playlist URL");address.setText(old.optString(if(xt)"host" else "url"));val user=if(xt)field("Username").apply{setText(old.optString("user"))}else null;val pass=if(xt)field("Password",true).apply{setText(old.optString("pass"))}else null;val epg=field("XMLTV URL (optional)");epg.setText(old.optString("epg"));val ua=field("Custom User-Agent (optional)");ua.setText(old.optString("userAgent"));val format=if(xt)outputFormat(old.optString("output"))else null;button("Save changes"){
 val name=n.text.toString().trim();val url=address.text.toString().trim();val a=profiles();if(name.isBlank()||!(url.startsWith("https://")||url.startsWith("http://"))||index>=a.length()||(0 until a.length()).any{it!=index&&a.getJSONObject(it).optString("name")==name}){Toast.makeText(this,"Enter a unique name and valid HTTP(S) URL",Toast.LENGTH_LONG).show();return@button}
 val updated=JSONObject(old.toString()).put("name",name).put(if(xt)"host" else "url",if(xt)url.trimEnd('/') else url).put("epg",epg.text.toString().trim()).put("userAgent",ua.text.toString().trim());if(xt){updated.put("output",if(format?.selectedItemPosition==1)"m3u8" else "ts").put("user",user!!.text.toString()).put("pass",pass!!.text.toString())};if(url!=old.optString(if(xt)"host" else "url")||(xt&&(updated.optString("user")!=old.optString("user")||updated.optString("pass")!=old.optString("pass"))))updated.remove("autoEpg")
 runCatching{a.put(index,updated);store(a)}.onSuccess{if(prefs.getString("lastProvider","")==old.optString("name"))prefs.edit().putString("lastProvider",name).apply();if(provider?.optString("name")==old.optString("name")){val same=updated.optString(if(xt)"host" else "url")==old.optString(if(xt)"host" else "url")&&updated.optString("user")==old.optString("user")&&updated.optString("pass")==old.optString("pass");if(same){catalogGeneration++;provider=updated;persistCatalog(updated,channels);guide=emptyMap();autoGuide(updated)}else{connect(updated);return@button}};providers()}.onFailure{Toast.makeText(this,"Unable to save provider",Toast.LENGTH_LONG).show()}
 };button("Cancel"){providers()}}
 private fun guideAddress(o:JSONObject?):String {
  if(o==null)return prefs.getString("guideUrl","").orEmpty()
  for(k in listOf("epg","autoEpg")){val v=o.optString(k);if(v.isNotBlank())return v}
  if(o.optString("type")=="xtream")return o.optString("host")+"/xmltv.php?username="+enc(o.optString("user"))+"&password="+enc(o.optString("pass"))
  return runCatching{val u=android.net.Uri.parse(o.optString("url"));val user=u.getQueryParameter("username");val pass=u.getQueryParameter("password");if(user.isNullOrBlank()||pass.isNullOrBlank()||u.lastPathSegment!="get.php") "" else u.buildUpon().path(u.path.orEmpty().substringBeforeLast('/')+"/xmltv.php").clearQuery().appendQueryParameter("username",user).appendQueryParameter("password",pass).build().toString()}.getOrDefault("")
 }
 private var guideStatus="Guide not loaded"
 private var guideBusy=false
 private fun guideCache(address:String):android.util.AtomicFile {
  val digest=java.security.MessageDigest.getInstance("SHA-256").digest(address.toByteArray())
  val name=android.util.Base64.encodeToString(digest,android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
  return android.util.AtomicFile(java.io.File(filesDir,"epg-"+name+".gz"))
 }
 private fun saveGuideCache(address:String, data:Map<String,List<Programme>>) {
  val file=guideCache(address);val output=file.startWrite()
  try { val buffer=java.io.BufferedOutputStream(output);val zip=java.util.zip.GZIPOutputStream(buffer);val writer=java.io.DataOutputStream(zip)
   writer.writeInt(1);writer.writeLong(System.currentTimeMillis());writer.writeInt(data.size)
   for((id,entries) in data){writer.writeUTF(id.take(1000));writer.writeInt(entries.size);for(e in entries){writer.writeLong(e.start);writer.writeLong(e.end);writer.writeUTF(e.title.take(10000))}}
   writer.flush();zip.finish();buffer.flush();file.finishWrite(output)
  }catch(e:Exception){file.failWrite(output);throw e}
 }
 private fun loadGuideCache(address:String):Pair<Long,Map<String,List<Programme>>>? = runCatching {
  java.io.DataInputStream(java.util.zip.GZIPInputStream(guideCache(address).openRead())).use{r->
   require(r.readInt()==1);val stamp=r.readLong();val count=r.readInt();require(count in 1..200000);val result=mutableMapOf<String,List<Programme>>();val now=System.currentTimeMillis();var total=0
   repeat(count){val id=r.readUTF();val n=r.readInt();require(n in 0..200000);total+=n;require(total<=2000000);val entries=ArrayList<Programme>();repeat(n){val start=r.readLong();val end=r.readLong();val title=r.readUTF();if(end>now-30L*86400000L)entries.add(Programme(title,start,end))};if(entries.isNotEmpty())result[id]=entries};stamp to result.toMap()
  }
 }.getOrNull()
 private fun guideSummary(snapshot:List<Channel>, prefix:String):String = prefix+": "+snapshot.count{it.kind=="Live TV"&&programmes(it).any{p->p.end>System.currentTimeMillis()}}+" / "+snapshot.count{it.kind=="Live TV"}+" live channels with current/upcoming data"
 private fun autoGuide(o:JSONObject?,force:Boolean=false){
  val address=guideAddress(o);if(address.isBlank()){guideStatus="No automatic guide source detected";return};if(guideBusy)return
  guideBusy=true;guideStatus="Checking saved guide…";val snapshot=channels;val agent=userAgent(o);val allowed=vpnAllowedForMaintenance();val hours=prefs.getString("guideHours","12")?.toLongOrNull()
  Thread{
   val cached=loadGuideCache(address);val fresh=cached!=null&&cached.second.values.any{list->list.any{it.end>System.currentTimeMillis()}}&&(hours==null||System.currentTimeMillis()-cached.first<hours*3600000L)
   if(cached!=null)runOnUiThread{if(!isDestroyed&&provider===o&&guideAddress(o)==address){guide=cached.second;guideStatus=guideSummary(snapshot,"Saved guide");if(guideVisible)guideScreen()}}
   val result=if(allowed&&(force||!fresh))runCatching{readGuide(address,snapshot,agent).also{require(it.isNotEmpty());runCatching{saveGuideCache(address,it)}}}else null
   runOnUiThread{guideBusy=false;if(!isDestroyed&&provider===o&&guideAddress(o)==address){
    if(result!=null)result.onSuccess{guide=it;guideStatus=guideSummary(snapshot,"Guide updated");prefs.edit().putLong("lastGuideRefresh",System.currentTimeMillis()).apply()}.onFailure{guideStatus="Guide refresh failed ("+it.javaClass.simpleName+"); "+guideSummary(snapshot,"retained guide")}
    else if(!allowed)guideStatus="Guide network refresh waiting for required VPN"
    if(guideVisible)guideScreen()
   }else if(!isDestroyed)autoGuide(provider)}
  }.start()
 }
 private var guideVisible=false
 private fun programmes(c:Channel):List<Programme> = guide[c.epgId]?.takeIf{it.isNotEmpty()} ?: guide["name:"+normalizeGuide(c.epgId)]?.takeIf{it.isNotEmpty()} ?: guide["name:"+normalizeGuide(c.name)].orEmpty()
 private val guideNamePattern=Regex("[^\\p{L}\\p{N}]")
 private fun normalizeGuide(s:String)=s.lowercase(java.util.Locale.ROOT).replace(guideNamePattern,"")
 private fun outputFormat(saved:String="ts"):Spinner=Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf("MPEG-TS (.ts)","HLS (.m3u8)"));setSelection(if(saved=="m3u8")1 else 0);root.addView(this)}
 private fun userAgent(o:JSONObject?)=o?.optString("userAgent").orEmpty().trim().takeIf{it.isNotEmpty()&&it.all{ch->ch.code in 32..126}}?:"TRIGGS-TV/1.0"
 private fun readPlaylist(o:JSONObject):List<Channel>{val url=o.getString("url");val request=okhttp3.Request.Builder().url(url).build();StreamingNetwork.client(userAgent(o)).newCall(request).execute().use{response->require(response.code==200);val body=requireNotNull(response.body);return body.charStream().buffered().use{reader->parse(reader,response.request.url.toString()){header->val epg=listOf("x-tvg-url","url-tvg","tvg-url").map{attr(header,it)}.firstOrNull{it.isNotBlank()};if(epg!=null){runCatching{URL(URL(url),epg.substringBefore(',').trim()).toString()}.getOrNull()?.let{o.put("autoEpg",it)}}}}}}
 private fun playbackUrl(c:Channel):String{val o=provider;return if(c.kind=="Live TV"&&o!=null&&o.optString("type")=="xtream"&&c.url.startsWith(o.optString("host")+"/live/")&&c.url.endsWith(".ts"))c.url.removeSuffix(".ts")+(if(o.optString("output")=="m3u8")".m3u8" else ".ts") else c.url}
 private fun m3u(){ screen("M3U playlist"); val n=field("Provider name"); val u=field("Playlist URL"); val ua=field("Custom User-Agent (e.g. Sunflower Tv)"); button("Connect and save") { connect(JSONObject().put("name",n.text.toString().ifBlank{"M3U provider"}).put("url",u.text.toString().trim()).put("type","m3u").put("userAgent",ua.text.toString().trim())) }; button("Back"){home()} }
 private fun connect(o:JSONObject){ section="Live TV"; load(o) { val result=if(o.optString("type")=="m3u") { readPlaylist(o) } else xtreamCatalog(o); if(result.isNotEmpty()) { saveProfile(o); prefs.edit().putString("lastProvider",o.optString("name")).apply() }; result } }
 private fun api(o:JSONObject)=o.getString("host")+"/player_api.php?username="+enc(o.getString("user"))+"&password="+enc(o.getString("pass"))
 // Stream one JSON object at a time instead of allocating a full VOD JSON tree.
 private fun streamCatalogRows(address:String, consume:(JSONObject)->Unit){
  val conn=URL(address).openConnection() as java.net.HttpURLConnection
  conn.connectTimeout=20000;conn.readTimeout=90000
  try { conn.inputStream.bufferedReader(Charsets.UTF_8).use { input ->
   android.util.JsonReader(input).use { reader ->
    reader.beginArray()
    while(reader.hasNext()){
     if(reader.peek()!=android.util.JsonToken.BEGIN_OBJECT){reader.skipValue();continue}
     val row=JSONObject();reader.beginObject()
     while(reader.hasNext()){
      val name=reader.nextName()
      when(reader.peek()){
       android.util.JsonToken.STRING,android.util.JsonToken.NUMBER->row.put(name,reader.nextString())
       android.util.JsonToken.BOOLEAN->row.put(name,reader.nextBoolean())
       else->reader.skipValue()
      }
     };reader.endObject();consume(row)
    };reader.endArray()
   }
  }} finally {conn.disconnect()}
 }
 private fun xtreamCatalog(o:JSONObject, report:(List<String>)->Unit={catalogWarnings=it}, moviesOnly:Boolean=false):List<Channel>{
  val h=o.getString("host");val u=enc(o.getString("user"));val p=enc(o.getString("pass"));val a=api(o)
  val out=mutableListOf<Channel>();val warnings=mutableListOf<String>()
  for((type,kind) in listOf("live" to "Live TV","vod" to "Movies","series" to "Series")){
   if(moviesOnly && type!="vod")continue
   val groups=linkedMapOf<String,String>()
   runCatching{streamCatalogRows("$a&action=get_${type}_categories"){c->val id=c.optString("category_id");if(id.isNotBlank())groups[id]=c.optString("category_name",kind)}}.onFailure{warnings.add("$kind categories request failed (${it.javaClass.simpleName})")}
   val action=if(type=="series")"get_series" else "get_${type}_streams"
   val seen=HashSet<String>();val initial=out.size
   fun read(category:String?=null):Boolean {
    val suffix=if(category==null)"" else "&category_id="+enc(category)
    return runCatching{streamCatalogRows("$a&action=$action$suffix"){c->
     val id=c.optString(if(type=="series")"series_id" else "stream_id").ifBlank{c.optString("id")}
     if(id.isNotBlank()&&id!="null"){
      val cat=c.optString("category_id").ifBlank{category?:""};val group=groups[cat]?:category?.let{groups[it]}?:kind
      val ext=c.optString("container_extension").takeIf{it.matches(Regex("[A-Za-z0-9]{1,8}"))}?:"mp4"
      val url=when(type){"live"->"$h/live/$u/$p/$id.ts";"vod"->"$h/movie/$u/$p/$id.$ext";else->""}
      if(seen.add(id+"|"+group))out.add(Channel(c.optString("name").ifBlank{c.optString("title","Untitled")},group,url,kind,if(type=="series")id else "",c.optString(if(type=="series")"cover" else "stream_icon"),c.optString("epg_channel_id"),c.optString("plot"),if(type=="live"&&c.optInt("tv_archive")==1)c.optInt("tv_archive_duration").coerceIn(0,30) else 0))
     }
    }}.onFailure{warnings.add("$kind ${if(category==null)"full catalog" else "category $category"} failed (${it.javaClass.simpleName})")}.isSuccess
   }
   val ok=if(moviesOnly && groups.isNotEmpty()){var success=true;for(category in groups.keys){if(!read(category))success=false};success}else read()
   if(type=="vod"&&(!moviesOnly||groups.isEmpty())&&(!ok||out.size==initial)&&groups.isNotEmpty()){
    warnings.add("Movies: retrying by category")
    for(category in groups.keys)read(category)
   }
   warnings.add("$kind: ${out.size-initial} loaded; ${groups.size} provider categories")
  };report(warnings);return out
 }
 private fun openTitle(c:Channel,only:Boolean=false){
  if(hidden(c))return
  if(c.kind=="Movies"||c.seriesId.isNotBlank())titleDetails(c,only) else play(c,only)
 }
 private fun titleDetails(c:Channel,only:Boolean=false){
  if(hidden(c))return
  screen(c.name);back={catalog(only)}
  val outer=root;val scroll=ScrollView(this);outer.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));root=LinearLayout(this).apply{orientation=1};scroll.addView(root)
  val image=ImageView(this).apply{scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription=c.name};root.addView(image,LinearLayout.LayoutParams(-1,dp(190)));loadArtwork(c,image)
  label(c.name,23f);label(c.group,13f)
  val details=label(c.description.ifBlank{"No synopsis supplied by provider."},15f)
  val position=prefs.getLong("resume_"+key(c),0L)
  if(c.seriesId.isNotBlank())button("Browse seasons & episodes"){episodes(c,only)} else {
   button(if(position>0)"Resume • "+formatResume(position) else "Play movie"){if(c.url.isNotBlank()&&vpnAllowed()){play(c,only);back={titleDetails(c,only)}}}
   if(position>0)button("Play from beginning"){if(vpnAllowed()){prefs.edit().remove("resume_"+key(c)).apply();play(c,only);back={titleDetails(c,only)}}}
  }
  button(if(key(c) in favorites)"Remove Favorite" else "Add Favorite"){toggle(c);titleDetails(c,only)}
  button("Back to catalog"){catalog(only)};root=outer
  val o=provider?:return;if(o.optString("type")!="xtream"||!vpnAllowedForMaintenance())return
  val id=if(c.seriesId.isNotBlank())c.seriesId else c.url.substringAfterLast('/').substringBefore('?').substringBefore('.')
  if(!id.matches(Regex("[0-9]+")))return
  if(c.seriesId.isBlank()&&!c.url.startsWith(o.optString("host")+"/movie/"))return
  val token=generation
  Thread{val result=runCatching{val action=if(c.seriesId.isNotBlank())"get_series_info&series_id=" else "get_vod_info&vod_id=";val data=JSONObject(fetch(api(o)+"&action="+action+enc(id)));val info=data.optJSONObject("info")?:JSONObject();val parts=mutableListOf<String>();for((title,keys) in listOf("Release" to listOf("releaseDate","releasedate","year"),"Genre" to listOf("genre"),"Runtime" to listOf("duration","episode_run_time"),"Provider rating" to listOf("rating"),"Cast" to listOf("cast"),"Director" to listOf("director"))){val value=keys.map{info.optString(it)}.firstOrNull{it.isNotBlank()&&it!="null"};if(value!=null)parts.add(title+": "+value.take(500))};parts.add(info.optString("plot").ifBlank{info.optString("description").ifBlank{c.description.ifBlank{"No synopsis supplied by provider."}}}.take(6000));parts.joinToString("\n\n")};runOnUiThread{if(!isDestroyed&&generation==token&&provider===o)result.onSuccess{details.text=it}}}.start()
 }
 private fun formatResume(ms:Long):String{val seconds=ms/1000;return java.lang.String.format(java.util.Locale.US,"%d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60)}
 private fun episodes(c:Channel,only:Boolean=false){
  if(hidden(c)||!vpnAllowed())return
  val o=provider?:return;screen(c.name);back={titleDetails(c,only)};button("Back to details"){titleDetails(c,only)};val token=generation;val status=label("Loading episodes…",13f)
  Thread{try{val obj=JSONObject(fetch(api(o)+"&action=get_series_info&series_id="+enc(c.seriesId))).getJSONObject("episodes");val seasons=linkedMapOf<String,List<Channel>>();val keys=obj.keys().asSequence().toList().sortedWith(compareBy<String>{it.toIntOrNull()?:Int.MAX_VALUE}.thenBy{it});for(season in keys){val a=obj.optJSONArray(season)?:continue;val items=mutableListOf<Channel>();for(i in 0 until a.length()){val e=a.optJSONObject(i)?:continue;val id=e.optString("id");if(id.isBlank())continue;val ext=e.optString("container_extension","mp4");val url=o.getString("host")+"/series/"+enc(o.getString("user"))+"/"+enc(o.getString("pass"))+"/"+enc(id)+"."+enc(ext);val info=e.optJSONObject("info");items.add(Channel("S$season E"+e.optString("episode_num")+" • "+e.optString("title"),c.name,url,"Series",logo=info?.optString("movie_image").orEmpty(),description=info?.optString("plot").orEmpty()))};if(items.isNotEmpty())seasons[season]=items.sortedBy{Regex(" E([0-9]+)").find(it.name)?.groupValues?.get(1)?.toIntOrNull()?:Int.MAX_VALUE}}
   runOnUiThread{if(!isDestroyed&&token==generation&&provider===o){status.text=if(seasons.isEmpty())"No episodes supplied by provider" else "Select a season • Hold episode for options";if(seasons.isNotEmpty()){val picker=Spinner(this);val names=seasons.keys.toList();picker.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,names.map{"Season $it"});root.addView(picker);val list=ListView(this);root.addView(list,LinearLayout.LayoutParams(-1,0,1f));var visible=listOf<Channel>();fun refreshEpisodes(pos:Int){visible=seasons[names[pos]].orEmpty().filterNot{hidden(it)};list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,visible.map{e->val k=key(e);val resume=prefs.getLong("resume_"+k,0L);(if(prefs.getBoolean("watched_"+k,false))"✓ Watched • " else if(resume>0)"Resume "+formatResume(resume)+" • " else "")+e.name})};picker.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(parent:AdapterView<*>?){};override fun onItemSelected(parent:AdapterView<*>?,view:android.view.View?,position:Int,id:Long){refreshEpisodes(position)}};refreshEpisodes(0);list.setOnItemClickListener{_,_,pos,_->play(visible[pos],false);back={episodes(c,only)}};list.setOnItemLongClickListener{_,_,pos,_->val e=visible[pos];val k=key(e);android.app.AlertDialog.Builder(this).setTitle(e.name).setItems(arrayOf("Mark watched","Mark unwatched","Download episode")){_,choice->when(choice){0->prefs.edit().putBoolean("watched_"+k,true).apply();1->prefs.edit().remove("watched_"+k).remove("resume_"+k).apply();2->queueDownload(e)};refreshEpisodes(picker.selectedItemPosition)}.show();true}}}}
  }catch(e:Exception){runOnUiThread{if(!isDestroyed&&token==generation)status.text="Unable to load episodes. Return to details and try again."}}}.start()
 }


 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 override fun onCreate(b:Bundle?) { super.onCreate(b); favorites=prefs.getStringSet("favorites",emptySet())!!.toMutableSet(); history=prefs.getStringSet("history",emptySet())!!.toMutableSet(); scale=prefs.getFloat("scale",1f); theme(); restoreWireGuard(); home(); restoreCatalog { if(prefs.getBoolean("auto",false)){val a=profiles(); val last=prefs.getString("lastProvider",""); for(i in 0 until a.length()){val o=a.getJSONObject(i); if(o.optString("name")==last){connect(o);break}}} } }
 private fun television()= (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK)==android.content.res.Configuration.UI_MODE_TYPE_TELEVISION || packageManager.hasSystemFeature("android.software.leanback") || packageManager.hasSystemFeature("amazon.hardware.fire_tv")
 private val tvSelections=object:LinkedHashMap<String,String>(16,0.75f,true){override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,String>?):Boolean=size>32}
 private fun tvSelector():android.graphics.drawable.StateListDrawable=android.graphics.drawable.StateListDrawable().apply{
  addState(intArrayOf(android.R.attr.state_focused),gradientBg(accent,panel,12,"#FFFFFF",3))
  addState(intArrayOf(android.R.attr.state_selected),gradientBg(accent,panel,12,"#FFFFFF",3))
  addState(intArrayOf(),android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
 }
 private fun wide()=resources.configuration.screenWidthDp>=600
 private fun muted()=color("#B0B0B0")
 private fun focusBg(f:Boolean):GradientDrawable=if(f) gradientBg(accent,surfaceElevated,16,if(television())"#FFFFFF" else glow,if(television())3 else 2) else gradientBg(surfaceElevated,panel,16,"#454545",1)
 private fun sectionTag(textValue:String){
  val tv=TextView(this).apply{text=textValue.uppercase();textSize=11.5f*scale;setTextColor(color(glow));setTypeface(null,android.graphics.Typeface.BOLD);letterSpacing=0.08f;setPadding(dp(2),dp(10),dp(2),dp(6))}
  root.addView(tv)
 }
 private fun navChip(labelTxt:String,active:Boolean,action:()->Unit):TextView=TextView(this).apply{
  text=labelTxt;textSize=12.5f*scale;setTextColor(Color.WHITE);if(active)setTypeface(null,android.graphics.Typeface.BOLD)
  gravity=android.view.Gravity.CENTER;setPadding(dp(14),dp(7),dp(14),dp(7))
  background=if(active) pillBg(accent,glow) else pillBg(panel,"#454545")
  isFocusable=true;isClickable=true
  setOnFocusChangeListener{v,f->v.background=if(f) pillBg(accent,"#FFFFFF") else if(active) pillBg(accent,glow) else pillBg(panel,"#454545");v.animate().scaleX(if(f)1.05f else 1f).scaleY(if(f)1.05f else 1f).setDuration(120).start()}
  setOnClickListener{action()}
 }
 private fun screen(title:String) { guideVisible=false; recordControl=null;resumeAfterStop=false;
  browseHandler.removeCallbacksAndMessages(null); imageWorkers.queue.clear(); releaseMulti(); generation++; activePlayback=false; liveSwitch=null; cancelPlaybackRetry(); back={home()}; savePosition(); player?.release(); player=null; current=null
  window.statusBarColor=color(background);window.navigationBarColor=color(background)
  root=LinearLayout(this).apply{orientation=1;setPadding(dp(20),dp(14),dp(20),dp(14));background=gradientBg(this@MainActivity.background,"#080808",0)}
  root.setOnApplyWindowInsetsListener { v,i ->
   if(android.os.Build.VERSION.SDK_INT>=26 && isInPictureInPictureMode){v.setPadding(0,0,0,0);return@setOnApplyWindowInsetsListener i}
   if(android.os.Build.VERSION.SDK_INT>=30){val bars=i.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout());v.setPadding(dp(20)+bars.left,dp(14)+bars.top,dp(20)+bars.right,dp(14)+bars.bottom)}
   else {v.setPadding(dp(20)+i.systemWindowInsetLeft,dp(14)+i.systemWindowInsetTop,dp(20)+i.systemWindowInsetRight,dp(14)+i.systemWindowInsetBottom)};i
  }
  window.decorView.systemUiVisibility=android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
  setContentView(root);root.requestApplyInsets()
  val topBar=LinearLayout(this).apply{orientation=0;gravity=android.view.Gravity.CENTER_VERTICAL;setPadding(dp(14),dp(10),dp(14),dp(10));background=gradientBg(panel,this@MainActivity.background,16,"#454545",1)}
  root.addView(topBar,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)})
  val brandRow=LinearLayout(this).apply{orientation=0;gravity=android.view.Gravity.CENTER_VERTICAL}
  val pillBadge=TextView(this).apply{text="TRIGGS TV";textSize=17f*scale;setTextColor(Color.WHITE);setTypeface(null,android.graphics.Typeface.BOLD);setPadding(dp(10),dp(3),dp(10),dp(3));background=pillBg(accent,glow)}
  brandRow.addView(pillBadge)
  val creator=TextView(this).apply{text="  Created by: TriggsTech";textSize=11.5f*scale;setTextColor(muted())}
  brandRow.addView(creator)
  topBar.addView(brandRow,LinearLayout.LayoutParams(0,-2,1f))
  if(wide()){
   val dock=LinearLayout(this).apply{orientation=0;gravity=android.view.Gravity.CENTER_VERTICAL}
   for(navItem in listOf("Home","Live TV","Movies","Series","Guide","Settings")){
    val isAct=(title==navItem)||(navItem=="Guide"&&title.startsWith("TV Guide"))
    dock.addView(navChip(navItem,isAct){
     when(navItem){
      "Home"->home()
      "Guide"->guideScreen()
      "Settings"->settings()
      else->{section=navItem;catalog(false)}
     }
    },LinearLayout.LayoutParams(-2,-2).apply{rightMargin=dp(6)})
   }
   topBar.addView(dock,LinearLayout.LayoutParams(-2,-2).apply{rightMargin=dp(12)})
  }
  val statusGroup=LinearLayout(this).apply{orientation=0;gravity=android.view.Gravity.CENTER_VERTICAL}
  val vpnPill=TextView(this).apply{
   val activeVpn=vpnDetected()
   text=if(activeVpn)"VPN ON" else "VPN OFF"
   textSize=10.5f*scale;setTextColor(Color.WHITE);setTypeface(null,android.graphics.Typeface.BOLD)
   setPadding(dp(9),dp(4),dp(9),dp(4))
   background=if(activeVpn) pillBg("#065F46","#34D399") else pillBg("#334155","#64748B")
  }
  statusGroup.addView(vpnPill,LinearLayout.LayoutParams(-2,-2).apply{rightMargin=dp(10)})
  val clock=TextClock(this).apply{format12Hour="h:mm a";format24Hour="HH:mm";textSize=14f*scale;setTextColor(Color.WHITE);setTypeface(null,android.graphics.Typeface.BOLD);gravity=android.view.Gravity.END}
  statusGroup.addView(clock,LinearLayout.LayoutParams(-2,-2))
  topBar.addView(statusGroup,LinearLayout.LayoutParams(-2,-2))
  if(title!="Home"){
   val subRow=LinearLayout(this).apply{orientation=0;gravity=android.view.Gravity.CENTER_VERTICAL;setPadding(dp(2),dp(2),dp(2),dp(8))}
   val backPill=navChip("‹ Back",false){back()}
   subRow.addView(backPill,LinearLayout.LayoutParams(-2,-2).apply{rightMargin=dp(10)})
   val heading=TextView(this).apply{text=title;textSize=19f*scale;setTextColor(Color.WHITE);setTypeface(null,android.graphics.Typeface.BOLD);maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END}
   subRow.addView(heading,LinearLayout.LayoutParams(0,-2,1f))
   root.addView(subRow)
  }
 }
 private fun label(s:String,size:Float=16f):TextView=TextView(this).apply{text=s;textSize=size*scale;setTextColor(Color.WHITE);root.addView(this)}
 private fun iconFor(name:String):String=when {
  name.contains("Live TV",true)->"tv";name.contains("Movie",true)->"film";name.contains("Series",true)->"series";name.contains("Favorite",true)->"star";name.contains("History",true)->"history";name.contains("Continue",true)->"play";name.contains("Guide",true)->"calendar";name.contains("PIN",true)||name.contains("parental",true)->"shield";name.contains("hidden",true)->"eye";name.contains("collection",true)->"folder";name.contains("sort",true)->"sort";name.contains("poster",true)||name.contains("All content",true)->"grid";name.contains("Previous",true)->"previous";name.contains("Next",true)->"next";name.contains("Full screen",true)->"full";name.contains("Back",true)||name=="Home"->"back";name.contains("VPN",true)->"shield";else->"settings"
 }
 private fun glyph(name:String):ImageView=ImageView(this).apply{val id=resources.getIdentifier("ic_"+iconFor(name),"drawable",packageName);setImageResource(id);setColorFilter(color(glow));scaleType=ImageView.ScaleType.FIT_CENTER}
 private fun textPart(value:String,size:Float,bold:Boolean=false):TextView=TextView(this).apply{text=value;textSize=size*scale;setTextColor(if(bold)Color.WHITE else muted());if(bold)setTypeface(null,android.graphics.Typeface.BOLD);gravity=android.view.Gravity.CENTER;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END}
 private fun cardFocus(v:android.view.View,action:()->Unit){
  v.background=focusBg(false);v.isFocusable=true;v.isClickable=true;v.elevation=dp(3).toFloat()
  v.setOnFocusChangeListener{view,f->
   view.background=focusBg(f)
   view.elevation=dp(if(f)10 else 3).toFloat()
   if(f&&television())view.requestRectangleOnScreen(android.graphics.Rect(0,0,view.width,view.height),false)
   view.animate().scaleX(if(f)1.035f else 1f).scaleY(if(f)1.035f else 1f).setDuration(130).start()
  }
  v.setOnClickListener{action()}
 }
 private fun button(s:String,action:()->Unit){
  val row=LinearLayout(this).apply{orientation=0;gravity=android.view.Gravity.CENTER_VERTICAL;setPadding(dp(14),dp(11),dp(14),dp(11));minimumHeight=dp(52)}
  val iconBox=LinearLayout(this).apply{gravity=android.view.Gravity.CENTER;background=bg(this@MainActivity.background,10)}
  iconBox.addView(glyph(s),LinearLayout.LayoutParams(dp(20),dp(20)))
  row.addView(iconBox,LinearLayout.LayoutParams(dp(36),dp(36)))
  val t=textPart(s,14.5f,true);t.gravity=android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL;t.maxLines=3
  row.addView(t,LinearLayout.LayoutParams(0,-2,1f).apply{leftMargin=dp(14)})
  row.addView(textPart("›",22f,true),LinearLayout.LayoutParams(dp(24),-2))
  cardFocus(row,action);root.addView(row,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(8)})
 }
 private val vpnWorker=java.util.concurrent.Executors.newSingleThreadExecutor()
 private val wgBackend by lazy { com.wireguard.android.backend.GoBackend(applicationContext) }
 private val wgTunnel=object:com.wireguard.android.backend.Tunnel {
  override fun getName()="TRIGGS TV"
  override fun onStateChange(state:com.wireguard.android.backend.Tunnel.State) {}
 }
 private fun openStartup(){when(prefs.getString("startup","Live TV")){"Home"->home();"Favorites"->{section="Favorites";catalog(true)};"Last channel"->{val c=channelIndex[prefs.getString("lastChannel","")];if(c!=null&&!hidden(c))play(c,false) else catalog(false)};else->catalog(false)}}
 private val vpnMonitor=android.os.Handler(android.os.Looper.getMainLooper())
 private val vpnTick=object:Runnable{override fun run(){if(prefs.getBoolean("pauseOnVpnLoss",false)&&prefs.getBoolean("requireVpn",false)&&(player?.playWhenReady==true||multiPlayers.any{it.playWhenReady})&&!vpnDetected()){player?.pause();multiPlayers.forEach{it.pause()};cancelPlaybackRetry();Toast.makeText(this@MainActivity,"Playback paused: VPN not detected",Toast.LENGTH_LONG).show()};vpnMonitor.postDelayed(this,2000L)}}
 private val wgPrefs by lazy{getSharedPreferences("tream_vpn_private",0)}
 private fun persistWireGuard(bytes:ByteArray){val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,secretKey());check(wgPrefs.edit().putString("config",Base64.encodeToString(c.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(bytes),Base64.NO_WRAP)).commit())}
 private fun restoreWireGuard(){runCatching{val raw=wgPrefs.getString("config",null)?:return;val parts=raw.split(":");val c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,secretKey(),GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));val bytes=c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP));try{wgConfig=com.wireguard.config.Config.parse(java.io.ByteArrayInputStream(bytes))}finally{bytes.fill(0)}}}
 private var wgConfig:com.wireguard.config.Config?=null
 private var vpnBusy=false
 private fun vpnDetected():Boolean=runCatching {
  val cm=getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
  cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)==true
 }.getOrDefault(false)
 private fun vpnAllowed():Boolean {
  if(!prefs.getBoolean("requireVpn",false)||vpnDetected())return true
  Toast.makeText(this,"VPN required. Connect a VPN before playback.",Toast.LENGTH_LONG).show();return false
 }
 private fun vpnFile(code:Int){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*"},code)}
 private fun openVpnApp(pkg:String){
  val intent=packageManager.getLaunchIntentForPackage(pkg) ?: packageManager.getLeanbackLaunchIntentForPackage(pkg)
  if(intent!=null)startActivity(intent) else Toast.makeText(this,"VPN app not installed or not launchable",Toast.LENGTH_LONG).show()
 }
 private fun wireGuardChange(up:Boolean){
  if(vpnBusy)return
  if(up && wgConfig==null){Toast.makeText(this,"Import a WireGuard configuration first",Toast.LENGTH_LONG).show();return}
  if(up){val consent=android.net.VpnService.prepare(this);if(consent!=null){startActivityForResult(consent,82);return}}
  val config=wgConfig;vpnBusy=true
  vpnWorker.execute {
   val result=runCatching { wgBackend.setState(wgTunnel,if(up)com.wireguard.android.backend.Tunnel.State.UP else com.wireguard.android.backend.Tunnel.State.DOWN,if(up)config else null) }
   runOnUiThread {vpnBusy=false;if(!isDestroyed){Toast.makeText(this,if(result.isSuccess)"WireGuard state: "+result.getOrNull() else "WireGuard operation failed. Check configuration and VPN permission.",Toast.LENGTH_LONG).show()}}
  }
 }
 private fun vpnSettings(){
  screen("VPN & Connectivity");back={settings()}
  val outer=root;val scroll=ScrollView(this);outer.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));root=LinearLayout(this).apply{orientation=1};scroll.addView(root)
  label(if(vpnDetected())"VPN detected on active network" else "VPN not detected on active network",14f)
  label("Detection does not verify encryption, DNS protection or split-tunnel routing.",11f)
  label("WireGuard",16f)
  label(if(wgConfig!=null)"Configuration loaded (encrypted storage)" else "No configuration loaded",12f)
  button("Import WireGuard .conf"){vpnFile(81)}
  button("Connect WireGuard"){wireGuardChange(true)}
  button("Forget saved WireGuard configuration"){if(vpnBusy||vpnDetected()){Toast.makeText(this,"Disconnect VPN first",Toast.LENGTH_SHORT).show()}else{wgPrefs.edit().remove("config").apply();wgConfig=null;vpnSettings()}}
  button("Pause playback on VPN loss: "+if(prefs.getBoolean("pauseOnVpnLoss",false))"On" else "Off"){prefs.edit().putBoolean("pauseOnVpnLoss",!prefs.getBoolean("pauseOnVpnLoss",false)).apply();vpnSettings()}
  button("Disconnect WireGuard"){wireGuardChange(false)}
  label("OpenVPN • external client",16f)
  label("Import your .ovpn file in a compatible OpenVPN app. TRIGGS TV can open the client or hand off a file if supported.",12f)
  button("Open OpenVPN Connect"){openVpnApp("net.openvpn.openvpn")}
  button("Open OpenVPN for Android"){openVpnApp("de.blinkt.openvpn")}
  button("Send .ovpn to VPN client"){vpnFile(83)}
  label("External VPN & playback",16f)
  button("Open WireGuard app"){openVpnApp("com.wireguard.android")}
  button("Open Android VPN settings"){try{startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS))}catch(e:Exception){Toast.makeText(this,"VPN settings unavailable. Open your VPN provider app.",Toast.LENGTH_LONG).show()}}
  button("Require VPN to start playback: "+if(prefs.getBoolean("requireVpn",false))"On" else "Off"){prefs.edit().putBoolean("requireVpn",!prefs.getBoolean("requireVpn",false)).apply();vpnSettings()}
  label("Start check only; not a kill switch. Use Android always-on VPN and block connections without VPN if supported.",11f)
  val name=field("VPN provider / profile name");name.setText(prefs.getString("vpnName",""))
  val server=field("VPN server address (reference only)");server.setText(prefs.getString("vpnServer",""))
  button("Save VPN reference"){prefs.edit().putString("vpnName",name.text.toString().trim()).putString("vpnServer",server.text.toString().trim()).apply();Toast.makeText(this,"VPN reference saved",Toast.LENGTH_SHORT).show()}
  button("Refresh VPN status"){vpnSettings()};button("Back to Settings"){settings()};root=outer
 }
 private fun field(h:String,secret:Boolean=false):EditText=EditText(this).apply{hint=h;textSize=14*scale;setTextColor(Color.WHITE);setHintTextColor(muted());setSingleLine();if(secret)inputType=129;root.addView(this);if(secret)root.addView(passwordToggle(listOf(this)))}
 private fun tile(title:String,subtitle:String,action:()->Unit):LinearLayout=LinearLayout(this).apply{
  orientation=1;gravity=android.view.Gravity.CENTER_VERTICAL;setPadding(dp(14),dp(12),dp(14),dp(12));contentDescription=title
  if(subtitle.isNotBlank()){
   val badgeWrap=LinearLayout(this@MainActivity).apply{gravity=android.view.Gravity.CENTER;background=bg(this@MainActivity.background,12)}
   badgeWrap.addView(glyph(title),LinearLayout.LayoutParams(dp(24),dp(24)))
   addView(badgeWrap,LinearLayout.LayoutParams(dp(42),dp(42)).apply{bottomMargin=dp(10)})
  }
  val tMain=textPart(title,if(subtitle.isBlank())12.5f else 15.5f,true)
  tMain.gravity=if(subtitle.isBlank()) android.view.Gravity.CENTER else android.view.Gravity.START
  addView(tMain,LinearLayout.LayoutParams(-1,-2))
  if(subtitle.isNotBlank()){
   val tSub=textPart(subtitle,11.5f)
   tSub.gravity=android.view.Gravity.START
   addView(tSub,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(3)})
  }
  cardFocus(this,action)
 }
 private fun themeCards(){val themes=listOf("Fire TV Obsidian" to "#B91C1C","TriggsTech Magenta" to "#D946EF","Burgundy" to "#BE185D","Black & Gold" to "#D97706","Emerald" to "#059669","Violet" to "#7C3AED");for(group in themes.chunked(if(wide())6 else 3)){val row=LinearLayout(this);root.addView(row);for((name,swatch) in group){val card=LinearLayout(this).apply{orientation=1;gravity=android.view.Gravity.CENTER;setPadding(dp(6),dp(8),dp(6),dp(8))};val preview=LinearLayout(this).apply{orientation=1;setPadding(dp(5),dp(5),dp(5),dp(5));background=bg("#101010",8)};repeat(3){preview.addView(android.view.View(this).apply{background=bg(swatch,4)},LinearLayout.LayoutParams(-1,dp(6)).apply{bottomMargin=dp(4)})};card.addView(preview,LinearLayout.LayoutParams(-1,dp(42)));card.addView(textPart(name,10.5f,true));cardFocus(card){prefs.edit().putString("theme",name).apply();theme();settings()};row.addView(card,LinearLayout.LayoutParams(0,dp(102),1f).apply{setMargins(dp(4),dp(4),dp(4),dp(4))})}}}

 private fun passwordToggle(fields:List<EditText>)=CheckBox(this).apply{
  text="Show password";setTextColor(Color.WHITE);setOnCheckedChangeListener{_,checked->fields.forEach{f->val pos=f.selectionEnd;f.transformationMethod=if(checked)android.text.method.HideReturnsTransformationMethod.getInstance() else android.text.method.PasswordTransformationMethod.getInstance();f.setSelection(pos.coerceIn(0,f.length()))}}
 }
 private val downloadManager by lazy {getSystemService(DOWNLOAD_SERVICE) as android.app.DownloadManager}
 private val downloadPrefs by lazy {getSharedPreferences("offline_downloads",0)}
 private fun queueDownload(c:Channel){
  if(c.kind=="Live TV"||c.seriesId.isNotBlank()||hidden(c))return
  if(!vpnAllowed())return
  if(prefs.getBoolean("requireVpn",false)){Toast.makeText(this,"Background downloads require an OS-level VPN lockdown; disable the app VPN requirement only if appropriate.",Toast.LENGTH_LONG).show();return}
  val ext=runCatching{URL(c.url).path.substringAfterLast('.').lowercase()}.getOrDefault("")
  if(ext !in setOf("mp4","mkv","webm","mov","avi","m4v","ts")||!(c.url.startsWith("https://")||c.url.startsWith("http://"))){Toast.makeText(this,"Only direct video files are supported in this release",Toast.LENGTH_LONG).show();return}
  android.app.AlertDialog.Builder(this).setTitle("Download ${c.name}?").setMessage("Save for offline viewing only if your provider permits it. Downloads use device storage and may consume another provider connection.").setNegativeButton("Cancel",null).setPositiveButton("Download"){_,_->
   runCatching{val filename=java.util.UUID.randomUUID().toString()+"."+ext;val request=android.app.DownloadManager.Request(android.net.Uri.parse(c.url)).setTitle(c.name).setDescription("TRIGGS TV offline video").addRequestHeader("User-Agent",userAgent(provider)).addRequestHeader("Icy-MetaData","1").setDestinationInExternalFilesDir(this,android.os.Environment.DIRECTORY_MOVIES,filename).setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);val id=downloadManager.enqueue(request);downloadPrefs.edit().putString(id.toString(),JSONObject().put("name",c.name).put("group",c.group).put("kind",c.kind).put("file",filename).toString()).apply();Toast.makeText(this,"Download queued",Toast.LENGTH_SHORT).show()}.onFailure{Toast.makeText(this,"Unable to queue download",Toast.LENGTH_LONG).show()}
  }.show()
 }
 private fun downloadsScreen(){authorized{
  screen("Downloads & Offline Viewing");back={home()};button("Home"){home()};button("Refresh status"){downloadsScreen()};label("Available storage: "+android.text.format.Formatter.formatFileSize(this,getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES)?.usableSpace?:0L));label("Download a movie or episode from its playback controls. Long-press an episode to queue it without playing.",13f)
  val entries=downloadPrefs.all;val scroll=ScrollView(this);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));val outer=root;root=LinearLayout(this).apply{orientation=1};scroll.addView(root)
  if(entries.isEmpty())label("No downloads yet")
  for((k,v) in entries){val id=k.toLongOrNull()?:continue;val meta=runCatching{JSONObject(v.toString())}.getOrNull()?:continue;val name=meta.optString("name");var status=0;var progress="";runCatching{downloadManager.query(android.app.DownloadManager.Query().setFilterById(id))?.use{q->if(q.moveToFirst()){status=q.getInt(q.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_STATUS));val bytes=q.getLong(q.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));val total=q.getLong(q.getColumnIndexOrThrow(android.app.DownloadManager.COLUMN_TOTAL_SIZE_BYTES));progress=android.text.format.Formatter.formatFileSize(this,bytes)+(if(total>0) " / "+android.text.format.Formatter.formatFileSize(this,total) else "")}}}
   val state=when(status){android.app.DownloadManager.STATUS_SUCCESSFUL->"Ready";android.app.DownloadManager.STATUS_FAILED->"Failed";android.app.DownloadManager.STATUS_RUNNING->"Downloading";android.app.DownloadManager.STATUS_PAUSED->"Waiting";android.app.DownloadManager.STATUS_PENDING->"Queued";else->"Unavailable"};label("$name • $state $progress")
   if(status==android.app.DownloadManager.STATUS_SUCCESSFUL)button("Play offline • $name"){val file=java.io.File(getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES),meta.optString("file"));if(file.isFile){play(Channel(name,meta.optString("group"),android.net.Uri.fromFile(file).toString(),meta.optString("kind","Movies")),false);back={downloadsScreen()}}else Toast.makeText(this,"File unavailable",Toast.LENGTH_SHORT).show()}
   button("Cancel / Delete • $name"){android.app.AlertDialog.Builder(this).setTitle("Remove download?").setNegativeButton("Keep",null).setPositiveButton("Remove"){_,_->runCatching{downloadManager.remove(id)};downloadPrefs.edit().remove(k).apply();downloadsScreen()}.show()}
  };root=outer
 }}

 private val recordingPrefs by lazy {getSharedPreferences("live_recordings",0)}

 private var recordControl:LinearLayout?=null
 private fun updateRecordControl(){val card=recordControl?:return;val name=if(recordingActive)"Stop Recording" else if(recordingName.isNotEmpty())"Saving…" else "Record"; (card.getChildAt(1) as TextView).text=name;card.contentDescription=name;card.isEnabled=recordingActive||recordingName.isEmpty()}
 private val schedulePrefs by lazy {getSharedPreferences("dvr_schedule",0)}
 private val scheduleHandler=android.os.Handler(android.os.Looper.getMainLooper())
 private val scheduleTick=object:Runnable{override fun run(){if(foreground)checkSchedules();scheduleHandler.postDelayed(this,5000L)}}
 private fun scheduleEntries():List<Pair<String,JSONObject>> = schedulePrefs.all.mapNotNull{(id,value)->runCatching{id to JSONObject(value.toString())}.getOrNull()}.sortedBy{it.second.optLong("start")}
 private fun scheduleProgram(c:Channel,e:Programme){
  if(e.end<=System.currentTimeMillis()){Toast.makeText(this,"Program has ended",Toast.LENGTH_SHORT).show();return}
  android.app.AlertDialog.Builder(this).setTitle(e.title).setItems(arrayOf("Watch channel","Schedule recording","Set reminder")){_,i->
   if(i==0){play(c,false);back={guideScreen()}}else{
    val mode=if(i==1)"Recording" else "Reminder"
    val id=key(c)+"_"+e.start+"_"+mode
    val item=JSONObject().put("channel",key(c)).put("name",c.name).put("title",e.title).put("start",e.start).put("end",e.end).put("mode",mode).put("status","Pending")
    schedulePrefs.edit().putString(id,item.toString()).apply();Toast.makeText(this,"$mode scheduled. Keep app open and provider loaded.",Toast.LENGTH_LONG).show()
   }
  }.setNegativeButton("Cancel",null).show()
 }
 private fun checkSchedules(){
  val now=System.currentTimeMillis()
  for((id,item) in scheduleEntries()){
   if(item.optString("status")!="Pending"||now<item.optLong("start"))continue
   val c=channelIndex[item.optString("channel")]
   val status=when{
    now>=item.optLong("end")->"Missed"
    c==null->"Waiting for provider"
    item.optString("mode")=="Reminder"->{Toast.makeText(this,item.optString("title")+" is on now • "+c.name,Toast.LENGTH_LONG).show();"Reminder shown"}
    prefs.getBoolean("requireVpn",false)->"Blocked by VPN setting"
    recordingName.isNotEmpty()->"Conflict: recorder busy"
    else->{startRecording(c,((item.optLong("end")-now+59999L)/60000L).coerceAtLeast(1L).coerceAtMost(1440L).toInt());"Recording requested"}
   }
   if(status!="Waiting for provider"){item.put("status",status);schedulePrefs.edit().putString(id,item.toString()).apply()}
  }
 }
 private fun scheduledScreen(){screen("Scheduled DVR & Reminders");back={recordingsScreen()};button("Back to recordings"){recordingsScreen()};button("Open program guide"){guideScreen()};button("Refresh status"){scheduledScreen()};label("Keep TRIGGS TV open with the correct provider loaded. One direct MPEG-TS recording at a time. Reminders appear inside the app.",13f)
  val outer=root;val scroll=ScrollView(this);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));root=LinearLayout(this).apply{orientation=1};scroll.addView(root)
  val entries=scheduleEntries();if(entries.isEmpty())label("No scheduled programs")
  for((id,item) in entries){label(item.optString("title")+" • "+item.optString("name"));label(item.optString("mode")+" • "+java.text.DateFormat.getDateTimeInstance().format(java.util.Date(item.optLong("start")))+" • "+item.optString("status"),12f);button("Remove schedule"){schedulePrefs.edit().remove(id).apply();scheduledScreen()}}
  root=outer
 }
 private val recordingActive get()=RecordingService.active
 private val recordingName get()=RecordingService.name
 private val recordPoll=android.os.Handler(android.os.Looper.getMainLooper())
 private val recordTick=object:Runnable{override fun run(){updateRecordControl();recordPoll.postDelayed(this,500L)}}
 private fun stopRecording(){RecordingService.requestStop();updateRecordControl()}
 private fun recordingMenu(c:Channel){
  if(recordingName.isNotEmpty()){android.app.AlertDialog.Builder(this).setTitle("Recording: $recordingName").setMessage("Stop and save the current recording?").setNegativeButton("Keep recording",null).setPositiveButton("Stop recording"){_,_->stopRecording()}.show();return}
  if(prefs.getBoolean("requireVpn",false)){Toast.makeText(this,"Recording unavailable with mandatory app VPN protection",Toast.LENGTH_LONG).show();return}
  if(c.kind!="Live TV"||!vpnAllowed())return
  val durations=intArrayOf(15,30,60,120)
  android.app.AlertDialog.Builder(this).setTitle("Record ${c.name}").setItems(durations.map{"$it minutes"}.toTypedArray()){_,i->
   android.app.AlertDialog.Builder(this).setTitle("Start recording?").setMessage("Direct MPEG-TS streams only. Recording can continue when minimized. Recording may use a second provider connection. Record only if permitted by your provider.").setNegativeButton("Cancel",null).setPositiveButton("Record"){_,_->startRecording(c,durations[i])}.show()
  }.setNegativeButton("Cancel",null).show()
 }
 private fun startRecording(c:Channel,minutes:Int){
  if(prefs.getBoolean("requireVpn",false)||recordingName.isNotEmpty())return
  if(!RecordingService.reserve(c.name))return
  val intent=Intent(this,RecordingService::class.java).putExtra("url",c.url).putExtra("title",c.name).putExtra("minutes",minutes).putExtra("agent",userAgent(provider))
  try{if(android.os.Build.VERSION.SDK_INT>=26)startForegroundService(intent) else startService(intent);updateRecordControl()}
  catch(e:Exception){RecordingService.clear();updateRecordControl();Toast.makeText(this,"Unable to start recorder",Toast.LENGTH_LONG).show()}
 }
 private fun recordingsScreen(){authorized{
  screen("Live TV Recordings");back={home()};button("Home"){home()};button("Refresh status"){recordingsScreen()};button("Scheduled DVR & Reminders"){scheduledScreen()};label("Record direct MPEG-TS live channels from playback. Active recordings can continue when minimized. HLS recording is not supported yet.",13f)
  if(recordingName.isNotEmpty()){label("Recording: $recordingName");button("Stop recording"){stopRecording();recordingsScreen()}}
  val outer=root;val scroll=ScrollView(this);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));root=LinearLayout(this).apply{orientation=1};scroll.addView(root)
  if(recordingPrefs.all.isEmpty())label("No saved recordings")
  for((id,value) in recordingPrefs.all){val meta=runCatching{JSONObject(value.toString())}.getOrNull()?:continue;val name=meta.optString("name");val file=java.io.File(getExternalFilesDir(android.os.Environment.DIRECTORY_MOVIES),meta.optString("file"));label("$name • ${meta.optString("status")} • "+android.text.format.Formatter.formatFileSize(this,file.length()));if(file.isFile)button("Play recording • $name"){play(Channel(name,"Recordings",android.net.Uri.fromFile(file).toString(),"Movies"),false);back={recordingsScreen()}};button("Delete • $name"){android.app.AlertDialog.Builder(this).setTitle("Delete recording?").setNegativeButton("Cancel",null).setPositiveButton("Delete"){_,_->if(!file.exists()||file.delete()){recordingPrefs.edit().remove(id).apply();recordingsScreen()}}.show()}}
  root=outer
 }}
 private fun clearJumpBackIn(){
  val choices=arrayOf("Recently watched (keep favorites)","Continue-watching progress","Favorites only","Everything above")
  android.app.AlertDialog.Builder(this).setTitle("Clear Jump Back In").setItems(choices){_,which->
   android.app.AlertDialog.Builder(this).setTitle("Confirm clear").setMessage("Remove ${choices[which].lowercase()}? Playlists, providers, downloads and recordings will remain.").setNegativeButton("Cancel",null).setPositiveButton("Clear"){_,_->
    val edit=prefs.edit()
    if(which==0||which==3){history.clear();edit.putStringSet("history",emptySet<String>());prefs.all.keys.filter{it.startsWith("seen_")}.forEach{edit.remove(it)}}
    if(which==1||which==3){prefs.all.keys.filter{it.startsWith("resume_")}.forEach{edit.remove(it)}}
    if(which==2||which==3){favorites.clear();edit.putStringSet("favorites",emptySet<String>())}
    edit.apply();home()
   }.show()
  }.setNegativeButton("Cancel",null).show()
 }
 private fun quickShelfOptions(item:Channel){
  val k=key(item)
  val options=arrayOf("Remove from recent history",if(k in favorites) "Remove favorite" else "Add favorite","Clear resume position","Remove from favorites and recent")
  android.app.AlertDialog.Builder(this).setTitle(item.name).setItems(options){_,which->
   val edit=prefs.edit()
   if(which==0||which==3){history.remove(k);edit.putStringSet("history",history.toSet()).remove("seen_"+k)}
   if(which==1){toggle(item)}
   if(which==2){edit.remove("resume_"+k)}
   if(which==3){favorites.remove(k);edit.putStringSet("favorites",favorites.toSet())}
   edit.apply();home()
  }.setNegativeButton("Cancel",null).show()
 }
 private fun home() {
  screen("Home")
  val outer=root; val scroll=ScrollView(this); outer.addView(scroll,LinearLayout.LayoutParams(-1,0,1f)); val body=LinearLayout(this).apply{orientation=1}; scroll.addView(body); root=body
  val hero=LinearLayout(this).apply{
   orientation=if(wide())0 else 1;gravity=android.view.Gravity.CENTER_VERTICAL
   setPadding(dp(20),dp(18),dp(20),dp(18))
   background=gradientBg(accent,panel,20,glow,2)
   elevation=dp(6).toFloat()
  }
  val heroCopy=LinearLayout(this).apply{orientation=1}
  val provName=provider?.optString("name")?:"No Provider Connected"
  val heroTag=TextView(this).apply{text="YOUR STREAMING HUB";textSize=10.5f*scale;setTextColor(color("#EEEEEE"));setTypeface(null,android.graphics.Typeface.BOLD);letterSpacing=0.1f}
  heroCopy.addView(heroTag)
  val heroTitle=TextView(this).apply{text=if(channels.isNotEmpty())provName else "Welcome to TRIGGS TV";textSize=22f*scale;setTextColor(Color.WHITE);setTypeface(null,android.graphics.Typeface.BOLD);setPadding(0,dp(4),0,dp(4))}
  heroCopy.addView(heroTitle)
  val statsLine=if(channels.isNotEmpty()) "${channels.count{it.kind=="Live TV"}} Live Channels  •  ${channels.count{it.kind=="Movies"}} Movies  •  ${channels.count{it.kind=="Series"}} Series" else "Connect your Xtream Codes or M3U playlist to unlock Live TV, Movies, Series & Catch-Up."
  val heroSub=TextView(this).apply{text=statsLine;textSize=13f*scale;setTextColor(color("#E2E8F0"))}
  heroCopy.addView(heroSub)
  hero.addView(heroCopy,LinearLayout.LayoutParams(if(wide())0 else -1,-2,if(wide())1f else 0f))
  val heroActions=LinearLayout(this).apply{orientation=if(wide())0 else 1;gravity=android.view.Gravity.CENTER_VERTICAL}
  val primaryCta=navChip(if(channels.isNotEmpty())"▶ Watch Live TV" else "＋ Connect Provider",true){
   if(channels.isNotEmpty()){section="Live TV";catalog(false)} else providers()
  }
  val guideCta=navChip("📅 TV Guide",false){guideScreen()}
  heroActions.addView(primaryCta,LinearLayout.LayoutParams(-2,-2).apply{rightMargin=dp(8)})
  heroActions.addView(guideCta,LinearLayout.LayoutParams(-2,-2))
  hero.addView(heroActions,LinearLayout.LayoutParams(if(wide())-2 else -1,-2).apply{topMargin=if(wide())0 else dp(12)})
  body.addView(hero,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})

  val quickShelfItems=(indexed(favorites)+indexed(history).sortedByDescending{prefs.getLong("seen_"+key(it),0L)}).distinctBy{key(it)}.filterNot{hidden(it)}.take(10)
  if(quickShelfItems.isNotEmpty()||history.isNotEmpty()||favorites.isNotEmpty()){
   val shelfHeader=LinearLayout(this).apply{orientation=0;gravity=android.view.Gravity.CENTER_VERTICAL}
   val shelfTitle=TextView(this).apply{text="JUMP BACK IN • FAVORITES & RECENT";textSize=11.5f*scale;setTextColor(color(glow));setTypeface(null,android.graphics.Typeface.BOLD);setPadding(0,dp(10),dp(4),dp(6))}
   shelfHeader.addView(shelfTitle,LinearLayout.LayoutParams(0,-2,1f))
   shelfHeader.addView(navChip("Clear",true){clearJumpBackIn()},LinearLayout.LayoutParams(-2,-2))
   body.addView(shelfHeader,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(8)})
   val hScroll=HorizontalScrollView(this).apply{isHorizontalScrollBarEnabled=false}
   val hRow=LinearLayout(this).apply{orientation=0}
   hScroll.addView(hRow)
   for(item in quickShelfItems){
    val miniCard=LinearLayout(this).apply{orientation=1;setPadding(dp(12),dp(10),dp(12),dp(10));gravity=android.view.Gravity.CENTER_VERTICAL}
    val kindPill=TextView(this).apply{text=item.kind.uppercase();textSize=9.5f*scale;setTextColor(color(glow));setTypeface(null,android.graphics.Typeface.BOLD)}
    val nameTv=TextView(this).apply{text=item.name;textSize=13.5f*scale;setTextColor(Color.WHITE);setTypeface(null,android.graphics.Typeface.BOLD);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END;setPadding(0,dp(3),0,dp(2))}
    val grpTv=TextView(this).apply{text=item.group;textSize=11f*scale;setTextColor(muted());maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END}
    miniCard.addView(kindPill);miniCard.addView(nameTv);miniCard.addView(grpTv)
    cardFocus(miniCard){openTitle(item,false)}
    miniCard.setOnLongClickListener{quickShelfOptions(item);true}
    hRow.addView(miniCard,LinearLayout.LayoutParams(dp(185),dp(84)).apply{rightMargin=dp(8)})
   }
   body.addView(hScroll,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(10)})
  }

  sectionTag("Explore Channels & On-Demand")
  val tiles=listOf(
   "Live TV" to "${channels.count{it.kind=="Live TV"}} channels",
   "Movies" to "${channels.count{it.kind=="Movies"}} titles",
   "Series" to "${channels.count{it.kind=="Series"}} shows",
   "TV Guide" to "Now, next & catch-up",
   "Favorites" to "${favorites.size} saved",
   "Continue Watching" to "Resume playback",
   "History" to "Recently watched",
   "All content" to "Full catalog"
  )
  for(pair in tiles.chunked(if(wide())4 else 2)) {
   val row=LinearLayout(this); body.addView(row)
   for((n,sub) in pair) {
    val t=tile(n,sub){if(n=="TV Guide")guideScreen() else {section=n;catalog(n=="Favorites")}}
    row.addView(t,LinearLayout.LayoutParams(0,dp(122),1f).apply{setMargins(dp(5),dp(5),dp(5),dp(5))})
   }
  }

  sectionTag("Sources, Multiscreen & System")
  val utilityTiles=listOf(
   "Manage Providers" to "Xtream & M3U",
   "Multiscreen" to "2 or 4 live views",
   "Refresh Playlist" to "Sync channels & VOD",
   "Settings" to "Themes, VPN & backup"
  )
  for(pair in utilityTiles.chunked(if(wide())4 else 2)){
   val row=LinearLayout(this); body.addView(row)
   for((n,sub) in pair){
    val t=tile(n,sub){
     when(n){
      "Manage Providers"->providers()
      "Multiscreen"->multiSetup()
      "Refresh Playlist"->{provider?.let{connect(it)}?:providers()}
      else->settings()
     }
    }
    row.addView(t,LinearLayout.LayoutParams(0,dp(108),1f).apply{setMargins(dp(5),dp(5),dp(5),dp(5))})
   }
  }
  button("Live TV Recordings"){recordingsScreen()}
  button("Downloads & Offline Viewing"){downloadsScreen()}
  button("Custom Collections"){collections()}
  button("Scheduled DVR & Reminders"){scheduledScreen()}
  button("Import local playlist (.m3u / .m3u8)"){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="*/*";addCategory(Intent.CATEGORY_OPENABLE)},1)}
  root=outer
  button("Exit App"){confirmExit()}
 }
 private fun confirmExit(){android.app.AlertDialog.Builder(this).setTitle("Exit TRIGGS TV?").setMessage("Playback will stop. Active recordings may continue; stop them first if desired. Saved settings and cached playlists will be retained.").setPositiveButton("Exit"){_,_->savePosition();activePlayback=false;generation++;cancelPlaybackRetry();releaseMulti();player?.release();player=null;finishAndRemoveTask()}.setNegativeButton("Cancel",null).show()}
 private fun releaseCenter(){
  screen("About TRIGGS TV");back={settings()}
  val outer=root;val scroll=ScrollView(this);outer.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));root=LinearLayout(this).apply{orientation=1};scroll.addView(root)
  label("TRIGGS TV 3.0.0",24f);label("Created by: TriggsTech",14f);label(deviceSummary(),12f)
  label("Library & playback",18f);label("Saved catalog, Live TV, movies, series, favorites and resume playback.",13f)
  button("Manage providers"){providers()};button("TV Guide"){guideScreen()};button("Playback diagnostics"){playbackDiagnostics()}
  label("Data & recordings",18f);label("Create an encrypted backup before changing devices. Recordings and downloaded media are managed separately.",13f)
  button("Backup & Restore"){backupScreen()};button("Live TV Recordings"){recordingsScreen()};button("Downloads & Offline Viewing"){downloadsScreen()}
  button("Back to Settings"){settings()};root=outer
 }
 private fun settings() { screen("Settings"); val outer=root; val scroll=ScrollView(this); outer.addView(scroll,LinearLayout.LayoutParams(-1,0,1f)); root=LinearLayout(this).apply{orientation=1}; scroll.addView(root); button("About TRIGGS TV 3.0.0"){releaseCenter()};label("Navigation & personalization");button("Personalization / parental controls"){personalization()}; button("Sort: "+prefs.getString("sort","Provider order")){choose("Sort","sort",arrayOf("Provider order","A–Z","Z–A"))}; button("Poster size: "+prefs.getString("posterSize","Medium")){choose("Poster size","posterSize",arrayOf("Small","Medium","Large"))}; button("Startup screen: "+prefs.getString("startup","Live TV")){choose("Startup screen","startup",arrayOf("Home","Live TV","Favorites","Last channel"))};button("Full-screen clock: "+if(prefs.getBoolean("fullClock",false))"On" else "Off"){prefs.edit().putBoolean("fullClock",!prefs.getBoolean("fullClock",false)).apply();settings()};label("Appearance"); button("Movie / series layout: "+if(prefs.getBoolean("posterGrid",true))"Posters" else "List"){prefs.edit().putBoolean("posterGrid",!prefs.getBoolean("posterGrid",true)).apply();settings()}; themeCards(); label("Playback & performance");button("Auto connect: "+if(prefs.getBoolean("auto",false))"On" else "Off"){prefs.edit().putBoolean("auto",!prefs.getBoolean("auto",false)).apply();settings()}; button("Fast live tuning: "+if(fastTune())"On" else "Off"){prefs.edit().putBoolean("fastTune",!fastTune()).apply();settings()};label("Saved catalog restore: "+prefs.getLong("lastRestoreMs",-1L).let{if(it<0)"Not measured" else "${it/1000.0} s"},12f);label("Last live tune: "+prefs.getLong("lastTuneMs",-1L).let{if(it<0)"Not measured" else "${it/1000.0} s"},12f); button("Device profile: "+prefs.getString("deviceProfile","Automatic")){choose("Device profile","deviceProfile",arrayOf("Automatic","Standard","Resource saver"))};label(deviceSummary(),12f); button("Buffer: "+prefs.getString("buffer","Medium")){choose("Buffer","buffer",arrayOf("Small","Medium","Large"))}; button("Resolution limit: "+prefs.getString("resolution","Automatic")){choose("Resolution","resolution",arrayOf("Automatic","480p","720p","1080p","2160p"))}; button("Auto reconnect: "+if(prefs.getBoolean("reconnect",true))"On" else "Off"){prefs.edit().putBoolean("reconnect",!prefs.getBoolean("reconnect",true)).apply();settings()}; label("Connectivity");button("VPN & Connectivity"){vpnSettings()};button("Backup & Restore"){backupScreen()};button("Automation & Diagnostics"){automationScreen()};button("Playback Diagnostics"){playbackDiagnostics()};button("Recent history limit: "+prefs.getString("historyLimit","100")){android.app.AlertDialog.Builder(this).setTitle("Recent history limit").setItems(arrayOf("10","25","50","100")){_,i->prefs.edit().putString("historyLimit",arrayOf("10","25","50","100")[i]).apply();trimHistory();settings()}.show()};label("Font size"); for (s in listOf(0.85f,1f,1.1f,1.25f,1.5f)) button("Font size ${(s*100).toInt()}%") { scale=s; prefs.edit().putFloat("scale",s).apply(); settings() }; button("Back") { home() }; root=outer }


 private val maintenanceHandler=android.os.Handler(android.os.Looper.getMainLooper())
 private var maintenanceBusy=false
 private var foreground=false
 private var retryPending=false
 private fun cancelPlaybackRetry(){retryHandler.removeCallbacksAndMessages(null);retryPending=false}
 private val progressHandler=android.os.Handler(android.os.Looper.getMainLooper())
 private val progressTick=object:Runnable{override fun run(){if(activePlayback && player?.isPlaying==true)savePosition();progressHandler.postDelayed(this,15000L)}}
 private var maintenanceStatus="No maintenance run yet"
 private val maintenanceTick=object:Runnable { override fun run(){ if(foreground) maintenance(false); maintenanceHandler.postDelayed(this,60000L) } }
 override fun onStart(){super.onStart();foreground=true;scheduleHandler.removeCallbacks(scheduleTick);scheduleHandler.post(scheduleTick);vpnMonitor.removeCallbacks(vpnTick);vpnMonitor.post(vpnTick);maintenanceHandler.removeCallbacks(maintenanceTick);maintenanceHandler.postDelayed(maintenanceTick,30000L);progressHandler.removeCallbacks(progressTick);progressHandler.postDelayed(progressTick,15000L)}
 private fun due(key:String,last:String):Boolean {val hours=prefs.getString(key,if(key=="guideHours")"12" else "Off")?.toLongOrNull()?:return false;return System.currentTimeMillis()-prefs.getLong(last,0L)>=hours*3600000L}
 private fun maintenance(force:Boolean){
  if(maintenanceBusy || !foreground || activePlayback || multiPlayers.isNotEmpty() || !vpnAllowedForMaintenance()){if(force)Toast.makeText(this,"Refresh unavailable while busy, playing, or VPN is required",Toast.LENGTH_SHORT).show();return}
  val source=provider;val snapshot=channels;val address=guideAddress(source);val token=generation;val catalogToken=catalogGeneration
  val catalogDue=source!=null && channels.isNotEmpty() && (force||due("catalogHours","lastCatalogRefresh"))
  val guideDue=address.isNotBlank() && (force||due("guideHours","lastGuideRefresh"))
  if(!catalogDue&&!guideDue){if(force)Toast.makeText(this,"Connect a provider or configure an XMLTV URL first",Toast.LENGTH_SHORT).show();return}
  maintenanceBusy=true;maintenanceStatus="Refreshing…"
  Thread{
   var warnings=emptyList<String>();val result=if(catalogDue&&source!=null)runCatching{val list=if(source.optString("type")=="m3u"){readPlaylist(source)}else xtreamCatalog(source,report={warnings=it});require(list.isNotEmpty()&&warnings.none{it.contains("failed",true)});list to list.associateBy{key(it,source)}} else null
   val epg=if(guideDue)runCatching{readGuide(address,result?.getOrNull()?.first ?: snapshot,userAgent(source)).also{require(it.isNotEmpty());runCatching{saveGuideCache(address,it)}}}else null
   runOnUiThread{maintenanceBusy=false;if(isDestroyed)return@runOnUiThread
    if(provider!==source||catalogGeneration!=catalogToken||generation!=token){maintenanceStatus="Refresh discarded after navigation";return@runOnUiThread}
    catalogWarnings=warnings;val edit=prefs.edit();if(result?.isSuccess==true){val pair=result.getOrThrow();catalogGeneration++;channels=pair.first;channelIndex=pair.second;persistCatalog(source,pair.first);edit.putLong("lastCatalogRefresh",System.currentTimeMillis())}
    if(epg?.isSuccess==true){guide=epg.getOrThrow();edit.putLong("lastGuideRefresh",System.currentTimeMillis())};edit.apply()
    maintenanceStatus="Playlist: "+(if(result==null)"not requested" else if(result.isSuccess)"updated" else "failed; previous catalog retained")+" • EPG: "+(if(epg==null)"not requested" else if(epg.isSuccess)"updated" else "failed; previous guide retained")
    if(force)automationScreen()
   }
  }.start()
 }
 private fun vpnAllowedForMaintenance()=!prefs.getBoolean("requireVpn",false)||vpnDetected()
 private fun automationScreen(){screen("Automation & Diagnostics");back={settings()};val outer=root;val scroll=ScrollView(this);outer.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));root=LinearLayout(this).apply{orientation=1};scroll.addView(root)
  label("Refresh runs while TRIGGS TV is open and not playing video.",13f)
  for((name,k) in listOf("Playlist refresh" to "catalogHours","EPG refresh" to "guideHours")){button(name+": "+prefs.getString(k,"Off")){val values=arrayOf("Off","6","12","24","168");android.app.AlertDialog.Builder(this).setTitle(name+" (hours)").setItems(values){_,i->prefs.edit().putString(k,values[i]).apply();automationScreen()}.show()}}
  label(maintenanceStatus,12f);for((name,k) in listOf("Playlist" to "lastCatalogRefresh","EPG" to "lastGuideRefresh")){val t=prefs.getLong(k,0L);label(name+" last refresh: "+if(t==0L)"Not recorded" else java.text.DateFormat.getDateTimeInstance().format(java.util.Date(t)),12f)}
  button("Refresh now"){maintenance(true)};button("Provider diagnostics"){providerDiagnostics()};button("Clear artwork cache"){artwork.evictAll();Toast.makeText(this,"Artwork cache cleared",Toast.LENGTH_SHORT).show()};button("Back"){settings()};root=outer
 }
 private fun providerDiagnostics(){screen("Provider diagnostics");back={automationScreen()};label("Live TV: "+channels.count{it.kind=="Live TV"});label("Movies: "+channels.count{it.kind=="Movies"});label("Series: "+channels.count{it.kind=="Series"});label("VPN detected: "+if(vpnDetected())"Yes" else "No");catalogWarnings.forEach{label(it,12f)};val o=provider;val token=generation
  if(o!=null && o.optString("type")=="xtream"){button("Check subscription"){Thread{val result=runCatching{JSONObject(fetch(api(o))).getJSONObject("user_info")};runOnUiThread{if(token==generation){result.onSuccess{u->label("Status: "+u.optString("status","Unknown"));label("Maximum connections: "+u.optString("max_connections","Unknown"));label("Active connections: "+u.optString("active_cons","Unknown"));val expiry=u.optString("exp_date").toLongOrNull();label("Expiration: "+if(expiry==null||expiry<=0)"Not supplied" else java.text.DateFormat.getDateInstance().format(java.util.Date(expiry*1000L)))}.onFailure{label("Subscription check failed",12f)}}}}.start()}};button("Back"){automationScreen()}
 }

 private fun backupScreen(){authorized{screen("Backup & Restore");back={settings()};label("Password-protected portable backup",18f);label("Includes saved providers, favorites, history, collections, parental restrictions and preferences. Does not include downloaded playlists, artwork or VPN private keys.",13f);button("Create encrypted backup"){startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply{type="application/octet-stream";addCategory(Intent.CATEGORY_OPENABLE);putExtra(Intent.EXTRA_TITLE,"TRIGGS-TV-backup.tream")},91)};button("Restore encrypted backup"){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="*/*";addCategory(Intent.CATEGORY_OPENABLE)},92)};button("Back"){settings()}}}
 private fun backupPassword(uri:android.net.Uri,export:Boolean){
  val input=EditText(this).apply{inputType=129;hint="Backup password"};val confirm=EditText(this).apply{inputType=129;hint="Confirm password"};val layout=LinearLayout(this).apply{orientation=1;addView(input);if(export)addView(confirm);addView(passwordToggle(if(export)listOf(input,confirm) else listOf(input)))}
  android.app.AlertDialog.Builder(this).setTitle(if(export)"Encrypt backup" else "Unlock backup").setMessage(if(export)"Use at least 12 characters. Keep this password safe; it cannot be recovered." else "Restoring replaces existing saved settings and providers. You will need to reconnect your provider.").setView(layout).setNegativeButton("Cancel",null).setPositiveButton(if(export)"Export" else "Replace and restore"){_,_->
   val password=input.text.toString();if(password.length<12||(export&&password!=confirm.text.toString())){Toast.makeText(this,"Password must be at least 12 characters and match confirmation",Toast.LENGTH_LONG).show();return@setPositiveButton};input.text.clear();confirm.text.clear();val token=generation
   Thread{try{if(export){val payload=JSONObject();val values=JSONObject();for((k,v) in prefs.all){if(k=="profiles")continue;val entry=JSONObject();when(v){is String->entry.put("t","s").put("v",v);is Boolean->entry.put("t","b").put("v",v);is Int->entry.put("t","i").put("v",v);is Long->entry.put("t","l").put("v",v);is Float->entry.put("t","f").put("v",v.toDouble());is Set<*>->entry.put("t","set").put("v",JSONArray(v.toList()));else->continue};values.put(k,entry)};payload.put("prefs",values).put("profiles",readProfiles());val bytes=PortableBackup.encrypt(payload.toString().toByteArray(Charsets.UTF_8),password);contentResolver.openOutputStream(uri,"wt")!!.use{it.write(bytes)};runOnUiThread{Toast.makeText(this,"Encrypted backup saved",Toast.LENGTH_LONG).show()}}
   else{val bytes=contentResolver.openInputStream(uri)!!.use{PortableBackup.readBounded(it)};val payload=JSONObject(String(PortableBackup.decrypt(bytes,password),Charsets.UTF_8));val values=payload.getJSONObject("prefs");val profiles=payload.getJSONArray("profiles");val encrypted=encryptedProfiles(profiles);val editor=prefs.edit().clear();val keys=values.keys();while(keys.hasNext()){val k=keys.next();require(k!="profiles");val e=values.getJSONObject(k);when(e.getString("t")){"s"->editor.putString(k,e.getString("v"));"b"->editor.putBoolean(k,e.getBoolean("v"));"i"->editor.putInt(k,e.getInt("v"));"l"->editor.putLong(k,e.getLong("v"));"f"->editor.putFloat(k,e.getDouble("v").toFloat());"set"->{val a=e.getJSONArray("v");editor.putStringSet(k,(0 until a.length()).map{a.getString(it)}.toSet())};else->error("Unsupported preference")}};editor.putString("profiles",encrypted);runOnUiThread{if(token==generation){if(editor.commit()){favorites=prefs.getStringSet("favorites",emptySet()).orEmpty().toMutableSet();history=prefs.getStringSet("history",emptySet()).orEmpty().toMutableSet();scale=prefs.getFloat("scale",1f);catalogGeneration++;pendingCatalogWrite=catalogWriter.submit{runCatching{catalogDb.clear();catalogFile().delete()}.onFailure{android.util.Log.e("TRIGGS_TV","Catalog clear failed: ${it.javaClass.simpleName}")}};provider=null;channels=emptyList();channelIndex=emptyMap();guide=emptyMap();theme();home();Toast.makeText(this,"Restored. Reconnect your provider.",Toast.LENGTH_LONG).show()}else Toast.makeText(this,"Unable to save restored settings",Toast.LENGTH_LONG).show()}}}
   }catch(e:Exception){runOnUiThread{Toast.makeText(this,"Backup failed: check password, file or storage access",Toast.LENGTH_LONG).show()}}}.start()
  }.show()
 }
 private fun fetch(s:String):String { val u=URL(s); require(u.protocol in listOf("http","https")); return u.openConnection().apply { connectTimeout=15000; readTimeout=30000 }.getInputStream().bufferedReader().use { it.readText() } }
 private fun parse(input:java.io.BufferedReader,base:String?=null,header:(String)->Unit={}):List<Channel> { val first=generateSequence{input.readLine()}.firstOrNull{it.trim().removePrefix("\uFEFF").isNotBlank()}?.trim()?.removePrefix("\uFEFF").orEmpty(); require(first.startsWith("#EXTM3U",true)){"Invalid M3U playlist"};header(first); val out=mutableListOf<Channel>(); var name=""; var group="General"; var logo=""; var epg=""; for(raw in generateSequence{input.readLine()}) { val l=raw.trim().removePrefix("\uFEFF"); if(l.startsWith("#EXT-X-STREAM-INF")||l.startsWith("#EXT-X-TARGETDURATION")){require(base!=null);return listOf(Channel("HLS stream","Live",base))}; if(l.startsWith("#EXTINF:",true)) { logo=attr(l,"tvg-logo"); epg=attr(l,"tvg-id"); name=l.substringAfter(',',"Untitled").trim(); group=attr(l,"group-title").ifBlank{"General"} } else if(l.isNotBlank()&&!l.startsWith("#")) { val url=runCatching { if(base!=null) URL(URL(base),l).toString() else URL(l).toString() }.getOrNull(); if(url!=null&&(url.startsWith("http://")||url.startsWith("https://"))) out.add(Channel(name.ifBlank { "Stream ${out.size+1}" },group,url,kind=classify(url,group),logo=logo,epgId=epg)); name=""; group="General"; logo=""; epg="" } }; return out }
 private fun load(source:JSONObject?=null, task:()->List<Channel>) { catalogGeneration++; val catalogToken=catalogGeneration; screen("Loading playlist…"); button("Cancel") { catalogGeneration++;home() }; val token=generation; Thread { try { val result=task(); require(result.isNotEmpty()); val index=result.associateBy{key(it,source)}; runOnUiThread { if(!isDestroyed && !isFinishing && catalogToken==catalogGeneration && token==generation) { provider=source; channels=result; channelIndex=index; guide=emptyMap(); persistCatalog(source,result); prefs.edit().putLong("lastCatalogRefresh",System.currentTimeMillis()).apply(); openStartup();autoGuide(source) } } } catch(e:Exception) { runOnUiThread { if(token==generation) { home(); Toast.makeText(this,"Unable to load playlist. Check URL, credentials, User-Agent and M3U response.",Toast.LENGTH_LONG).show() } } } }.start() }
 private val catalogWriter get() = sharedCatalogWriter
 companion object { private val sharedCatalogWriter=java.util.concurrent.Executors.newSingleThreadExecutor() }
 private fun catalogFile()=android.util.AtomicFile(java.io.File(noBackupFilesDir,"catalog-v1.enc"))
 private val catalogDb by lazy { CatalogStore(this, { secretKey() }) }
 private fun persistCatalog(source:JSONObject?,items:List<Channel>){
  val profile=source?.toString();pendingCatalogWrite=catalogWriter.submit{runCatching{catalogDb.save(profile,items);catalogFile().delete()}.onFailure{android.util.Log.e("TRIGGS_TV","Catalog save failed: ${it.javaClass.simpleName}")}}
 }
 private fun restoreCatalog(fallback:()->Unit){
  val restoreStarted=android.os.SystemClock.elapsedRealtime()
  val token=catalogGeneration;val uiToken=generation
  catalogWriter.execute{val result=runCatching{
   val saved=runCatching{catalogDb.load()}.getOrElse{if(catalogFile().baseFile.exists())null else throw it} ?: run {
    require(catalogFile().baseFile.exists())
   val data=catalogFile().openRead().use{input->val size=input.read();require(size==12);val iv=ByteArray(size);java.io.DataInputStream(input).readFully(iv);val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,secretKey(),GCMParameterSpec(128,iv));cipher.doFinal(input.readBytes())}
   val obj=JSONObject(String(data,Charsets.UTF_8));data.fill(0);val source=if(obj.isNull("provider"))null else JSONObject(obj.getString("provider"));val arr=obj.getJSONArray("items");val items=(0 until arr.length()).map{i->val a=arr.getJSONArray(i);Channel(a.getString(0),a.getString(1),a.getString(2),a.getString(3),a.getString(4),a.getString(5),a.getString(6),a.getString(7),a.getInt(8))};require(items.isNotEmpty());Pair(source,items)
   }
   val source=saved.first;val items=saved.second
   require(items.isNotEmpty());Triple(source,items,items.associateBy{key(it,source)})
  };runOnUiThread{if(!isDestroyed && !isFinishing && catalogGeneration==token){result.onSuccess{catalogGeneration++;provider=it.first;channels=it.second;channelIndex=it.third;prefs.edit().putLong("lastRestoreMs",android.os.SystemClock.elapsedRealtime()-restoreStarted).apply();if(generation==uiToken)home();autoGuide(provider);if(catalogFile().baseFile.exists())persistCatalog(it.first,it.second)}.onFailure{if(generation==uiToken)fallback()}}}}
 }
 private fun enc(s:String)=URLEncoder.encode(s,"UTF-8")
 private fun xtream() { screen("Xtream Codes"); val n=field("Provider name"); val host=field("Server URL (https://…)"); val user=field("Username"); val pass=field("Password",true); val ua=field("Custom User-Agent (e.g. Sunflower Tv)"); val format=outputFormat(); button("Connect and save") { connect(JSONObject().put("name",n.text.toString().ifBlank{"Xtream provider"}).put("type","xtream").put("host",host.text.toString().trim().trimEnd('/')).put("user",user.text.toString()).put("pass",pass.text.toString()).put("userAgent",ua.text.toString().trim()).put("output",if(format.selectedItemPosition==1)"m3u8" else "ts")) }; button("Back"){providers()} }
 override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) { super.onActivityResult(requestCode,resultCode,data);
 if(requestCode==91||requestCode==92){if(resultCode==RESULT_OK){val uri=data?.data;if(uri!=null)backupPassword(uri,requestCode==91)};return}
 if(requestCode==82){if(resultCode==RESULT_OK)wireGuardChange(true);return}
 if(requestCode==81&&resultCode==RESULT_OK){val uri=data?.data?:return;runCatching{val bytes=contentResolver.openInputStream(uri)!!.use{input->val out=java.io.ByteArrayOutputStream();val buf=ByteArray(4096);while(true){val n=input.read(buf);if(n<0)break;require(out.size()+n<=262144);out.write(buf,0,n)};out.toByteArray()};try{val parsed=com.wireguard.config.Config.parse(java.io.ByteArrayInputStream(bytes));persistWireGuard(bytes);wgConfig=parsed}finally{bytes.fill(0)}}.onSuccess{vpnSettings()}.onFailure{Toast.makeText(this,"Invalid or oversized WireGuard configuration",Toast.LENGTH_LONG).show()};return}
 if(requestCode==83&&resultCode==RESULT_OK){val uri=data?.data?:return;android.app.AlertDialog.Builder(this).setTitle("Send configuration to trusted VPN client").setItems(arrayOf("OpenVPN Connect","OpenVPN for Android")){_,which->val pkg=if(which==0)"net.openvpn.openvpn" else "de.blinkt.openvpn";try{startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/x-openvpn-profile").setPackage(pkg).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))}catch(e:Exception){Toast.makeText(this,"Direct import unavailable. Import the file inside your VPN app.",Toast.LENGTH_LONG).show();openVpnApp(pkg)}}.show();return}
 if(requestCode==1&&resultCode==RESULT_OK) { val uri=data?.data?:return; load { contentResolver.openInputStream(uri)!!.bufferedReader().use { parse(it) } } } }
 private fun hidden(c:Channel):Boolean {val items=prefs.getStringSet("hiddenItems",emptySet()).orEmpty();val groups=prefs.getStringSet("hiddenGroups",emptySet()).orEmpty();return (items.isNotEmpty() && key(c) in items)||(groups.isNotEmpty() && groupKey(c) in groups)}
 private fun groupKey(c:Channel)= (provider?.optString("name")?:"Local")+"|"+c.kind+"|"+c.group
 private fun flipSet(name:String,value:String){val set=prefs.getStringSet(name,emptySet()).orEmpty().toMutableSet();if(!set.add(value))set.remove(value);prefs.edit().putStringSet(name,set).apply()}
 private fun pinHash(pin:String)=java.security.MessageDigest.getInstance("SHA-256").digest((prefs.getString("pinSalt","")+pin).toByteArray()).joinToString(""){"%02x".format(it)}
 private fun authorized(action:()->Unit){val saved=prefs.getString("parentPin",null);if(saved==null){action();return};val input=EditText(this).apply{inputType=18};android.app.AlertDialog.Builder(this).setTitle("Enter parental PIN").setView(input).setPositiveButton("Unlock"){_,_->if(pinHash(input.text.toString())==saved)action() else Toast.makeText(this,"Incorrect PIN",Toast.LENGTH_SHORT).show()}.setNegativeButton("Cancel",null).show()}
 private fun personalization(){authorized{personalizationScreen()}}
 private fun personalizationScreen(){screen("Personalization");val outer=root;val scroll=ScrollView(this);outer.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));root=LinearLayout(this).apply{orientation=1};scroll.addView(root)
 button("Set / change parental PIN"){val input=EditText(this).apply{inputType=18};android.app.AlertDialog.Builder(this).setTitle("Choose a 4–8 digit PIN").setView(input).setPositiveButton("Save"){_,_->val pin=input.text.toString();if(pin.matches(Regex("[0-9]{4,8}"))){prefs.edit().putString("pinSalt",java.util.UUID.randomUUID().toString()).apply();prefs.edit().putString("parentPin",pinHash(pin)).apply();personalizationScreen()}else Toast.makeText(this,"Use 4–8 digits",Toast.LENGTH_SHORT).show()}.setNegativeButton("Cancel",null).show()}
 button("Remove parental PIN"){prefs.edit().remove("parentPin").remove("pinSalt").apply();personalizationScreen()}
 button("Manage hidden categories"){val items=channels.distinctBy{groupKey(it)}.sortedBy{it.group};val names=items.map{it.kind+" • "+it.group}.toTypedArray();val checked=items.map{groupKey(it) in prefs.getStringSet("hiddenGroups",emptySet()).orEmpty()}.toBooleanArray();android.app.AlertDialog.Builder(this).setTitle("Hide categories").setMultiChoiceItems(names,checked){_,i,_ ->flipSet("hiddenGroups",groupKey(items[i]))}.setPositiveButton("Done",null).show()}
 button("Restore all hidden channels and categories"){prefs.edit().remove("hiddenItems").remove("hiddenGroups").apply();personalizationScreen()}
 button("Back to settings"){settings()};root=outer}
 private fun collectionNames()=prefs.getStringSet("collections",emptySet()).orEmpty().sorted()
 private fun createCollection(c:Channel?=null,done:()->Unit){val input=EditText(this).apply{hint="e.g. Sports or Family Movies";setSingleLine(true)};android.app.AlertDialog.Builder(this).setTitle("New collection").setView(input).setPositiveButton("Save"){_,_->val name=input.text.toString().trim();if(name.isBlank()){Toast.makeText(this,"Enter a collection name",Toast.LENGTH_SHORT).show()}else{val names=collectionNames().toMutableSet();names.add(name);prefs.edit().putStringSet("collections",names).apply();if(c!=null)addCollectionMember(name,c);done()}}.setNegativeButton("Cancel",null).show()}
 private fun addCollectionMember(name:String,c:Channel){val k="collection_"+name;val members=prefs.getStringSet(k,emptySet()).orEmpty().toMutableSet();members.add(key(c));prefs.edit().putStringSet(k,members).apply();Toast.makeText(this,"Added to $name",Toast.LENGTH_SHORT).show()}
 private fun chooseCollection(c:Channel,done:()->Unit){val names=collectionNames();android.app.AlertDialog.Builder(this).setTitle("Add to collection").setItems((names+"+ New collection").toTypedArray()){_,i->if(i==names.size)createCollection(c,done)else{addCollectionMember(names[i],c);done()}}.setNegativeButton("Cancel",null).show()}
 private fun itemOptions(c:Channel,refresh:()->Unit){val collection=section.takeIf{it.startsWith("Collection: ")}?.removePrefix("Collection: ");val options=mutableListOf(if(key(c) in favorites) "Remove Favorite" else "Add Favorite","Add to custom collection","Hide this title");if(collection!=null)options.add("Remove from this collection");android.app.AlertDialog.Builder(this).setTitle(c.name).setItems(options.toTypedArray()){_,i->when(i){0->{toggle(c);refresh()};1->chooseCollection(c,refresh);2->authorized{flipSet("hiddenItems",key(c));catalog(section=="Favorites")};3->{if(collection!=null){val k="collection_"+collection;val members=prefs.getStringSet(k,emptySet()).orEmpty().toMutableSet();members.remove(key(c));prefs.edit().putStringSet(k,members).apply();refresh()}}}}.show()}
 private fun collections(){screen("Custom collections");label("Create personal groups of channels, movies and series. Long-press a title in a catalog to add it to a collection.",13f);button("+ Create collection"){createCollection(null){collections()}};val names=collectionNames();if(names.isEmpty())label("No collections yet. Create one to get started.",13f);for(name in names){val count=prefs.getStringSet("collection_"+name,emptySet()).orEmpty().size;button("$name ($count saved)"){section="Collection: "+name;catalog(false)};button("Delete collection: $name"){android.app.AlertDialog.Builder(this).setTitle("Delete $name?").setMessage("Only this collection is removed, not provider titles or favorites.").setPositiveButton("Delete"){_,_->val remaining=collectionNames().toMutableSet();remaining.remove(name);prefs.edit().putStringSet("collections",remaining).remove("collection_"+name).apply();collections()}.setNegativeButton("Cancel",null).show()}};button("Home"){home()}}

 private fun posterWidth()=when(prefs.getString("posterSize","Medium")){"Small"->110;"Large"->210;else->150}
 private val browseHandler=android.os.Handler(android.os.Looper.getMainLooper())
 private val browseWorker=java.util.concurrent.Executors.newSingleThreadExecutor()
 private fun refreshMovies(){
  val source=provider?:return
  if(!vpnAllowedForMaintenance()){Toast.makeText(this,"Connect required VPN first",Toast.LENGTH_SHORT).show();return}
  if(maintenanceBusy)return
  if(source.optString("type")!="xtream"){Toast.makeText(this,"Movie-only refresh requires an Xtream provider. For M3U, refresh the playlist.",Toast.LENGTH_LONG).show();return}
  screen("Loading movies…");back={section="Movies";catalog(false)};button("Cancel"){section="Movies";catalog(false)}
  val token=generation;val catalogToken=catalogGeneration;val previous=channels;maintenanceBusy=true
  Thread{
   var notes=emptyList<String>()
   val result=runCatching{val movies=xtreamCatalog(source,report={notes=it},moviesOnly=true);require(movies.isNotEmpty());val merged=if(notes.any{it.contains("failed",true)}) (previous+movies).distinctBy{it.kind+"|"+it.url+"|"+it.seriesId+"|"+it.group} else previous.filter{it.kind!="Movies"}+movies;merged to merged.associateBy{key(it,source)}}
   runOnUiThread{maintenanceBusy=false;if(!isDestroyed&&generation==token&&catalogGeneration==catalogToken&&provider===source){catalogWarnings=notes;result.onSuccess{catalogGeneration++;channels=it.first;channelIndex=it.second;persistCatalog(source,it.first)}.onFailure{catalogWarnings=notes+"Movie refresh returned no usable titles; previous catalog retained"};section="Movies";catalog(false)}}
  }.start()
 }
 private val smartRules=listOf("Sports" to "sports?|espn|nfl|nba|mlb|nhl|bein|golf|tennis", "News" to "news|cnn|msnbc|cnbc|bbc world", "Movie Channels" to "hbo|cinemax|starz|showtime|movies?|cinema", "Kids & Family" to "kids|nickelodeon|disney|cartoon|pbs kids", "Documentaries" to "discovery|national geographic|nat geo|documentary|history channel", "Music" to "music|mtv|vevo", "Weather" to "weather", "Food & Lifestyle" to "food network|hgtv|cooking|lifestyle", "Local / Regional" to "local|regional|wdiv|wxyz|wj b k|wj bk|wj[b]k|wwj", "Entertainment" to "entertainment|comedy|drama|bravo|tnt|tbs", "International" to "international|latino|arabic|french|spanish|hindi", "Radio" to "radio").map{it.first to Regex("\\b("+it.second+")\\b")}
 private fun smartGroups(c:Channel):List<String>{
  val text=(c.name+" "+c.group).lowercase(java.util.Locale.ROOT)
  return smartRules.filter{it.second.containsMatchIn(text)}.map{"Smart: "+it.first}.ifEmpty{listOf("Smart: Uncategorized")}
 }
 private fun liveGroupCounts(pool:List<Channel>):Map<String,Int>{val counts=linkedMapOf<String,Int>();for(c in pool){for(g in (listOf(c.group)+smartGroups(c)).distinct())counts[g]=(counts[g]?:0)+1};return counts}
 private var selectedLiveGroup:String?=null
 private fun liveCategories(){screen("Live TV categories");back={home()};val counts=liveGroupCounts(channels.filter{it.kind=="Live TV"&&!hidden(it)});val names=counts.keys.sortedBy{it.lowercase()};val list=ListView(this);root.addView(list,LinearLayout.LayoutParams(-1,0,1f));list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,listOf("All channels (${channels.count{it.kind=="Live TV"&&!hidden(it)}})")+names.map{"$it (${counts[it]})"});list.setOnItemClickListener{_,_,pos,_->selectedLiveGroup=names.getOrNull(pos-1);section="Live TV";catalog(false)};button("Home"){home()}}
 private fun catalog(only:Boolean) {
 screen(section); val nav=LinearLayout(this); root.addView(nav); for(n in listOf("Home","Live TV","Movies","Series")){ val t=tile(n,""){if(n=="Home")home() else {section=n;catalog(false)}}; nav.addView(t,LinearLayout.LayoutParams(0,dp(42),1f).apply{setMargins(dp(2),0,dp(2),0)}) }
 if(section=="Movies" && provider?.optString("type")=="xtream")button("Refresh movies only"){refreshMovies()}
 if(section=="Live TV")button("Browse channel categories"){liveCategories()}; val search=field("Search title or category"); val groups=Spinner(this)
 val source=when(section){"Favorites"->indexed(favorites);"History"->indexed(history).sortedByDescending{prefs.getLong("seen_"+key(it),0L)};else->channels}; val pool=source.filter { when(section){"Continue Watching"->it.kind!="Live TV"&&it.seriesId.isBlank()&&prefs.getLong("resume_"+key(it),0)>0; "Favorites","All content","History"->true;else->if(section.startsWith("Collection: "))key(it) in prefs.getStringSet("collection_"+section.removePrefix("Collection: "),emptySet()).orEmpty() else it.kind==section} }.filterNot{hidden(it)}
 if(section=="Movies"&&pool.isEmpty()){
  label(if(channels.any{it.kind=="Movies"})"Movies are hidden by your current restrictions." else "No movies loaded. Refresh provider to retry movie retrieval.",13f)
  button("Provider diagnostics"){providerDiagnostics()}
  button("Refresh provider"){provider?.let{connect(it)}?:home()}
 }
 val groupCounts=if(section=="Live TV")liveGroupCounts(pool) else pool.groupingBy{it.group}.eachCount();val options=listOf("All categories")+groupCounts.keys.sortedWith(compareBy<String>{!it.startsWith("Smart: ")}.thenBy{it.lowercase()});groups.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,options.mapIndexed{i,g->if(i==0) "$g (${pool.size})" else "$g (${groupCounts[g]?:0})"}); root.addView(groups);if(section=="Live TV"){selectedLiveGroup?.let{groups.setSelection(options.indexOf(it).coerceAtLeast(0))};selectedLiveGroup=null}
 button("Clear search & category"){search.setText("");groups.setSelection(0)}
 val viewing=Spinner(this);val viewingOptions=listOf("All titles","Favorites only","In progress","Watched");val useViewing=section=="Movies";if(useViewing){viewing.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,viewingOptions);root.addView(viewing)}
 val count=label("",13f); val posters=section in listOf("Movies","Series")&&prefs.getBoolean("posterGrid",true)
 val list:AbsListView=if(posters) GridView(this).apply{numColumns=GridView.AUTO_FIT;columnWidth=dp(posterWidth());horizontalSpacing=dp(8);verticalSpacing=dp(8);stretchMode=GridView.STRETCH_COLUMN_WIDTH} else ListView(this)
 root.addView(list,LinearLayout.LayoutParams(-1,0,1f)); var visible=listOf<Channel>()
 val tv=television();val selectionScope=(provider?.optString("name").orEmpty())+"|"+section
 val remembered=if(tv)tvSelections[selectionScope] else null
 var restoreSelection=remembered!=null
 if(tv){list.selector=tvSelector();list.isDrawSelectorOnTop=true;list.isFocusable=true;list.descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS}
 val browseToken=generation
 var revision=0
 var pending:java.util.concurrent.Future<*>?=null
 fun refresh(){
  val q=search.text.toString().trim();val group=if(groups.selectedItemPosition<=0)null else options.getOrNull(groups.selectedItemPosition)
  val sort=if(section=="History") "Provider order" else prefs.getString("sort","Provider order")
  val favoriteSnapshot=favorites.toSet();val sourceSnapshot=provider;val request=++revision;val filterMode=if(useViewing)viewing.selectedItemPosition else 0
  browseHandler.removeCallbacksAndMessages(null);pending?.cancel(true)
  count.text="Searching…"
  browseHandler.postDelayed({if(generation==browseToken){pending=browseWorker.submit {
   val matches=pool.asSequence().takeWhile{!Thread.currentThread().isInterrupted}.filter{(!only||key(it,sourceSnapshot) in favoriteSnapshot)&&(group==null||it.group==group||(it.kind=="Live TV"&&group.startsWith("Smart: ")&&group in smartGroups(it)))&&(it.name.contains(q,true)||it.group.contains(q,true))&&(when(filterMode){1->key(it,sourceSnapshot) in favoriteSnapshot;2->prefs.getLong("resume_"+key(it,sourceSnapshot),0L)>0&&!prefs.getBoolean("watched_"+key(it,sourceSnapshot),false);3->prefs.getBoolean("watched_"+key(it,sourceSnapshot),false);else->true})}.toList()
   if(Thread.currentThread().isInterrupted)return@submit
   val result=when(sort){"A–Z"->matches.sortedBy{it.name.lowercase()};"Z–A"->matches.sortedByDescending{it.name.lowercase()};else->matches}
   runOnUiThread{if(generation==browseToken&&request==revision){visible=result;count.text=if(result.isEmpty()) "No matching titles • Try another search or category" else "${result.size} titles • Hold for options";list.adapter=object:ArrayAdapter<Channel>(this,android.R.layout.simple_list_item_1,result){override fun getView(position:Int,convertView:android.view.View?,parent:ViewGroup):android.view.View{val c=getItem(position)!!;return if(posters)posterRow(c,convertView) else channelRow(c)}};if(tv&&restoreSelection&&result.isNotEmpty()){restoreSelection=false;val index=result.indexOfFirst{key(it,sourceSnapshot)==remembered};if(index>=0){list.setSelection(index);if(currentFocus !is EditText)list.requestFocus()}}}}
  }}},if(q.isEmpty())0L else 180L)
 }

 search.addTextChangedListener(object:TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refresh()};override fun afterTextChanged(s:Editable?){}})
 groups.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:AdapterView<*>?){};override fun onItemSelected(p:AdapterView<*>?,v:android.view.View?,pos:Int,id:Long){refresh()}}
 if(useViewing)viewing.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(p:AdapterView<*>?){};override fun onItemSelected(p:AdapterView<*>?,v:android.view.View?,pos:Int,id:Long){refresh()}}
 list.setOnItemClickListener{_,_,pos,_->visible.getOrNull(pos)?.let{item->if(tv)tvSelections[selectionScope]=key(item);openTitle(item,only)}};list.setOnItemLongClickListener{_,_,pos,_->visible.getOrNull(pos)?.let{item->if(tv)tvSelections[selectionScope]=key(item);itemOptions(item){refresh()}};true};refresh()
 }
 private fun posterRow(c:Channel,recycled:android.view.View?=null):android.view.View {
 val old=recycled as? LinearLayout
 if(old!=null&&old.childCount==2&&old.getChildAt(0) is ImageView&&old.getChildAt(1) is TextView){loadArtwork(c,old.getChildAt(0) as ImageView);(old.getChildAt(1) as TextView).text=(if(key(c) in favorites)"★ " else "")+c.name;return old}
 val row=LinearLayout(this).apply{orientation=1;setPadding(dp(10),dp(10),dp(10),dp(10));background=gradientBg(surfaceElevated,panel,16,"#454545",1);elevation=dp(3).toFloat()}
 val img=ImageView(this).apply{scaleType=ImageView.ScaleType.FIT_CENTER;background=bg(this@MainActivity.background,10)};row.addView(img,LinearLayout.LayoutParams(-1,dp(posterWidth()+42)));loadArtwork(c,img)
 val title=TextView(this).apply{text=(if(key(c) in favorites)"★ " else "")+c.name;textSize=13.5f*scale;setTextColor(Color.WHITE);setTypeface(null,android.graphics.Typeface.BOLD);maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;setPadding(0,dp(6),0,0)};row.addView(title,LinearLayout.LayoutParams(-1,dp(48)));return row
 }
 private fun loadArtwork(c:Channel,img:ImageView){
  val address=c.logo;val token=generation;val binding=Any();img.tag=binding
  img.setImageResource(android.R.drawable.ic_media_play)
  if(!address.startsWith("https://")&&!address.startsWith("http://"))return
  val target=if(c.kind=="Live TV")128 else if(resourceSaver())256 else 384
  val cacheKey="$target|$address"
  artwork.get(cacheKey)?.let{img.setImageBitmap(it);return}
  val ref=java.lang.ref.WeakReference(img)
  imageWorkers.execute{
   if(ref.get()==null)return@execute
   runCatching{
    val bitmap=artwork.get(cacheKey)?:run{
     val conn=URL(address).openConnection().apply{connectTimeout=5000;readTimeout=5000}
     val bytes=try{conn.getInputStream().use{input->val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192);while(true){val n=input.read(buffer);if(n<0)break;if(out.size()+n>2000000)throw java.io.IOException("Image too large");out.write(buffer,0,n)};out.toByteArray()}}finally{(conn as? java.net.HttpURLConnection)?.disconnect()}
     val opts=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true};android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
     require(opts.outWidth>0&&opts.outHeight>0)
     var sample=1;while(maxOf(opts.outWidth,opts.outHeight)/sample>target&&sample< (1 shl 29))sample*=2
     opts.inSampleSize=sample;opts.inJustDecodeBounds=false
     android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)?.also{artwork.put(cacheKey,it)}
    }
    if(bitmap!=null)runOnUiThread{val view=ref.get();if(!isDestroyed&&generation==token&&view?.tag===binding)view?.setImageBitmap(bitmap)}
   }
  }
 }

 private fun key(c:Channel, source:JSONObject?=provider):String {val bytes=java.security.MessageDigest.getInstance("SHA-256").digest((if(c.seriesId.isNotBlank()) (source?.optString("host")?:"")+c.seriesId else c.url).toByteArray());val hex="0123456789abcdef";return buildString(64){for(b in bytes){val n=b.toInt() and 255;append(hex[n ushr 4]);append(hex[n and 15])}}}
 private fun toggle(c:Channel) { val k=key(c); if(!favorites.add(k)) favorites.remove(k); prefs.edit().putStringSet("favorites",favorites.toSet()).apply() }
 private var liveSwitch: ((Int)->Unit)? = null
 private var activePlayback = false
 private val retryHandler = android.os.Handler(android.os.Looper.getMainLooper())
 private fun playerControl(name:String,action:()->Unit):LinearLayout=LinearLayout(this).apply{orientation=1;gravity=android.view.Gravity.CENTER;addView(glyph(name),LinearLayout.LayoutParams(dp(20),dp(20)));addView(textPart(name,10f,true));contentDescription=name;cardFocus(this,action)}
 private fun play(c:Channel,only:Boolean) {
  if(hidden(c)||(!c.url.startsWith("file:")&&!vpnAllowed()))return
  screen(c.name)
  back={catalog(only)}
  val live=if(c.kind=="Live TV") {
   val hiddenItems=prefs.getStringSet("hiddenItems",emptySet()).orEmpty()
   val hiddenGroups=prefs.getStringSet("hiddenGroups",emptySet()).orEmpty()
   (if(only)indexed(favorites) else channels).filter { it.kind=="Live TV" && (hiddenItems.isEmpty() || key(it) !in hiddenItems) && (hiddenGroups.isEmpty() || groupKey(it) !in hiddenGroups) }
  } else emptyList()
  val queue=if(c.kind=="Live TV" && live.contains(c)) live else listOf(c)
  var index=queue.indexOf(c).coerceAtLeast(0)
  var retries=0
  var favoriteLabel:TextView?=null
  var favoriteCard:LinearLayout?=null
  fun updateFavorite(item:Channel){val name=if(key(item) in favorites) "Remove Favorite" else "Add Favorite";favoriteLabel?.text=name;favoriteCard?.contentDescription=name}
  val token=generation
  val heading=label(c.name,14f);heading.maxLines=2
  val status=label("Connecting…",11f)
  val view=PlayerView(this);view.resizeMode=prefs.getInt("screenAspect",AspectRatioFrameLayout.RESIZE_MODE_FIT)
  val controls=LinearLayout(this).apply { orientation=0 }
  root.addView(controls)
  fun control(name:String, action:()->Unit) {
   controls.addView(playerControl(name,action),LinearLayout.LayoutParams(0,dp(56),1f).apply{setMargins(dp(2),dp(2),dp(2),dp(2))})
  }
  val fastLive=c.kind=="Live TV"&&fastTune()
  val load=DefaultLoadControl.Builder().setBufferDurationsMs(if(fastLive)minOf(bufferMin(),10000) else bufferMin(),if(fastLive)minOf(bufferMax(),30000) else bufferMax(),if(fastLive)500 else 1500,if(fastLive)1500 else 3000)
  if(c.kind=="Movies")load.setTargetBufferBytes((if(resourceSaver())16 else 32)*1024*1024).setPrioritizeTimeOverSizeThresholds(false)
  val renderers=androidx.media3.exoplayer.DefaultRenderersFactory(this).setEnableDecoderFallback(c.kind!="Live TV")
  val p=ExoPlayer.Builder(this,renderers).setMediaSourceFactory(StreamingNetwork.mediaFactory(this,userAgent(provider))).setLoadControl(load.build()).build()
  player=p; view.player=p
  val limit=prefs.getString("resolution","Automatic")!!.removeSuffix("p").toIntOrNull()
  if(limit!=null)p.trackSelectionParameters=p.trackSelectionParameters.buildUpon().setMaxVideoSize(Int.MAX_VALUE,limit).build()
  // Session-only compatibility controls: do not change global preferences.
  val normalTracks=p.trackSelectionParameters
  var compatibilityMode=0
  fun applyCompatibility(mode:Int){
   compatibilityMode=mode
   val builder=normalTracks.buildUpon()
   if(mode==1)builder.setMaxVideoSize(1920,1080).setPreferredVideoMimeTypes("video/avc").setPreferredAudioMimeTypes("audio/mp4a-latm")
   if(mode==2)builder.clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_AUDIO).setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO,true)
   if(mode==3)builder.clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_VIDEO).setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_VIDEO,true)
   p.trackSelectionParameters=builder.build()
  }
  fun recoverMovie(mode:Int, restart:Boolean){
   if(generation!=token||player!==p||!activePlayback)return
   val item=queue[index]
   if(!item.url.startsWith("file:")&&!vpnAllowed())return
   val position=if(restart)0L else p.currentPosition.coerceAtLeast(0L)
   cancelPlaybackRetry();retries=0
   applyCompatibility(mode)
   playbackEvent("Manual movie recovery mode="+mode+" restart="+restart)
   p.setMediaItem(MediaItem.fromUri(playbackUrl(item)),position)
   p.prepare();p.playWhenReady=true
  }
  var tuneStarted=0L
  var firstFrame=false
  var trackSummary=""
  fun tune(i:Int) {
   if(!c.url.startsWith("file:")&&!vpnAllowed())return
   savePosition(); cancelPlaybackRetry(); retries=0;retryPending=false;trackSummary=""
   index=(i+queue.size)%queue.size
   tuneStarted=android.os.SystemClock.elapsedRealtime();firstFrame=false
   val item=queue[index]; current=item;if(item.kind=="Live TV")prefs.edit().putString("lastChannel",key(item)).apply()
   heading.text=item.name;updateFavorite(item)
   val now=System.currentTimeMillis()
   status.text=programmes(item).firstOrNull { it.start<=now && it.end>now }?.title ?: item.group
   rememberHistory(item)
   if(item.kind=="Movies")playbackEvent("Movie session started")
   p.setMediaItem(MediaItem.fromUri(playbackUrl(item)))
   if(item.kind!="Live TV")p.seekTo(prefs.getLong("resume_"+key(item),0))
   p.prepare(); p.playWhenReady=true
  }
  if(c.kind=="Live TV") {
   liveSwitch={delta->tune(index+delta)}
   control("Previous Channel"){tune(index-1)}; control("Next Channel"){tune(index+1)}
   control("Browse") {
    val list=ListView(this)
    list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,queue.map{it.name})
    val dialog=android.app.AlertDialog.Builder(this).setTitle("Channels • playback continues").setView(list).setNegativeButton("Close",null).create()
    list.setOnItemClickListener{_,_,pos,_->tune(pos);dialog.dismiss()};dialog.show();list.setSelection(index)
   }
  }
  val fav=playerControl("Add Favorite"){current?.let{toggle(it);updateFavorite(it);Toast.makeText(this,if(key(it) in favorites) "Added to Favorites" else "Removed from Favorites",Toast.LENGTH_SHORT).show()}}
  favoriteCard=fav;favoriteLabel=fav.getChildAt(1) as TextView;favoriteLabel?.maxLines=2;favoriteLabel?.textSize=10f*scale
  controls.addView(fav,LinearLayout.LayoutParams(0,dp(56),1f).apply{setMargins(dp(2),dp(2),dp(2),dp(2))})
  val more=LinearLayout(this).apply{orientation=0};root.addView(more)
  fun option(name:String, action:()->Unit){more.addView(playerControl(name,action),LinearLayout.LayoutParams(0,dp(56),1f).apply{setMargins(dp(2),dp(2),dp(2),dp(2))})}
  option("Back"){back()}
  if(c.kind!="Live TV"&&!c.url.startsWith("file:"))option("Download"){queueDownload(c)}
  if(c.kind=="Live TV"){
   val rec=playerControl("Record"){if(recordingActive)stopRecording() else if(recordingName.isEmpty())current?.let{recordingMenu(it)}}
   recordControl=rec;more.addView(rec,LinearLayout.LayoutParams(0,dp(56),1f).apply{setMargins(dp(2),dp(2),dp(2),dp(2))});updateRecordControl()
  }
  option("Screen Aspect"){val modes=intArrayOf(AspectRatioFrameLayout.RESIZE_MODE_FIT,AspectRatioFrameLayout.RESIZE_MODE_ZOOM,AspectRatioFrameLayout.RESIZE_MODE_FILL);android.app.AlertDialog.Builder(this).setTitle("Screen Aspect").setSingleChoiceItems(arrayOf("Fit (original proportions)","Zoom (crop to fill)","Stretch (fill screen)"),modes.indexOf(view.resizeMode)){dialog,which->view.resizeMode=modes[which];prefs.edit().putInt("screenAspect",modes[which]).apply();dialog.dismiss()}.setNegativeButton("Cancel",null).show()}
  option("Audio"){view.showController(); android.app.AlertDialog.Builder(this).setTitle("Audio & subtitles").setItems(arrayOf("Audio","Subtitles")){_,which->
   val type=if(which==0) androidx.media3.common.C.TRACK_TYPE_AUDIO else androidx.media3.common.C.TRACK_TYPE_TEXT
   val choices=mutableListOf<Pair<androidx.media3.common.Tracks.Group,Int>>()
   for(g in p.currentTracks.groups)if(g.type==type)for(i in 0 until g.length)if(g.isTrackSupported(i))choices.add(g to i)
   val names=listOf("Automatic","Off")+choices.map{(g,i)->val f=g.getTrackFormat(i);f.label?:f.language?:"Track ${i+1}"}
   android.app.AlertDialog.Builder(this).setTitle("Select track").setItems(names.toTypedArray()){_,n->
    val builder=p.trackSelectionParameters.buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,n==1)
    if(n>=2){val (g,i)=choices[n-2];builder.addOverride(androidx.media3.common.TrackSelectionOverride(g.mediaTrackGroup,i))};p.trackSelectionParameters=builder.build()
   }.show()
  }.show()}
  if(c.kind=="Movies")option("Compatibility"){
   val modes=arrayOf("Normal playback","Prefer H.264 / AAC, up to 1080p","Video only (audio disabled)","Audio only (video disabled)","Restart from beginning (normal)")
   android.app.AlertDialog.Builder(this).setTitle("Movie compatibility • session only").setItems(modes){_,which->recoverMovie(if(which==4)0 else which,which==4)}.setNegativeButton("Cancel",null).show()
  }
  option("Full screen"){
   val parent=view.parent as? ViewGroup
   if(parent!=null){parent.removeView(view);val dialog=android.app.Dialog(this,android.R.style.Theme_Black_NoTitleBar_Fullscreen);val frame=FrameLayout(this);frame.addView(view,FrameLayout.LayoutParams(-1,-1));if(prefs.getBoolean("fullClock",false)){val clock=TextClock(this).apply{format12Hour="h:mm a";format24Hour="HH:mm";setTextColor(Color.WHITE);textSize=14f;setPadding(dp(8),dp(4),dp(8),dp(4));setBackgroundColor(0x99000000.toInt())};frame.addView(clock,FrameLayout.LayoutParams(-2,-2,android.view.Gravity.TOP or android.view.Gravity.END).apply{setMargins(dp(12),dp(12),dp(12),dp(12))})};dialog.setContentView(frame);dialog.setOnDismissListener{(view.parent as? ViewGroup)?.removeView(view);parent.addView(view,LinearLayout.LayoutParams(-1,0,1f))};dialog.show();dialog.window?.setLayout(-1,-1);view.requestFocus()}
  }
  if(android.os.Build.VERSION.SDK_INT>=26 && packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) button("Pop-Out Video"){
   if(p.playbackState!=Player.STATE_READY || !p.isPlaying){Toast.makeText(this,"Wait until video is playing",Toast.LENGTH_SHORT).show()}
   else {val rect=android.graphics.Rect();view.getGlobalVisibleRect(rect);val params=android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16,9));if(!rect.isEmpty)params.setSourceRectHint(rect);runCatching{enterPictureInPictureMode(params.build())}.onSuccess{if(!it)Toast.makeText(this,"Pop-Out Video unavailable",Toast.LENGTH_SHORT).show()}.onFailure{Toast.makeText(this,"Pop-Out Video unavailable",Toast.LENGTH_SHORT).show()}}
  }
  root.addView(view,LinearLayout.LayoutParams(-1,0,1f))
  p.addListener(object:Player.Listener{
   override fun onPlaybackStateChanged(state:Int){if(generation!=token)return;when(state){Player.STATE_BUFFERING->status.text="Buffering…";Player.STATE_READY->{val item=current;status.text=if(item==null) "Ready" else programmes(item).firstOrNull{it.start<=System.currentTimeMillis()&&it.end>System.currentTimeMillis()}?.title?:item.group};Player.STATE_ENDED->{status.text="Playback ended";current?.let{if(it.kind!="Live TV")prefs.edit().putBoolean("watched_"+key(it),true).apply()}}}}
   override fun onRenderedFirstFrame(){if(generation==token&&!firstFrame){firstFrame=true;val elapsed=android.os.SystemClock.elapsedRealtime()-tuneStarted;if(current?.kind=="Live TV"&&tuneStarted>0L)prefs.edit().putLong("lastTuneMs",elapsed).apply()}}
   override fun onTracksChanged(tracks:androidx.media3.common.Tracks){if(generation!=token||c.kind!="Movies")return;val summary=tracks.groups.flatMap{g->(0 until g.length).filter{g.isTrackSelected(it)}.map{i->val f=g.getTrackFormat(i);val mime=f.sampleMimeType.orEmpty().filter{it.isLetterOrDigit()||it in "/.-+"}.take(60);mime+" "+f.width+"x"+f.height+" channels="+f.channelCount}}.joinToString("; ").take(400);if(summary!=trackSummary){trackSummary=summary;playbackEvent("Selected tracks: "+summary)}}
   override fun onPlayerError(error:PlaybackException){
    if(!activePlayback || generation!=token)return
    if(c.kind=="Movies"){
     playbackEvent("Movie error "+error.errorCodeName+" mode="+compatibilityMode+" at "+(p.currentPosition/1000)+" s; elapsed "+((android.os.SystemClock.elapsedRealtime()-tuneStarted)/1000)+" s")
     prefs.edit().putString("lastMoviePlaybackError",error.errorCodeName).apply()
     android.util.Log.w("TRIGGS_TV","Movie playback error: "+error.errorCodeName)
     if(error.errorCode in 3000..4999 || error.errorCode in 5000..5999 || error.errorCode==2004 || error.errorCode==2005){cancelPlaybackRetry();savePosition();p.stop();status.text="Movie format or decoder error ("+error.errorCodeName+"). Open Compatibility to try another track mode, or return to the catalog.";return}
    }
    if(retryPending)return
    if(retries<3 && prefs.getBoolean("reconnect",true)){retryPending=true;retries++;status.text="Reconnecting ($retries/3)…";retryHandler.postDelayed({retryPending=false;if(activePlayback && generation==token && player===p){if(!vpnAllowedForMaintenance()){status.text="Required VPN unavailable";return@postDelayed};val item=queue[index];val pos=p.currentPosition;p.setMediaItem(MediaItem.fromUri(playbackUrl(item)));if(item.kind!="Live TV")p.seekTo(pos);p.prepare();p.playWhenReady=true}},2000L*retries)}
    else {p.stop();status.text="Stream connection failed — verify Custom User-Agent or switch TS/HLS format"}
   }
  })
  activePlayback=true; tune(index); view.requestFocus()
 }
 override fun onKeyDown(keyCode:Int,event:android.view.KeyEvent):Boolean {
  val change=liveSwitch
  if(change!=null && (keyCode==android.view.KeyEvent.KEYCODE_CHANNEL_UP || keyCode==android.view.KeyEvent.KEYCODE_CHANNEL_DOWN)){change(if(keyCode==android.view.KeyEvent.KEYCODE_CHANNEL_UP)1 else -1);return true}
  return super.onKeyDown(keyCode,event)
 }
 private fun attr(line:String,name:String)=Regex(name+"=\"([^\"]*)\"",RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)?:""
 private fun choose(title:String,key:String,values:Array<String>){android.app.AlertDialog.Builder(this).setTitle(title).setItems(values){_,i->prefs.edit().putString(key,values[i]).apply();settings()}.show()}
 private fun constrainedDevice():Boolean {
  val am=getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
  return am.isLowRamDevice || (television() && am.memoryClass<=192)
 }
 private fun resourceSaver()=when(prefs.getString("deviceProfile","Automatic")){"Resource saver"->true;"Standard"->false;else->constrainedDevice()}
 private fun deviceSummary():String {
  val am=getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
  val type=if(television()) "Television" else if(resources.configuration.smallestScreenWidthDp>=600) "Tablet" else "Phone"
  return "$type | App heap ${am.memoryClass} MiB | Resource saver ${if(resourceSaver()) "On" else "Off"}"
 }
 private fun fastTune()=prefs.getBoolean("fastTune",true)
 private fun bufferMin()=when(prefs.getString("buffer","Medium")){"Small"->5000;"Large"->30000;else->15000}
 private fun bufferMax()=when(prefs.getString("buffer","Medium")){"Small"->15000;"Large"->90000;else->50000}
 private val artwork=object:android.util.LruCache<String,android.graphics.Bitmap>((Runtime.getRuntime().maxMemory()/16/1024).coerceIn(2048L,16384L).toInt()){override fun sizeOf(key:String,value:android.graphics.Bitmap):Int=(value.allocationByteCount/1024).coerceAtLeast(1)}
 private val imageWorkers=java.util.concurrent.ThreadPoolExecutor(3,3,0L,java.util.concurrent.TimeUnit.MILLISECONDS,java.util.concurrent.ArrayBlockingQueue<Runnable>(48),java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy())
 private fun channelRow(c:Channel):android.view.View {
 val row=LinearLayout(this).apply{orientation=0;gravity=android.view.Gravity.CENTER_VERTICAL;setPadding(dp(12),dp(10),dp(12),dp(10));minimumHeight=dp(64);background=gradientBg(surfaceElevated,panel,14,"#454545",1)}
 val imgBox=LinearLayout(this).apply{gravity=android.view.Gravity.CENTER;background=bg(this@MainActivity.background,10);setPadding(dp(4),dp(4),dp(4),dp(4))}
 val img=ImageView(this).apply{scaleType=ImageView.ScaleType.FIT_CENTER};imgBox.addView(img,LinearLayout.LayoutParams(dp(46),dp(38)));loadArtwork(c,img)
 row.addView(imgBox,LinearLayout.LayoutParams(dp(54),dp(46)))
 val copy=LinearLayout(this).apply{orientation=1;setPadding(dp(14),0,0,0)};row.addView(copy,LinearLayout.LayoutParams(0,-2,1f))
 val title=textPart((if(key(c) in favorites)"★ " else "")+c.name,14.5f,true);title.gravity=android.view.Gravity.START;copy.addView(title)
 val meta=textPart(c.group+(if(c.archiveDays>0)"  •  Catch-up ${c.archiveDays}d" else ""),11.5f);meta.gravity=android.view.Gravity.START;copy.addView(meta)
 val now=System.currentTimeMillis();programmes(c).firstOrNull{it.start<=now&&it.end>now}?.let{val t=TextView(this).apply{text="▶ "+it.title;textSize=11.5f*scale;setTextColor(color(glow));maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END};copy.addView(t)}
 return row
 }
 private fun guideScreen(){screen("TV Guide • Now & Next");guideVisible=true;label(guideStatus,13f);button("Automatically refresh guide"){autoGuide(provider,true);guideScreen()}; button("Timeline • next 3 hours"){timeline(0,0)};button("Catch-up TV"){catchupScreen()};button("Scheduled DVR & Reminders"){scheduledScreen()}; val url=field("XMLTV guide URL"); url.setText(provider?.optString("epg").orEmpty());label(if(guideAddress(provider).isNotBlank())"Automatic guide source available" else "No automatic guide source detected",12f); button("Load guide"){val entered=url.text.toString().trim();val address=entered.ifBlank{guideAddress(provider)}; if(address.isBlank())return@button; if(provider==null)prefs.edit().putString("guideUrl",address).apply() else if(entered.isNotBlank()){provider?.put("epg",entered);provider?.let{saveProfile(it);persistCatalog(it,channels)}};autoGuide(provider,true);guideScreen()};button("Home"){home()}; val live=channels.filter{it.kind=="Live TV"&&!hidden(it)};val now=System.currentTimeMillis();val list=ListView(this);root.addView(list,LinearLayout.LayoutParams(-1,0,1f));list.adapter=object:ArrayAdapter<Channel>(this,android.R.layout.simple_list_item_1,live){override fun getView(position:Int,convertView:android.view.View?,parent:ViewGroup):android.view.View{val c=getItem(position)!!;val entries=programmes(c);val current=entries.firstOrNull{it.start<=now&&it.end>now};val next=entries.firstOrNull{it.start>now};return (convertView as? TextView ?: TextView(this@MainActivity).apply{setPadding(dp(12),dp(10),dp(12),dp(10));setTextColor(Color.WHITE);textSize=14f*scale}).apply{text=c.name+"\nNow: "+(current?.title?:"No guide data")+"\nNext: "+(next?.title?:"—")}}};list.setOnItemClickListener{_,_,pos,_->play(live[pos],false);back={guideScreen()}};list.setOnItemLongClickListener{_,_,pos,_->val c=live[pos];val entries=programmes(c).filter{it.end>System.currentTimeMillis()}.take(100);if(entries.isEmpty())Toast.makeText(this,"No upcoming guide entries",Toast.LENGTH_SHORT).show() else android.app.AlertDialog.Builder(this).setTitle(c.name).setItems(entries.map{java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it.start))+" • "+it.title}.toTypedArray()){_,i->scheduleProgram(c,entries[i])}.show();true} }
 private fun catchupScreen(){
  screen("Catch-up TV");back={guideScreen()};button("Back to guide"){guideScreen()}
  val pool=channels.filter{it.kind=="Live TV"&&it.archiveDays>0&&!hidden(it)}
  if(pool.isEmpty()){label("No archive-enabled Xtream channels reported by this provider.",13f);return}
  val list=ListView(this);root.addView(list,LinearLayout.LayoutParams(-1,0,1f));list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,pool.map{it.name});list.setOnItemClickListener{_,_,pos,_->catchupPrograms(pool[pos])}
 }
 private fun catchupPrograms(c:Channel){
  screen(c.name+" • Catch-up");back={catchupScreen()};button("Back"){catchupScreen()};val now=System.currentTimeMillis();val entries=programmes(c).filter{it.end<=now&&it.start>=now-c.archiveDays*86400000L}.sortedByDescending{it.start}
  if(entries.isEmpty()){label("No past guide entries. Load an XMLTV guide containing past programmes.",13f);return}
  val fmt=java.text.SimpleDateFormat("MMM d, h:mm a",java.util.Locale.getDefault());val list=ListView(this);root.addView(list,LinearLayout.LayoutParams(-1,0,1f));list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,entries.map{fmt.format(java.util.Date(it.start))+" • "+it.title});list.setOnItemClickListener{_,_,pos,_->val e=entries[pos];val o=provider?:return@setOnItemClickListener;val id=c.url.substringAfterLast('/').substringBefore('.');val stamp=java.text.SimpleDateFormat("yyyy-MM-dd:HH-mm",java.util.Locale.US).format(java.util.Date(e.start));val duration=((e.end-e.start+59999L)/60000L).coerceAtLeast(1);val url=o.getString("host")+"/timeshift/"+enc(o.getString("user"))+"/"+enc(o.getString("pass"))+"/"+duration+"/"+stamp+"/"+id+".ts";play(c.copy(name=e.title,url=url,kind="Catch-up"),false);back={catchupPrograms(c)}}
 }
 private fun timeline(offset:Int,page:Int){
  screen("TV Guide • Timeline");back={guideScreen()}
  val live=channels.filter{it.kind=="Live TV"&&!hidden(it)};val start=(System.currentTimeMillis()/1800000L)*1800000L+offset*1800000L
  val fmt=java.text.SimpleDateFormat("h:mm a",java.util.Locale.getDefault())
  button("Earlier / Later • "+fmt.format(java.util.Date(start))){android.app.AlertDialog.Builder(this).setItems(arrayOf("Earlier 30 min","Later 30 min","Now")){_,i->timeline(when(i){0->(offset-1).coerceAtLeast(0);1->(offset+1).coerceAtMost(90);else->0},page)}.show()}
  button("Channels ${page*25+1}–${minOf(live.size,(page+1)*25)} of ${live.size}"){android.app.AlertDialog.Builder(this).setItems(arrayOf("Previous page","Next page","Back to guide")){_,i->when(i){0->timeline(offset,(page-1).coerceAtLeast(0));1->timeline(offset,(page+1).coerceAtMost(((live.size-1).coerceAtLeast(0))/25));else->guideScreen()}}.show()}
  val scroll=ScrollView(this);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));val horizontal=HorizontalScrollView(this);scroll.addView(horizontal);val table=LinearLayout(this).apply{orientation=1};horizontal.addView(table)
  val header=LinearLayout(this);table.addView(header);header.addView(TextView(this).apply{text="Channel";setTextColor(Color.WHITE)},LinearLayout.LayoutParams(dp(160),dp(40)))
  for(i in 0..5)header.addView(TextView(this).apply{text=fmt.format(java.util.Date(start+i*1800000L));setTextColor(Color.WHITE)},LinearLayout.LayoutParams(dp(130),dp(40)))
  for(c in live.drop(page*25).take(25)){
   val row=LinearLayout(this);table.addView(row);row.addView(tile(c.name,"Watch"){play(c,false);back={timeline(offset,page)}},LinearLayout.LayoutParams(dp(160),dp(68)))
   for(i in 0..5){val t=start+i*1800000L;val entry=programmes(c).firstOrNull{it.start<t+1800000L&&it.end>t};row.addView(tile(entry?.title?:"—",""){if(entry!=null)scheduleProgram(c,entry) else {play(c,false);back={timeline(offset,page)}}},LinearLayout.LayoutParams(dp(130),dp(68)))}
  }
  if(live.isEmpty())label("Connect a provider first")
 }
 private fun readGuide(address:String, snapshot:List<Channel> = emptyList(),agent:String="TRIGGS-TV/1.0"):Map<String,List<Programme>>{val u=URL(address);require(u.protocol in listOf("http","https"));val request=okhttp3.Request.Builder().url(address).build();val result=mutableMapOf<String,MutableList<Programme>>();val aliases=mutableMapOf<String,MutableSet<String>>();val now=System.currentTimeMillis();val format=java.text.SimpleDateFormat("yyyyMMddHHmmss Z",java.util.Locale.US);fun date(v:String?):Long { return runCatching { format.parse(v ?: "")!!.time }.getOrDefault(0L) }
 StreamingNetwork.client(agent).newBuilder().readTimeout(90,java.util.concurrent.TimeUnit.SECONDS).build().newCall(request).execute().use{response->require(response.isSuccessful);val raw=requireNotNull(response.body).byteStream();val buffered=java.io.BufferedInputStream(raw);buffered.mark(2);val a=buffered.read();val b=buffered.read();buffered.reset();val input=if(a==31&&b==139)java.util.zip.GZIPInputStream(buffered) else buffered;val parser=android.util.Xml.newPullParser();parser.setInput(input,null);var channelId="";var id="";var start=0L;var end=0L;var title="";var event=parser.eventType;while(event!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT){if(event==org.xmlpull.v1.XmlPullParser.START_TAG){when(parser.name){"channel"->{channelId=parser.getAttributeValue(null,"id").orEmpty()};"display-name"->if(channelId.isNotBlank()){val n=normalizeGuide(parser.nextText());if(n.isNotBlank())aliases.getOrPut(n){mutableSetOf()}.add(channelId)};"programme"->{channelId="";id=parser.getAttributeValue(null,"channel")?:"";start=date(parser.getAttributeValue(null,"start"));end=date(parser.getAttributeValue(null,"stop"));title=""};"title"->if(id.isNotBlank())title=parser.nextText()}}else if(event==org.xmlpull.v1.XmlPullParser.END_TAG&&parser.name=="programme"){if(id.isNotBlank()&&start>0&&end>start&&end>now-30L*86400000L&&start<now+172800000&&title.isNotBlank())result.getOrPut(id){mutableListOf()}.add(Programme(title,start,end));id=""};event=parser.next()}};require(result.isNotEmpty());val sorted=result.mapValues{it.value.sortedBy{p->p.start}}.toMutableMap();for(id in result.keys){val n=normalizeGuide(id);if(n.isNotBlank())aliases.getOrPut(n){mutableSetOf()}.add(id)};for((name,ids) in aliases){if(ids.size==1)sorted[ids.first()]?.let{sorted["name:"+name]=it}};return sorted}

 private val multiPlayers=mutableListOf<ExoPlayer>()
 private fun releaseMulti(){multiPlayers.forEach{it.release()};multiPlayers.clear()}
 private fun multiSetup(){
  screen("Multiscreen");back={home()}
  label("Each stream uses a provider connection. Confirm your subscription and device support simultaneous playback.",13f)
  button("Two streams"){multiScreen(2)};button("Four streams"){multiScreen(4)};button("Back"){home()}
 }
 private fun multiScreen(count:Int){
  screen("Multiscreen • $count views");back={multiSetup()}
  val pool=channels.filter{it.kind=="Live TV" && !hidden(it) && it.url.isNotBlank()}
  if(pool.isEmpty()){label("Connect a provider first");button("Back"){home()};return}
  val selected=arrayOfNulls<Channel>(count)
  val titles=mutableListOf<TextView>()
  var audio=0
  fun selectAudio(index:Int){audio=index;multiPlayers.forEachIndexed{i,p->p.volume=if(i==audio)1f else 0f};titles.forEachIndexed{i,t->t.text=(if(i==audio)"Audio • " else "Muted • ")+(selected[i]?.name?:"Select channel")}}
  fun pick(index:Int){
   val search=EditText(this).apply{hint="Search channels";setSingleLine(true)}
   val list=ListView(this);val box=LinearLayout(this).apply{orientation=1;addView(search);addView(list,LinearLayout.LayoutParams(-1,dp(300)))}
   var matches=pool.take(300)
   fun refresh(){val q=search.text.toString();matches=pool.asSequence().filter{it.name.contains(q,true)||it.group.contains(q,true)}.take(300).toList();list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,matches.map{it.name})}
   refresh();search.addTextChangedListener(object:TextWatcher{override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){};override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refresh()};override fun afterTextChanged(s:Editable?){}})
   val dialog=android.app.AlertDialog.Builder(this).setTitle("Select channel • view ${index+1}").setView(box).setNegativeButton("Cancel",null).create()
   list.setOnItemClickListener{_,_,pos,_->if(!vpnAllowed()){dialog.dismiss();return@setOnItemClickListener};val c=matches[pos];selected[index]=c;val p=multiPlayers[index];p.setMediaItem(MediaItem.fromUri(playbackUrl(c)));p.prepare();p.playWhenReady=true;selectAudio(audio);dialog.dismiss()};dialog.show()
  }
  button("Exit multiscreen"){multiSetup()}
  val cols=if(wide()||resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE||count==4)2 else 1
  for(indices in (0 until count).toList().chunked(cols)){
   val row=LinearLayout(this);root.addView(row,LinearLayout.LayoutParams(-1,0,1f))
   for(i in indices){
    val cell=LinearLayout(this).apply{orientation=1;setPadding(dp(3),dp(3),dp(3),dp(3))};row.addView(cell,LinearLayout.LayoutParams(0,-1,1f))
    val title=textPart("Select channel",11f,true);title.maxLines=2;titles.add(title);cell.addView(title)
    val p=ExoPlayer.Builder(this).setMediaSourceFactory(StreamingNetwork.mediaFactory(this,userAgent(provider))).build();multiPlayers.add(p);p.volume=if(i==audio)1f else 0f
    p.trackSelectionParameters=p.trackSelectionParameters.buildUpon().setMaxVideoSize(1280,720).build()
    val view=PlayerView(this);view.player=p;view.useController=false;cell.addView(view,LinearLayout.LayoutParams(-1,0,1f))
    val bar=LinearLayout(this);cell.addView(bar)
    for((name,action) in listOf<Pair<String,()->Unit>>("Channel" to {pick(i)},"Audio" to {selectAudio(i)},"Expand" to {selected[i]?.let{play(it,false);back={multiSetup()}};Unit})){
     bar.addView(playerControl(name,action),LinearLayout.LayoutParams(0,dp(48),1f).apply{setMargins(dp(1),0,dp(1),0)})
    }
   }
  }
  selectAudio(0)
 }
 private val popVisibility=mutableMapOf<android.view.View,Int>()
 private var popController=true
 private var resumeAfterStop=false
 override fun onPictureInPictureModeChanged(inPip:Boolean,newConfig:android.content.res.Configuration){
  super.onPictureInPictureModeChanged(inPip,newConfig)
  if(!::root.isInitialized)return
  val view=(0 until root.childCount).map{root.getChildAt(it)}.filterIsInstance<PlayerView>().firstOrNull()?:return
  if(inPip){popVisibility.clear();for(i in 0 until root.childCount){val child=root.getChildAt(i);if(child!==view){popVisibility[child]=child.visibility;child.visibility=android.view.View.GONE}};popController=view.useController;view.useController=false;root.setPadding(0,0,0,0);view.visibility=android.view.View.VISIBLE}
  else {popVisibility.forEach{(child,visibility)->child.visibility=visibility};popVisibility.clear();view.useController=popController;root.setPadding(dp(20),dp(14),dp(20),dp(14));root.requestApplyInsets();view.requestFocus()}
 }
 override fun onResume(){super.onResume();recordPoll.removeCallbacks(recordTick);recordPoll.post(recordTick);if(resumeAfterStop){resumeAfterStop=false;if(player!=null && vpnAllowedForMaintenance()){activePlayback=true;player?.play()}}}
 override fun onStop(){recordPoll.removeCallbacks(recordTick);foreground=false;scheduleHandler.removeCallbacks(scheduleTick);maintenanceHandler.removeCallbacks(maintenanceTick);if(android.os.Build.VERSION.SDK_INT>=26 && isInPictureInPictureMode){super.onStop();return};vpnMonitor.removeCallbacks(vpnTick);progressHandler.removeCallbacks(progressTick);imageWorkers.queue.clear();multiPlayers.forEach{it.pause()};resumeAfterStop=player?.playWhenReady==true;activePlayback=false;cancelPlaybackRetry();savePosition();player?.pause();super.onStop()}
 override fun onTrimMemory(level:Int){super.onTrimMemory(level);if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)artwork.evictAll()}
 override fun onDestroy(){savePosition();activePlayback=false;progressHandler.removeCallbacks(progressTick);vpnWorker.shutdown();recordPoll.removeCallbacks(recordTick);scheduleHandler.removeCallbacks(scheduleTick); browseHandler.removeCallbacksAndMessages(null);browseWorker.shutdownNow();imageWorkers.shutdownNow(); vpnMonitor.removeCallbacksAndMessages(null); maintenanceHandler.removeCallbacksAndMessages(null); releaseMulti(); cancelPlaybackRetry(); generation++; player?.release();player=null;current=null; super.onDestroy() }
 override fun onBackPressed(){ back() }
}
