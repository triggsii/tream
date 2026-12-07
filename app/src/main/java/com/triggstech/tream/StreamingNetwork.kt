package com.triggstech.tream

import android.content.Context
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.common.C
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object StreamingNetwork {
 private val baseClient:OkHttpClient = OkHttpClient.Builder().followRedirects(true).followSslRedirects(true).retryOnConnectionFailure(false).connectTimeout(15,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS).build()
 fun client(agent:String):OkHttpClient = baseClient.newBuilder().addNetworkInterceptor { chain ->
  val request=chain.request().newBuilder().header("User-Agent",agent).header("Icy-MetaData","1").build()
  chain.proceed(request)
 }.build()
 fun mediaFactory(context:Context,agent:String):DefaultMediaSourceFactory {
  val http=OkHttpDataSource.Factory(client(agent)).setUserAgent(agent)
  return DefaultMediaSourceFactory(DefaultDataSource.Factory(context,http)).setLoadErrorHandlingPolicy(object:DefaultLoadErrorHandlingPolicy(0){
   override fun getRetryDelayMsFor(loadErrorInfo:LoadErrorHandlingPolicy.LoadErrorInfo):Long = C.TIME_UNSET
  })
 }
}
