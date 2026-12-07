package com.triggstech.tream

import android.app.*
import android.content.Intent
import android.os.*
import org.json.JSONObject
import okhttp3.Request
import okhttp3.Call

class RecordingService: Service() {
 companion object {
  @Volatile var active=false; private set
  @Volatile var name=""; private set
  @Volatile private var call:Call?=null
  @Synchronized fun reserve(title:String):Boolean { if(name.isNotEmpty())return false; name=title.ifBlank{"Live TV"};active=true;return true }
  @Synchronized fun clear(){active=false;name="";call=null}
  fun requestStop(){active=false;call?.cancel()}
 }
 private var running=false
 override fun onBind(intent:Intent?):IBinder?=null
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
  if(intent?.action=="STOP"){requestStop();return START_NOT_STICKY}
  if(running)return START_NOT_STICKY
  if(intent==null){clear();stopSelf();return START_NOT_STICKY}
  val title=intent.getStringExtra("title")?:"Live TV"
  val url=intent.getStringExtra("url").orEmpty();val agent=intent.getStringExtra("agent")?:"TRIGGS-TV/1.0";val minutes=intent.getIntExtra("minutes",15).coerceIn(1,1440)
  val manager=getSystemService(NOTIFICATION_SERVICE) as NotificationManager
  if(Build.VERSION.SDK_INT>=26)manager.createNotificationChannel(NotificationChannel("dvr","Live TV recordings",NotificationManager.IMPORTANCE_LOW))
  val stop=PendingIntent.getService(this,1,Intent(this,RecordingService::class.java).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  val open=PendingIntent.getActivity(this,2,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  val builder=if(Build.VERSION.SDK_INT>=26)Notification.Builder(this,"dvr") else Notification.Builder(this)
  try{startForeground(216,builder.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("TRIGGS TV recording").setContentText(title).setContentIntent(open).setOngoing(true).addAction(android.R.drawable.ic_media_pause,"Stop Recording",stop).build())}catch(e:Exception){clear();stopSelf();return START_NOT_STICKY}
  running=true
  Thread{
   val id=java.util.UUID.randomUUID().toString();val dir=getExternalFilesDir(Environment.DIRECTORY_MOVIES);val file=java.io.File(dir,id+".ts");var valid=false;var reason="Stopped"
   try{
    require(active && !getSharedPreferences("tream",0).getBoolean("requireVpn",false));require(dir!=null&&dir.usableSpace>100L*1024*1024)
    val request=Request.Builder().url(url).build();val connection=StreamingNetwork.client(agent).newCall(request);call=connection;require(active)
    connection.execute().use{response->require(response.isSuccessful);require(active);val body=requireNotNull(response.body)
     body.byteStream().buffered().use{input->
      val first=ByteArray(564);var offset=0;while(offset<first.size&&active){val n=input.read(first,offset,first.size-offset);if(n<0)break;offset+=n}
      require(offset==564&&first[0]==0x47.toByte()&&first[188]==0x47.toByte()&&first[376]==0x47.toByte());valid=true
      file.outputStream().buffered().use{out->out.write(first);val buffer=ByteArray(65536);val deadline=SystemClock.elapsedRealtime()+minutes*60000L
       while(active&&SystemClock.elapsedRealtime()<deadline){if(getSharedPreferences("tream",0).getBoolean("requireVpn",false)){reason="VPN setting changed";break};if(dir!!.usableSpace<100L*1024*1024){reason="Storage limit";break};val n=input.read(buffer);if(n<0){reason="Stream ended";break};out.write(buffer,0,n)}
       if(SystemClock.elapsedRealtime()>=deadline)reason="Duration reached"
      }
     }
    }
   }catch(e:Exception){reason=if(!active)"Stopped" else if(!valid)"Unsupported or unavailable stream" else "Interrupted"}
   finally{if(valid&&file.length()>564)getSharedPreferences("live_recordings",0).edit().putString(id,JSONObject().put("name",title).put("file",file.name).put("status",reason).toString()).commit() else file.delete();Handler(Looper.getMainLooper()).post{running=false;clear();stopForeground(true);stopSelf()}}
  }.start()
  return START_NOT_STICKY
 }
 override fun onTimeout(startId:Int,fgsType:Int){requestStop();stopSelf()}
 override fun onDestroy(){requestStop();super.onDestroy()}
}
