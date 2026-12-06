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

 data class Channel(val name:String,val group:String,val url:String,val kind:String="Live TV",val seriesId:String="")
class MainActivity: Activity() {
 private var channels = listOf<Channel>()
 private var player:ExoPlayer?=null
 private var current:Channel?=null
 private fun savePosition(){ val c=current; val p=player; if(c!=null&&p!=null&&c.kind!="Live TV")prefs.edit().putLong("resume_"+key(c),p.currentPosition).apply() }
 private lateinit var root:LinearLayout
 private var generation=0
 private val prefs by lazy { getSharedPreferences("tream",0) }
 private var favorites=mutableSetOf<String>()
 private var scale=1.1f
 private var section="Live TV"
 private var provider:JSONObject?=null
 private var history=mutableSetOf<String>()
 private var back:()->Unit={home()}
 private fun color(hex:String)=Color.parseColor(hex)
 private fun bg(hex:String,r:Int=12)=GradientDrawable().apply { setColor(color(hex)); cornerRadius=dp(r).toFloat() }
 private fun secretKey():SecretKey { val ks=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }; (ks.getKey("tream_profiles",null) as? SecretKey)?.let { return it }; return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder("tream_profiles",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()) }.generateKey() }
 private fun profiles():JSONArray=runCatching { val raw=prefs.getString("profiles",null)?:return JSONArray(); val parts=raw.split(":"); val c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE,secretKey(),GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP))); JSONArray(String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),Charsets.UTF_8)) }.getOrDefault(JSONArray())
 private fun store(a:JSONArray) { val c=Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE,secretKey()); prefs.edit().putString("profiles",Base64.encodeToString(c.iv,Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(a.toString().toByteArray()),Base64.NO_WRAP)).apply() }
 private fun saveProfile(o:JSONObject) { runCatching { val a=profiles(); val b=JSONArray(); for(i in 0 until a.length()) if(a.getJSONObject(i).optString("name")!=o.optString("name")) b.put(a.getJSONObject(i)); b.put(o); store(b) }.onFailure { Toast.makeText(this,"Could not save provider securely",Toast.LENGTH_LONG).show() } }
 private fun providers() { screen("Providers"); val a=profiles(); for(i in 0 until a.length()) { val o=a.getJSONObject(i); button(o.optString("name")) { connect(o) }; button("Remove • "+o.optString("name")) { android.app.AlertDialog.Builder(this).setMessage("Remove saved provider?").setPositiveButton("Remove") { _,_-> val b=JSONArray(); for(j in 0 until a.length()) if(j!=i)b.put(a.getJSONObject(j)); runCatching { store(b) }; providers() }.setNegativeButton("Cancel",null).show() } }; button("Add Xtream provider"){xtream()}; button("Add M3U URL"){m3u()}; button("Home"){home()} }
 private fun m3u(){ screen("M3U playlist"); val n=field("Provider name"); val u=field("Playlist URL"); button("Connect and save") { connect(JSONObject().put("name",n.text.toString().ifBlank{"M3U provider"}).put("url",u.text.toString().trim()).put("type","m3u")) }; button("Back"){home()} }
 private fun connect(o:JSONObject){ provider=o; section="Live TV"; load { val result=if(o.optString("type")=="m3u") { val url=o.getString("url"); parse(fetch(url),url) } else xtreamCatalog(o); if(result.isNotEmpty()) saveProfile(o); result } }
 private fun api(o:JSONObject)=o.getString("host")+"/player_api.php?username="+enc(o.getString("user"))+"&password="+enc(o.getString("pass"))
 private fun xtreamCatalog(o:JSONObject):List<Channel>{ val h=o.getString("host"); val u=enc(o.getString("user")); val p=enc(o.getString("pass")); val a=api(o); val out=mutableListOf<Channel>(); for((type,kind) in listOf("live" to "Live TV","vod" to "Movies","series" to "Series")){ val cats=runCatching{JSONArray(fetch("$a&action=get_${type}_categories"))}.getOrDefault(JSONArray()); val groups=(0 until cats.length()).associate{val c=cats.getJSONObject(it); c.optString("category_id") to c.optString("category_name")}; val action=if(type=="series")"get_series" else "get_${type}_streams"; val arr=runCatching{JSONArray(fetch("$a&action=$action"))}.getOrElse{if(type=="live")throw it else JSONArray()}; for(i in 0 until arr.length()){val c=arr.getJSONObject(i); val id=c.optString(if(type=="series")"series_id" else "stream_id"); if(id.isBlank())continue; val ext=c.optString("container_extension","mp4"); val url=when(type){"live"->"$h/live/$u/$p/$id.ts";"vod"->"$h/movie/$u/$p/$id.$ext";else->""}; out.add(Channel(c.optString("name"),groups[c.optString("category_id")]?:kind,url,kind,if(type=="series")id else ""))} }; return out }
 private fun episodes(c:Channel){ val o=provider?:return; screen(c.name); back={catalog(false)}; history.add(key(c)); prefs.edit().putStringSet("history",history.toSet()).apply(); button("Back to series"){catalog(false)}; val token=generation; Thread { try { val obj=JSONObject(fetch(api(o)+"&action=get_series_info&series_id="+enc(c.seriesId))).getJSONObject("episodes"); val items=mutableListOf<Channel>(); val keys=obj.keys(); while(keys.hasNext()){val season=keys.next(); val a=obj.getJSONArray(season); for(i in 0 until a.length()){val e=a.getJSONObject(i); val url=o.getString("host")+"/series/"+enc(o.getString("user"))+"/"+enc(o.getString("pass"))+"/"+e.getString("id")+"."+e.optString("container_extension","mp4"); items.add(Channel("S$season E"+e.optString("episode_num")+" • "+e.optString("title"),c.name,url,"Series"))}}; runOnUiThread{if(token==generation){val list=ListView(this); root.addView(list,LinearLayout.LayoutParams(-1,0,1f)); list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,items.map{it.name}); list.setOnItemClickListener{_,_,pos,_->play(items[pos],false); back={episodes(c)}}}} }catch(e:Exception){runOnUiThread{if(token==generation)label("Unable to load episodes")}} }.start() }

 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 override fun onCreate(b:Bundle?) { super.onCreate(b); favorites=prefs.getStringSet("favorites",emptySet())!!.toMutableSet(); history=prefs.getStringSet("history",emptySet())!!.toMutableSet(); scale=prefs.getFloat("scale",1.1f); home() }
 private fun screen(title:String) { generation++; back={home()}; savePosition(); player?.release(); player=null; root=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(16),dp(16),dp(16)); setBackgroundColor(Color.rgb(16,21,30)) }; setContentView(root); label("TREAM  /  "+title,26f); label("Created by: TriggsTech",12f) }
 private fun label(s:String,size:Float=18f):TextView=TextView(this).apply { text=s; textSize=size*scale; setTextColor(Color.WHITE); root.addView(this) }
 private fun button(s:String, action:()->Unit) { root.addView(Button(this).apply { text=s; textSize=16*scale; isAllCaps=false; setTextColor(Color.WHITE); background=bg("#203650"); setPadding(dp(12),dp(8),dp(12),dp(8)); layoutParams=LinearLayout.LayoutParams(-1,dp(52)).apply { bottomMargin=dp(6) }; setOnFocusChangeListener { v,f -> v.background=bg(if(f) "#1677e8" else "#203650") }; setOnClickListener { action() } }) }
 private fun field(h:String,secret:Boolean=false):EditText=EditText(this).apply { hint=h; setSingleLine(); if(secret) inputType=129; root.addView(this) }
 private fun home() { screen("Home"); label(provider?.optString("name")?:"Your streams. Your way.",16f); val scroll=ScrollView(this); val outer=root; val body=LinearLayout(this).apply{orientation=1}; outer.addView(scroll,LinearLayout.LayoutParams(-1,0,1f)); scroll.addView(body); root=body; for(pair in listOf("Live TV" to "Movies","Series" to "Favorites","History" to "All content")){ val row=LinearLayout(this); body.addView(row); for(n in listOf(pair.first,pair.second)){val tile=Button(this).apply{text=n; textSize=18*scale; isAllCaps=false; setTextColor(Color.WHITE); background=bg("#203650"); setOnFocusChangeListener{v,f->v.background=bg(if(f)"#1677e8" else "#203650")}; setOnClickListener{section=n; catalog(n=="Favorites")}}; row.addView(tile,LinearLayout.LayoutParams(0,dp(90),1f).apply{setMargins(dp(3),dp(3),dp(3),dp(3))})} }; button("Manage providers"){providers()}; button("Import local playlist"){startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="*/*";addCategory(Intent.CATEGORY_OPENABLE)},1)}; button("Settings"){settings()}; root=outer }
 private fun settings() { screen("Display settings"); for (s in listOf(0.85f,1f,1.1f,1.25f,1.5f)) button("Font size ${(s*100).toInt()}%") { scale=s; prefs.edit().putFloat("scale",s).apply(); settings() }; button("Back") { home() } }
 private fun fetch(s:String):String { val u=URL(s); require(u.protocol in listOf("http","https")); return u.openConnection().apply { connectTimeout=15000; readTimeout=30000 }.getInputStream().bufferedReader().use { it.readText() } }
 private fun parse(text:String,base:String?=null):List<Channel> { if(text.contains("#EXT-X-STREAM-INF")||text.contains("#EXT-X-TARGETDURATION")) { require(base!=null) { "Use a URL for direct HLS streams" }; return listOf(Channel("HLS stream","Live",base)) }; val out=mutableListOf<Channel>(); var name=""; var group="General"; for(raw in text.lineSequence()) { val l=raw.trim().removePrefix("\uFEFF"); if(l.startsWith("#EXTINF:",true)) { name=l.substringAfter(',',"Untitled").trim(); group=Regex("group-title=\"([^\"]*)\"",RegexOption.IGNORE_CASE).find(l)?.groupValues?.get(1)?:"General" } else if(l.isNotBlank()&&!l.startsWith("#")) { val url=runCatching { if(base!=null) URL(URL(base),l).toString() else URL(l).toString() }.getOrNull(); if(url!=null&&(url.startsWith("http://")||url.startsWith("https://"))) out.add(Channel(name.ifBlank { "Stream ${out.size+1}" },group,url)); name=""; group="General" } }; return out }
 private fun load(task:()->List<Channel>) { screen("Loading playlist…"); button("Cancel") { home() }; val token=generation; Thread { try { val result=task(); runOnUiThread { if(token==generation) { channels=result; catalog(false) } } } catch(e:Exception) { runOnUiThread { if(token==generation) { home(); Toast.makeText(this,"Unable to load playlist. Check source and connection.",Toast.LENGTH_LONG).show() } } } }.start() }
 private fun enc(s:String)=URLEncoder.encode(s,"UTF-8")
 private fun xtream() { screen("Xtream Codes"); val n=field("Provider name"); val host=field("Server URL (https://…)"); val user=field("Username"); val pass=field("Password",true); button("Connect and save") { connect(JSONObject().put("name",n.text.toString().ifBlank{"Xtream provider"}).put("type","xtream").put("host",host.text.toString().trim().trimEnd('/')).put("user",user.text.toString()).put("pass",pass.text.toString())) }; button("Back"){providers()} }
 override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) { super.onActivityResult(requestCode,resultCode,data); if(requestCode==1&&resultCode==RESULT_OK) { val uri=data?.data?:return; load { parse(contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }) } } }
 private fun catalog(only:Boolean) { screen(section); button("Home") { home() }; val search=field("Search channel or category"); val groups=Spinner(this); val pool=channels.filter { section in listOf("Favorites","All content","History") || it.kind==section }; val options=listOf("All categories")+pool.map { it.group }.distinct().sorted(); groups.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,options); root.addView(groups); val list=ListView(this); root.addView(list,LinearLayout.LayoutParams(-1,0,1f)); var visible=listOf<Channel>(); fun refresh() { val q=search.text.toString(); visible=pool.filter { (section!="History"||key(it) in history)&& (!only||key(it) in favorites)&&(groups.selectedItemPosition<=0||it.group==groups.selectedItem.toString())&&(it.name.contains(q,true)||it.group.contains(q,true)) }; list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,visible.map { "${if(key(it) in favorites) "★ " else ""}${it.name} • ${it.group}" }) }; search.addTextChangedListener(object:TextWatcher { override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}; override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refresh()}; override fun afterTextChanged(s:Editable?){} }); groups.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener { override fun onNothingSelected(p:android.widget.AdapterView<*>?){}; override fun onItemSelected(p:android.widget.AdapterView<*>?,v:android.view.View?,pos:Int,id:Long){refresh()} }; list.setOnItemClickListener { _,_,pos,_-> if(visible[pos].seriesId.isNotBlank()) episodes(visible[pos]) else play(visible[pos],only) }; list.setOnItemLongClickListener { _,_,pos,_-> toggle(visible[pos]); refresh(); true }; refresh() }
 private fun key(c:Channel)=java.security.MessageDigest.getInstance("SHA-256").digest((if(c.seriesId.isNotBlank()) (provider?.optString("host")?:"")+c.seriesId else c.url).toByteArray()).joinToString(""){"%02x".format(it)}
 private fun toggle(c:Channel) { val k=key(c); if(!favorites.add(k)) favorites.remove(k); prefs.edit().putStringSet("favorites",favorites.toSet()).apply() }
 private fun play(c:Channel,only:Boolean) { screen(c.name); button("Back to channels") { catalog(only) }; button("Toggle favorite") { toggle(c); Toast.makeText(this,"Favorite updated",Toast.LENGTH_SHORT).show() }; val view=PlayerView(this); button("Aspect ratio: cycle fit / zoom / stretch") { view.resizeMode=when(view.resizeMode){AspectRatioFrameLayout.RESIZE_MODE_FIT->AspectRatioFrameLayout.RESIZE_MODE_ZOOM; AspectRatioFrameLayout.RESIZE_MODE_ZOOM->AspectRatioFrameLayout.RESIZE_MODE_FILL; else->AspectRatioFrameLayout.RESIZE_MODE_FIT} }; root.addView(view,LinearLayout.LayoutParams(-1,0,1f)); player=ExoPlayer.Builder(this).setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15000,50000,1500,3000).build()).build().also { view.player=it; it.setMediaItem(MediaItem.fromUri(c.url)); it.addListener(object:Player.Listener { override fun onPlayerError(error:PlaybackException){Toast.makeText(this@MainActivity,"Playback failed: "+error.errorCodeName,Toast.LENGTH_LONG).show()} }); if(c.kind!="Live TV")it.seekTo(prefs.getLong("resume_"+key(c),0)); it.prepare(); it.playWhenReady=true; current=c } }
 override fun onStop(){ savePosition(); player?.pause(); super.onStop() }
 override fun onDestroy(){ generation++; player?.release(); super.onDestroy() }
 override fun onBackPressed(){ back() }
}
