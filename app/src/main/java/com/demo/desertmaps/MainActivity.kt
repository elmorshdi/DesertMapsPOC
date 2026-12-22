package com.demo.desertmaps

import android.os.Bundle
import android.graphics.RectF
import android.net.Uri
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.*
import org.maplibre.android.maps.*
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.LineString
import java.io.File

private fun BoxArea.nativeBounds()=LatLngBounds.from(north,east,south,west)
private fun Place.pos()=LatLng(lat,lng)

class MainActivity:ComponentActivity() {
    private val scope=MainScope()
    private val api by lazy { sharedApi ?: Data(cacheDir).also { sharedApi=it } }
    companion object { private var sharedApi: Data?=null }
    private val dir by lazy { File(filesDir,"dashboard") }
    private lateinit var view:MapView
    private lateinit var map:MapLibreMap
    private var config=Settings()
    private var configJob:Job?=null
    private var namesJob:Job?=null
    private var queryJob:Job?=null
    private var snapPending=false
    private var submitPending=false
    private var pin:Place?=null
    private var query by mutableStateOf("")
    private var rows by mutableStateOf(emptyList<Place>())
    private var loading by mutableStateOf(false)
    private var ready by mutableStateOf(false)
    private var setup by mutableStateOf(false)
    private var copying by mutableStateOf(false)
    private var status by mutableStateOf("تجهيز الخريطة")
    private var source by mutableStateOf("")
    private var searchInfo by mutableStateOf("")
    private var key by mutableStateOf("")
    private var pickType=""
    private var failedSearch=false

    private val picker=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) install(uri,pickType)
    }
    private fun install(uri:Uri,kind:String) {
        copying=true
        status="جارٍ تجهيز الملف"
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                        if(kind=="assets") unpack(input,dir)
                        else installArchive(input,File(filesDir,"$kind.pmtiles"),kind=="saudi-arabia") { bytes ->
                            ensureActive()
                            runOnUiThread { status="تم نسخ ${bytes/1048576} ميجابايت" }
                        }
                    }
                }
                setup=false
                reload()
            } catch(e:Exception) { status="تحقّق من نوع الملف والمساحة المتاحة" }
            finally { copying=false }
        }
    }
    private fun local(name:String)=File(filesDir,"$name.pmtiles").takeIf { it.isFile }?.let { "file://"+it.absolutePath }

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        pickType=state?.getString("pick") ?: ""
        MapLibre.getInstance(this)
        HttpRequestUtil.setOkHttpClient(api.client)
        view=MapView(this)
        view.onCreate(state)
        view.addOnDidFailLoadingMapListener { status="تعذر عرض الستايل. راجع ملفات الخريطة" }
        view.getMapAsync { m ->
            map=m
            m.addOnCameraMoveStartedListener { reason ->
                namesJob?.cancel()
                if(reason==1) snapPending=false
            }
            m.addOnCameraIdleListener { refresh() }
            reload()
        }
        setContent { MaterialTheme(colorScheme=lightColorScheme(primary=Color(0xff80431d),surface=Color(0xfffff9ed))) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { Screen() }
        } }
    }

    private fun reload() {
        if(!::map.isInitialized) return
        configJob?.cancel()
        namesJob?.cancel()
        queryJob?.cancel()
        pin=null
        query=""
        rows=emptyList()
        searchInfo=""
        loading=false
        ready=false
        source=""
        status="تحميل إعدادات الخريطة"
        configJob=scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if(!dir.isDirectory && assets.list("")?.contains("dashboard.zip")==true)
                        unpack(assets.open("dashboard.zip"),dir)
                }
                if(!dir.isDirectory) {
                    setup=true
                    status="اختر ملف ZIP الخاص بالداشبورد"
                    return@launch
                }
                var warning=if(api.key.isEmpty()) "أدخل مفتاح API لتفعيل البحث" else ""
                config=if(api.key.isEmpty()) Settings() else try { api.config() }
                    catch(e:Exception) { ensureActive();warning="تعذر تحميل الإعدادات · "+errorText(e);Settings() }
                val c=config
                val tiles=local("saudi-arabia") ?: c.data.link("tiles_url")
                val terrain=local("saudi-terrain") ?: c.data.link("terrain_url")
                val remote=c.data.link("outline_url")?.let { url ->
                    try { api.get(url) } catch(e:Exception) { ensureActive();null }
                }
                val json=withContext(Dispatchers.Default) {
                    dashboardStyle(dir,c,tiles,terrain,remote ?: JSONObject(File(dir,"saudi-outline.geojson").readText()))
                }
                source=when {
                    tiles==null -> "حدود فقط · اختر بلاط السعودية من الإعدادات"
                    tiles.startsWith("file:") -> "بلاط محلي"
                    else -> "بلاط عبر الشبكة"
                }
                map.setMinZoomPreference(c.min)
                map.setMaxZoomPreference(c.max)
                map.setLatLngBoundsForCameraTarget(c.bounds.nativeBounds())
                map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(c.center.optDouble("lat",24.0),
                    c.center.optDouble("lng",45.0)),c.start))
                val job=coroutineContext[Job]
                map.setStyle(Style.Builder().fromJson(json)) {
                    if(job===configJob && !isDestroyed) {
                        it.transition=org.maplibre.android.style.layers.TransitionOptions(0,0,false)
                        ready=true
                        status=warning.ifEmpty { "اختر مكانًا أو ابحث بالاسم" }
                        refresh()
                    }
                }
            } catch(e:Exception) { ensureActive();status="تعذر تجهيز الخريطة · راجع ملف ZIP والإعدادات" }
        }
    }

    private fun errorText(e:Exception)=e.message?.takeIf { it.matches(Regex("HTTP [0-9]{3}")) } ?: "تحقق من الاتصال"
    private fun update(id:String,data:String) {
        if(ready) map.style?.getSourceAs<GeoJsonSource>(id)?.setGeoJson(data)
    }
    private fun refresh() {
        namesJob?.cancel()
        if(!ready) return
        val z=map.cameraPosition.zoom
        if(z<config.threshold || api.key.isEmpty()) {
            update("names",features(emptyList(),config))
            if(z<config.threshold && status.startsWith("أسماء المنطقة")) status="قرّب الخريطة لعرض الأسماء"
            return
        }
        val v=map.projection.visibleRegion.latLngBounds
        val b=BoxArea(v.longitudeWest,v.latitudeSouth,v.longitudeEast,v.latitudeNorth).padded(config.bounds)
        if(!b.valid()) return
        namesJob=scope.launch {
            delay(220)
            try {
                val all=withContext(Dispatchers.Default) { api.names(b,z,config) }
                val p=pin
                if(p!=null && snapPending) {
                    snapPending=false
                    val nearest=all.filter { it.key==p.key }.minByOrNull { it.distance(p) }
                    if(nearest!=null && nearest.distance(p)>config.snap) {
                        pin=nearest
                        update("pin",features(listOf(nearest),config))
                        map.moveCamera(CameraUpdateFactory.newLatLng(nearest.pos()))
                        refresh()
                        return@launch
                    }
                }
                val data=withContext(Dispatchers.Default) { features(uniquePois(all,p),config) }
                update("names",data)
                status=pin?.name ?: "أسماء المنطقة · "+all.size
            } catch(e:Exception) { ensureActive();status="تعذر تحميل الأسماء · "+errorText(e) }
        }
    }
    private fun roads(q:String):List<Place> {
        if(!roadQuery(q)) return emptyList()
        val wanted=norm(q).substringAfter(' ',"")
        val rect=RectF(0f,0f,view.width.toFloat(),view.height.toFloat())
        return map.queryRenderedFeatures(rect,"roads_labels_minor","roads_labels_major").mapNotNull { f ->
            val name=listOf("name:ar","name").firstNotNullOfOrNull { field ->
                if(f.hasNonNullValueForProperty(field)) f.getStringProperty(field) else null
            } ?: return@mapNotNull null
            if(!norm(name).contains(wanted)) return@mapNotNull null
            val line=(f.geometry() as? LineString)?.coordinates() ?: return@mapNotNull null
            val pt=line.getOrNull(line.size/2) ?: return@mapNotNull null
            if(!config.bounds.contains(pt.latitude(),pt.longitude())) return@mapNotNull null
            Place(name,"road",pt.latitude(),pt.longitude(),"طريق")
        }
    }
    private fun edit(value:String) {
        queryJob?.cancel()
        submitPending=false
        loading=false
        failedSearch=false
        query=value.take(120)
        rows=emptyList()
        searchInfo=""
        val q=query.trim()
        if(q.length<2) return
        if(api.key.isBlank()) { searchInfo="أدخل مفتاح API من الإعدادات";return }
        loading=true
        queryJob=scope.launch {
            delay(320)
            try {
                val server=api.search(q,config.bounds)
                ensureActive()
                rows=suggestions(q,server+roads(q))
                if(rows.isEmpty()) searchInfo="لا توجد نتائج"
                if(submitPending) submitResult()
            } catch(e:Exception) { ensureActive();failedSearch=true;searchInfo="تعذر البحث · "+errorText(e) }
            finally { if(isActive) loading=false }
        }
    }
    private fun submit() {
        if(query.trim().length<2) { searchInfo="اكتب حرفين على الأقل";return }
        if(api.key.isEmpty()) { setup=true;return }
        if(loading) submitPending=true
        else if(rows.isNotEmpty()) submitResult()
        else if(failedSearch) { edit(query);submitPending=true }
        else if(pin?.name==query) pin?.let { select(it) }
    }
    private fun submitResult() {
        val p=choose(query,rows)
        if(p==null) { rows=emptyList();searchInfo="لا توجد نتيجة مطابقة";return }
        select(p)
    }
    private fun select(p:Place) {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(view.windowToken,0)
        rows=emptyList()
        query=p.name
        searchInfo=""
        status=p.name
        pin=p
        snapPending=p.kind!="road"
        update("names",features(emptyList(),config))
        update("pin",features(listOf(p),config))
        val fit=if(p.kind=="road") p.area?.let {
            map.getCameraForLatLngBounds(it.nativeBounds(),IntArray(4) { (32*resources.displayMetrics.density).toInt() })
        } else null
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(fit?.target ?: p.pos(),
            fit?.zoom?.coerceIn(config.min,minOf(15.0,config.max)) ?: config.zoom(p.kind)))
        refresh()
    }

    @Composable private fun Screen() {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.systemBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal=14.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                    Text("خريطة الصحراء",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                    TextButton(enabled=ready,onClick={
                        edit("")
                        pin=null
                        snapPending=false
                        update("pin",features(emptyList(),config))
                        map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(25.24,46.75),13.0))
                        refresh()
                    }) { Text("نجد") }
                    TextButton(onClick={setup=true}) { Text("الإعدادات") }
                }
                Row(Modifier.padding(horizontal=12.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                    OutlinedTextField(query,::edit,Modifier.weight(1f),enabled=ready,singleLine=true,
                        placeholder={Text("اسم معلم أو طريق")},
                        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
                        keyboardActions=KeyboardActions(onSearch={submit()}),
                        trailingIcon={ if(query.isNotEmpty()) TextButton(onClick={
                            edit("");pin=null;snapPending=false;update("pin",features(emptyList(),config));refresh()
                        }) { Text("مسح") } })
                    TextButton(onClick={submit()},enabled=ready){Text("بحث")}
                }
                if(loading || copying) LinearProgressIndicator(Modifier.fillMaxWidth())
                if(searchInfo.isNotBlank()) Text(searchInfo,Modifier.padding(horizontal=16.dp))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.weight(1f)) {
                    AndroidView(factory={view},modifier=Modifier.fillMaxSize())
                    if(rows.isNotEmpty()) Surface(tonalElevation=4.dp,shadowElevation=6.dp) {
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max=245.dp)) {
                            items(rows,key={it.key}) { p ->
                                TextButton(onClick={select(p)},modifier=Modifier.fillMaxWidth()){
                                    Text(p.name,Modifier.weight(1f))
                                    Text(p.detail,style=MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                Column(Modifier.padding(horizontal=16.dp,vertical=10.dp)) {
                    Text(source,style=MaterialTheme.typography.labelLarge)
                    Text(status,style=MaterialTheme.typography.bodySmall)
                    Text("© OpenStreetMap contributors · Protomaps · Mapterhorn",fontSize=10.sp)
                }
            }
            if(setup) AlertDialog(onDismissRequest={if(!copying) setup=false},
                title={Text("مصادر الخريطة")},
                text={Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Text("مفتاح الجلسة للبحث والأسماء. لا يُحفظ على الجهاز.",style=MaterialTheme.typography.bodySmall)
                    OutlinedTextField(key,{key=it.trim()},label={Text("X-API-Key")},singleLine=true,
                        visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password))
                    Spacer(Modifier.height(12.dp))
                    Text("بدون اتصال يمكنك عرض البلاط المحلي فقط.",style=MaterialTheme.typography.bodySmall)
                    for((kind,title) in listOf("saudi-arabia" to "بلاط السعودية", "saudi-terrain" to "التضاريس الاختيارية","assets" to "ملف الداشبورد ZIP")) {
                        val installed=if(kind=="assets") dir.isDirectory else local(kind)!=null
                        TextButton(onClick={api.key=key;pickType=kind;picker.launch(arrayOf("*/*"))},enabled=!copying) {
                            Text((if(installed) "تغيير " else "اختيار ")+title)
                        }
                    }
                    Text(status,style=MaterialTheme.typography.bodySmall)
                }},
                confirmButton={Button(onClick={api.key=key;setup=false;reload()},enabled=!copying){Text("تطبيق")}},
                dismissButton={TextButton(onClick={setup=false},enabled=!copying){Text("إغلاق")}})
        }
    }
    override fun onStart(){super.onStart();view.onStart()}
    override fun onResume(){super.onResume();view.onResume()}
    override fun onPause(){view.onPause();super.onPause()}
    override fun onStop(){view.onStop();super.onStop()}
    override fun onLowMemory(){super.onLowMemory();view.onLowMemory()}
    override fun onDestroy(){scope.cancel();api.key="";view.onDestroy();super.onDestroy()}
    override fun onSaveInstanceState(out:Bundle){super.onSaveInstanceState(out);view.onSaveInstanceState(out);out.putString("pick",pickType)}
}
