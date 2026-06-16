package com.example.ui

import android.app.Application
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FavoriteEntity
import com.example.data.HistoryEntity
import com.example.data.WebLauncherDatabase
import com.example.data.WebLauncherRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AccentPalette(val displayName: String, val primaryColor: Color, val containerColor: Color) {
    BLUE("دوه اړخیز چټک آبي", Color(0xFF1E88E5), Color(0xFFE3F2FD)),
    TEAL("پاخه زرغون", Color(0xFF00897B), Color(0xFFE0F2F1)),
    PURPLE("سور شین کریمی", Color(0xFF8E24AA), Color(0xFFF3E5F5)),
    ENERGY_ORANGE("روښانه نارنجي", Color(0xFFF4511E), Color(0xFFFBE9E7))
}

class WebLauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: WebLauncherRepository
    private val prefs = application.getSharedPreferences("weblauncher_prefs", Context.MODE_PRIVATE)

    val historyList: StateFlow<List<HistoryEntity>>
    val favoritesList: StateFlow<List<FavoriteEntity>>

    // URL typing field state
    private val _typedUrl = MutableStateFlow("")
    val typedUrl: StateFlow<String> = _typedUrl.asStateFlow()

    // Preferences states loaded persistently from SharedPreferences
    private val _currentAccent = MutableStateFlow(
        try {
            AccentPalette.valueOf(prefs.getString("theme_palette", "BLUE") ?: "BLUE")
        } catch (e: Exception) {
            AccentPalette.BLUE
        }
    )
    val currentAccent: StateFlow<AccentPalette> = _currentAccent.asStateFlow()

    private val _isDarkTheme = MutableStateFlow(prefs.getBoolean("is_dark_theme", false))
    val isDarkTheme: StateFlow<Boolean> = _isDarkTheme.asStateFlow()

    // App default language is now English ("en")
    private val _currentLanguage = MutableStateFlow(prefs.getString("language", "en") ?: "en")
    val currentLanguage: StateFlow<String> = _currentLanguage.asStateFlow()

    // Security Options States ("none", "pin", "password", "pattern", "fingerprint")
    private val _securityType = MutableStateFlow(prefs.getString("security_type", "none") ?: "none")
    val securityType: StateFlow<String> = _securityType.asStateFlow()

    private val _securityValue = MutableStateFlow(prefs.getString("security_value", "") ?: "")
    val securityValue: StateFlow<String> = _securityValue.asStateFlow()

    private val _recoveryQuestion = MutableStateFlow(prefs.getString("recovery_question", "") ?: "")
    val recoveryQuestion: StateFlow<String> = _recoveryQuestion.asStateFlow()

    private val _recoveryAnswer = MutableStateFlow(prefs.getString("recovery_answer", "") ?: "")
    val recoveryAnswer: StateFlow<String> = _recoveryAnswer.asStateFlow()

    private val _isSessionAuthenticated = MutableStateFlow(false)
    val isSessionAuthenticated: StateFlow<Boolean> = _isSessionAuthenticated.asStateFlow()

    // Flow for navigation action events (to trigger webview loading)
    private val _navigateToUrlEvent = MutableSharedFlow<String>()
    val navigateToUrlEvent: SharedFlow<String> = _navigateToUrlEvent.asSharedFlow()

    // Clipboard suggestion state: holds URL if a valid link exists in pasteboard on launch
    private val _clipboardClipboardUrl = MutableStateFlow<String?>(null)
    val clipboardUrl: StateFlow<String?> = _clipboardClipboardUrl.asStateFlow()

    init {
        val database = WebLauncherDatabase.getDatabase(application)
        repository = WebLauncherRepository(database.dao())
        historyList = repository.allHistory.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )
        favoritesList = repository.allFavorites.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )
        
        // Session is immediately authenticated if security is set to "none"
        _isSessionAuthenticated.value = (_securityType.value == "none")
    }

    // Expose flows with stateIn standard to ensure clean hot flow observing
    val uiHistory = repository.allHistory
    val uiFavorites = repository.allFavorites

    fun updateUrlText(url: String) {
        _typedUrl.value = url
    }

    fun setThemePalette(palette: AccentPalette) {
        _currentAccent.value = palette
        prefs.edit().putString("theme_palette", palette.name).apply()
    }

    fun toggleDarkTheme(isDark: Boolean) {
        _isDarkTheme.value = isDark
        prefs.edit().putBoolean("is_dark_theme", isDark).apply()
    }

    fun setLanguage(langCode: String) {
        _currentLanguage.value = langCode
        prefs.edit().putString("language", langCode).apply()
    }

    fun setSecurity(type: String, value: String) {
        _securityType.value = type
        _securityValue.value = value
        prefs.edit()
            .putString("security_type", type)
            .putString("security_value", value)
            .apply()
        // If security set to none, session is authenticated
        _isSessionAuthenticated.value = (type == "none")
    }

    fun setRecovery(question: String, answer: String) {
        _recoveryQuestion.value = question
        _recoveryAnswer.value = answer
        prefs.edit()
            .putString("recovery_question", question)
            .putString("recovery_answer", answer)
            .apply()
    }

    fun authenticateSession() {
        _isSessionAuthenticated.value = true
    }

    fun lockSession() {
        if (_securityType.value != "none") {
            _isSessionAuthenticated.value = false
        }
    }

    // Formats and normalizes plain words / incomplete web addresses automatically
    fun autoCorrectUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        
        // Handle queries or incomplete strings
        var urlCheck = trimmed
        if (!urlCheck.contains(".") && !urlCheck.startsWith("http://") && !urlCheck.startsWith("https://")) {
            // It's a search word, format as Google query
            return "https://www.google.com/search?q=${java.net.URLEncoder.encode(trimmed, "UTF-8")}"
        }

        if (!urlCheck.startsWith("http://") && !urlCheck.startsWith("https://")) {
            urlCheck = "https://www.google.com" // Default to google secure if completely blank, or construct:
            val host = trimmed.lowercase()
            val formattedHost = if (host.startsWith("www.")) host else "www.$host"
            urlCheck = "https://$formattedHost"
        }
        return urlCheck
    }

    fun launchUrl(url: String) {
        viewModelScope.launch {
            val formatted = autoCorrectUrl(url)
            if (formatted.isNotEmpty()) {
                _navigateToUrlEvent.emit(formatted)
            }
        }
    }

    fun saveToHistory(url: String, title: String) {
        viewModelScope.launch {
            repository.insertHistory(url, title)
        }
    }

    fun deleteHistoryRecord(id: Int) {
        viewModelScope.launch {
            repository.deleteHistory(id)
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repository.clearHistory()
        }
    }

    fun toggleFavorite(url: String, title: String, isFavorite: Boolean) {
        viewModelScope.launch {
            if (isFavorite) {
                repository.deleteFavorite(url)
            } else {
                repository.insertFavorite(url, title)
            }
        }
    }
    
    suspend fun checkIsFavorite(url: String): Boolean {
         return repository.isFavorite(url)
    }

    fun addFavorite(url: String, title: String) {
        viewModelScope.launch {
            repository.insertFavorite(url, title)
        }
    }

    fun removeFavorite(url: String) {
        viewModelScope.launch {
            repository.deleteFavorite(url)
        }
    }

    // Check system network connection
    fun isNetworkAvailable(): Boolean {
        return try {
            val connectivityManager = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val activeNetwork = connectivityManager.activeNetwork ?: return false
            val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Exception) {
            // Default to true to allow WebView to attempt loading if network state manager fails
            true
        }
    }

    // Read device clipboard to find potential links to suggest to user on launch
    fun checkClipboardForLinks() {
        try {
            val clipboard = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if (clipboard.hasPrimaryClip()) {
                val description = clipboard.primaryClipDescription
                if (description != null && (description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) || description.hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST))) {
                    val clipData = clipboard.primaryClip
                    if (clipData != null && clipData.itemCount > 0) {
                        val text = clipData.getItemAt(0).text?.toString()?.trim() ?: ""
                        if (text.startsWith("http://") || text.startsWith("https://") || text.contains(".com") || text.contains(".org") || text.contains(".net") || text.contains(".edu")) {
                            _clipboardClipboardUrl.value = text
                            return
                        }
                    }
                }
            }
        } catch (e: Exception) {
            // Guard against SecurityException when application is not yet fully focused or lacks permission
        }
        _clipboardClipboardUrl.value = null
    }

    fun clearClipboardSuggestion() {
        _clipboardClipboardUrl.value = null
    }

    // Paste text into edit text field
    fun getClipboardPasteText(): String {
        try {
            val clipboard = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if (clipboard.hasPrimaryClip()) {
                val clipData = clipboard.primaryClip
                if (clipData != null && clipData.itemCount > 0) {
                    return clipData.getItemAt(0).text?.toString() ?: ""
                }
            }
        } catch (e: Exception) {
            // Guard against SecurityException
        }
        return ""
    }

    fun exportBackup(context: Context, uri: android.net.Uri, onSuccess: () -> Unit, onError: (Exception) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val history = repository.allHistory.first()
                val favorites = repository.allFavorites.first()

                val root = org.json.JSONObject()
                root.put("version", 1)

                val historyArr = org.json.JSONArray()
                for (h in history) {
                    val hObj = org.json.JSONObject()
                    hObj.put("url", h.url)
                    hObj.put("title", h.title)
                    hObj.put("timestamp", h.timestamp)
                    historyArr.put(hObj)
                }
                root.put("history", historyArr)

                val favoritesArr = org.json.JSONArray()
                for (f in favorites) {
                    val fObj = org.json.JSONObject()
                    fObj.put("url", f.url)
                    fObj.put("title", f.title)
                    fObj.put("timestamp", f.timestamp)
                    favoritesArr.put(fObj)
                }
                root.put("favorites", favoritesArr)

                context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                    java.io.BufferedWriter(java.io.OutputStreamWriter(outputStream)).use { writer ->
                        writer.write(root.toString(4))
                    }
                }

                withContext(Dispatchers.Main) {
                    onSuccess()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onError(e)
                }
            }
        }
    }

    fun importBackup(context: Context, uri: android.net.Uri, onSuccess: (historyCount: Int, favoritesCount: Int) -> Unit, onError: (Exception) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val stringBuilder = StringBuilder()
                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    java.io.BufferedReader(java.io.InputStreamReader(inputStream)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            stringBuilder.append(line)
                        }
                    }
                }

                val root = org.json.JSONObject(stringBuilder.toString())
                
                var historyCount = 0
                if (root.has("history")) {
                    val historyArr = root.getJSONArray("history")
                    for (i in 0 until historyArr.length()) {
                        val hObj = historyArr.getJSONObject(i)
                        val url = hObj.getString("url")
                        val title = hObj.getString("title")
                        repository.insertHistory(url, title)
                        historyCount++
                    }
                }

                var favoritesCount = 0
                if (root.has("favorites")) {
                    val favoritesArr = root.getJSONArray("favorites")
                    for (i in 0 until favoritesArr.length()) {
                        val fObj = favoritesArr.getJSONObject(i)
                        val url = fObj.getString("url")
                        val title = fObj.getString("title")
                        repository.insertFavorite(url, title)
                        favoritesCount++
                    }
                }

                withContext(Dispatchers.Main) {
                    onSuccess(historyCount, favoritesCount)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onError(e)
                }
            }
        }
    }
}
