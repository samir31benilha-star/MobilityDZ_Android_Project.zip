package dz.mobility.app

import android.os.Bundle
import android.content.Context
import java.io.IOException
import org.json.JSONObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.OkHttpClient
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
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


private suspend fun createRideRequest(token: String, pickup: String, destination: String, rideClass: String): JSONObject = withContext(Dispatchers.IO) {
    val base = BuildConfig.API_BASE_URL.trim().trimEnd('/')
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
    val base = BuildConfig.API_BASE_URL.trim().trimEnd('/')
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
    var phone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var codeSent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("أدخل رقم هاتفك الجزائري لإنشاء حساب أو تسجيل الدخول") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(Bg).padding(22.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.LocalTaxi, null, tint = Brand, modifier = Modifier.size(58.dp))
        Spacer(Modifier.height(12.dp))
        Text("Mobility DZ", fontSize = 29.sp, fontWeight = FontWeight.Bold, color = Dark)
        Text("التنقل والخدمات في الجزائر", color = Muted)
        Spacer(Modifier.height(24.dp))
        Card(shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("تسجيل الدخول / إنشاء حساب", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Dark)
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
    var accessToken by remember { mutableStateOf(readAccessToken(context)) }
    var demoMode by remember { mutableStateOf(false) }
    if (accessToken == null && !demoMode) {
        MaterialTheme(colorScheme = lightColorScheme(primary = Brand, background = Bg, surface = Color.White)) {
            AuthScreen(onAuthenticated = { token -> writeAccessToken(context, token); accessToken = token }, onDemo = { demoMode = true })
        }
        return
    }
    var tab by remember { mutableStateOf(MainTab.HOME) }
    var driverMode by remember { mutableStateOf(false) }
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
                MainTab.HOME -> if (driverMode) DriverHome(Modifier.padding(padding)) else RideHome(
                    Modifier.padding(padding), pickup, { pickup = it }, destination, { destination = it },
                    rideClass, { rideClass = it }, activeRide, { activeRide = it }, accessToken
                )
                MainTab.ACTIVITY -> ActivityScreen(Modifier.padding(padding), activeRide)
                MainTab.SERVICES -> ServicesScreen(Modifier.padding(padding), { selectedService = it })
                MainTab.ACCOUNT -> AccountScreen(Modifier.padding(padding), driverMode, { driverMode = it }, { tab = MainTab.SETTINGS })
                MainTab.SETTINGS -> SettingsScreen(Modifier.padding(padding))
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
private fun DriverHome(modifier: Modifier = Modifier) {
    var online by remember { mutableStateOf(false) }
    var offer by remember { mutableStateOf(false) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("حالة استقبال الرحلات", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Dark)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(if (online) "متصل — وضع تجريبي" else "غير متصل", color = if (online) Brand else Muted, fontWeight = FontWeight.Bold)
                        Switch(checked = online, onCheckedChange = { online = it })
                    }
                    Text("التفعيل هنا محلي فقط. استقبال الطلبات الحقيقي يحتاج حساب سائق وخادم توزيع الرحلات.", color = Muted, fontSize = 12.sp)
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("الطلبات الواردة", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    if (offer) {
                        Text("طلب تجريبي: وسط المدينة ← المطار")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { offer = false }, modifier = Modifier.weight(1f)) { Text("قبول تجريبي") }
                            OutlinedButton(onClick = { offer = false }, modifier = Modifier.weight(1f)) { Text("رفض") }
                        }
                    } else {
                        Text("لا توجد طلبات حقيقية متصلة.", color = Muted)
                        Button(onClick = { if (online) offer = true }, enabled = online, modifier = Modifier.fillMaxWidth()) { Text("عرض طلب توضيحي") }
                    }
                }
            }
        }
        item { MetricCard("رحلات اليوم", "0", "الأرباح", "0 دج") }
    }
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
private fun ActivityScreen(modifier: Modifier = Modifier, activeRide: Boolean) {
    Column(modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("نشاطي", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Dark)
        if (activeRide) {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("طلب رحلة تجريبي", fontWeight = FontWeight.Bold, color = Brand)
                    Text("تم حفظ الطلب محلياً على هذا الجهاز.")
                }
            }
        } else {
            EmptyState(Icons.Default.ReceiptLong, "لا توجد رحلات أو طلبات بعد", "ستظهر هنا الرحلات والطلبات بعد ربط الحساب والخادم.")
        }
    }
}

@Composable
private fun ServicesScreen(modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    val services = listOf(
        Triple("النقل داخل المدينة", "حجز سيارة والتنقل اليومي", Icons.Default.LocalTaxi),
        Triple("بين المدن", "البحث عن رحلات بين الولايات", Icons.Default.DirectionsBus),
        Triple("توصيل الطرود", "إرسال واستلام الطرود", Icons.Default.LocalShipping),
        Triple("المتاجر", "تصفح المنتجات والطلب", Icons.Default.ShoppingBag),
        Triple("المحفظة", "الرصيد والمعاملات", Icons.Default.AccountBalanceWallet),
        Triple("الدعم", "المساعدة ومتابعة الشكاوى", Icons.Default.SupportAgent)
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
private fun AccountScreen(modifier: Modifier = Modifier, driverMode: Boolean, onDriverMode: (Boolean) -> Unit, onOpenSettings: () -> Unit) {
    Column(modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("الحساب", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Dark)
        Card(shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("حساب تجريبي", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("لم يتم تفعيل التسجيل برقم الهاتف أو التحقق عبر SMS بعد.", color = Muted, fontSize = 12.sp)
            }
        }
        Card(shape = RoundedCornerShape(18.dp)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("وضع السائق", fontWeight = FontWeight.Bold)
                    Text("التبديل محلي فقط حتى إعداد حساب السائق", color = Muted, fontSize = 11.sp)
                }
                Switch(checked = driverMode, onCheckedChange = onDriverMode)
            }
        }
        Card(onClick = onOpenSettings, shape = RoundedCornerShape(14.dp)) {
            Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Settings, null, tint = Brand)
                Spacer(Modifier.width(10.dp))
                Text("الإعدادات", modifier = Modifier.weight(1f), color = Dark, fontWeight = FontWeight.Bold)
                Icon(Icons.Default.ChevronRight, null, tint = Muted)
            }
        }
        listOf("العناوين المحفوظة", "وسائل الدفع", "الإشعارات", "المساعدة", "الشروط والخصوصية").forEach { label ->
            Card(shape = RoundedCornerShape(14.dp)) {
                Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, modifier = Modifier.weight(1f), color = Dark)
                    Icon(Icons.Default.ChevronRight, null, tint = Muted)
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(modifier: Modifier = Modifier) {
    var notifications by remember { mutableStateOf(true) }
    var rideUpdates by remember { mutableStateOf(true) }
    var smsUpdates by remember { mutableStateOf(false) }
    var language by remember { mutableStateOf("العربية") }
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
