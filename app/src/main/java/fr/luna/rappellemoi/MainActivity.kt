package fr.luna.rappellemoi

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.*
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale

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
  setContent {
   LunaApp({ database.memoryDao().all() }, { query ->
    val allMemories = database.memoryDao().all()
    findRelevantMemories(query, allMemories)
   }) { title, details ->
    database.memoryDao().insert(Memory(title = title, details = details))
   }
  }
 }
}
private val Night = Color(0xFF100D1C)
private val Panel = Color(0xFF211A35)
private val Violet = Color(0xFFB99AFF)
private val Lilac = Color(0xFFE2D5FF)
private val Muted = Color(0xFFB8ADC9)

@Composable
fun LunaApp(loadMemories: suspend () -> List<Memory>, searchMemories: suspend (String) -> List<Memory>, saveMemory: suspend (String, String) -> Unit) {
 var memories by remember { mutableStateOf<List<Memory>>(emptyList()) }
 var query by remember { mutableStateOf("") }
 var showAdd by remember { mutableStateOf(false) }
 var title by remember { mutableStateOf("") }
 var details by remember { mutableStateOf("") }
 var notice by remember { mutableStateOf("Tes souvenirs restent sur ton téléphone.") }
 val scope = rememberCoroutineScope()
 LaunchedEffect(Unit) { memories = loadMemories() }
 LaunchedEffect(query) { memories = if (query.isBlank()) loadMemories() else searchMemories(query.trim()) }
 MaterialTheme(colorScheme = darkColorScheme(primary = Violet, secondary = Lilac, background = Night, surface = Panel, onBackground = Lilac, onSurface = Lilac)) {
  Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF171127), Night, Color(0xFF0B0A13))))) {
   Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 24.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
     Box(Modifier.size(52.dp).background(Color(0xFF30234B), CircleShape), contentAlignment = Alignment.Center) { Text("☾", color = Violet, fontSize = 32.sp) }
     Spacer(Modifier.width(14.dp))
     Column { Text("Luna", color = Lilac, fontSize = 29.sp, fontWeight = FontWeight.SemiBold); Text("RAPPELLE-MOI", color = Muted, fontSize = 11.sp, letterSpacing = 3.sp) }
    }
    Spacer(Modifier.height(30.dp))
    Text("Bonsoir ✨", color = Lilac, fontSize = 25.sp, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(5.dp))
    Text("Qu’aimerais-tu retrouver aujourd’hui ?", color = Muted, fontSize = 14.sp)
    Spacer(Modifier.height(22.dp))
    OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Chercher dans mes souvenirs…", color = Muted) }, leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Rechercher", tint = Violet) }, singleLine = true, shape = RoundedCornerShape(18.dp), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Violet, unfocusedBorderColor = Color(0xFF51436A), focusedTextColor = Lilac, unfocusedTextColor = Lilac, cursorColor = Violet))
    Spacer(Modifier.height(22.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
     Text("MES SOUVENIRS", color = Violet, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
     Spacer(Modifier.weight(1f)); Text("${memories.size}", color = Muted, fontSize = 12.sp)
    }
    Spacer(Modifier.height(12.dp))
    if (memories.isEmpty()) {
     Column(Modifier.fillMaxWidth().padding(top = 28.dp).background(Panel, RoundedCornerShape(22.dp)).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Text("✧", color = Violet, fontSize = 34.sp); Spacer(Modifier.height(8.dp))
      Text(if (query.isBlank()) "Ton carnet est encore tout neuf" else "Aucun souvenir trouvé", color = Lilac, fontWeight = FontWeight.Medium)
      Spacer(Modifier.height(5.dp)); Text(if (query.isBlank()) "Ajoutons ensemble ta première petite mémoire." else "Essaie avec d’autres mots.", color = Muted, fontSize = 13.sp)
     }
    } else {
     LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      items(memories, key = { it.id }) { memory ->
       Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(16.dp)) {
        Text(memory.title, color = Lilac, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Spacer(Modifier.height(5.dp)); Text(memory.details, color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp)); Text(memory.category.uppercase(), color = Violet, fontSize = 10.sp, letterSpacing = 1.5.sp)
       }
      }
     }
    }
    Spacer(Modifier.weight(1f)); Text(notice, color = Muted, fontSize = 11.sp); Spacer(Modifier.height(12.dp))
    Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8F6BCB), contentColor = Color.White)) {
     Icon(Icons.Default.Add, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("Ajouter un souvenir", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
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
       saveMemory(title.trim(), details.trim())
       memories = if (query.isBlank()) loadMemories() else searchMemories(query.trim())
       title = ""; details = ""; showAdd = false; notice = "Souvenir enregistré sur cet appareil 💜"
      }
     }) { Text("Enregistrer", color = Violet) }
    }, dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Annuler", color = Muted) } })
   }
  }
 }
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
 setOf("achat", "achete", "commande", "commande", "prix", "facture", "paye"),
 setOf("rendez", "rdv", "reservation", "meeting", "reunion"),
 setOf("recette", "cuisine", "ingredient", "plat", "manger")
)
private val searchStopWords = setOf(
 "de","du","des","la","le","les","un","une","ma","mon","mes","a","au","aux","et","en","pour","dans","sur","l",
 "quel","quelle","quels","quelles","est","sont","cest","ce","cet","cette","ces","que","qui","quoi","quand",
 "comment","combien","ou","je","tu","il","elle","on","nous","vous","ils","elles","me","te","se","son","sa",
 "ses","leur","leurs","dois","doit","retenir","rappelle","rappeler","souvenir","souvenirs","trouver","donne",
 "moi","dis","dit","aura","aurait","sera","serait","peux","peut","pourrais","avoir","faire","fait","environ"
)
private fun findRelevantMemories(query: String, memories: List<Memory>): List<Memory> {
 val normalizedQuery = normalizeSearch(query)
 val queryWords = normalizedQuery.split(" ").filter { it.length > 1 && it !in searchStopWords && !it.all(Char::isDigit) }
 if (queryWords.isEmpty()) return emptyList()
 val groups = queryWords.map { word ->
  semanticGroups.firstOrNull { word in it } ?: setOf(word)
 }.distinct()
 val scored = memories.mapNotNull { memory ->
  val text = normalizeSearch(memory.title + " " + memory.details)
  val words = text.split(" ").toSet()
  var score = 0
  var matchedGroups = 0
  groups.forEach { group ->
   val direct = group.any { candidate -> words.any { it == candidate || (candidate.length >= 5 && it.startsWith(candidate.take(5))) } }
   if (direct) { score += 3; matchedGroups++ }
   else if (group.any { candidate -> words.any { it.contains(candidate) || candidate.contains(it) && it.length >= 5 } }) { score += 1; matchedGroups++ }
  }
  val required = if (groups.size <= 2) groups.size else (groups.size * 2 + 2) / 3
  if (matchedGroups >= required) memory to score else null
 }.sortedByDescending { it.second }
 return scored.map { it.first }
}
