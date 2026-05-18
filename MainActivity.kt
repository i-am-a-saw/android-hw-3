package com.example.ansroid3app

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.LruCache
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Кэш для изображений, чтобы они не моргали при пролистывании списка
object ImageCache {
    private val maxMemory = (Runtime.getRuntime().maxMemory() / 1024).toInt()
    private val cacheSize = maxMemory / 8

    val memoryCache = object : LruCache<String, ImageBitmap>(cacheSize) {
        override fun sizeOf(key: String, bitmap: ImageBitmap): Int {
            return (bitmap.width * bitmap.height * 4) / 1024
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Скрываем стандартный верхний заголовок приложения
        actionBar?.hide()

        setContent {
            MaterialTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    NewsFeedLayout()
                }
            }
        }
    }
}

data class ArticleData(
    val headline: String,
    val description: String,
    val sourceUrl: String,
    val posterUrl: String,
    val writer: String,
    val publishTime: String
)

@Composable
fun NewsFeedLayout() {
    val coroutineScope = rememberCoroutineScope()

    // Теперь по умолчанию открывается technology
    var currentCategory by remember { mutableStateOf("technology") }
    var articleList by remember { mutableStateOf<List<ArticleData>>(emptyList()) }
    var isFetching by remember { mutableStateOf(false) }
    var hasError by remember { mutableStateOf(false) }

    // Убрали "news" из списка
    val categories = listOf("technology", "sports", "entertainment", "science", "business")

    LaunchedEffect(currentCategory) {
        coroutineScope.launch {
            isFetching = true
            hasError = false
            val results = fetchNewsFromReddit(currentCategory)
            if (results.isEmpty()) {
                hasError = true
            } else {
                articleList = results
            }
            isFetching = false
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CategorySelector(
            topics = categories,
            selectedTopic = currentCategory,
            onTopicSelected = { currentCategory = it }
        )

        if (isFetching) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (hasError) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Не удалось загрузить новости. Проверьте интернет.", color = Color.Gray)
            }
        } else {
            NewsContentList(data = articleList)
        }
    }
}

@Composable
fun CategorySelector(topics: List<String>, selectedTopic: String, onTopicSelected: (String) -> Unit) {
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(topics) { topic ->
            val isSelected = topic == selectedTopic
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.LightGray)
                    .clickable { onTopicSelected(topic) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = topic.replaceFirstChar { it.uppercase() },
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else Color.Black,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun NewsContentList(data: List<ArticleData>) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(data) { item ->
            ArticleEntry(entry = item)
        }
    }
}

@Composable
fun ArticleEntry(entry: ArticleData) {
    val ctx = LocalContext.current

    Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                try {
                    CustomTabsIntent.Builder().build().launchUrl(ctx, Uri.parse(entry.sourceUrl))
                } catch (e: Exception) {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(entry.sourceUrl)))
                }
            }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {

            var imageBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
            var loadAttempted by remember { mutableStateOf(false) }

            LaunchedEffect(entry.posterUrl) {
                if (entry.posterUrl.isNotBlank()) {
                    imageBitmap = loadNetworkImage(entry.posterUrl)
                }
                loadAttempted = true
            }

            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap!!,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (entry.posterUrl.isBlank()) 100.dp else 180.dp)
                        .background(Color.LightGray.copy(alpha = 0.3f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!loadAttempted) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    } else {
                        Text("Нет фото", color = Color.Gray, fontSize = 14.sp)
                    }
                }
            }

            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = entry.headline,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = entry.writer,
                        fontSize = 12.sp,
                        color = Color.Gray,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = entry.publishTime,
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }

                if (entry.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = entry.description,
                        fontSize = 14.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

suspend fun fetchNewsFromReddit(category: String): List<ArticleData> = withContext(Dispatchers.IO) {
    val results = mutableListOf<ArticleData>()
    try {
        val endpoint = "https://www.reddit.com/r/$category/hot.json?limit=40"
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36")
        connection.connectTimeout = 8000
        connection.readTimeout = 8000

        val jsonString = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()

        val jsonArray = JSONObject(jsonString).getJSONObject("data").getJSONArray("children")
        val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())

        for (i in 0 until jsonArray.length()) {
            val element = jsonArray.getJSONObject(i).getJSONObject("data")

            if (element.optBoolean("stickied", false)) continue

            var imageUrl = ""

            val preview = element.optJSONObject("preview")
            if (preview != null) {
                val images = preview.optJSONArray("images")
                if (images != null && images.length() > 0) {
                    val source = images.getJSONObject(0).optJSONObject("source")
                    if (source != null) {
                        imageUrl = source.optString("url", "")
                    }
                }
            }

            if (imageUrl.isBlank()) {
                val thumb = element.optString("thumbnail", "")
                if (thumb.startsWith("http")) {
                    imageUrl = thumb
                }
            }

            if (imageUrl.isBlank()) {
                val fullUrl = element.optString("url", "")
                if (fullUrl.endsWith(".jpg") || fullUrl.endsWith(".png") || fullUrl.endsWith(".jpeg")) {
                    imageUrl = fullUrl
                }
            }

            if (imageUrl.isNotBlank()) {
                imageUrl = imageUrl.replace("&amp;", "&")
            }

            val timeStamp = element.optLong("created_utc", 0L)
            val dateFormatted = if (timeStamp > 0) dateFormat.format(Date(timeStamp * 1000)) else ""

            results.add(
                ArticleData(
                    headline = element.optString("title", "Без заголовка"),
                    description = element.optString("selftext", "").take(150),
                    sourceUrl = "https://www.reddit.com" + element.optString("permalink", ""),
                    posterUrl = imageUrl,
                    writer = element.optString("author", "Аноним"),
                    publishTime = dateFormatted
                )
            )

            if (results.size >= 30) break
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return@withContext results
}

suspend fun loadNetworkImage(link: String): ImageBitmap? = withContext(Dispatchers.IO) {
    if (link.isBlank()) return@withContext null
    ImageCache.memoryCache.get(link)?.let { return@withContext it }

    try {
        val connection = URL(link).openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
        connection.doInput = true
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.connect()

        if (connection.responseCode != 200) {
            connection.disconnect()
            return@withContext null
        }

        val inputStream = connection.inputStream
        val bitmap = BitmapFactory.decodeStream(inputStream)
        connection.disconnect()

        val imageBitmap = bitmap?.asImageBitmap()
        if (imageBitmap != null) {
            ImageCache.memoryCache.put(link, imageBitmap)
        }
        imageBitmap
    } catch (e: Exception) {
        null
    }
}