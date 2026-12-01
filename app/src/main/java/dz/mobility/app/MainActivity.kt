package dz.mobility.app

import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.content.Context
import java.io.IOException
import org.json.JSONObject
import org.json.JSONArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.OkHttpClient
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext

private val Brand = Color(0xFF009879)
private val Dark = Color(0xFF17232D)
private val Bg = Color(0xFFF3F6F5)
private val Muted = Color(0xFF718096)
private val apiHttp = OkHttpClient()

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MobilityApp() }
    }
}

private enum class MainTab(val title: String) {
    HOME("الرئيسية"), ACTIVITY("نشاطي"), SERVICES("الخدمات"), ACCOUNT("حسابي"), SETTINGS("الإعدادات")
}

private fun securePrefs(context: Context) = EncryptedSharedPreferences.create(
    context, "mobility_secure_prefs",
    MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
)
private fun readAccessToken(context: Context): String? = try { securePrefs(context).getString("access_token", null) } catch (_: Exception) { null }
private fun writeAccessToken(context: Context, token: String) { securePrefs(context).edit().putString("access_token", token).apply() }
private fun clearAccessToken(context: Context) { securePrefs(context).edit().remove("access_token").apply() }
private object RuntimeConfig { @Volatile var apiBaseUrl: String? = null }
private fun effectiveApiBaseUrl(): String = (RuntimeConfig.apiBaseUrl ?: BuildConfig.API_BASE_URL).trim().trimEnd('/')
private fun readApiBaseUrl(context: Context): String? = try { securePrefs(context).getString("api_base_url", null) } catch (_: Exception) { null }
private fun saveApiBaseUrl(context: Context, value: String) {
    val cleaned = value.trim().trimEnd('/')
    securePrefs(context).edit().putString("api_base_url", cleaned).apply()
    RuntimeConfig.apiBaseUrl = cleaned
}



private suspend fun apiGetAuth(path: String, token: String): JSONObject = withContext(Dispatchers.IO) {
    val base = effectiveApiBaseUrl()
    if (base.isBlank()) throw IOException("عنوان الخادم غير مضبوط.")
    val request = Request.Builder().url("$base$path").header("Authorization", "Bearer $token").get().build()
    apiHttp.newCall(request).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        val result = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
        if (!response.isSuccessful) throw IOException(result.optString("error", "HTTP ${response.code}"))
        result
    }
}
private suspend fun apiPostAuth(path: String, token: String, payload: JSONObject = JSONObject()): JSONObject = withContext(Dispatchers.IO) {
    val base = effectiveApiBaseUrl()
    if (base.isBlank()) throw IOException("عنوان الخادم غير مضبوط.")
    val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
    val request = Request.Builder().url("$base$path").header("Authorization", "Bearer $token").post(body).build()
    apiHttp.newCall(request).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        val result = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
        if (!response.isSuccessful) throw IOException(result.optString("error", "HTTP ${response.code}"))
        result
    }
}

private suspend fun createRideRequest(token: String, pickup: String, destination: String, rideClass: String): JSONObject = withContext(Dispatchers.IO) {
    val base = effectiveApiBaseUrl()
    if (base.isBlank()) throw IOException("عنوان الخادم غير مضبوط.")
    val payload = JSONObject().put("pickup", pickup).put("destination", destination).put("rideClass", rideClass)
    val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
    val request = Request.Builder().url("$base/v1/rides").header("Authorization", "Bearer $token").post(body).build()
    apiHttp.newCall(request).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        val result = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
        if (!response.isSuccessful) throw IOException(result.optString("error", "HTTP ${response.code}"))
        result
    }
}

private suspend fun otpPost(path: String, payload: JSONObject): JSONObject = withContext(Dispatchers.IO) {
    val base = effectiveApiBaseUrl()
    if (base.isBlank()) throw IOException("عنوان الخادم غير مضبوط. يجب نشر API وضبط MOBILITY_API_BASE_URL.")
    val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
    val request = Request.Builder().url("$base$path").post(body).build()
    apiHttp.newCall(request).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        val result = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
        if (!response.isSuccessful) throw IOException(result.optString("error", "HTTP ${response.code}"))
        result
    }
}

@Composable
private fun AuthScreen(onAuthenticated: (String) -> Unit, onDemo: () -> Unit) {
    val context = LocalContext.current
    var apiUrl by remember { mutableStateOf(readApiBaseUrl(context) ?: BuildConfig.API_BASE_URL) }
    var apiConfigMessage by remember { mutableStateOf<String?>(null) }
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var codeSent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("أدخل رقم هاتفك الجزائري لإنشاء حساب أو تسجيل الدخول") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.LocalTaxi, null, tint = Brand, modifier = Modifier.size(58.dp))
        Spacer(Modifier.height(12.dp))
        Text("Mobility DZ", fontSize = 29.sp, fontWeight = FontWeight.Bold, color = Dark)
        Text("التنقل والخدمات في الجزائر", color = Muted)
        Spacer(Modifier.height(24.dp))
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("تسجيل الدخول / إنشاء حساب", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Dark)
                OutlinedTextField(apiUrl, { apiUrl = it }, modifier = Modifier.fillMaxWidth(), label = { Text("عنوان الخادم HTTPS") }, placeholder = { Text("https://your-api.onrender.com") }, singleLine = true)
                TextButton(onClick = {
                    if (apiUrl.trim().startsWith("https://")) {
                        saveApiBaseUrl(context, apiUrl)
                        apiConfigMessage = "تم حفظ عنوان الخادم."
                    } else apiConfigMessage = "أدخل عنوان HTTPS صالحاً أولاً."
                }, modifier = Modifier.align(Alignment.End)) { Text("حفظ عنوان الخادم") }
                apiConfigMessage?.let { Text(it, color = if (it.startsWith("أدخل")) Color(0xFFB42318) else Brand, fontSize = 11.sp) }
                OutlinedTextField(value = phone, onValueChange = { phone = it }, modifier = Modifier.fillMaxWidth(), label = { Text("رقم الهاتف") }, placeholder = { Text("0550123456") }, leadingIcon = { Text("+213", fontWeight = FontWeight.Bold) }, singleLine = true)
                if (codeSent) OutlinedTextField(value = code, onValueChange = { code = it.filter(Char::isDigit).take(10) }, modifier = Modifier.fillMaxWidth(), label = { Text("رمز SMS") }, placeholder = { Text("أدخل الرمز الذي وصلك") }, singleLine = true)
                Text(message, color = Muted, fontSize = 12.sp)
                Button(onClick = {
                    scope.launch {
                        busy = true
                        message = "جارٍ الاتصال بالخادم..."
                        try {
                            if (!codeSent) {
                                otpPost("/v1/auth/otp/start", JSONObject().put("phone", phone))
                                codeSent = true
                                message = "تم طلب الرمز. تحقق من رسائل هاتفك."
                            } else {
                                val result = otpPost("/v1/auth/otp/verify", JSONObject().put("phone", phone).put("code", code))
                                val token = result.optString("accessToken")
                                if (token.isBlank()) throw IOException("لم يُرجع الخادم رمز الدخول.")
                                onAuthenticated(token)
                            }
                        } catch (e: Exception) { message = "تعذر إكمال العملية: ${e.message ?: "خطأ اتصال"}" }
                        finally { busy = false }
                    }
                }, enabled = !busy && phone.isNotBlank() && (!codeSent || code.length >= 4), modifier = Modifier.fillMaxWidth().height(50.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(if (codeSent) "تحقق ودخول" else "إرسال رمز SMS")
                }
                if (codeSent) TextButton(onClick = { codeSent = false; code = ""; message = "يمكنك طلب رمز جديد." }) { Text("تغيير الرقم") }
                OutlinedButton(onClick = onDemo, modifier = Modifier.fillMaxWidth()) { Text("الدخول بوضع تجريبي") }
                Text("التسجيل الحقيقي يتطلب نشر الخادم وربط حساب Twilio. لن نعرض نجاحاً وهمياً.", color = Muted, fontSize = 10.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MobilityApp() {
    val context = LocalContext.current
    RuntimeConfig.apiBaseUrl = readApiBaseUrl(context)
    var accessToken by remember { mutableStateOf(readAccessToken(context)) }
    var demoMode by remember { mutableStateOf(false) }
    var userRole by remember { mutableStateOf("customer") }
    LaunchedEffect(accessToken) {
        val token = accessToken
        if (token != null) {
            try { userRole = apiGetAuth("/v1/me", token).optJSONObject("profile")?.optString("role", "customer") ?: "customer" }
            catch (_: Exception) { userRole = "customer" }
        } else userRole = "customer"
    }
    if (accessToken == null && !demoMode) {
        MaterialTheme(colorScheme = lightColorScheme(primary = Brand, background = Bg, surface = Color.White)) {
            AuthScreen(onAuthenticated = { token -> writeAccessToken(context, token); accessToken = token }, onDemo = { demoMode = true })
        }
        return
    }
    var tab by remember { mutableStateOf(MainTab.HOME) }
    val driverMode = userRole == "driver"
    var activeRide by remember { mutableStateOf(false) }
    var pickup by remember { mutableStateOf("موقعي الحالي") }
    var destination by remember { mutableStateOf("") }
    var rideClass by remember { mutableStateOf("اقتصادي") }
    var selectedService by remember { mutableStateOf("النقل") }

    MaterialTheme(colorScheme = lightColorScheme(primary = Brand, background = Bg, surface = Color.White)) {
        Scaffold(
            containerColor = Bg,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(if (driverMode) "Mobility DZ — السائق" else "Mobility DZ", fontWeight = FontWeight.Bold, color = Dark)
                            Text(if (driverMode) "مساحة السائق" else "تنقّل وخدماتك اليومية", fontSize = 11.sp, color = Muted)
                        }
                    },
                    actions = {
                        IconButton(onClick = { tab = MainTab.ACCOUNT }) {
                            Icon(Icons.Default.NotificationsNone, contentDescription = "الإشعارات", tint = Dark)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
                )
            },
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    MainTab.values().forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = {
                                Icon(
                                    when (item) {
                                        MainTab.HOME -> Icons.Default.Home
                                        MainTab.ACTIVITY -> Icons.Default.ReceiptLong
                                        MainTab.SERVICES -> Icons.Default.GridView
                                        MainTab.ACCOUNT -> Icons.Default.Person
                                        MainTab.SETTINGS -> Icons.Default.Settings
                                    }, contentDescription = item.title
                                )
                            },
                            label = { Text(item.title) }
                        )
                    }
                }
            }
        ) { padding ->
            when (tab) {
                MainTab.HOME -> if (driverMode) DriverHome(Modifier.padding(padding), accessToken.orEmpty()) else RideHome(
                    Modifier.padding(padding), pickup, { pickup = it }, destination, { destination = it },
                    rideClass, { rideClass = it }, activeRide, { activeRide = it }, accessToken
                )
                MainTab.ACTIVITY -> ActivityScreen(Modifier.padding(padding), activeRide, accessToken)
                MainTab.SERVICES -> ServicesScreen(Modifier.padding(padding), selectedService, accessToken, { selectedService = it }, { selectedService = "" })
                MainTab.ACCOUNT -> AccountScreen(Modifier.padding(padding), accessToken, userRole, { tab = MainTab.SETTINGS }, { clearAccessToken(context); accessToken = null; demoMode = false })
                MainTab.SETTINGS -> SettingsScreen(Modifier.padding(padding), context)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RideHome(
    modifier: Modifier,
    pickup: String,
    onPickup: (String) -> Unit,
    destination: String,
    onDestination: (String) -> Unit,
    rideClass: String,
    onRideClass: (String) -> Unit,
    activeRide: Boolean,
    onActiveRide: (Boolean) -> Unit,
    accessToken: String?
) {
    var sendingRide by remember { mutableStateOf(false) }
    var rideMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFE5EFEC))) {
                Box(Modifier.fillMaxWidth().height(190.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Map, null, tint = Brand, modifier = Modifier.size(42.dp))
                        Text("خريطة الرحلة", fontWeight = FontWeight.Bold, color = Dark, fontSize = 18.sp)
                        Text("يلزم ربط مزود الخرائط لعرض GPS والمسارات الحقيقية", color = Muted, fontSize = 12.sp)
                    }
                    Surface(color = Color.White.copy(alpha = 0.92f), shape = CircleShape, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                        Icon(Icons.Default.MyLocation, null, tint = Brand, modifier = Modifier.padding(10.dp))
                    }
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Dark)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("إلى أين تريد الذهاب؟", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    OutlinedTextField(
                        value = pickup, onValueChange = onPickup, label = { Text("نقطة الانطلاق") },
                        leadingIcon = { Icon(Icons.Default.MyLocation, null) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), colors = darkFieldColors()
                    )
                    OutlinedTextField(
                        value = destination, onValueChange = onDestination, label = { Text("الوجهة") },
                        leadingIcon = { Icon(Icons.Default.Place, null) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), colors = darkFieldColors()
                    )
                }
            }
        }
        item {
            Text("اختر فئة السيارة", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Dark)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("اقتصادي", "مريح", "عائلي").forEach { type ->
                    FilterChip(selected = rideClass == type, onClick = { onRideClass(type) }, label = { Text(type) })
                }
            }
        }
        item {
            Button(
                onClick = {
                    if (accessToken.isNullOrBlank()) {
                        onActiveRide(true)
                        rideMessage = "تم إنشاء طلب تجريبي محلياً فقط."
                    } else {
                        scope.launch {
                            sendingRide = true
                            rideMessage = "جارٍ إرسال طلب الرحلة إلى الخادم..."
                            try {
                                val classKey = when (rideClass) {
                                    "مريح" -> "comfort"
                                    "عائلي" -> "family"
                                    else -> "economy"
                                }
                                val result = createRideRequest(accessToken, pickup, destination, classKey)
                                val ride = result.optJSONObject("ride")
                                onActiveRide(true)
                                rideMessage = "تم إرسال طلب الرحلة إلى الخادم. الحالة: ${ride?.optString("status", "requested") ?: "requested"}"
                            } catch (e: Exception) {
                                rideMessage = "تعذر إرسال الطلب: ${e.message ?: "خطأ اتصال"}"
                            } finally {
                                sendingRide = false
                            }
                        }
                    }
                },
                enabled = destination.isNotBlank() && !activeRide && !sendingRide,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(15.dp)
            ) {
                if (sendingRide) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.Search, null)
                Spacer(Modifier.width(8.dp))
                Text(if (activeRide) "يوجد طلب نشط" else if (sendingRide) "جارٍ الإرسال..." else "اطلب الرحلة")
            }
            rideMessage?.let { Text(it, color = if (it.startsWith("تعذر")) Color(0xFFB42318) else Brand, fontSize = 12.sp) }
        }
        if (activeRide) item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE6F5EF)), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (accessToken.isNullOrBlank()) "طلب تجريبي محفوظ على الجهاز" else "طلب رحلة مسجل في الخادم", color = Brand, fontWeight = FontWeight.Bold)
                    Text("من: $pickup")
                    Text("إلى: $destination")
                    Text("الفئة: $rideClass")
                    Text("توزيع السائقين والتتبع المباشر لم يُفعّلا بعد.")
                    OutlinedButton(onClick = { onActiveRide(false) }) { Text("إلغاء الطلب التجريبي") }
                }
            }
        }
        item { Text("Mobility DZ — نسخة تطوير، خدمات الخادم والخرائط غير مفعّلة بعد", color = Muted, fontSize = 11.sp) }
    }
}

@Composable
private fun darkFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedLabelColor = Color(0xFFB8DCD2),
    unfocusedLabelColor = Color.LightGray,
    focusedBorderColor = Brand,
    unfocusedBorderColor = Color.Gray,
    cursorColor = Color.White,
    focusedLeadingIconColor = Color.White,
    unfocusedLeadingIconColor = Color.LightGray
)


@Composable
private fun DriverHome(modifier: Modifier = Modifier, accessToken: String) {
    var available by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var assigned by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("جارٍ تحميل الرحلات...") }
    var tracking by remember { mutableStateOf(false) }
    var gpsLabel by remember { mutableStateOf("تتبع الموقع متوقف") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true || grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            tracking = true
            gpsLabel = "تم منح إذن الموقع، جارٍ بدء التتبع"
        } else {
            gpsLabel = "لم يتم منح إذن الموقع"
        }
    }
    DisposableEffect(tracking, accessToken) {
        if (tracking) {
            val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            val provider = if (fine) LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER
            val listener = LocationListener { location: Location ->
                gpsLabel = "آخر موقع: %.5f, %.5f".format(location.latitude, location.longitude)
                scope.launch {
                    try {
                        apiPostAuth("/v1/driver/location", accessToken, JSONObject()
                            .put("latitude", location.latitude)
                            .put("longitude", location.longitude)
                            .put("accuracyMeters", location.accuracy.toDouble())
                            .put("bearingDegrees", location.bearing.toDouble())
                            .put("speedMetersPerSecond", location.speed.toDouble()))
                    } catch (e: Exception) { message = "تعذر إرسال GPS: ${e.message}" }
                }
            }
            try {
                manager.requestLocationUpdates(provider, 10000L, 15f, listener, Looper.getMainLooper())
                gpsLabel = "تتبع GPS نشط — تحديث كل 10 ثوانٍ تقريباً"
            } catch (_: SecurityException) {
                tracking = false
                gpsLabel = "إذن الموقع غير متاح"
            } catch (e: Exception) {
                tracking = false
                gpsLabel = "تعذر بدء GPS: ${e.message}"
            }
            onDispose { manager.removeUpdates(listener) }
        } else {
            onDispose { }
        }
    }
    suspend fun refresh() {
        loading = true
        try {
            available = apiGetAuth("/v1/driver/rides/available", accessToken).optJSONArray("rides").toRideList()
            assigned = apiGetAuth("/v1/rides/me", accessToken).optJSONArray("rides").toRideList()
                .filter { it.optString("status") in listOf("accepted", "driver_arrived", "in_progress") }
            message = if (available.isEmpty() && assigned.isEmpty()) "لا توجد رحلات متاحة حالياً." else "تم تحديث الرحلات."
        } catch (e: Exception) { message = "تعذر تحميل الرحلات: ${e.message ?: "خطأ اتصال"}" }
        finally { loading = false }
    }
    LaunchedEffect(accessToken) { refresh() }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("لوحة السائق", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Dark)
                    Text("الحساب معتمد من الخادم. الرحلات المعروضة حقيقية من قاعدة البيانات.", color = Muted, fontSize = 12.sp)
                    Text(gpsLabel, color = if (tracking) Brand else Muted, fontSize = 11.sp)
                    OutlinedButton(onClick = {
                        if (tracking) {
                            tracking = false
                            gpsLabel = "تتبع الموقع متوقف"
                        } else {
                            val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            if (fine || coarse) tracking = true
                            else permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (tracking) "إيقاف مشاركة الموقع" else "بدء مشاركة موقع السائق") }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(message, modifier = Modifier.weight(1f), color = Muted, fontSize = 12.sp)
                        IconButton(onClick = { scope.launch { refresh() } }, enabled = !loading) {
                            if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Default.Refresh, "تحديث")
                        }
                    }
                }
            }
        }
        item { Text("طلبات جديدة", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Dark) }
        if (available.isEmpty()) item { Text("لا توجد طلبات متاحة.", color = Muted) }
        items(available, key = { it.optString("id") }) { ride ->
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("طلب جديد • ${ride.optString("ride_class")}", fontWeight = FontWeight.Bold, color = Brand)
                    Text("من: ${ride.optString("pickup_label")}")
                    Text("إلى: ${ride.optString("destination_label")}")
                    Button(onClick = {
                        scope.launch {
                            try {
                                apiPostAuth("/v1/driver/rides/${ride.optString("id")}/accept", accessToken)
                                message = "قبلت الرحلة بنجاح."
                                refresh()
                            } catch (e: Exception) { message = "تعذر قبول الرحلة: ${e.message}" }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("قبول الرحلة") }
                }
            }
        }
        item { Text("رحلاتي النشطة", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Dark) }
        if (assigned.isEmpty()) item { Text("لا توجد رحلات مسندة إليك.", color = Muted) }
        items(assigned, key = { "assigned-${it.optString("id")}" }) { ride ->
            val status = ride.optString("status")
            val next = when (status) {
                "accepted" -> "driver_arrived"
                "driver_arrived" -> "in_progress"
                "in_progress" -> "completed"
                else -> ""
            }
            val label = when (next) {
                "driver_arrived" -> "وصلت إلى الراكب"
                "in_progress" -> "بدء الرحلة"
                "completed" -> "إنهاء الرحلة"
                else -> status
            }
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("حالة الرحلة: $status", fontWeight = FontWeight.Bold, color = Brand)
                    Text("من: ${ride.optString("pickup_label")}")
                    Text("إلى: ${ride.optString("destination_label")}")
                    Button(onClick = {
                        scope.launch {
                            try {
                                apiPostAuth("/v1/driver/rides/${ride.optString("id")}/status", accessToken, JSONObject().put("status", next))
                                message = "تم تحديث حالة الرحلة."
                                refresh()
                            } catch (e: Exception) { message = "تعذر تحديث الحالة: ${e.message}" }
                        }
                    }, enabled = next.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(label) }
                }
            }
        }
    }
}
private fun JSONArray?.toRideList(): List<JSONObject> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optJSONObject(it) }
}

@Composable
private fun MetricCard(label1: String, value1: String, label2: String, value2: String) {
    Card(shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.SpaceAround) {
            Column { Text(label1, color = Muted); Text(value1, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Dark) }
            Column { Text(label2, color = Muted); Text(value2, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Dark) }
        }
    }
}


@Composable
private fun ActivityScreen(modifier: Modifier = Modifier, activeRide: Boolean, accessToken: String?) {
    var rides by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    LaunchedEffect(accessToken) {
        if (!accessToken.isNullOrBlank()) {
            while (true) {
                loading = true
                try { rides = apiGetAuth("/v1/rides/me", accessToken).optJSONArray("rides").toRideList(); message = null }
                catch (e: Exception) { message = "تعذر تحميل سجل الرحلات: ${e.message}" }
                finally { loading = false }
                delay(15000)
            }
        }
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("نشاطي", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Dark) }
        if (accessToken.isNullOrBlank()) {
            if (activeRide) item {
                Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("طلب رحلة تجريبي", fontWeight = FontWeight.Bold, color = Brand)
                    Text("تم حفظ الطلب محلياً على هذا الجهاز.")
                } }
            } else item { EmptyState(Icons.Default.ReceiptLong, "لا توجد رحلات بعد", "سجّل الدخول لعرض سجل الرحلات الحقيقي.") }
        } else {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (loading) "جارٍ التحديث..." else "سجل الرحلات", modifier = Modifier.weight(1f), color = Muted)
                    IconButton(onClick = {
                        scope.launch {
                            loading = true
                            try { rides = apiGetAuth("/v1/rides/me", accessToken).optJSONArray("rides").toRideList(); message = null }
                            catch (e: Exception) { message = e.message }
                            finally { loading = false }
                        }
                    }, enabled = !loading) { Icon(Icons.Default.Refresh, "تحديث") }
                }
            }
            message?.let { item { Text(it, color = Color(0xFFB42318), fontSize = 12.sp) } }
            if (rides.isEmpty() && !loading) item { EmptyState(Icons.Default.ReceiptLong, "لا توجد رحلات بعد", "ستظهر طلباتك ورحلاتك هنا.") }
            items(rides, key = { it.optString("id") }) { ride ->
                val status = ride.optString("status")
                var driverLocation by remember(ride.optString("id")) { mutableStateOf<JSONObject?>(null) }
                LaunchedEffect(accessToken, ride.optString("id"), status) {
                    if (!accessToken.isNullOrBlank() && status in listOf("accepted", "driver_arrived", "in_progress")) {
                        while (true) {
                            try {
                                driverLocation = apiGetAuth("/v1/rides/${ride.optString("id")}/location", accessToken).optJSONObject("location")
                            } catch (_: Exception) { }
                            delay(10000)
                        }
                    } else driverLocation = null
                }
                Card(shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("الحالة: $status", color = Brand, fontWeight = FontWeight.Bold)
                        if (driverLocation != null) {
                            val lat = driverLocation!!.optDouble("latitude")
                            val lng = driverLocation!!.optDouble("longitude")
                            Text("موقع السائق: %.5f, %.5f".format(lat, lng), color = Muted, fontSize = 12.sp)
                            TextButton(onClick = { uriHandler.openUri("https://www.google.com/maps?q=$lat,$lng") }) {
                                Icon(Icons.Default.Map, null)
                                Spacer(Modifier.width(5.dp))
                                Text("فتح موقع السائق على الخريطة")
                            }
                        } else if (status in listOf("accepted", "driver_arrived", "in_progress")) {
                            Text("بانتظار تحديث موقع السائق...", color = Muted, fontSize = 11.sp)
                        }
                        Text("من: ${ride.optString("pickup_label")}")
                        Text("إلى: ${ride.optString("destination_label")}")
                        Text("الفئة: ${ride.optString("ride_class")}")
                        if (status == "requested") {
                            OutlinedButton(onClick = {
                                scope.launch {
                                    try {
                                        apiPostAuth("/v1/rides/${ride.optString("id")}/cancel", accessToken)
                                        rides = apiGetAuth("/v1/rides/me", accessToken).optJSONArray("rides").toRideList()
                                        message = "تم إلغاء الطلب."
                                    } catch (e: Exception) { message = "تعذر الإلغاء: ${e.message}" }
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text("إلغاء الطلب") }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun ServicesScreen(
    modifier: Modifier = Modifier,
    selectedService: String,
    accessToken: String?,
    onSelect: (String) -> Unit,
    onBack: () -> Unit
) {
    if (selectedService.isNotBlank()) {
        ServiceRequestForm(modifier, selectedService, accessToken, onBack)
        return
    }
    val services = listOf(
        Triple("النقل داخل المدينة", "حجز سيارة والتنقل اليومي", Icons.Default.LocalTaxi),
        Triple("بين المدن", "طلب رحلة بين الولايات", Icons.Default.DirectionsBus),
        Triple("توصيل الطرود", "إرسال واستلام الطرود", Icons.Default.LocalShipping),
        Triple("المتاجر", "إرسال طلب شراء أو توصيل", Icons.Default.ShoppingBag),
        Triple("المحفظة", "الرصيد ووسائل الدفع", Icons.Default.AccountBalanceWallet),
        Triple("الدعم", "إرسال طلب مساعدة", Icons.Default.SupportAgent)
    )
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("الخدمات", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Dark) }
        items(services.size) { index ->
            val item = services[index]
            Card(onClick = { onSelect(item.first) }, shape = RoundedCornerShape(18.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = Color(0xFFE4F3EE), shape = RoundedCornerShape(14.dp)) {
                        Icon(item.third, null, tint = Brand, modifier = Modifier.padding(12.dp).size(27.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.first, fontWeight = FontWeight.Bold, color = Dark)
                        Text(item.second, color = Muted, fontSize = 12.sp)
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = Muted)
                }
            }
        }
    }
}

@Composable
private fun ServiceRequestForm(modifier: Modifier, service: String, accessToken: String?, onBack: () -> Unit) {
    var pickup by remember { mutableStateOf("") }
    var destination by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var serviceRequests by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(accessToken) {
        if (!accessToken.isNullOrBlank()) {
            try { serviceRequests = apiGetAuth("/v1/services/requests/me", accessToken).optJSONArray("requests").toRideList() }
            catch (_: Exception) { }
        }
    }
    val serviceType = when (service) {
        "بين المدن" -> "intercity"
        "توصيل الطرود" -> "parcel"
        "المتاجر" -> "marketplace"
        "الدعم" -> "support"
        else -> ""
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            TextButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, null); Spacer(Modifier.width(6.dp)); Text("رجوع للخدمات") }
            Text(service, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Dark)
        }
        if (service == "المحفظة") item {
            Card { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("المحفظة والدفع الإلكتروني غير مفعّلين بعد.", fontWeight = FontWeight.Bold, color = Dark)
                Text("سيتم ربط الدفع بعد إعداد مزود دفع معتمد واختبار عمليات الدفع والاسترجاع.", color = Muted, fontSize = 12.sp)
            } }
        } else if (serviceType.isNotBlank()) {
            item {
                Card(shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (service == "بين المدن" || service == "توصيل الطرود") {
                            OutlinedTextField(pickup, { pickup = it }, label = { Text("نقطة الانطلاق") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(destination, { destination = it }, label = { Text("الوجهة") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        }
                        OutlinedTextField(details, { details = it }, label = { Text(if (service == "الدعم") "اشرح المشكلة" else "تفاصيل الطلب") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                        Text("سيُحفظ الطلب في الخادم ليتمكن فريق الإدارة من متابعته. الإرسال لا يعني تأكيد الحجز أو توفر الخدمة.", color = Muted, fontSize = 11.sp)
                        Button(onClick = {
                            val token = accessToken
                            if (token.isNullOrBlank()) {
                                message = "يجب تسجيل الدخول الحقيقي قبل إرسال الطلب."
                            } else {
                                scope.launch {
                                    busy = true
                                    try {
                                        val payload = JSONObject().put("serviceType", serviceType).put("pickup", pickup).put("destination", destination).put("details", details)
                                        val result = apiPostAuth("/v1/services/requests", token, payload)
                                        val request = result.optJSONObject("request")
                                        serviceRequests = apiGetAuth("/v1/services/requests/me", token).optJSONArray("requests").toRideList()
                                        message = "تم حفظ الطلب. رقم الطلب: ${request?.optString("id") ?: "تم"}"
                                    } catch (e: Exception) { message = "تعذر إرسال الطلب: ${e.message}" }
                                    finally { busy = false }
                                }
                            }
                        }, enabled = !busy && details.trim().length >= 5 && (service != "بين المدن" || (pickup.isNotBlank() && destination.isNotBlank())), modifier = Modifier.fillMaxWidth()) {
                            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("إرسال الطلب")
                        }
                        message?.let { Text(it, color = if (it.startsWith("تعذر") || it.startsWith("يجب")) Color(0xFFB42318) else Brand, fontSize = 12.sp) }
                    }
                }
            }
        }
        if (serviceRequests.isNotEmpty()) {
            item { Text("طلباتي السابقة", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Dark) }
            items(serviceRequests, key = { "service-history-${it.optString("id")}" }) { item ->
                Card(shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("الحالة: ${item.optString("status")}", color = Brand, fontWeight = FontWeight.Bold)
                        Text(item.optString("details"), color = Dark, fontSize = 12.sp)
                        Text("${item.optString("pickup_label", "")} → ${item.optString("destination_label", "")}", color = Muted, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountScreen(
    modifier: Modifier = Modifier,
    accessToken: String?,
    userRole: String,
    onOpenSettings: () -> Unit,
    onSignOut: () -> Unit
) {
    var fullName by remember { mutableStateOf("") }
    var make by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("2020") }
    var color by remember { mutableStateOf("") }
    var plate by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingApplications by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var adminServiceRequests by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(accessToken, userRole) {
        if (userRole == "admin" && !accessToken.isNullOrBlank()) {
            try {
                pendingApplications = apiGetAuth("/v1/admin/driver-applications", accessToken).optJSONArray("applications").toRideList()
                adminServiceRequests = apiGetAuth("/v1/admin/services/requests", accessToken).optJSONArray("requests").toRideList()
            }
            catch (e: Exception) { message = "تعذر تحميل طلبات السائقين: ${e.message}" }
        }
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text("الحساب", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Dark)
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (userRole == "driver") "حساب سائق معتمد" else "حساب راكب", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(if (userRole == "driver") "يمكنك استقبال الرحلات من الصفحة الرئيسية." else "يمكنك طلب الانضمام إلى شبكة السائقين.", color = Muted, fontSize = 12.sp)
                }
            }
        }
        if (userRole == "admin") {
            item { Text("إدارة طلبات السائقين", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Dark) }
            if (pendingApplications.isEmpty()) item { Text("لا توجد طلبات معلقة حالياً.", color = Muted) }
            items(pendingApplications, key = { "application-${it.optString("id")}" }) { application ->
                Card(shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(application.optString("full_name"), fontWeight = FontWeight.Bold, color = Dark)
                        Text("السيارة: ${application.optString("vehicle_make")} ${application.optString("vehicle_model")} • ${application.optString("vehicle_year")}")
                        Text("اللون: ${application.optString("vehicle_color")} • التسجيل: ${application.optString("plate_number")}")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                scope.launch {
                                    try {
                                        apiPostAuth("/v1/admin/driver-applications/${application.optString("id")}/review", accessToken.orEmpty(), JSONObject().put("decision", "approve"))
                                        pendingApplications = apiGetAuth("/v1/admin/driver-applications", accessToken.orEmpty()).optJSONArray("applications").toRideList()
                                        message = "تم اعتماد السائق."
                                    } catch (e: Exception) { message = "تعذر الاعتماد: ${e.message}" }
                                }
                            }, modifier = Modifier.weight(1f)) { Text("اعتماد") }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    try {
                                        apiPostAuth("/v1/admin/driver-applications/${application.optString("id")}/review", accessToken.orEmpty(), JSONObject().put("decision", "reject"))
                                        pendingApplications = apiGetAuth("/v1/admin/driver-applications", accessToken.orEmpty()).optJSONArray("applications").toRideList()
                                        message = "تم رفض الطلب."
                                    } catch (e: Exception) { message = "تعذر الرفض: ${e.message}" }
                                }
                            }, modifier = Modifier.weight(1f)) { Text("رفض") }
                        }
                    }
                }
            }
            item { Text("طلبات الخدمات", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Dark) }
            if (adminServiceRequests.isEmpty()) item { Text("لا توجد طلبات خدمات معلقة.", color = Muted) }
            items(adminServiceRequests, key = { "service-${it.optString("id")}" }) { serviceRequest ->
                Card(shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("النوع: ${serviceRequest.optString("service_type")} • ${serviceRequest.optString("status")}", fontWeight = FontWeight.Bold, color = Brand)
                        Text("من: ${serviceRequest.optString("pickup_label", "غير محدد")}  إلى: ${serviceRequest.optString("destination_label", "غير محدد")}")
                        Text(serviceRequest.optString("details"))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val nextStatus = if (serviceRequest.optString("status") == "submitted") "accepted" else "completed"
                            Button(onClick = {
                                scope.launch {
                                    try {
                                        apiPostAuth("/v1/admin/services/requests/${serviceRequest.optString("id")}/status", accessToken.orEmpty(), JSONObject().put("status", nextStatus))
                                        adminServiceRequests = apiGetAuth("/v1/admin/services/requests", accessToken.orEmpty()).optJSONArray("requests").toRideList()
                                        message = "تم تحديث طلب الخدمة."
                                    } catch (e: Exception) { message = "تعذر تحديث الطلب: ${e.message}" }
                                }
                            }, modifier = Modifier.weight(1f)) { Text(if (nextStatus == "accepted") "قبول" else "إنهاء") }
                            OutlinedButton(onClick = {
                                scope.launch {
                                    try {
                                        apiPostAuth("/v1/admin/services/requests/${serviceRequest.optString("id")}/status", accessToken.orEmpty(), JSONObject().put("status", "rejected"))
                                        adminServiceRequests = apiGetAuth("/v1/admin/services/requests", accessToken.orEmpty()).optJSONArray("requests").toRideList()
                                    } catch (e: Exception) { message = "تعذر الرفض: ${e.message}" }
                                }
                            }, modifier = Modifier.weight(1f)) { Text("رفض") }
                        }
                    }
                }
            }
            message?.let { item { Text(it, color = if (it.startsWith("تعذر")) Color(0xFFB42318) else Brand, fontSize = 12.sp) } }
        }
        if (userRole == "customer" && !accessToken.isNullOrBlank()) item {
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("طلب الانضمام كسائق", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Dark)
                    Text("أدخل معلوماتك ومعلومات السيارة. الموافقة النهائية تتطلب مراجعة الإدارة والتحقق من الوثائق خارج هذا النموذج.", color = Muted, fontSize = 11.sp)
                    OutlinedTextField(fullName, { fullName = it }, label = { Text("الاسم الكامل") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(make, { make = it }, label = { Text("ماركة السيارة") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(model, { model = it }, label = { Text("طراز السيارة") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("سنة الصنع") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(color, { color = it }, label = { Text("لون السيارة") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(plate, { plate = it }, label = { Text("رقم التسجيل") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Button(onClick = {
                        scope.launch {
                            busy = true
                            try {
                                val payload = JSONObject()
                                    .put("fullName", fullName).put("vehicleMake", make).put("vehicleModel", model)
                                    .put("vehicleYear", year.toInt()).put("vehicleColor", color).put("plateNumber", plate)
                                val result = apiPostAuth("/v1/driver/applications", accessToken, payload)
                                message = "تم إرسال الطلب. الحالة: ${result.optJSONObject("application")?.optString("status") ?: "pending"}"
                            } catch (e: Exception) { message = "تعذر إرسال الطلب: ${e.message ?: "تحقق من البيانات"}" }
                            finally { busy = false }
                        }
                    }, enabled = !busy && fullName.length >= 3 && make.length >= 2 && model.isNotBlank() && year.length == 4 && color.isNotBlank() && plate.length >= 3, modifier = Modifier.fillMaxWidth()) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("إرسال طلب السائق")
                    }
                    message?.let { Text(it, color = if (it.startsWith("تعذر")) Color(0xFFB42318) else Brand, fontSize = 12.sp) }
                }
            }
        }
        item {
            Card(onClick = onOpenSettings, shape = RoundedCornerShape(14.dp)) {
                Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Settings, null, tint = Brand)
                    Spacer(Modifier.width(10.dp))
                    Text("الإعدادات", modifier = Modifier.weight(1f), color = Dark, fontWeight = FontWeight.Bold)
                    Icon(Icons.Default.ChevronRight, null, tint = Muted)
                }
            }
        }
        item {
            OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) { Text("تسجيل الخروج") }
        }
    }
}

@Composable
private fun SettingsScreen(modifier: Modifier = Modifier, context: Context) {
    var notifications by remember { mutableStateOf(true) }
    var rideUpdates by remember { mutableStateOf(true) }
    var smsUpdates by remember { mutableStateOf(false) }
    var language by remember { mutableStateOf("العربية") }
    var apiUrl by remember { mutableStateOf(readApiBaseUrl(context) ?: BuildConfig.API_BASE_URL) }
    var apiMessage by remember { mutableStateOf<String?>(null) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("الإعدادات", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Dark)
            Text("تحكم في تفضيلات تطبيق Mobility DZ", color = Muted, fontSize = 12.sp)
        }
        item {
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("الإشعارات", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Dark)
                    SettingSwitchRow("الإشعارات العامة", notifications) { notifications = it }
                    SettingSwitchRow("تحديثات الرحلات", rideUpdates) { rideUpdates = it }
                    SettingSwitchRow("تنبيهات الرسائل النصية", smsUpdates) { smsUpdates = it }
                    Text("التفضيلات محلية حالياً؛ لم يتم ربط خدمة الإشعارات بالخادم بعد.", color = Muted, fontSize = 11.sp)
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("عنوان خادم التطبيق", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Dark)
                    OutlinedTextField(apiUrl, { apiUrl = it }, modifier = Modifier.fillMaxWidth(), label = { Text("API HTTPS URL") }, placeholder = { Text("https://your-api.onrender.com") }, singleLine = true)
                    Button(onClick = {
                        if (apiUrl.trim().startsWith("https://")) {
                            saveApiBaseUrl(context, apiUrl)
                            apiMessage = "تم حفظ عنوان الخادم بأمان."
                        } else apiMessage = "أدخل عنوان HTTPS صالحاً."
                    }, modifier = Modifier.fillMaxWidth()) { Text("حفظ عنوان الخادم") }
                    apiMessage?.let { Text(it, color = if (it.startsWith("أدخل")) Color(0xFFB42318) else Brand, fontSize = 12.sp) }
                    Text("يمكنك إدخال عنوان Render بعد نشر الخادم دون إعادة بناء APK.", color = Muted, fontSize = 11.sp)
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("التحقق عبر SMS", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Dark)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Sms, null, tint = Brand)
                        Spacer(Modifier.width(8.dp))
                        Text("المزود المختار: Twilio Verify", fontWeight = FontWeight.SemiBold, color = Dark)
                    }
                    Text("حالة الربط: غير مفعّل بعد", color = Color(0xFFB7791F), fontWeight = FontWeight.Bold)
                    Text("مفاتيح Twilio تُضبط في الخادم الآمن فقط، ولا توضع داخل APK.", color = Muted, fontSize = 12.sp)
                    Text("رمز الدولة الافتراضي للجزائر: +213", color = Dark, fontSize = 13.sp)
                    Text("إرسال رمز حقيقي غير متاح حتى ربط حساب Twilio بالخادم واختبار الشبكات الجزائرية.", color = Muted, fontSize = 11.sp)
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("لغة التطبيق", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Dark)
                    listOf("العربية", "Français", "English").forEach { option ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = language == option, onClick = { language = option })
                            Text(option, color = Dark)
                        }
                    }
                    Text("اختيار اللغة يغيّر التفضيل في هذه الشاشة فقط حالياً؛ الترجمة الكاملة ستُربط لاحقاً.", color = Muted, fontSize = 11.sp)
                }
            }
        }
        item { Text("Mobility DZ • إعدادات أولية — بعض الوظائف تنتظر ربط الخادم", color = Muted, fontSize = 11.sp) }
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), color = Dark)
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

@Composable
private fun EmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, tint = Brand, modifier = Modifier.size(48.dp))
        Text(title, fontWeight = FontWeight.Bold, color = Dark)
        Text(subtitle, color = Muted, fontSize = 12.sp)
    }
}
