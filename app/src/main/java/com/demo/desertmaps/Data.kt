package com.demo.desertmaps

import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.*
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlin.coroutines.resumeWithException

const val origin="https://mandoobalsahraa.com"
class Data(cache:File) {
    @Volatile var key=""
    val client=OkHttpClient.Builder()
        .cache(Cache(File(cache,"http"),96L*1024*1024))
        .callTimeout(25,TimeUnit.SECONDS)
        .addNetworkInterceptor { chain ->
            val r=chain.request()
            val b=r.newBuilder().removeHeader("x-api-key")
            if(r.url.isHttps && r.url.host==origin.toHttpUrl().host && r.url.port==443) {
                b.header("Lang","ar").header("Accept","application/json")
                if(key.isNotBlank()) b.header("x-api-key",key)
            }
            chain.proceed(b.build())
        }.build()

    suspend fun get(url:String,params:Map<String,String> = emptyMap()):JSONObject {
        val target=url.toHttpUrl().newBuilder().apply {
            params.forEach { (k,v) -> addQueryParameter(k,v) }
        }.build()
        val call=client.newCall(Request.Builder().url(target).cacheControl(CacheControl.FORCE_NETWORK).build())
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object:Callback {
                override fun onFailure(call:Call,e:IOException) { cont.resumeWithException(e) }
                override fun onResponse(call:Call,response:Response) {
                    val result=runCatching {
                        response.use {
                            if(!it.isSuccessful) throw IOException("HTTP "+it.code)
                            val json=JSONObject(requireNotNull(it.body).string())
                            if(json.has("key") && json.optString("key")!="success") throw IOException("API")
                            json
                        }
                    }
                    cont.resumeWith(result)
                }
            })
        }
    }

    suspend fun config() = Settings(get("$origin/api/map/config").getJSONObject("data"))
    suspend fun search(q:String,b:BoxArea) =
        parsePlaces(get("$origin/api/map/search",mapOf("q" to q)),b,false)
    suspend fun names(b:BoxArea,z:Double,c:Settings) = parsePlaces(
        get("$origin/api/map/toponyms",mapOf("west" to b.west.toString(),"south" to b.south.toString(),
            "east" to b.east.toString(),"north" to b.north.toString(),"zoom" to z.toInt().toString())),c.bounds,true)
}

fun unpack(stream:InputStream,dir:File) {
    val tmp=File(dir.parentFile,"unpack")
    tmp.deleteRecursively()
    tmp.mkdirs()
    var left=48L*1024*1024
    ZipInputStream(stream.buffered()).use { zip ->
        while(true) {
            val entry=zip.nextEntry ?: break
            val name=entry.name
            require(!name.contains("..") && !name.startsWith("/") && !name.contains('\\'))
            if(entry.isDirectory) continue
            require(name.startsWith("fonts/") || name.startsWith("sprites/") ||
                name in listOf("README.txt","desert-style.json","desert-style.template.json","desert-flavor.json","saudi-outline.geojson"))
            val target=File(tmp,name)
            target.parentFile?.mkdirs()
            target.outputStream().use { out ->
                val buf=ByteArray(8192)
                while(true) {
                    val n=zip.read(buf)
                    if(n<0) break
                    left-=n
                    require(left>=0)
                    out.write(buf,0,n)
                }
            }
        }
    }
    listOf("desert-style.json","desert-flavor.json","saudi-outline.geojson","sprites/v4/light.json")
        .forEach { JSONObject(File(tmp,it).readText()) }
    require(File(tmp,"fonts/Noto Sans Regular/1536-1791.pbf").length()>100)
    dir.deleteRecursively()
    check(tmp.renameTo(dir))
}

fun installArchive(input:InputStream,target:File,vector:Boolean,onProgress:(Long)->Unit) {
    val tmp=File(target.parentFile,target.name+".part")
    try {
        input.buffered().use { src ->
            val header=ByteArray(127)
            DataInputStream(src).readFully(header)
            require(String(header,0,7,Charsets.US_ASCII)=="PMTiles" && header[7].toInt()==3)
            require(if(vector) header[99].toInt()==1 else header[99].toInt() in 2..5)
            val buf=ByteArray(256*1024)
            var total=127L
            tmp.outputStream().use { out ->
                out.write(header)
                while(true) {
                    val n=src.read(buf)
                    if(n<0) break
                    out.write(buf,0,n)
                    total+=n
                    if(total%(4*1024*1024)<n) onProgress(total)
                }
            }
            val h=java.nio.ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            for(offset in listOf(8,24,40,56)) {
                val pos=h.getLong(offset)
                val size=h.getLong(offset+8)
                require(pos in 0..total && size in 0..(total-pos))
            }
            require(h.getLong(16)>0 && h.getLong(64)>0)
        }
        check(tmp.renameTo(target))
    } finally { tmp.delete() }
}
