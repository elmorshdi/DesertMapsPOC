package com.demo.desertmaps
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.*
import org.maplibre.android.geometry.*
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.PolylineOptions
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread
import java.net.URL
import org.maplibre.android.offline.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.expressions.Expression.*
import org.maplibre.geojson.FeatureCollection

class MainActivity : ComponentActivity() {
 private val styleUrl = "https://tiles.openfreemap.org/styles/liberty"
 private lateinit var view: MapView
 private var map by mutableStateOf<MapLibreMap?>(null)
 private lateinit var labels: PlaceLabels
 private val gazetteer by lazy { Gazetteer.read(applicationContext.assets.open("SA.txt")) }
 private var count by mutableStateOf(0)
 private fun refreshLabels() {
  if(count>0 && !isDestroyed) map?.let { labels.refresh(it,gazetteer) }
 }
 private var ready by mutableStateOf(false)
 private data class Hit(val name:String,val point:LatLng)
 private var query by mutableStateOf("")
 private var hits by mutableStateOf<List<Hit>>(emptyList())
 private var searching by mutableStateOf(false)
 private fun search(online:Boolean){
  val q=query.trim();if(Gazetteer.key(q).isEmpty())return
  (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
   .hideSoftInputFromWindow(view.windowToken,0)
  val center=map?.cameraPosition?.target ?: LatLng(25.27,46.63)
  val useIndex=count>0
  searching=true;hits=emptyList()
  thread {
   val found=mutableListOf<Hit>()
   var failure=false
   try {
    val parts=q.split(",").map {it.trim().toDoubleOrNull()}
    if(parts.size==2 && parts[0]!=null && parts[1]!=null && parts[0]!! in -90.0..90.0 && parts[1]!! in -180.0..180.0) found.add(Hit(q,LatLng(parts[0]!!,parts[1]!!)))
    if(found.isEmpty() && useIndex) {
     for(p in gazetteer.search(q,center.latitude,center.longitude)) {
      val detail=java.lang.String.format(java.util.Locale.US,"%.4f, %.4f",p.lat,p.lon)
      found.add(Hit(p.name+" · "+detail, LatLng(p.lat,p.lon)))
     }
    }
    val file=java.io.File(filesDir,"desert.geojson")
    if(file.exists()){
     val a=JSONObject(file.readText()).getJSONArray("features")
     for(i in 0 until a.length()){
      val f=a.getJSONObject(i);val name=f.getJSONObject("properties").optString("name")
      if(name.isBlank() || !Gazetteer.key(name).contains(Gazetteer.key(q)))continue
      val g=f.getJSONObject("geometry");val c=g.getJSONArray("coordinates")
      val p=if(g.getString("type")=="Point") c else c.getJSONArray(c.length()/2)
      found.add(Hit(name,LatLng(p.getDouble(1),p.getDouble(0))))
     }
    }
    if(online && !q.contains(",")){
     val encoded=java.net.URLEncoder.encode(q,"UTF-8")
     val c=URL("https://photon.komoot.io/api/?q=$encoded&limit=15&bbox=34,16,56,33").openConnection() as java.net.HttpURLConnection
     c.connectTimeout=10000;c.readTimeout=15000;c.setRequestProperty("User-Agent","DesertMapsPOC/1.0")
     val a=try {JSONObject(c.inputStream.bufferedReader().use {it.readText()}).getJSONArray("features")} finally {c.disconnect()}
     for(i in 0 until a.length()){
      val f=a.getJSONObject(i);val props=f.getJSONObject("properties");val p=f.getJSONObject("geometry").getJSONArray("coordinates")
      if(props.optString("countrycode").equals("SA",true))found.add(0,Hit(props.optString("name",q),LatLng(p.getDouble(1),p.getDouble(0))))
     }
    }
   }catch(e:Exception){failure=true}
   runOnUiThread {if(isDestroyed)return@runOnUiThread; hits=found.distinctBy {it.name to it.point}.take(15);searching=false;status=if(failure) "Search limited to saved results" else if(hits.isEmpty()) "No matching places" else "Select a place"}
  }
 }
 private fun selectHit(hit:Hit){
  if(busy)return
  selected=hit.point;points=points+hit.point;route=points;routed=false;active=null;save();mark(hit.point);move(hit.point);hits=emptyList();status=if(sample && (hit.point.latitude !in 25.15..25.46 || hit.point.longitude !in 46.53..47.09)) "خارج عينة الثمامة · استخدم Base map" else "Added "+hit.name
 }
 private var selected by mutableStateOf<LatLng?>(null)
 private var points by mutableStateOf<List<LatLng>>(emptyList())
 private var route by mutableStateOf<List<LatLng>>(emptyList())
 private var routed by mutableStateOf(false)
 private fun decode(a:JSONArray):List<LatLng> = (0 until a.length()).map { val v=a.getJSONArray(it); LatLng(v.getDouble(1),v.getDouble(0)) }
 private fun encode(p:List<LatLng>)=JSONArray().apply { p.forEach { put(JSONArray().put(it.longitude).put(it.latitude)) } }
 private fun save(){getSharedPreferences("trip",MODE_PRIVATE).edit().putString("points",encode(points).toString()).putString("route",encode(route).toString()).putBoolean("routed",routed).apply() }
 private var status by mutableStateOf("Select a destination")
 private var active: OfflineRegion? = null
 private var busy by mutableStateOf(false)
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  MapLibre.getInstance(this)
  val prefs = getSharedPreferences("trip", MODE_PRIVATE)
  points=decode(JSONArray(prefs.getString("points","[]") ?: "[]")); route=decode(JSONArray(prefs.getString("route","[]") ?: "[]")); routed=prefs.getBoolean("routed",false);selected=points.lastOrNull()
  view=MapView(this).apply { onCreate(savedInstanceState) }
  labels=PlaceLabels(this)
  labels.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> refreshLabels() }
  thread {
   val total=runCatching { gazetteer.places.size }.getOrDefault(-1)
   runOnUiThread { if(!isDestroyed){ count=total; refreshLabels() } }
  }
  view.getMapAsync { m ->
   map=m; move(selected ?: LatLng(26.36,43.98))
   m.addOnCameraMoveStartedListener { labels.clearLabels() }
   m.addOnCameraIdleListener { refreshLabels() }
   switchMap(getSharedPreferences("trip", MODE_PRIVATE).getBoolean("sample",points.isEmpty()))
   m.addOnMapClickListener { p ->
    if(!busy) { selected=p; active=null; points=points+p;route=points;routed=false;save();mark(p);status="Manual sketch — not a verified road" }; true
   }
  }
  setContent { MaterialTheme { Surface { Column(Modifier.fillMaxSize().systemBarsPadding()) {
   Text(when {
    count>0 -> "GeoNames · CC BY 4.0 · $count places · geonames.org"
    count<0 -> "GeoNames unavailable · cached features only"
    else -> "Loading local names…"
   },style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(6.dp))
   Row(Modifier.padding(horizontal=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
    if(!sample) TextButton(onClick={move(LatLng(26.36,43.98))}) { Text("Qassim") }
    if(!sample) TextButton(onClick={move(LatLng(25.27,46.63))}) { Text("Thumamah") }
    if(sample) TextButton(onClick={move(LatLng(25.27,46.63))}) { Text("عرض الثمامة") }
    TextButton(onClick={switchMap(!sample)},enabled=!busy && map!=null){Text(if(sample) "Base map" else "Offline demo")}
   }
   Row(Modifier.padding(horizontal=8.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
    OutlinedTextField(value=query,onValueChange={query=it},modifier=Modifier.weight(1f),singleLine=true,label={Text("بحث / Search")})
    if(!sample) TextButton(onClick={search(true)},enabled=!sample && count!=0 && !searching && !busy){Text("Online")}
    TextButton(onClick={search(false)},enabled=count!=0 && !searching && !busy){Text("بحث محلي")}
   }
   if(hits.isNotEmpty()) {
    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max=144.dp)){
     items(hits.size){i->
      val hit=hits[i]
      TextButton(onClick={selectHit(hit)},enabled=!busy){Text(hit.name)}
     }
    }
   }
   Box(Modifier.weight(1f).fillMaxWidth()) {
    AndroidView(factory={view},modifier=Modifier.fillMaxSize())
    AndroidView(factory={labels},modifier=Modifier.fillMaxSize())
   }
   Column(Modifier.padding(horizontal=10.dp)) {
    Text(selected?.let { "%.5f, %.5f".format(it.latitude,it.longitude) } ?: "Tap map to select")
    Text(status)
    OutlinedButton(onClick={loadDesert()},enabled=ready && !busy) { Text("Load desert tracks & wadis") }
    Text(if(sample) "© OpenStreetMap · ODbL · أزرق مجرى مائي · متقطع مدق" else "Brown: tracks • Cyan: wadis • Green: terrain",style=MaterialTheme.typography.bodySmall)
    Text("Waypoints: "+points.size+" • "+if(routed) "Road route" else "Manual sketch")
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
     OutlinedButton(onClick={calculate()},enabled=!sample && points.size in 2..20 && !busy) { Text("Road route") }
     OutlinedButton(onClick={points=emptyList();route=emptyList();selected=null;active=null;routed=false;save();map?.clear();status="Select start"},enabled=!busy) { Text("Clear") }
    }
    if(!sample) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
     Button(onClick={download()},enabled=!sample && ready && route.size>=2 && !busy) { Text("Download / resume") }
     OutlinedButton(onClick={active?.setDownloadState(OfflineRegion.STATE_INACTIVE);busy=false;status="Paused"},enabled=busy && active!=null) { Text("Pause") }
    }
   }
  } } } }
 }
 private var sample by mutableStateOf(false)
 private fun switchMap(local:Boolean) {
  val m=map ?: return
  ready=false
  sample=local
  getSharedPreferences("trip",MODE_PRIVATE).edit().putBoolean("sample",local).apply()
  if(local) {
   move(LatLng(25.27,46.63))
   val json="""{"version":8,"sources":{},"layers":[{"id":"sand","type":"background","paint":{"background-color":"#FCF2DB"}}]}"""
   m.setStyle(Style.Builder().fromJson(json)) { style ->
    val data=java.util.zip.GZIPInputStream(assets.open("thumamah.geojson.bin")).bufferedReader().use { it.readText() }
    style.addSource(GeoJsonSource("sample", FeatureCollection.fromJson(data)))
    fun draw(kind:String,color:String,width:Float,dashed:Boolean=false) {
     val layer=LineLayer("sample-$kind","sample").withFilter(eq(get("kind"),literal(kind)))
      .withProperties(lineColor(color),lineWidth(width))
     if(dashed) layer.setProperties(lineDasharray(arrayOf(3f,2f)))
     style.addLayer(layer)
    }
    draw("wadi","#479EB2",1.5f)
    draw("road","#AE8868",3f)
    draw("track","#915228",2f,true)
    ready=true
    selected?.let { mark(it) }
    refreshLabels()
    status="الثمامة فقط · بيانات تجريبية غير مخصصة للملاحة"
   }
  } else {
   m.setStyle(styleUrl) { ready=true; restoreDesert(); selected?.let { mark(it) }; refreshLabels() }
   status="Online basemap or saved region"
  }
 }
 private fun restoreDesert(){
  val file=java.io.File(filesDir,"desert.geojson")
  if(file.exists()) try { showDesert(file.readText()) } catch(e:Exception){status="Desert cache could not be restored"}
 }
 private fun showDesert(raw:String){
  val style=map?.style ?: return
  val collection=FeatureCollection.fromJson(raw)
  val existing=style.getSourceAs<GeoJsonSource>("desert-data")
  if(existing!=null){existing.setGeoJson(collection);return}
  style.addSource(GeoJsonSource("desert-data",collection))
  style.addLayer(LineLayer("desert-tracks","desert-data").withFilter(eq(get("kind"),literal("track"))).withProperties(lineColor("#9B632C"),lineWidth(2.5f),lineDasharray(arrayOf(2f,1f))))
  style.addLayer(LineLayer("desert-wadis","desert-data").withFilter(eq(get("kind"),literal("wadi"))).withProperties(lineColor("#0097A7"),lineWidth(2.5f)))
  style.addLayer(LineLayer("desert-terrain-lines","desert-data").withFilter(eq(get("kind"),literal("terrain"))).withProperties(lineColor("#557A36"),lineWidth(2f)))
  style.addLayer(CircleLayer("desert-points","desert-data").withProperties(circleColor("#557A36"),circleRadius(4f)))
  style.addLayer(SymbolLayer("desert-labels","desert-data").withProperties(textField(get("name")),textSize(12f),textColor("#49351F"),textHaloColor("#FFFFFF"),textHaloWidth(1f)))
 }
 private fun loadDesert(){
  val center=map?.cameraPosition?.target ?: return
  val area=if(route.size>=2) route else listOf(center)
  val s=area.minOf {it.latitude}-.025;val n=area.maxOf {it.latitude}+.025
  val w=area.minOf {it.longitude}-.025;val e=area.maxOf {it.longitude}+.025
  busy=true;status="Fetching OSM desert features"
  thread {
   try {
    val raw=DesertFeatures.fetch(s,w,n,e)
    java.io.File(filesDir,"desert.geojson").writeText(raw)
    val count=JSONObject(raw).getJSONArray("features").length()
    runOnUiThread {try {showDesert(raw);status="Saved $count desert features locally"} catch(e:Exception){status="Display error: "+e.message};busy=false}
   } catch(e:Exception){runOnUiThread {status="Desert data unavailable: "+e.message;busy=false}}
  }
 }
 private fun move(p:LatLng) { map?.cameraPosition=CameraPosition.Builder().target(p).zoom(11.0).build() }
 private fun mark(p:LatLng) { map?.clear();points.forEachIndexed { i,v -> map?.addMarker(MarkerOptions().position(v).title(if(i==0) "Start" else "Waypoint "+i)) };if(route.size>=2) map?.addPolyline(PolylineOptions().addAll(route).color(if(routed) android.graphics.Color.BLUE else android.graphics.Color.RED).width(5f)) }
 private fun calculate(){
  busy=true;status="Requesting online road route"
  val coords=points.joinToString(";") { "${it.longitude},${it.latitude}" }
  thread {
   try {
    val c=URL("https://routing.openstreetmap.de/routed-car/route/v1/driving/$coords?overview=full&geometries=geojson").openConnection() as java.net.HttpURLConnection
    c.connectTimeout=15000;c.readTimeout=20000;c.setRequestProperty("User-Agent","DesertMapsPOC/1.0")
    val json=try {JSONObject(c.inputStream.bufferedReader().use {it.readText()})} finally {c.disconnect()}
    val result=json.getJSONArray("routes").getJSONObject(0)
    val geometry=decode(result.getJSONObject("geometry").getJSONArray("coordinates"))
    runOnUiThread {route=geometry;routed=true;active=null;save();selected?.let {mark(it)};status="Road route: %.1f km (verify desert access)".format(result.getDouble("distance")/1000);busy=false}
   } catch(e:Exception){runOnUiThread {status="No road route available. Manual sketch only.";busy=false}}
  }
 }
 private fun download() {
  if(route.size<2) return
  if(active!=null) {busy=true;active?.setDownloadState(OfflineRegion.STATE_ACTIVE);return}
  busy=true;status="Preparing region"
  val south=route.minOf {it.latitude}-.025;val north=route.maxOf {it.latitude}+.025
  val west=route.minOf {it.longitude}-.025;val east=route.maxOf {it.longitude}+.025
  if(north-south>1.0 || east-west>1.0){busy=false;status="Route too large for POC; choose a shorter segment";return}
  val bounds=LatLngBounds.Builder().include(LatLng(south,west)).include(LatLng(north,east)).build()
  val def=OfflineTilePyramidRegionDefinition(styleUrl,bounds,9.0,15.0,resources.displayMetrics.density)
  OfflineManager.getInstance(this).createOfflineRegion(def,"desert-poc".toByteArray(),object:OfflineManager.CreateOfflineRegionCallback {
   override fun onCreate(region:OfflineRegion) {
    active=region
    region.setObserver(object:OfflineRegion.OfflineRegionObserver {
     override fun onStatusChanged(s:OfflineRegionStatus) {runOnUiThread {status=if(s.isComplete) "Complete — test airplane mode" else "Resources: "+s.completedResourceCount+"/"+s.requiredResourceCount;if(s.isComplete) busy=false}}
     override fun onError(e:OfflineRegionError) {runOnUiThread {status=e.message ?: "Download error";busy=false}}
     override fun mapboxTileCountLimitExceeded(limit:Long) {region.setDownloadState(OfflineRegion.STATE_INACTIVE);runOnUiThread {status="Tile limit reached";busy=false}}
    });region.setDownloadState(OfflineRegion.STATE_ACTIVE)
   }
   override fun onError(error:String) {runOnUiThread {status=error;busy=false}}
  })
 }
 override fun onStart(){super.onStart();view.onStart()}
 override fun onResume(){super.onResume();view.onResume()}
 override fun onPause(){view.onPause();super.onPause()}
 override fun onStop(){view.onStop();super.onStop()}
 override fun onDestroy(){view.onDestroy();super.onDestroy()}
 override fun onLowMemory(){super.onLowMemory();view.onLowMemory()}
 override fun onSaveInstanceState(outState:Bundle){super.onSaveInstanceState(outState);view.onSaveInstanceState(outState)}
}
