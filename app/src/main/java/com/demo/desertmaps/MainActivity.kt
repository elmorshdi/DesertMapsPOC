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
import org.maplibre.android.offline.*

class MainActivity : ComponentActivity() {
 private val styleUrl = "https://tiles.openfreemap.org/styles/liberty"
 private lateinit var view: MapView
 private var map: MapLibreMap? = null
 private var ready by mutableStateOf(false)
 private var selected by mutableStateOf<LatLng?>(null)
 private var status by mutableStateOf("Select a destination")
 private var active: OfflineRegion? = null
 private var busy by mutableStateOf(false)
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  MapLibre.getInstance(this)
  val prefs = getSharedPreferences("trip", MODE_PRIVATE)
  if(prefs.contains("lat")) selected=LatLng(Double.fromBits(prefs.getLong("lat",0)),Double.fromBits(prefs.getLong("lon",0)))
  view=MapView(this).apply { onCreate(savedInstanceState) }
  view.getMapAsync { m ->
   map=m; move(selected ?: LatLng(26.36,43.98))
   m.setStyle(styleUrl) { ready=true; selected?.let { mark(it) } }
   m.addOnMapClickListener { p ->
    if(!busy) { selected=p; active=null; prefs.edit().putLong("lat",p.latitude.toBits()).putLong("lon",p.longitude.toBits()).apply(); mark(p) }; true
   }
  }
  setContent { MaterialTheme { Surface { Column(Modifier.fillMaxSize().systemBarsPadding()) {
   Text("Desert Maps • POC",style=MaterialTheme.typography.headlineSmall,modifier=Modifier.padding(16.dp))
   Row(Modifier.padding(12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
    OutlinedButton(onClick={move(LatLng(26.36,43.98))}) { Text("Qassim") }
    OutlinedButton(onClick={move(LatLng(25.27,46.63))}) { Text("Thumamah") }
   }
   AndroidView(factory={view},modifier=Modifier.weight(1f).fillMaxWidth())
   Column(Modifier.padding(16.dp)) {
    Text(selected?.let { "%.5f, %.5f".format(it.latitude,it.longitude) } ?: "Tap map to select")
    Text(status)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
     Button(onClick={download()},enabled=ready && selected!=null && !busy) { Text("Download / resume") }
     OutlinedButton(onClick={active?.setDownloadState(OfflineRegion.STATE_INACTIVE);busy=false;status="Paused"},enabled=busy && active!=null) { Text("Pause") }
    }
   }
  } } } }
 }
 private fun move(p:LatLng) { map?.cameraPosition=CameraPosition.Builder().target(p).zoom(11.0).build() }
 private fun mark(p:LatLng) { map?.clear();map?.addMarker(MarkerOptions().position(p).title("Destination")) }
 private fun download() {
  val p=selected ?: return
  if(active!=null) {busy=true;active?.setDownloadState(OfflineRegion.STATE_ACTIVE);return}
  busy=true;status="Preparing region"
  val bounds=LatLngBounds.Builder().include(LatLng(p.latitude-.04,p.longitude-.04)).include(LatLng(p.latitude+.04,p.longitude+.04)).build()
  val def=OfflineTilePyramidRegionDefinition(styleUrl,bounds,9.0,14.0,resources.displayMetrics.density)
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
