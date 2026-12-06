package com.triggstech.tream

import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.crypto.spec.GCMParameterSpec

internal object PortableBackup {
 private val magic="TREAMBK1".toByteArray(Charsets.US_ASCII)
 private const val limit=16*1024*1024
 private fun key(password:String,salt:ByteArray):SecretKeySpec {
  val spec=PBEKeySpec(password.toCharArray(),salt,600000,256)
  try { return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded,"AES") } finally {spec.clearPassword()}
 }
 fun encrypt(data:ByteArray,password:String):ByteArray {
  require(data.size<=limit-52);val random=SecureRandom();val salt=ByteArray(16).also{random.nextBytes(it)};val iv=ByteArray(12).also{random.nextBytes(it)};val header=magic+salt+iv;val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(password,salt),GCMParameterSpec(128,iv));cipher.updateAAD(header);return header+cipher.doFinal(data)
 }
 fun decrypt(data:ByteArray,password:String):ByteArray {
  require(data.size in 52..limit && data.copyOfRange(0,8).contentEquals(magic));val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(password,data.copyOfRange(8,24)),GCMParameterSpec(128,data.copyOfRange(24,36)));cipher.updateAAD(data.copyOfRange(0,36));return cipher.doFinal(data.copyOfRange(36,data.size))
 }
 fun readBounded(input:InputStream):ByteArray {val out=ByteArrayOutputStream();val buf=ByteArray(8192);while(true){val n=input.read(buf);if(n<0)break;require(out.size()+n<=limit);out.write(buf,0,n)};return out.toByteArray()}
}
