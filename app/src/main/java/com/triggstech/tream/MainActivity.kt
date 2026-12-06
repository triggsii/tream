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
import java.net.URL
import java.net.URLEncoder

 data class Channel(val name:String,val group:String,val url:String)
class MainActivity: Activity() {
 private var channels = listOf<Channel>()
 private var player:ExoPlayer?=null
 private lateinit var root:LinearLayout
 private var generation=0
 private val prefs by lazy { getSharedPreferences("tream",0) }
 private var favorites=mutableSetOf<String>()
 private var scale=1f
 private fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
 override fun onCreate(b:Bundle?) { super.onCreate(b); favorites=prefs.getStringSet("favorites",emptySet())!!.toMutableSet(); scale=prefs.getFloat("scale",1f); home() }
 private fun screen(title:String) { generation++; player?.release(); player=null; root=LinearLayout(this).apply { orientation=1; setPadding(dp(16),dp(16),dp(16),dp(16)); setBackgroundColor(Color.rgb(16,21,30)) }; setContentView(root); label(title,26f); label("Created by: TriggsTech",14f) }
 private fun label(s:String,size:Float=18f):TextView=TextView(this).apply { text=s; textSize=size*scale; setTextColor(Color.WHITE); root.addView(this) }
 private fun button(s:String, action:()->Unit) { root.addView(Button(this).apply { text=s; textSize=16*scale; isAllCaps=false; setOnClickListener { action() } }) }
 private fun field(h:String,secret:Boolean=false):EditText=EditText(this).apply { hint=h; setSingleLine(); if(secret) inputType=129; root.addView(this) }
 private fun home() { screen("TREAM"); button("Add M3U URL") { screen("M3U playlist"); val u=field("Playlist URL"); button("Load") { val url=u.text.toString().trim(); load { parse(fetch(url),url) } }; button("Back") { home() } }; button("Import playlist file") { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="*/*"; addCategory(Intent.CATEGORY_OPENABLE) },1) }; button("Xtream Codes • Live TV") { xtream() }; button("Browse channels (${channels.size})") { catalog(false) }; button("Favorites") { catalog(true) }; button("Settings") { settings() } }
 private fun settings() { screen("Display settings"); for (s in listOf(0.85f,1f,1.25f,1.5f)) button("Font size ${(s*100).toInt()}%") { scale=s; prefs.edit().putFloat("scale",s).apply(); settings() }; button("Back") { home() } }
 private fun fetch(s:String):String { val u=URL(s); require(u.protocol in listOf("http","https")); return u.openConnection().apply { connectTimeout=15000; readTimeout=30000 }.getInputStream().bufferedReader().use { it.readText() } }
 private fun parse(text:String,base:String?=null):List<Channel> { if(text.contains("#EXT-X-STREAM-INF")||text.contains("#EXT-X-TARGETDURATION")) { require(base!=null) { "Use a URL for direct HLS streams" }; return listOf(Channel("HLS stream","Live",base)) }; val out=mutableListOf<Channel>(); var name=""; var group="General"; for(raw in text.lineSequence()) { val l=raw.trim().removePrefix("\uFEFF"); if(l.startsWith("#EXTINF:",true)) { name=l.substringAfter(',',"Untitled").trim(); group=Regex("group-title=\"([^\"]*)\"",RegexOption.IGNORE_CASE).find(l)?.groupValues?.get(1)?:"General" } else if(l.isNotBlank()&&!l.startsWith("#")) { val url=runCatching { if(base!=null) URL(URL(base),l).toString() else URL(l).toString() }.getOrNull(); if(url!=null&&(url.startsWith("http://")||url.startsWith("https://"))) out.add(Channel(name.ifBlank { "Stream ${out.size+1}" },group,url)); name=""; group="General" } }; return out }
 private fun load(task:()->List<Channel>) { screen("Loading playlist…"); button("Cancel") { home() }; val token=generation; Thread { try { val result=task(); runOnUiThread { if(token==generation) { channels=result; catalog(false) } } } catch(e:Exception) { runOnUiThread { if(token==generation) { home(); Toast.makeText(this,"Unable to load playlist. Check source and connection.",Toast.LENGTH_LONG).show() } } } }.start() }
 private fun enc(s:String)=URLEncoder.encode(s,"UTF-8")
 private fun xtream() { screen("Xtream Codes"); val host=field("Server URL (https://…)"); val user=field("Username"); val pass=field("Password",true); button("Connect") { val h=host.text.toString().trim().trimEnd('/'); val u=enc(user.text.toString()); val p=enc(pass.text.toString()); load { val api="$h/player_api.php?username=$u&password=$p"; val cats=runCatching { JSONArray(fetch("$api&action=get_live_categories")) }.getOrDefault(JSONArray()); val groups=(0 until cats.length()).associate { val c=cats.getJSONObject(it); c.optString("category_id") to c.optString("category_name") }; val a=JSONArray(fetch("$api&action=get_live_streams")); (0 until a.length()).map { val c=a.getJSONObject(it); Channel(c.optString("name"),groups[c.optString("category_id")]?:"Live","$h/live/$u/$p/${c.getInt("stream_id")}.ts") } } }; button("Back") { home() } }
 override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) { super.onActivityResult(requestCode,resultCode,data); if(requestCode==1&&resultCode==RESULT_OK) { val uri=data?.data?:return; load { parse(contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }) } } }
 private fun catalog(only:Boolean) { screen(if(only) "Favorites" else "Channels"); button("Home") { home() }; val search=field("Search channel or category"); val groups=Spinner(this); val options=listOf("All categories")+channels.map { it.group }.distinct().sorted(); groups.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,options); root.addView(groups); val list=ListView(this); root.addView(list,LinearLayout.LayoutParams(-1,0,1f)); var visible=listOf<Channel>(); fun refresh() { val q=search.text.toString(); visible=channels.filter { (!only||key(it) in favorites)&&(groups.selectedItemPosition<=0||it.group==groups.selectedItem.toString())&&(it.name.contains(q,true)||it.group.contains(q,true)) }; list.adapter=ArrayAdapter(this,android.R.layout.simple_list_item_1,visible.map { "${if(key(it) in favorites) "★ " else ""}${it.name} • ${it.group}" }) }; search.addTextChangedListener(object:TextWatcher { override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}; override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){refresh()}; override fun afterTextChanged(s:Editable?){} }); groups.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener { override fun onNothingSelected(p:android.widget.AdapterView<*>?){}; override fun onItemSelected(p:android.widget.AdapterView<*>?,v:android.view.View?,pos:Int,id:Long){refresh()} }; list.setOnItemClickListener { _,_,pos,_-> play(visible[pos],only) }; list.setOnItemLongClickListener { _,_,pos,_-> toggle(visible[pos]); refresh(); true }; refresh() }
 private fun key(c:Channel)=java.security.MessageDigest.getInstance("SHA-256").digest(c.url.toByteArray()).joinToString(""){"%02x".format(it)}
 private fun toggle(c:Channel) { val k=key(c); if(!favorites.add(k)) favorites.remove(k); prefs.edit().putStringSet("favorites",favorites.toSet()).apply() }
 private fun play(c:Channel,only:Boolean) { screen(c.name); button("Back to channels") { catalog(only) }; button("Toggle favorite") { toggle(c); Toast.makeText(this,"Favorite updated",Toast.LENGTH_SHORT).show() }; val view=PlayerView(this); button("Aspect ratio: cycle fit / zoom / stretch") { view.resizeMode=when(view.resizeMode){AspectRatioFrameLayout.RESIZE_MODE_FIT->AspectRatioFrameLayout.RESIZE_MODE_ZOOM; AspectRatioFrameLayout.RESIZE_MODE_ZOOM->AspectRatioFrameLayout.RESIZE_MODE_FILL; else->AspectRatioFrameLayout.RESIZE_MODE_FIT} }; root.addView(view,LinearLayout.LayoutParams(-1,0,1f)); player=ExoPlayer.Builder(this).build().also { view.player=it; it.setMediaItem(MediaItem.fromUri(c.url)); it.prepare(); it.playWhenReady=true } }
 override fun onStop(){ player?.pause(); super.onStop() }
 override fun onDestroy(){ generation++; player?.release(); super.onDestroy() }
 override fun onBackPressed(){ home() }
}
