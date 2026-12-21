package com.demo.desertmaps

import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.HttpURLConnection
import java.net.URLEncoder

object DesertFeatures {
 fun fetch(s:Double,w:Double,n:Double,e:Double):String {
  require(n-s<=0.5 && e-w<=0.5) {"Choose a smaller area (max 0.5 degrees)"}
  val b="$s,$w,$n,$e"
  val query="[out:json][timeout:45];(way[highway~\"^(track|path|unclassified|service)$\"]($b);way[waterway~\"^(wadi|stream|river)$\"]($b);way[natural=valley]($b);node[natural~\"^(peak|valley|sand|dune|saddle)$\"]($b);way[natural~\"^(sand|dune)$\"]($b););out geom;"
  val conn=URL("https://overpass-api.de/api/interpreter").openConnection() as HttpURLConnection
  conn.requestMethod="POST";conn.doOutput=true;conn.connectTimeout=15000;conn.readTimeout=60000
  conn.setRequestProperty("Content-Type","application/x-www-form-urlencoded")
  conn.setRequestProperty("User-Agent","DesertMapsPOC/1.0")
  val raw=try {conn.outputStream.use {it.write(("data="+URLEncoder.encode(query,"UTF-8")).toByteArray())};conn.inputStream.bufferedReader().use {it.readText()}} finally {conn.disconnect()}
  val root=JSONObject(raw);require(!root.has("remark")) {"Incomplete Overpass response"}
  val elements=root.getJSONArray("elements");val features=JSONArray()
  for(i in 0 until elements.length()){
   val item=elements.getJSONObject(i);val tags=item.optJSONObject("tags") ?: JSONObject()
   val kind=when {
    tags.has("waterway") || tags.optString("natural")=="valley" -> "wadi"
    tags.has("highway") -> "track"
    else -> "terrain"
   }
   val props=JSONObject().put("kind",kind).put("name",tags.optString("name:ar",tags.optString("name",""))).put("surface",tags.optString("surface",""))
   val geometry=JSONObject()
   if(item.optString("type")=="node"){
    geometry.put("type","Point").put("coordinates",JSONArray().put(item.getDouble("lon")).put(item.getDouble("lat")))
   } else {
    val g=item.optJSONArray("geometry") ?: continue;val coords=JSONArray()
    for(j in 0 until g.length()){val p=g.getJSONObject(j);coords.put(JSONArray().put(p.getDouble("lon")).put(p.getDouble("lat")))}
    if(coords.length()<2) continue
    geometry.put("type","LineString").put("coordinates",coords)
   }
   features.put(JSONObject().put("type","Feature").put("properties",props).put("geometry",geometry))
  }
  return JSONObject().put("type","FeatureCollection").put("features",features).toString()
 }
}
