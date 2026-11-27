package com.doai.code

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val BACKEND_URL = "https://YOUR_BACKEND_DOMAIN"
private const val SUPABASE_URL = "https://YOUR_PROJECT.supabase.co"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DoAiCodeApp(intent?.data) }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
}

data class ChatMessage(val role: String, val text: String)

@Composable
fun DoAiCodeApp(callbackUri: Uri?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val messages = remember { mutableStateListOf(ChatMessage("assistant", "Xin chào! Tôi là Đô AI Code. Bạn muốn xây dựng gì hôm nay?")) }
    var prompt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var accessToken by remember { mutableStateOf<String?>(null) }
    var lastAnswer by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(callbackUri) {
        callbackUri?.fragment?.let { fragment ->
            val token = fragment.split("&").firstOrNull { it.startsWith("access_token=") }
                ?.substringAfter("=")
            if (!token.isNullOrBlank()) accessToken = Uri.decode(token)
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null && lastAnswer.isNotBlank()) {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(lastAnswer) }
        }
    }

    val bg = Brush.verticalGradient(listOf(Color(0xFF071426), Color(0xFF10102D), Color(0xFF080B18)))
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF43C7FF), secondary = Color(0xFF9B72FF),
        background = Color(0xFF080B18), surface = Color(0xFF121A30)
    )) {
        Column(Modifier.fillMaxSize().background(bg).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("ĐÔ AI CODE", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                    Text("GEMINI × OPENAI", color = Color(0xFF8B9CC7), style = MaterialTheme.typography.labelSmall)
                }
                Text(if (accessToken == null) "Chưa đăng nhập" else "Đã kết nối",
                    color = if (accessToken == null) Color(0xFFFFC56B) else Color(0xFF62E6B0))
            }
            Spacer(Modifier.height(12.dp))
            if (accessToken == null) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF151D36))) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Đăng nhập tài khoản", color = Color.White, fontWeight = FontWeight.Bold)
                        listOf("Google" to "google", "Facebook" to "facebook", "GitHub" to "github").forEach { (label, provider) ->
                            OutlinedButton(onClick = {
                                val url = "$SUPABASE_URL/auth/v1/authorize?provider=$provider&redirect_to=doaicode%3A%2F%2Fauth%2Fcallback"
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }, modifier = Modifier.fillMaxWidth()) { Text("Tiếp tục với $label") }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(messages) { msg ->
                    val user = msg.role == "user"
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
                        Surface(
                            color = if (user) Color(0xFF263C72) else Color(0xFF17223A),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(0.92f)
                        ) {
                            Text(msg.text, color = Color(0xFFEAF1FF), modifier = Modifier.padding(13.dp))
                        }
                    }
                }
                if (busy) item { Text("Đô AI Code đang viết...", color = Color(0xFF69D5FF)) }
            }
            error?.let { Text(it, color = Color(0xFFFF8C8C)) }
            if (lastAnswer.isNotBlank()) {
                TextButton(onClick = { saveLauncher.launch("do-ai-code-output.txt") }) {
                    Text("Xuất câu trả lời thành TXT", color = Color(0xFF73D9FF))
                }
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = prompt, onValueChange = { prompt = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Mô tả code, web, app hoặc script...") },
                    maxLines = 5,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF55CFFF), unfocusedBorderColor = Color(0xFF485477)
                    )
                )
                Button(enabled = prompt.isNotBlank() && !busy, onClick = {
                    val question = prompt.trim()
                    prompt = ""
                    messages.add(ChatMessage("user", question))
                    busy = true; error = null
                    scope.launch {
                        try {
                            val answer = withContext(Dispatchers.IO) { callBackend(question, accessToken) }
                            lastAnswer = answer
                            messages.add(ChatMessage("assistant", answer))
                        } catch (e: Exception) {
                            error = "Lỗi kết nối: ${e.message ?: "Không rõ nguyên nhân"}"
                        } finally { busy = false }
                    }
                }) { Text("Gửi") }
            }
        }
    }
}

private fun callBackend(prompt: String, token: String?): String {
    require(!BACKEND_URL.contains("YOUR_BACKEND")) { "Chưa cấu hình BACKEND_URL trong MainActivity.kt" }
    val client = OkHttpClient.Builder().callTimeout(120, TimeUnit.SECONDS).build()
    val json = JSONObject().put("prompt", prompt).put("provider", "auto")
    val builder = Request.Builder()
        .url("$BACKEND_URL/api/chat")
        .post(json.toString().toRequestBody("application/json".toMediaType()))
    if (token != null) builder.header("Authorization", "Bearer $token")
    client.newCall(builder.build()).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) error("HTTP ${response.code}: $body")
        return JSONObject(body).optString("answer", "AI không trả về nội dung.")
    }
}
