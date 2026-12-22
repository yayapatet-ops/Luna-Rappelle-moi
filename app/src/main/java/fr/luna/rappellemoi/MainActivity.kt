package fr.luna.rappellemoi

import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Entity(tableName = "memories")
data class Memory(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String, val details: String, val category: String = "Personnel", val createdAt: Long = System.currentTimeMillis())
@Dao interface MemoryDao {
 @Query("SELECT * FROM memories ORDER BY createdAt DESC") suspend fun all(): List<Memory>
 @Insert suspend fun insert(memory: Memory)
}
@Database(entities = [Memory::class], version = 1, exportSchema = false)
abstract class LunaDatabase : RoomDatabase() { abstract fun memoryDao(): MemoryDao }

class MainActivity : ComponentActivity() {
 private val database by lazy { Room.databaseBuilder(applicationContext, LunaDatabase::class.java, "luna-memories.db").build() }
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  purgeLegacyGeminiKey()
  setContent {
   LunaApp(
    loadMemories = { database.memoryDao().all() },
    searchMemories = { query -> findRelevantMemories(query, database.memoryDao().all()) },
    saveMemory = { title, details -> database.memoryDao().insert(Memory(title = title, details = details)) },
    readServerUrl = { getSharedPreferences("luna_secure", MODE_PRIVATE).getString("server_url", "") ?: "" },
    saveServerUrl = { getSharedPreferences("luna_secure", MODE_PRIVATE).edit().putString("server_url", it).apply() },
    readAccessToken = { readEncryptedAccessToken() },
    saveAccessToken = { saveEncryptedAccessToken(it) },
    askOpenAI = { serverUrl, token, question -> askLunaServer(serverUrl, token, question) }
   )
  }
 }
 private fun purgeLegacyGeminiKey() {
  try {
   val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
   if (store.containsAlias("luna_gemini_api_key")) store.deleteEntry("luna_gemini_api_key")
  } catch (_: Exception) { }
  getSharedPreferences("luna_secure", MODE_PRIVATE).edit().remove("api_iv").remove("api_data").apply()
 }
 private fun getOrCreateSecretKey(): SecretKey {
  val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
  val alias = "luna_access_token_key"
  val existing = store.getKey(alias, null) as? SecretKey
  if (existing != null) return existing
  val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
  generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
   .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build())
  return generator.generateKey()
 }
 private fun saveEncryptedAccessToken(value: String) {
  val prefs = getSharedPreferences("luna_secure", MODE_PRIVATE)
  if (value.isBlank()) {
   prefs.edit().remove("access_iv").remove("access_data").remove("api_iv").remove("api_data").apply()
   return
  }
  val cipher = Cipher.getInstance("AES/GCM/NoPadding")
  cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
  val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
  prefs.edit().putString("access_iv", Base64.getEncoder().encodeToString(cipher.iv))
   .putString("access_data", Base64.getEncoder().encodeToString(encrypted))
   .remove("api_iv").remove("api_data").apply()
 }
 private fun readEncryptedAccessToken(): String {
  val prefs = getSharedPreferences("luna_secure", MODE_PRIVATE)
  val iv = prefs.getString("access_iv", null) ?: return ""
  val data = prefs.getString("access_data", null) ?: return ""
  return try {
   val cipher = Cipher.getInstance("AES/GCM/NoPadding")
   cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(128, Base64.getDecoder().decode(iv)))
   String(cipher.doFinal(Base64.getDecoder().decode(data)), Charsets.UTF_8)
  } catch (_: Exception) { "" }
 }
}

private val Night = Color(0xFF100D1C)
private val Panel = Color(0xFF211A35)
private val Violet = Color(0xFFB99AFF)
private val Lilac = Color(0xFFE2D5FF)
private val Muted = Color(0xFFB8ADC9)

data class ChatMessage(val text: String, val fromUser: Boolean, val source: String = "")

@Composable
fun LunaApp(
 loadMemories: suspend () -> List<Memory>,
 searchMemories: suspend (String) -> List<Memory>,
 saveMemory: suspend (String, String) -> Unit,
 readServerUrl: () -> String,
 saveServerUrl: (String) -> Unit,
 readAccessToken: () -> String,
 saveAccessToken: (String) -> Unit,
 askOpenAI: suspend (String, String, String) -> String
) {
 var memories by remember { mutableStateOf<List<Memory>>(emptyList()) }
 var query by remember { mutableStateOf("") }
 var chatInput by remember { mutableStateOf("") }
 var messages by remember { mutableStateOf(listOf(ChatMessage("Coucou ! Je suis là. Pose-moi une question, ou demande-moi de retrouver un souvenir. 🌙", false, "LUNA"))) }
 var showAdd by remember { mutableStateOf(false) }
 var showSettings by remember { mutableStateOf(false) }
 var showChat by remember { mutableStateOf(true) }
 var title by remember { mutableStateOf("") }
 var details by remember { mutableStateOf("") }
 var serverUrlInput by remember { mutableStateOf(readServerUrl()) }
 var accessTokenInput by remember { mutableStateOf(readAccessToken()) }
 var hasServerConfig by remember { mutableStateOf(readServerUrl().isNotBlank() && readAccessToken().isNotBlank()) }
 var busy by remember { mutableStateOf(false) }
 var notice by remember { mutableStateOf("Tes souvenirs restent sur ton téléphone.") }
 val scope = rememberCoroutineScope()
 LaunchedEffect(Unit) { memories = loadMemories() }
 LaunchedEffect(query) { if (!showChat) memories = if (query.isBlank()) loadMemories() else searchMemories(query.trim()) }
 MaterialTheme(colorScheme = darkColorScheme(primary = Violet, secondary = Lilac, background = Night, surface = Panel, onBackground = Lilac, onSurface = Lilac)) {
  Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF171127), Night, Color(0xFF0B0A13))))) {
   Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
     Box(Modifier.size(48.dp).background(Color(0xFF30234B), CircleShape), contentAlignment = Alignment.Center) { Text("☾", color = Violet, fontSize = 30.sp) }
     Spacer(Modifier.width(12.dp))
     Column(Modifier.weight(1f)) { Text("Luna", color = Lilac, fontSize = 27.sp, fontWeight = FontWeight.SemiBold); Text("RAPPELLE-MOI", color = Muted, fontSize = 10.sp, letterSpacing = 3.sp) }
     IconButton(onClick = { serverUrlInput = readServerUrl(); accessTokenInput = readAccessToken(); showSettings = true }) { Icon(Icons.Default.Settings, contentDescription = "Réglages", tint = Violet) }
    }
    Spacer(Modifier.height(18.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
     FilterChip(selected = showChat, onClick = { showChat = true }, label = { Text("Discussion") })
     FilterChip(selected = !showChat, onClick = { showChat = false; scope.launch { memories = loadMemories() } }, label = { Text("Mes souvenirs") })
    }
    Spacer(Modifier.height(14.dp))
    if (showChat) {
     Text("Bonsoir ✨", color = Lilac, fontSize = 23.sp, fontWeight = FontWeight.Medium)
     Text("On parle de quoi aujourd’hui ?", color = Muted, fontSize = 14.sp)
     Spacer(Modifier.height(12.dp))
     LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      items(messages) { message ->
       Column(Modifier.fillMaxWidth(), horizontalAlignment = if (message.fromUser) Alignment.End else Alignment.Start) {
        if (message.source.isNotBlank()) Text(message.source, color = Violet, fontSize = 10.sp, letterSpacing = 1.2.sp)
        Box(Modifier.widthIn(max = 320.dp).background(if (message.fromUser) Color(0xFF493568) else Panel, RoundedCornerShape(17.dp)).padding(14.dp)) {
         Text(message.text, color = Lilac, fontSize = 14.sp)
        }
       }
      }
      if (busy) item { Text("Luna réfléchit… ✨", color = Violet, fontSize = 13.sp) }
     }
     Spacer(Modifier.height(10.dp))
     Row(verticalAlignment = Alignment.CenterVertically) {
      OutlinedTextField(value = chatInput, onValueChange = { chatInput = it }, modifier = Modifier.weight(1f), placeholder = { Text("Écris à Luna…", color = Muted) }, shape = RoundedCornerShape(18.dp), maxLines = 4, colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Violet, unfocusedBorderColor = Color(0xFF51436A), focusedTextColor = Lilac, unfocusedTextColor = Lilac, cursorColor = Violet))
      Spacer(Modifier.width(8.dp))
      IconButton(enabled = chatInput.isNotBlank() && !busy, onClick = {
       val question = chatInput.trim()
       chatInput = ""
       messages = messages + ChatMessage(question, true)
       busy = true
       scope.launch {
        try {
         val local = searchMemories(question)
         if (local.isNotEmpty()) {
          val answer = local.take(3).joinToString("\n\n") { "• ${it.title}\n${it.details}" }
          messages = messages + ChatMessage(answer, false, "SOUVENIR LOCAL · NON ENVOYÉ À L’IA")
         } else if (looksLikePersonalRecallQuestion(question)) {
          messages = messages + ChatMessage("Je n’ai pas trouvé ce souvenir dans ton carnet. Je ne transmets pas cette question au serveur IA, car elle semble concerner une information personnelle. Tu peux ajouter le souvenir ou reformuler ta demande sans donnée personnelle.", false, "RECHERCHE PERSONNELLE · RESTÉE SUR LE TÉLÉPHONE")
         } else {
          val serverUrl = readServerUrl()
          val token = readAccessToken()
          if (serverUrl.isBlank() || token.isBlank()) {
           messages = messages + ChatMessage("Je n’ai trouvé aucun souvenir correspondant. Le serveur sécurisé de Luna n’est pas encore configuré. Termine sa mise en place dans les réglages (⚙️). Tes souvenirs restent sur ce téléphone.", false, "MÉMOIRE LOCALE")
          } else {
           val answer = withTimeout(25000) { withContext(Dispatchers.IO) { askOpenAI(serverUrl, token, question) } }
           messages = messages + ChatMessage(answer, false, "RÉPONSE DE LUNA · OPENAI")
          }
         }
        } catch (e: TimeoutCancellationException) {
          messages = messages + ChatMessage("Le serveur IA met trop de temps à répondre. J’ai arrêté la tentative. Réessaie dans un instant.", false, "OPENAI · DÉLAI MAXIMAL DE 25 SECONDES")
        } catch (e: Exception) {
         val raw = e.message ?: "erreur inconnue"
         val diagnostic = when {
           e is java.net.SocketTimeoutException -> "La connexion a dépassé le délai réseau."
           e is java.net.UnknownHostException -> "Le téléphone ne parvient pas à joindre le serveur. Vérifie Internet ou la configuration."
           e is javax.net.ssl.SSLException -> "La connexion sécurisée au serveur a échoué."
           raw.contains("high demand", ignoreCase = true) || raw.contains("overloaded", ignoreCase = true) || raw.contains("503") || raw.contains("429") -> "Le service IA est très sollicité ou temporairement indisponible. Réessaie plus tard."
           else -> "${e.javaClass.simpleName} : $raw"
          }
          messages = messages + ChatMessage("Je n’arrive pas à obtenir une réponse de Luna. $diagnostic", false, "DIAGNOSTIC CONNEXION IA")
        }
        busy = false
       }
      }) { Icon(Icons.Default.Send, contentDescription = "Envoyer", tint = Violet) }
     }
     Spacer(Modifier.height(6.dp))
     Text("Les souvenirs sont recherchés d’abord sur ton téléphone. Seule ta question générale est envoyée au serveur OpenAI si aucun souvenir ne correspond.", color = Muted, fontSize = 10.sp)
    } else {
     OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Chercher dans mes souvenirs…", color = Muted) }, leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Rechercher", tint = Violet) }, singleLine = true, shape = RoundedCornerShape(18.dp), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Violet, unfocusedBorderColor = Color(0xFF51436A), focusedTextColor = Lilac, unfocusedTextColor = Lilac, cursorColor = Violet))
     Spacer(Modifier.height(18.dp))
     Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text("MES SOUVENIRS", color = Violet, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
      Spacer(Modifier.weight(1f)); Text("${memories.size}", color = Muted, fontSize = 12.sp)
     }
     Spacer(Modifier.height(10.dp))
     if (memories.isEmpty()) {
      Column(Modifier.fillMaxWidth().padding(top = 25.dp).background(Panel, RoundedCornerShape(22.dp)).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
       Text("✧", color = Violet, fontSize = 34.sp)
       Text(if (query.isBlank()) "Ton carnet est encore tout neuf" else "Aucun souvenir trouvé", color = Lilac, fontWeight = FontWeight.Medium)
       Text("Ajoutons ensemble tes petites mémoires.", color = Muted, fontSize = 13.sp)
      }
     } else {
      LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
       items(memories, key = { it.id }) { memory ->
        Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(16.dp)) {
         Text(memory.title, color = Lilac, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
         Spacer(Modifier.height(5.dp)); Text(memory.details, color = Muted, fontSize = 14.sp)
         Spacer(Modifier.height(8.dp)); Text(memory.category.uppercase(), color = Violet, fontSize = 10.sp, letterSpacing = 1.5.sp)
        }
       }
      }
     }
     Spacer(Modifier.weight(1f))
     Text(notice, color = Muted, fontSize = 11.sp)
     Spacer(Modifier.height(10.dp))
     Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8F6BCB), contentColor = Color.White)) {
      Icon(Icons.Default.Add, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Ajouter un souvenir", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
     }
    }
   }
   if (showAdd) {
    AlertDialog(onDismissRequest = { showAdd = false }, containerColor = Panel, title = { Text("Un nouveau souvenir 🌙", color = Lilac) }, text = {
     Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Titre") }, singleLine = true)
      OutlinedTextField(value = details, onValueChange = { details = it }, label = { Text("Détail à retenir") }, minLines = 3)
     }
    }, confirmButton = {
     TextButton(onClick = {
      if (title.isNotBlank() && details.isNotBlank()) scope.launch {
       saveMemory(title.trim(), details.trim()); memories = loadMemories()
       title = ""; details = ""; showAdd = false; notice = "Souvenir enregistré sur cet appareil 💜"
      }
     }) { Text("Enregistrer", color = Violet) }
    }, dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Annuler", color = Muted) } })
   }
   if (showSettings) {
    AlertDialog(onDismissRequest = { showSettings = false }, containerColor = Panel, title = { Text("Réglages de Luna 🌙", color = Lilac) }, text = {
     Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Adresse du serveur Luna", color = Violet, fontWeight = FontWeight.SemiBold)
      OutlinedTextField(value = serverUrlInput, onValueChange = { serverUrlInput = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("https://ton-serveur.workers.dev") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
      Text("Code d’accès du serveur", color = Violet, fontWeight = FontWeight.SemiBold)
      OutlinedTextField(value = accessTokenInput, onValueChange = { accessTokenInput = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Code secret du serveur") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
      Text("Le code d’accès est chiffré sur cet appareil. La clé OpenAI reste uniquement sur le serveur, jamais dans l’application. Les souvenirs personnels ne sont pas envoyés à l’IA.", color = Muted, fontSize = 11.sp)
      Text(if (hasServerConfig) "Serveur configuré sur cet appareil." else "Serveur non configuré.", color = if (hasServerConfig) Violet else Muted, fontSize = 12.sp)
     }
    }, confirmButton = {
     TextButton(onClick = {
      saveServerUrl(serverUrlInput.trim().trimEnd('/')); saveAccessToken(accessTokenInput.trim())
      hasServerConfig = serverUrlInput.isNotBlank() && accessTokenInput.isNotBlank(); showSettings = false
     }) { Text("Enregistrer", color = Violet) }
    }, dismissButton = {
     TextButton(onClick = {
      serverUrlInput = ""; accessTokenInput = ""; saveServerUrl(""); saveAccessToken(""); hasServerConfig = false; showSettings = false
     }) { Text("Effacer la configuration", color = Muted) }
    })
   }
  }
 }
}

private suspend fun askLunaServer(serverUrl: String, accessToken: String, question: String): String {
 val base = serverUrl.trim().trimEnd('/')
 if (!base.startsWith("https://")) throw IllegalArgumentException("L’adresse du serveur doit commencer par https://")
 val endpoint = URL("$base/chat")
 val connection = (endpoint.openConnection() as HttpURLConnection).apply {
  requestMethod = "POST"; connectTimeout = 5000; readTimeout = 20000; doOutput = true
  setRequestProperty("Content-Type", "application/json")
  setRequestProperty("Authorization", "Bearer $accessToken")
 }
 try {
  val body = JSONObject().put("question", question)
  connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
  val status = connection.responseCode
  val stream = if (status in 200..299) connection.inputStream else connection.errorStream
  val response = stream?.bufferedReader()?.use { it.readText() } ?: ""
  val json = JSONObject(response.ifBlank { "{}" })
  if (status !in 200..299) {
   val message = json.optString("error", "Erreur HTTP $status")
   throw IllegalStateException(message)
  }
  val answer = json.optString("answer", "").trim()
  if (answer.isBlank()) throw IllegalStateException("Le serveur n’a pas renvoyé de réponse.")
  return answer
 } finally { connection.disconnect() }
}

private fun looksLikePersonalRecallQuestion(value: String): Boolean {
 val q = " " + normalizeSearch(value) + " "
 val markers = listOf(" mon ", " ma ", " mes ", " notre ", " nos ", " chez moi ", " ou ai je ", " ou est ", " ou sont ", " quand est ", " quelle date ", " anniversaire de ma ", " date de ma ", " mon passeport ")
 return markers.any { q.contains(it) }
}

private fun normalizeSearch(value: String): String {
 val noAccents = Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
 return noAccents.replace("'", " ").replace("’", " ").replace("-", " ").replace(Regex("[^a-z0-9 ]"), " ").replace(Regex(" +"), " ").trim()
}
private val semanticGroups = listOf(
 setOf("anniversaire", "anniversaires", "naissance", "ne", "nee", "date", "bougie", "feter", "fete"),
 setOf("cherie", "chere", "compagne", "conjointe", "partenaire", "femme", "amoureuse", "copine", "epouse"),
 setOf("ami", "amie", "copain", "copine", "collegue", "famille", "frere", "soeur", "mere", "pere"),
 setOf("adresse", "habite", "domicile", "maison", "appartement", "lieu"),
 setOf("telephone", "portable", "numero", "mobile"),
 setOf("achat", "achete", "commande", "prix", "facture", "paye"),
 setOf("rendez", "rdv", "reservation", "meeting", "reunion"),
 setOf("recette", "cuisine", "ingredient", "plat", "manger")
)
private val searchStopWords = setOf("de","du","des","la","le","les","un","une","ma","mon","mes","a","au","aux","et","en","pour","dans","sur","l","quel","quelle","quels","quelles","est","sont","cest","ce","cet","cette","ces","que","qui","quoi","quand","comment","combien","ou","je","tu","il","elle","on","nous","vous","ils","elles","me","te","se","son","sa","ses","leur","leurs","dois","doit","retenir","rappelle","rappeler","souvenir","souvenirs","trouver","donne","moi","dis","dit","aura","aurait","sera","serait","peux","peut","pourrais","avoir","faire","fait","environ")
private fun findRelevantMemories(query: String, memories: List<Memory>): List<Memory> {
 val queryWords = normalizeSearch(query).split(" ").filter { it.length > 1 && it !in searchStopWords && !it.all(Char::isDigit) }
 if (queryWords.isEmpty()) return emptyList()
 val groups = queryWords.map { word -> semanticGroups.firstOrNull { word in it } ?: setOf(word) }.distinct()
 return memories.mapNotNull { memory ->
  val words = normalizeSearch(memory.title + " " + memory.details).split(" ").toSet()
  var score = 0; var matched = 0
  groups.forEach { group ->
   val direct = group.any { candidate -> words.any { it == candidate || (candidate.length >= 5 && it.startsWith(candidate.take(5))) } }
   if (direct) { score += 3; matched++ } else if (group.any { candidate -> words.any { it.contains(candidate) || (candidate.contains(it) && it.length >= 5) } }) { score++; matched++ }
  }
  val required = if (groups.size <= 2) groups.size else (groups.size * 2 + 2) / 3
  if (matched >= required) memory to score else null
 }.sortedByDescending { it.second }.map { it.first }
}
