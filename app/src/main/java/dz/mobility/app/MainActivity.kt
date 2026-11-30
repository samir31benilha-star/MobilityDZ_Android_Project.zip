package dz.mobility.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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

private val Brand = Color(0xFF009879)
private val Dark = Color(0xFF17232D)
private val Bg = Color(0xFFF3F6F5)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MobilityApp() }
    }
}

@Composable
private fun MobilityApp() {
    var tab by remember { mutableIntStateOf(0) }
    MaterialTheme(colorScheme = lightColorScheme(primary = Brand, background = Bg)) {
        Scaffold(containerColor = Bg, bottomBar = {
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("الرئيسية") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.ReceiptLong, null) }, label = { Text("طلباتي") })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Default.Person, null) }, label = { Text("حسابي") })
            }
        }) { pad ->
            when (tab) {
                0 -> Home(Modifier.padding(pad))
                1 -> Info("طلباتي", "ستظهر هنا الرحلات والطلبات السابقة.", Modifier.padding(pad))
                else -> Info("حسابي", "الملف الشخصي والإعدادات والمساعدة.", Modifier.padding(pad))
            }
        }
    }
}

@Composable
private fun Home(modifier: Modifier = Modifier) {
    var pickup by remember { mutableStateOf("موقعي الحالي") }
    var destination by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("اقتصادي") }
    var requested by remember { mutableStateOf(false) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column { Text("مرحباً بك", color = Dark, fontSize = 25.sp, fontWeight = FontWeight.Bold); Text("تنقّل بسهولة داخل الجزائر", color = Color.Gray) }
                Icon(Icons.Default.NotificationsNone, contentDescription = "الإشعارات", tint = Dark)
            }
        }
        item {
            Surface(color = Dark, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("إلى أين تريد الذهاب؟", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = pickup, onValueChange = { pickup = it }, label = { Text("نقطة الانطلاق") }, leadingIcon = { Icon(Icons.Default.MyLocation, null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = destination, onValueChange = { destination = it; requested = false }, label = { Text("الوجهة") }, leadingIcon = { Icon(Icons.Default.Place, null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        item {
            Text("نوع الرحلة", color = Dark, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("اقتصادي", "مريح", "عائلي").forEach { FilterChip(selected = category == it, onClick = { category = it }, label = { Text(it) }) }
            }
        }
        item {
            Button(onClick = { requested = true }, enabled = destination.isNotBlank(), modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.Search, null); Spacer(Modifier.width(8.dp)); Text("البحث عن سيارة")
            }
        }
        if (requested) item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE3F4EE))) {
                Column(Modifier.padding(14.dp)) {
                    Text("تم إنشاء طلب تجريبي", color = Brand, fontWeight = FontWeight.Bold)
                    Text("من: $pickup"); Text("إلى: $destination"); Text("الفئة: $category")
                    Text("هذه نسخة أولية؛ لا يوجد اتصال فعلي بسائق أو تسعير مباشر.")
                }
            }
        }
        item {
            Text("خدمات إضافية", color = Dark, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Service("توصيل", Icons.Default.LocalShipping, Modifier.weight(1f))
                Service("تسوّق", Icons.Default.ShoppingBag, Modifier.weight(1f))
                Service("بين المدن", Icons.Default.DirectionsBus, Modifier.weight(1f))
            }
        }
        item { Text("Mobility DZ — نموذج أولي مستقل", color = Color.Gray, fontSize = 12.sp) }
    }
}

@Composable
private fun Service(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = Brand, modifier = Modifier.size(26.dp)); Spacer(Modifier.height(6.dp)); Text(label, color = Dark)
        }
    }
}

@Composable
private fun Info(title: String, body: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Dark); Text(body, color = Color.Gray)
    }
}
