package com.example.ui

import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FavoriteEntity
import com.example.data.HistoryEntity
import com.example.ui.components.QrCodeScannerView
import com.example.ui.components.WebViewContainerView
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppScreen(
    viewModel: WebLauncherViewModel,
    initialShortcutAction: String? = null
) {
    val systemContext = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Observe flows from ViewModel
    val typedUrl by viewModel.typedUrl.collectAsState()
    val activeAccent by viewModel.currentAccent.collectAsState()
    val isDarkTheme by viewModel.isDarkTheme.collectAsState()
    val clipboardUrlState by viewModel.clipboardUrl.collectAsState()
    val currentLanguage by viewModel.currentLanguage.collectAsState()

    // Dynamically localized context for reactive dynamic in-app language switching
    val context = remember(currentLanguage, systemContext) {
        val locale = Locale(currentLanguage)
        Locale.setDefault(locale)
        val config = android.content.res.Configuration(systemContext.resources.configuration)
        config.setLocale(locale)
        systemContext.createConfigurationContext(config)
    }

    val historyEntries by viewModel.uiHistory.collectAsState(initial = emptyList())
    val favoritesEntries by viewModel.uiFavorites.collectAsState(initial = emptyList())

    // Observe security flows from ViewModel
    val securityType by viewModel.securityType.collectAsState()
    val securityValue by viewModel.securityValue.collectAsState()
    val isSessionAuthenticated by viewModel.isSessionAuthenticated.collectAsState()
    val recoveryQuestion by viewModel.recoveryQuestion.collectAsState()
    val recoveryAnswer by viewModel.recoveryAnswer.collectAsState()

    // Dialog & Setup Wizard states
    var showPinSetup by remember { mutableStateOf(false) }
    var showPasswordSetup by remember { mutableStateOf(false) }
    var showPatternSetup by remember { mutableStateOf(false) }
    var showRecoverySetup by remember { mutableStateOf(false) }
    var showRecoveryUnlockDialog by remember { mutableStateOf(false) }
    var showExitDialog by remember { mutableStateOf(false) }

    // Web navigation state
    var activeWebviewUrl by remember { mutableStateOf<String?>(null) }

    // Navigation and UI control states
    var selectedTabIdx by remember { mutableIntStateOf(0) } // 0: Home/Settings, 1: History, 2: Favorites
    var isQrScannerOpen by remember { mutableStateOf(false) }
    var showNoInternetDialog by remember { mutableStateOf(false) }

    // Intercept back actions on main dashboard to trigger exit confirmation dialog
    if (activeWebviewUrl == null && !isQrScannerOpen) {
        BackHandler(enabled = true) {
            showExitDialog = true
        }
    }

    // Intercept shortcuts action on launch or new intents
    LaunchedEffect(initialShortcutAction) {
        if (initialShortcutAction == "ACTION_OPEN_FAVORITES") {
            selectedTabIdx = 2
        } else if (initialShortcutAction == "ACTION_OPEN_LAST_LINK") {
            // Find last history entry and open
            val lastFile = historyEntries.firstOrNull()
            if (lastFile != null) {
                activeWebviewUrl = lastFile.url
            } else {
                Toast.makeText(context, if (currentLanguage == "en") "No previously recorded links found." else "دغه راز پخوانی ثبت شوی لینک نشته.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Monitor navigation events from the VM
    LaunchedEffect(Unit) {
        viewModel.navigateToUrlEvent.collectLatest { url ->
            if (viewModel.isNetworkAvailable()) {
                activeWebviewUrl = url
            } else {
                showNoInternetDialog = true
            }
        }
    }

    // System Speech Recognizer launcher
    val speechRecognitionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val words = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val recognizedText = words?.firstOrNull() ?: ""
            if (recognizedText.isNotEmpty()) {
                viewModel.updateUrlText(recognizedText)
                viewModel.launchUrl(recognizedText)
            }
        }
    }

    // Custom Cards Add Dialog States
    var showAddCardDialog by remember { mutableStateOf(false) }
    var newCardUrl by remember { mutableStateOf("") }
    var newCardName by remember { mutableStateOf("") }

    // Export JSON Backup Document Picker
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup(
                context = context,
                uri = uri,
                onSuccess = {
                    Toast.makeText(context, context.getString(R.string.backup_success), Toast.LENGTH_LONG).show()
                },
                onError = { e ->
                    Toast.makeText(context, "${context.getString(R.string.backup_error)}: ${e.message}", Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    // Import JSON Backup Document Picker
    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBackup(
                context = context,
                uri = uri,
                onSuccess = { hCount, fCount ->
                    val msg = "${context.getString(R.string.restore_success)} ($hCount ${context.getString(R.string.history_btn)}, $fCount ${context.getString(R.string.favorites_btn)})"
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                },
                onError = { e ->
                    Toast.makeText(context, "${context.getString(R.string.restore_error)}: ${e.message}", Toast.LENGTH_LONG).show()
                }
            )
        }
    }

    // Material 3 theme overlay based on palette options Selected
    val themeColorScheme = if (isDarkTheme) {
        darkColorScheme(
            primary = activeAccent.primaryColor,
            surface = Color(0xFF1C1B1F),
            background = Color(0xFF141218),
            surfaceVariant = Color(0xFF2B2930),
            onPrimary = Color.White,
            onSurface = Color(0xFFE6E1E5)
        )
    } else {
        lightColorScheme(
            primary = activeAccent.primaryColor,
            surface = Color.White,
            background = Color(0xFFF7F2FA), // Elegant minimalist light lavender backdrop
            surfaceVariant = Color(0xFFEADDFF).copy(alpha = 0.25f), // Matching soft translucent variant
            onPrimary = Color.White,
            onSurface = Color(0xFF1C1B1F)
        )
    }

    val layoutDirection = if (currentLanguage == "ps") {
        androidx.compose.ui.unit.LayoutDirection.Rtl
    } else {
        androidx.compose.ui.unit.LayoutDirection.Ltr
    }

    CompositionLocalProvider(
        LocalContext provides context,
        androidx.compose.ui.platform.LocalLayoutDirection provides layoutDirection
    ) {
        MaterialTheme(colorScheme = themeColorScheme) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
            if (activeWebviewUrl != null) {
                // If Webview is triggered, show WebView full-bleed
                WebViewContainerView(
                    url = activeWebviewUrl!!,
                    viewModel = viewModel,
                    onClose = { activeWebviewUrl = null }
                )
            } else if (isQrScannerOpen) {
                // QR Scanner Overlay
                QrCodeScannerView(
                    onDismiss = { isQrScannerOpen = false },
                    onCodeScoded = { code ->
                        isQrScannerOpen = false
                        viewModel.updateUrlText(code)
                        viewModel.launchUrl(code)
                    }
                )
            } else {
                // Main Dashboard Layout
                val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
                val scope = rememberCoroutineScope()

                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerContainerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .width(310.dp)
                                .fillMaxHeight(),
                            drawerShape = RoundedCornerShape(
                                topEnd = if (currentLanguage == "ps") 0.dp else 24.dp,
                                bottomEnd = if (currentLanguage == "ps") 0.dp else 24.dp,
                                topStart = if (currentLanguage == "ps") 24.dp else 0.dp,
                                bottomStart = if (currentLanguage == "ps") 24.dp else 0.dp
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(18.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(20.dp)
                            ) {
                                // Drawer Header
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .background(MaterialTheme.colorScheme.primary, shape = CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Language,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = stringResource(R.string.app_name),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = if (currentLanguage == "en") "Customization & System Settings" else "تنظیمات او چمتووالی",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                        )
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                                // Language Selector
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(R.string.language_setting_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = { viewModel.setLanguage("ps") },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (currentLanguage == "ps") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = if (currentLanguage == "ps") Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            contentPadding = PaddingValues(vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.language_pashto),
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp
                                            )
                                        }

                                        Button(
                                            onClick = { viewModel.setLanguage("en") },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (currentLanguage == "en") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = if (currentLanguage == "en") Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            contentPadding = PaddingValues(vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.language_english),
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                                // Accent Colors picker
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(R.string.app_colors_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = stringResource(R.string.app_colors_desc),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                                    ) {
                                        AccentPalette.values().forEach { palette ->
                                            val isSelected = activeAccent == palette
                                            val displayName = when (palette) {
                                                AccentPalette.BLUE -> if (currentLanguage == "en") "Dynamic Blue" else "چټک آبي"
                                                AccentPalette.TEAL -> if (currentLanguage == "en") "Forest Teal" else "پاخه زرغون"
                                                AccentPalette.PURPLE -> if (currentLanguage == "en") "Royal Purple" else "سور شین کریمی"
                                                AccentPalette.ENERGY_ORANGE -> if (currentLanguage == "en") "Energy Orange" else "روښانه نارنجي"
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(42.dp)
                                                    .clip(CircleShape)
                                                    .background(palette.primaryColor)
                                                    .clickable { viewModel.setThemePalette(palette) }
                                                    .padding(4.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = displayName,
                                                        tint = Color.White,
                                                        modifier = Modifier.size(22.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    val currentPaletteName = when (activeAccent) {
                                        AccentPalette.BLUE -> if (currentLanguage == "en") "Dynamic Blue" else "دوه اړخیز چټک آبي"
                                        AccentPalette.TEAL -> if (currentLanguage == "en") "Forest Teal" else "پاخه زرغون"
                                        AccentPalette.PURPLE -> if (currentLanguage == "en") "Royal Purple" else "سور شین کریمی"
                                        AccentPalette.ENERGY_ORANGE -> if (currentLanguage == "en") "Energy Orange" else "روښانه نارنجي"
                                    }
                                    Text(
                                        text = currentPaletteName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = activeAccent.primaryColor,
                                        modifier = Modifier.align(Alignment.CenterHorizontally)
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                                // Dark theme Switch Row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (currentLanguage == "en") "Dark Theme" else "تاریک حالت (تیره تېم)",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = if (currentLanguage == "en") "Toggle dark mode theme" else "د روښانه او تیاره سکرین بدلول",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                        )
                                    }
                                    Switch(
                                        checked = isDarkTheme,
                                        onCheckedChange = { viewModel.toggleDarkTheme(it) }
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                                // Security Settings Block
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = if (currentLanguage == "en") "App Lock Security" else "د اپلیکیشن محافظت",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = if (currentLanguage == "en") "Select security method to lock app" else "اپلیکیشن ته د ننوتلو امنیتي لاره غوره کړئ",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )

                                    // Display active lock type
                                    val securityTypeText = when (securityType) {
                                        "none" -> if (currentLanguage == "en") "None (Disabled)" else "نشته (غیرفعال)"
                                        "pin" -> if (currentLanguage == "en") "PIN Passcode" else "پین کوډ"
                                        "password" -> if (currentLanguage == "en") "Password" else "پټ نوم (پاسورډ)"
                                        "pattern" -> if (currentLanguage == "en") "Pattern Lock" else "فرعي نښه (پېټرن)"
                                        "fingerprint" -> if (currentLanguage == "en") "Fingerprint/Biometrics" else "د ګوتې نښه (بایومټریک)"
                                        else -> securityType
                                    }

                                    // Dropdown triggered chooser
                                    var showSecurityTypeDialog by remember { mutableStateOf(false) }

                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showSecurityTypeDialog = true },
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Icon(
                                                    imageVector = Icons.Default.Security,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Column {
                                                    Text(text = if (currentLanguage == "en") "Lock Type" else "محافظت ډول", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                                    Text(text = securityTypeText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                                                }
                                            }
                                            Icon(imageVector = Icons.Default.ArrowDropDown, contentDescription = null)
                                        }
                                    }

                                    if (showSecurityTypeDialog) {
                                        AlertDialog(
                                            onDismissRequest = { showSecurityTypeDialog = false },
                                            title = { Text(text = if (currentLanguage == "en") "Choose Security Method" else "امنیتي لاره وټاکئ") },
                                            text = {
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    val options = listOf("none", "pin", "password", "pattern", "fingerprint")
                                                    options.forEach { opt ->
                                                        val label = when (opt) {
                                                            "none" -> if (currentLanguage == "en") "None (Disabled)" else "نشته (غيرفعال)"
                                                            "pin" -> if (currentLanguage == "en") "PIN Passcode" else "پین کوډ"
                                                            "password" -> if (currentLanguage == "en") "Password" else "پاسورډ"
                                                            "pattern" -> if (currentLanguage == "en") "Pattern Grid" else "فرعي پېټرن نښه"
                                                            "fingerprint" -> if (currentLanguage == "en") "Fingerprint scan" else "د ګوتې نښه"
                                                            else -> opt
                                                        }
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clickable {
                                                                    showSecurityTypeDialog = false
                                                                    if (opt == "none") {
                                                                        viewModel.setSecurity("none", "")
                                                                    } else {
                                                                        viewModel.setSecurity(opt, "") // clear oldValue to prompt setup
                                                                        if (opt == "pin") showPinSetup = true
                                                                        if (opt == "password") showPasswordSetup = true
                                                                        if (opt == "pattern") showPatternSetup = true
                                                                        if (opt == "fingerprint") {
                                                                            viewModel.setSecurity("fingerprint", "enabled")
                                                                            Toast.makeText(context, if (currentLanguage == "en") "Fingerprint lock activated." else "د ګوتې نښه محافظت فعال شو.", Toast.LENGTH_SHORT).show()
                                                                        }
                                                                    }
                                                                }
                                                                .padding(12.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            RadioButton(selected = securityType == opt, onClick = null)
                                                            Spacer(modifier = Modifier.width(10.dp))
                                                            Text(text = label, style = MaterialTheme.typography.bodyLarge)
                                                        }
                                                    }
                                                }
                                            },
                                            confirmButton = {
                                                TextButton(onClick = { showSecurityTypeDialog = false }) {
                                                    Text(text = if (currentLanguage == "en") "Dismiss" else "تړل")
                                                }
                                            }
                                        )
                                    }

                                    // Trigger security setup wizard if is set and needs credentials config
                                    if (securityType != "none" && securityValue.isEmpty()) {
                                        Button(
                                            onClick = {
                                                if (securityType == "pin") showPinSetup = true
                                                if (securityType == "password") showPasswordSetup = true
                                                if (securityType == "pattern") showPatternSetup = true
                                                if (securityType == "fingerprint") {
                                                    viewModel.setSecurity("fingerprint", "enabled")
                                                    Toast.makeText(context, if (currentLanguage == "en") "Fingerprint security enabled!" else "د ګوتې نښه بریا سره فعاله شوه!", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                        ) {
                                            Icon(imageVector = Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(text = if (currentLanguage == "en") "Set Lock Password/PIN" else "لمړی پټ کوډ کښیږئ")
                                        }
                                    } else if (securityType != "none") {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            // Recovery setup button
                                            TextButton(
                                                onClick = { showRecoverySetup = true }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Help,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = if (currentLanguage == "en") "Setup Recovery" else "د شفر بیاموندنه",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }

                                            // Option to change credentials
                                            TextButton(
                                                onClick = {
                                                    if (securityType == "pin") showPinSetup = true
                                                    if (securityType == "password") showPasswordSetup = true
                                                    if (securityType == "pattern") showPatternSetup = true
                                                    if (securityType == "fingerprint") {
                                                        Toast.makeText(context, if (currentLanguage == "en") "Fingerprint setup complete" else "ګوتې نښه فعاله ده", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            ) {
                                                Text(text = if (currentLanguage == "en") "Change Credentials" else "پټ کوډ بدل کړئ", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                                // Backup & Restore Options Block
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(R.string.backup_restore_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = stringResource(R.string.backup_restore_desc),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                scope.launch { drawerState.close() }
                                                exportBackupLauncher.launch("weblauncher_backup.json")
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = MaterialTheme.colorScheme.primary
                                            ),
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(vertical = 8.dp)
                                        ) {
                                            Icon(imageVector = Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(text = stringResource(R.string.create_backup_btn), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }

                                        Button(
                                            onClick = {
                                                scope.launch { drawerState.close() }
                                                importBackupLauncher.launch(arrayOf("*/*"))
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier.weight(1f),
                                            contentPadding = PaddingValues(vertical = 8.dp)
                                        ) {
                                            Icon(imageVector = Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(text = stringResource(R.string.restore_backup_btn), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                                // About Developer Panel
                                Card(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    shape = RoundedCornerShape(18.dp),
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Info,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.about_developer_title),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }

                                        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                                        // Developer name
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Person,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.dev_name_label),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        // Telegram Support Button
                                        Button(
                                            onClick = {
                                                try {
                                                    scope.launch { drawerState.close() }
                                                    val tgIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/AKBARITECH"))
                                                    context.startActivity(tgIntent)
                                                } catch (e: Exception) {
                                                    Toast.makeText(context, if (currentLanguage == "en") "Could not open Telegram" else "ټیلیګرام خلاص نشو", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF2196F3),
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier.fillMaxWidth().height(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Send,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "AKBARITECH",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                        }

                                        // WhatsApp Support Button
                                        Button(
                                            onClick = {
                                                try {
                                                    scope.launch { drawerState.close() }
                                                    val waIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/93706008170"))
                                                    context.startActivity(waIntent)
                                                } catch (e: Exception) {
                                                    Toast.makeText(context, if (currentLanguage == "en") "Could not open WhatsApp" else "واټساپ خلاص نشو", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF4CAF50),
                                                contentColor = Color.White
                                            ),
                                            modifier = Modifier.fillMaxWidth().height(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Phone,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "0706008170",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    content = {
                        Scaffold(
                            topBar = {
                                Column {
                                    CenterAlignedTopAppBar(
                                        title = {
                                            Text(
                                                text = stringResource(R.string.app_name),
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = (-0.5).sp,
                                                fontSize = 22.sp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        navigationIcon = {
                                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                                Icon(
                                                    imageVector = Icons.Default.Menu,
                                                    contentDescription = "Menu"
                                                )
                                            }
                                        },
                                        actions = {
                                            IconButton(
                                                onClick = { viewModel.toggleDarkTheme(!isDarkTheme) }
                                            ) {
                                                Icon(
                                                    imageVector = if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                                                    contentDescription = if (isDarkTheme) "Switch to Light Mode" else "Switch to Dark Mode",
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        },
                                        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                            containerColor = Color.Transparent
                                        )
                                    )

                            // Custom Tabs Bar
                            TabRow(
                                selectedTabIndex = selectedTabIdx,
                                containerColor = Color.Transparent,
                                contentColor = MaterialTheme.colorScheme.primary
                            ) {
                                Tab(
                                    selected = selectedTabIdx == 0,
                                    onClick = { selectedTabIdx = 0 },
                                    text = { Text(if (currentLanguage == "en") "Home" else "هوم", fontWeight = FontWeight.SemiBold, fontSize = 14.sp) },
                                    icon = { Icon(Icons.Default.Home, contentDescription = "Home", modifier = Modifier.size(20.dp)) }
                                )
                                Tab(
                                    selected = selectedTabIdx == 1,
                                    onClick = { selectedTabIdx = 1 },
                                    text = { Text(stringResource(R.string.history_btn), fontWeight = FontWeight.SemiBold, fontSize = 14.sp) },
                                    icon = { Icon(Icons.Default.History, contentDescription = "History", modifier = Modifier.size(20.dp)) }
                                )
                                Tab(
                                    selected = selectedTabIdx == 2,
                                    onClick = { selectedTabIdx = 2 },
                                    text = { Text(stringResource(R.string.favorites_btn), fontWeight = FontWeight.SemiBold, fontSize = 14.sp) },
                                    icon = { Icon(Icons.Default.Star, contentDescription = "Bookmarks", modifier = Modifier.size(20.dp)) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            // Display the clipboard auto suggestion banner if detected
                            AnimatedVisibility(
                                visible = clipboardUrlState != null,
                                enter = slideInVertically() + fadeIn(),
                                exit = slideOutVertically() + fadeOut()
                            ) {
                                clipboardUrlState?.let { link ->
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = Color(0xFF313033)
                                        ),
                                        shape = RoundedCornerShape(16.dp),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Assignment,
                                                    contentDescription = "Clipboard link",
                                                    tint = Color(0xFFD0BCFF),
                                                    modifier = Modifier.size(24.dp)
                                                )
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column {
                                                    Text(
                                                        text = stringResource(R.string.clipboard_prompt),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFFF4EFF4)
                                                    )
                                                    Text(
                                                        text = link,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        color = Color(0xFFD0BCFF)
                                                    )
                                                }
                                            }
                                            Row {
                                                TextButton(onClick = { viewModel.clearClipboardSuggestion() }) {
                                                    Text(text = stringResource(R.string.cancel_label), color = Color.LightGray)
                                                }
                                                Button(
                                                    onClick = {
                                                        viewModel.clearClipboardSuggestion()
                                                        viewModel.updateUrlText(link)
                                                        viewModel.launchUrl(link)
                                                    },
                                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                                ) {
                                                    Text(text = stringResource(R.string.open_label), color = Color.White)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Tab view content routing
                            when (selectedTabIdx) {
                                0 -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        // HOME CONTROLS PANEL
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            shape = RoundedCornerShape(24.dp),
                                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(20.dp),
                                                verticalArrangement = Arrangement.spacedBy(16.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "ویب پاڼه پرانیزئ",
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    // Paste Button
                                                    TextButton(
                                                        onClick = {
                                                            val pasted = viewModel.getClipboardPasteText()
                                                            if (pasted.isNotEmpty()) {
                                                                viewModel.updateUrlText(pasted)
                                                                Toast.makeText(context, context.getString(R.string.copied_toast), Toast.LENGTH_SHORT).show()
                                                            }
                                                        }
                                                    ) {
                                                        Icon(imageVector = Icons.Default.ContentPaste, contentDescription = "Paste", modifier = Modifier.size(16.dp))
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(text = stringResource(R.string.paste_btn), fontWeight = FontWeight.Medium)
                                                    }
                                                }

                                                // URL Input Panel (Custom Search Capsule style)
                                                OutlinedTextField(
                                                    value = typedUrl,
                                                    onValueChange = { viewModel.updateUrlText(it) },
                                                    label = { Text(text = stringResource(R.string.placeholder_url)) },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Default.Language,
                                                            contentDescription = "Web Link",
                                                            tint = MaterialTheme.colorScheme.primary
                                                        )
                                                    },
                                                    trailingIcon = {
                                                        if (typedUrl.isNotEmpty()) {
                                                            IconButton(onClick = { viewModel.updateUrlText("") }) {
                                                                Icon(imageVector = Icons.Default.Clear, contentDescription = "Clear text")
                                                            }
                                                        }
                                                    },
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(16.dp),
                                                    colors = OutlinedTextFieldDefaults.colors(
                                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                                                        unfocusedBorderColor = Color.Transparent,
                                                        focusedBorderColor = MaterialTheme.colorScheme.primary
                                                    )
                                                )

                                                // Action Buttons Row 1: Speech, QR Scan, and External Browser Option
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    // Speech Input
                                                    IconButton(
                                                        onClick = {
                                                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                                                putExtra(RecognizerIntent.EXTRA_PROMPT, if (currentLanguage == "en") "Speak now to search..." else "د لټون لپاره اواز ورکړئ...")
                                                            }
                                                            try {
                                                                speechRecognitionLauncher.launch(intent)
                                                            } catch (e: Exception) {
                                                                Toast.makeText(context, if (currentLanguage == "en") "Voice keyboard is not supported" else "صوتی کیبورډ ملاتړ نه لري", Toast.LENGTH_SHORT).show()
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .background(MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp))
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Mic,
                                                            contentDescription = stringResource(R.string.voice_btn),
                                                            tint = MaterialTheme.colorScheme.primary
                                                        )
                                                    }

                                                    // QR Code Scanning trigger (Modern button style)
                                                    IconButton(
                                                        onClick = { isQrScannerOpen = true },
                                                        modifier = Modifier
                                                            .size(48.dp)
                                                            .background(MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp))
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.QrCodeScanner,
                                                            contentDescription = stringResource(R.string.scan_qr),
                                                            tint = MaterialTheme.colorScheme.primary
                                                        )
                                                    }

                                                    // Open in External Browser Option
                                                    Button(
                                                        onClick = {
                                                            if (typedUrl.trim().isNotEmpty()) {
                                                                val formattedUrl = viewModel.autoCorrectUrl(typedUrl)
                                                                try {
                                                                    val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(formattedUrl))
                                                                    context.startActivity(intent)
                                                                } catch (e: Exception) {
                                                                    Toast.makeText(context, if (currentLanguage == "en") "Cannot open external browser" else "بهرنی براوزر نشو خلاصیدلی", Toast.LENGTH_SHORT).show()
                                                                }
                                                            } else {
                                                                Toast.makeText(context, if (currentLanguage == "en") "Please enter a link first." else "مهرباني وکړئ لینک داخل کړئ.", Toast.LENGTH_SHORT).show()
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(48.dp),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                            contentColor = MaterialTheme.colorScheme.primary
                                                        )
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.OpenInNew,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = stringResource(R.string.open_external_browser),
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 11.sp,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }

                                                // Action Buttons Row 2: Save as Card & Launch Internal
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    // Save Website as Card Button
                                                    Button(
                                                        onClick = {
                                                            if (typedUrl.trim().isNotEmpty()) {
                                                                newCardUrl = viewModel.autoCorrectUrl(typedUrl)
                                                                val cleanHost = newCardUrl.replace("https://", "").replace("http://", "").replace("www.", "").substringBefore("/")
                                                                newCardName = cleanHost.substringBefore(".").replaceFirstChar { it.uppercase() }
                                                            } else {
                                                                newCardUrl = ""
                                                                newCardName = ""
                                                            }
                                                            showAddCardDialog = true
                                                        },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(48.dp),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                            contentColor = MaterialTheme.colorScheme.primary
                                                        )
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Add,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = stringResource(R.string.save_as_card_btn),
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 12.sp,
                                                            maxLines = 1
                                                        )
                                                    }

                                                    // Internal launch button
                                                    Button(
                                                        onClick = {
                                                            if (typedUrl.trim().isNotEmpty()) {
                                                                viewModel.launchUrl(typedUrl)
                                                            } else {
                                                                Toast.makeText(context, if (currentLanguage == "en") "Please enter a link first." else "لطفاً لومړی لینک داخل کړئ.", Toast.LENGTH_SHORT).show()
                                                            }
                                                        },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(48.dp),
                                                        shape = RoundedCornerShape(14.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = MaterialTheme.colorScheme.primary
                                                        )
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.open_btn),
                                                            fontWeight = FontWeight.SemiBold,
                                                            fontSize = 14.sp,
                                                            color = Color.White
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // SAVED SHORCUT CARDS GRID SECTION
                                        Text(
                                            text = stringResource(R.string.saved_cards_title),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                                        )

                                        if (favoritesEntries.isEmpty()) {
                                            // Empty state placeholder for custom shortcut cards
                                            Card(
                                                modifier = Modifier.fillMaxWidth(),
                                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)),
                                                shape = RoundedCornerShape(16.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Add,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                                        modifier = Modifier
                                                            .size(32.dp)
                                                            .clickable {
                                                                newCardUrl = ""
                                                                newCardName = ""
                                                                showAddCardDialog = true
                                                            }
                                                    )
                                                    Text(
                                                        text = "تاسو تر اوسه خوندي شوي کارټونه نه لرئ.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = Color.Gray
                                                    )
                                                    Text(
                                                        text = "د کارټ په ډول لینک ثبتولو لپاره پورته لومړی لینک ولیکئ او بیا د (+) تڼۍ کلیک وکړئ.",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color.Gray.copy(alpha = 0.7f),
                                                        modifier = Modifier.padding(horizontal = 8.dp)
                                                    )
                                                }
                                            }
                                        } else {
                                            // 2-column chunked Grid layout representing shortcut cards
                                            val chunked = remember(favoritesEntries) {
                                                favoritesEntries.chunked(2)
                                            }
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                chunked.forEach { rowItems ->
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        rowItems.forEach { item ->
                                                            Card(
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .height(68.dp)
                                                                    .clickable { viewModel.launchUrl(item.url) },
                                                                colors = CardDefaults.cardColors(
                                                                    containerColor = MaterialTheme.colorScheme.surface
                                                                ),
                                                                shape = RoundedCornerShape(16.dp),
                                                                border = androidx.compose.foundation.BorderStroke(
                                                                    1.dp,
                                                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                                                )
                                                            ) {
                                                                Box(modifier = Modifier.fillMaxSize()) {
                                                                    Row(
                                                                        modifier = Modifier
                                                                            .fillMaxSize()
                                                                            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                                                        verticalAlignment = Alignment.CenterVertically,
                                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                                    ) {
                                                                        Box(
                                                                            modifier = Modifier
                                                                                .size(36.dp)
                                                                                .background(
                                                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                                                                                    shape = CircleShape
                                                                                ),
                                                                            contentAlignment = Alignment.Center
                                                                        ) {
                                                                            FaviconImage(
                                                                                url = item.url,
                                                                                contentDescription = item.title,
                                                                                modifier = Modifier.fillMaxSize()
                                                                            )
                                                                        }

                                                                        Column(
                                                                            modifier = Modifier.weight(1f),
                                                                            verticalArrangement = Arrangement.Center
                                                                        ) {
                                                                            Text(
                                                                                text = item.title,
                                                                                style = MaterialTheme.typography.bodyMedium,
                                                                                fontWeight = FontWeight.SemiBold,
                                                                                maxLines = 1,
                                                                                overflow = TextOverflow.Ellipsis
                                                                            )
                                                                            Text(
                                                                                text = item.url.replace("https://", "").replace("http://", "").replace("www.", ""),
                                                                                style = MaterialTheme.typography.labelSmall,
                                                                                color = Color.Gray,
                                                                                maxLines = 1,
                                                                                overflow = TextOverflow.Ellipsis
                                                                            )
                                                                        }

                                                                        IconButton(
                                                                            onClick = { viewModel.removeFavorite(item.url) },
                                                                            modifier = Modifier.size(28.dp)
                                                                        ) {
                                                                            Icon(
                                                                                imageVector = Icons.Default.Clear,
                                                                                contentDescription = "Remove",
                                                                                tint = Color.Gray.copy(alpha = 0.6f),
                                                                                modifier = Modifier.size(14.dp)
                                                                            )
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                        if (rowItems.size < 2) {
                                                            Spacer(modifier = Modifier.weight(1f))
                                                        }
                                                    }
                                                }
                                            }
                                        }




                                    }
                                }

                                1 -> {
                                    // HISTORY LOG PANEL
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.history_btn),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (historyEntries.isNotEmpty()) {
                                            TextButton(onClick = { viewModel.clearAllHistory() }) {
                                                Icon(imageVector = Icons.Default.DeleteForever, contentDescription = "Clear History")
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(text = stringResource(R.string.clear_history_btn))
                                            }
                                        }
                                    }

                                    if (historyEntries.isEmpty()) {
                                        Box(
                                            modifier = Modifier.weight(1f).fillMaxWidth(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = stringResource(R.string.no_data_message),
                                                color = Color.Gray
                                            )
                                        }
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            items(historyEntries) { item ->
                                                HistoryCardRow(
                                                    item = item,
                                                    onOpen = { viewModel.launchUrl(item.url) },
                                                    onDelete = { viewModel.deleteHistoryRecord(item.id) }
                                                )
                                            }
                                        }
                                    }
                                }

                                2 -> {
                                    // BOOKMARKS LOG PANEL
                                    Text(
                                        text = stringResource(R.string.favorites_btn),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )

                                    if (favoritesEntries.isEmpty()) {
                                        Box(
                                            modifier = Modifier.weight(1f).fillMaxWidth(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = stringResource(R.string.no_data_message),
                                                color = Color.Gray
                                            )
                                        }
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            items(favoritesEntries) { item ->
                                                FavoritesCardRow(
                                                    item = item,
                                                    onOpen = { viewModel.launchUrl(item.url) },
                                                    onRemove = { viewModel.removeFavorite(item.url) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Internet connectivity feedback alert dialog
                if (showNoInternetDialog) {
                AlertDialog(
                    onDismissRequest = { showNoInternetDialog = false },
                    title = {
                        Text(
                            text = if (currentLanguage == "en") "No Internet" else "انټرنیټ نشته",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                    },
                    text = {
                        Text(text = stringResource(R.string.no_internet))
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                showNoInternetDialog = false
                                try {
                                    context.startActivity(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))
                                } catch (e: Exception) {
                                    // Fail-safe
                                }
                            }
                        ) {
                            Text(text = stringResource(R.string.open_settings), color = Color.White)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showNoInternetDialog = false }) {
                            Text(text = stringResource(R.string.cancel_label))
                        }
                    }
                )
            }

            // Custom Cards Add Alert Dialog
            if (showAddCardDialog) {
                AlertDialog(
                    onDismissRequest = { showAddCardDialog = false },
                    title = {
                        Text(
                            text = stringResource(R.string.add_card_dialog_title),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = newCardName,
                                onValueChange = { newCardName = it },
                                label = { Text(stringResource(R.string.add_card_dialog_name)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newCardUrl,
                                onValueChange = { newCardUrl = it },
                                label = { Text(stringResource(R.string.add_card_dialog_url)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (newCardUrl.trim().isNotEmpty() && newCardName.trim().isNotEmpty()) {
                                    viewModel.addFavorite(newCardUrl.trim(), newCardName.trim())
                                    showAddCardDialog = false
                                    Toast.makeText(context, if (currentLanguage == "en") "Card added successfully!" else "کارټ په بریالیتوب سره اضافه شو!", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, context.getString(R.string.add_card_dialog_error), Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Text(text = stringResource(R.string.add_card_dialog_save), color = Color.White)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showAddCardDialog = false }) {
                            Text(text = stringResource(R.string.cancel_label))
                        }
                    }
                )
            }
        }
    ) // ModalNavigationDrawer end
    } // else end

    // Check if the application session needs security authorization overlay
    if (!isSessionAuthenticated && securityType != "none") {
        // If back is pressed on security barrier, exit the app
        BackHandler(enabled = true) {
            showExitDialog = true
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Secure Lock Icon
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), shape = CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (securityType == "fingerprint") Icons.Default.Fingerprint else Icons.Default.Lock,
                        contentDescription = "Security Screen",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(38.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = if (currentLanguage == "en") "App Locked" else "اپلیکیشن بند دی",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = if (currentLanguage == "en") "Unlock using security method" else "د خلاصیدو لپاره کوډ واخلئ",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(top = 4.dp, bottom = 24.dp)
                )

                // 1. PIN Lock Form
                if (securityType == "pin") {
                    var pinBytes by remember { mutableStateOf("") }
                    var incorrectMsg by remember { mutableStateOf("") }

                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            for (i in 0 until 4) {
                                val entered = pinBytes.getOrNull(i) != null
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (entered) MaterialTheme.colorScheme.primary 
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        )
                                )
                            }
                        }

                        if (incorrectMsg.isNotEmpty()) {
                            Text(text = incorrectMsg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                        }

                        // NumPad Grid Layout
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val rowKeys = listOf(
                                listOf("1", "2", "3"),
                                listOf("4", "5", "6"),
                                listOf("7", "8", "9"),
                                listOf("C", "0", "Unlock")
                            )
                            rowKeys.forEach { rKeys ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    rKeys.forEach { key ->
                                        val isFunctional = key == "C" || key == "Unlock"
                                        Button(
                                            onClick = {
                                                if (key == "C") {
                                                    if (pinBytes.isNotEmpty()) {
                                                        pinBytes = pinBytes.dropLast(1)
                                                    }
                                                } else if (key == "Unlock") {
                                                    if (pinBytes == securityValue) {
                                                        viewModel.authenticateSession()
                                                    } else {
                                                        incorrectMsg = if (currentLanguage == "en") "Incorrect PIN. Try again!" else "غلط پینکوډ داخل شو!"
                                                        pinBytes = ""
                                                    }
                                                } else {
                                                    if (pinBytes.length < 4) {
                                                        pinBytes += key
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(68.dp),
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isFunctional) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                                contentColor = MaterialTheme.colorScheme.onSurface
                                            ),
                                            contentPadding = PaddingValues(0.dp)
                                        ) {
                                            Text(text = key, fontWeight = FontWeight.Bold, fontSize = if (key == "Unlock") 11.sp else 18.sp)
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    if (recoveryQuestion.isEmpty()) {
                                        Toast.makeText(context, if (currentLanguage == "en") "No recovery question configured." else "د بیاموندنې پوښتنه نشته.", Toast.LENGTH_LONG).show()
                                    } else {
                                        showRecoveryUnlockDialog = true
                                    }
                                }
                            ) {
                                Text(text = if (currentLanguage == "en") "Forgot PIN?" else "پین کوډ هېر دی؟", color = MaterialTheme.colorScheme.primary)
                            }

                            TextButton(onClick = { showExitDialog = true }) {
                                Text(text = if (currentLanguage == "en") "Close App" else "بند کړئ", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                // 2. Password Lock Form
                if (securityType == "password") {
                    var passInputVal by remember { mutableStateOf("") }
                    var incorrectPassMsg by remember { mutableStateOf("") }

                    Column(
                        modifier = Modifier.fillMaxWidth(0.85f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = passInputVal,
                            onValueChange = { passInputVal = it },
                            label = { Text(text = if (currentLanguage == "en") "Password" else "پټ کوډ") },
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (incorrectPassMsg.isNotEmpty()) {
                            Text(text = incorrectPassMsg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }

                        Button(
                            onClick = {
                                        if (passInputVal == securityValue) {
                                            viewModel.authenticateSession()
                                        } else {
                                            incorrectPassMsg = if (currentLanguage == "en") "Wrong password. Try again!" else "غلط پاسورډ!"
                                            passInputVal = ""
                                        }
                                    },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(text = if (currentLanguage == "en") "Unlock" else "خلاص کړئ")
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    if (recoveryQuestion.isEmpty()) {
                                        Toast.makeText(context, if (currentLanguage == "en") "No recovery question configured." else "د بیاموندنې پوښتنه نشته.", Toast.LENGTH_LONG).show()
                                    } else {
                                        showRecoveryUnlockDialog = true
                                    }
                                }
                            ) {
                                Text(text = if (currentLanguage == "en") "Forgot Password?" else "پټ نوم هېر دی؟", color = MaterialTheme.colorScheme.primary)
                            }

                            TextButton(onClick = { showExitDialog = true }) {
                                Text(text = if (currentLanguage == "en") "Exit App" else "بند کړئ", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                // 3. Pattern Lock Form
                if (securityType == "pattern") {
                    var patternSelection by remember { mutableStateOf<List<Int>>(emptyList()) }
                    var patternIncorrectMsg by remember { mutableStateOf("") }

                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            text = if (currentLanguage == "en") "Connect your dot sequence to unlock" else "د خلاصیدو لپاره خپل پېټرن رسم کړئ",
                            style = MaterialTheme.typography.bodySmall
                        )

                        Column(
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            for (row in 0 until 3) {
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    for (col in 0 until 3) {
                                        val id = row * 3 + col
                                        val orderIdx = patternSelection.indexOf(id)
                                        val selected = orderIdx != -1

                                        Box(
                                            modifier = Modifier
                                                .size(54.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                                )
                                                .clickable {
                                                    if (selected) {
                                                        if (patternSelection.lastOrNull() == id) {
                                                            patternSelection = patternSelection.dropLast(1)
                                                        }
                                                    } else {
                                                        patternSelection = patternSelection + id
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(24.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (selected) MaterialTheme.colorScheme.primary 
                                                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (selected) {
                                                    Text(
                                                        text = (orderIdx + 1).toString(),
                                                        color = Color.White,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (patternSelection.isNotEmpty()) {
                            TextButton(onClick = { patternSelection = emptyList() }) {
                                Text(text = if (currentLanguage == "en") "Clear Drawing" else "پاکول", color = MaterialTheme.colorScheme.error)
                            }
                        }

                        if (patternIncorrectMsg.isNotEmpty()) {
                            Text(text = patternIncorrectMsg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = {
                                            val currentPatStr = patternSelection.joinToString(",")
                                            if (currentPatStr == securityValue) {
                                                viewModel.authenticateSession()
                                            } else {
                                                patternIncorrectMsg = if (currentLanguage == "en") "Pattern does not match!" else "غلط پېټرن رسم شو!"
                                                patternSelection = emptyList()
                                            }
                                        },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(text = if (currentLanguage == "en") "Unlock App" else "قلف بند کړئ")
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    if (recoveryQuestion.isEmpty()) {
                                        Toast.makeText(context, if (currentLanguage == "en") "No recovery question configured." else "د بیاموندنې پوښتنه نشته.", Toast.LENGTH_LONG).show()
                                    } else {
                                        showRecoveryUnlockDialog = true
                                    }
                                }
                            ) {
                                Text(text = if (currentLanguage == "en") "Forgot Pattern?" else "پېټرن هېر دی؟", color = MaterialTheme.colorScheme.primary)
                            }

                            TextButton(onClick = { showExitDialog = true }) {
                                Text(text = if (currentLanguage == "en") "Close App" else "بهر کېدل", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                // 4. Fingerprint Lock Preview Simulation
                if (securityType == "fingerprint") {
                    var isSimulatingScan by remember { mutableStateOf(false) }
                    val scanPulseAlpha by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (isSimulatingScan) 1f else 0.4f,
                        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                            animation = androidx.compose.animation.core.tween(750, easing = androidx.compose.animation.core.LinearEasing),
                            repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
                        )
                    )

                    LaunchedEffect(isSimulatingScan) {
                        if (isSimulatingScan) {
                            kotlinx.coroutines.delay(1500)
                            viewModel.authenticateSession()
                            isSimulatingScan = false
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(
                            modifier = Modifier
                                .size(100.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f * scanPulseAlpha),
                                    shape = CircleShape
                                )
                                .clickable {
                                    isSimulatingScan = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Fingerprint,
                                contentDescription = "Fingerprint sensor touch target",
                                tint = if (isSimulatingScan) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                modifier = Modifier.size(54.dp)
                            )
                        }

                        Text(
                            text = if (isSimulatingScan) {
                                if (currentLanguage == "en") "Verifying biometrics security..." else "د ګوتې نښه چک کیږي..."
                            } else {
                                if (currentLanguage == "en") "Tap sensor to authorize" else "د ننوتلو لپاره نښه کښیقاږئ"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        TextButton(onClick = { showExitDialog = true }) {
                            Text(text = if (currentLanguage == "en") "Exit App" else "اپلیکیشن بند کړئ", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    // High Fidelity Pattern Code Setup Wizard AlertDialog
    if (showPatternSetup) {
        var activePatternSeq by remember { mutableStateOf<List<Int>>(emptyList()) }
        var tempPatternSeq by remember { mutableStateOf<List<Int>>(emptyList()) }
        var isConfirmMode by remember { mutableStateOf(false) }
        var errorTxt by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showPatternSetup = false },
            title = {
                Text(
                    text = if (isConfirmMode) {
                        if (currentLanguage == "en") "Confirm Pattern" else "پېټرن تصدیق کړئ"
                    } else {
                        if (currentLanguage == "en") "Design Pattern Lock" else "فرعي پېټرن نښه وټاکئ"
                    },
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (isConfirmMode) {
                            if (currentLanguage == "en") "Re-connect dots to confirm" else "توري همغه شان بیا وټاکئ"
                        } else {
                            if (currentLanguage == "en") "Choose sequence of dots (min 4 dots)" else "لږ تر لږه ۴ نقطې یو له بل سره وصل کړي"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )

                    // 3x3 Dots Grid
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        for (row in 0 until 3) {
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                for (col in 0 until 3) {
                                    val id = row * 3 + col
                                    val position = activePatternSeq.indexOf(id)
                                    val selected = position != -1

                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                            )
                                            .clickable {
                                                if (selected) {
                                                    if (activePatternSeq.lastOrNull() == id) {
                                                        activePatternSeq = activePatternSeq.dropLast(1)
                                                    }
                                                } else {
                                                    activePatternSeq = activePatternSeq + id
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (selected) MaterialTheme.colorScheme.primary 
                                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (selected) {
                                                Text(
                                                    text = (position + 1).toString(),
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (activePatternSeq.isNotEmpty()) {
                        TextButton(onClick = { activePatternSeq = emptyList() }) {
                            Text(text = if (currentLanguage == "en") "Reset" else "له سره پاکول", color = MaterialTheme.colorScheme.error)
                        }
                    }

                    if (errorTxt.isNotEmpty()) {
                        Text(text = errorTxt, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (activePatternSeq.size < 4) {
                        errorTxt = if (currentLanguage == "en") "Please select at least 4 dots" else "باید حد اقل ۴ نقطې وي"
                    } else {
                        if (!isConfirmMode) {
                            tempPatternSeq = activePatternSeq
                            activePatternSeq = emptyList()
                            isConfirmMode = true
                            errorTxt = ""
                        } else {
                            if (activePatternSeq == tempPatternSeq) {
                                val finalStr = activePatternSeq.joinToString(",")
                                viewModel.setSecurity("pattern", finalStr)
                                showPatternSetup = false
                                showRecoverySetup = true
                                Toast.makeText(context, if (currentLanguage == "en") "Pattern code saved successfully!" else "پېټرن لاک بریا سره جوړ شو!", Toast.LENGTH_SHORT).show()
                            } else {
                                errorTxt = if (currentLanguage == "en") "Incorrect pattern draw! Restarting." else "پېټرن یو شان ندی!"
                                activePatternSeq = emptyList()
                            }
                        }
                    }
                }) {
                    Text(text = if (isConfirmMode) (if (currentLanguage == "en") "Save Pattern" else "خوندي کړئ") else (if (currentLanguage == "en") "Next" else "وروسته"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPatternSetup = false }) {
                    Text(text = if (currentLanguage == "en") "Cancel" else "بند کړئ")
                }
            }
        )
    }

    // High Fidelity PIN Setup Wizard AlertDialog
    if (showPinSetup) {
        var pinCodeBytes by remember { mutableStateOf("") }
        var tempPinCodeBytes by remember { mutableStateOf("") }
        var isConfirmMode by remember { mutableStateOf(false) }
        var errorPinMsg by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showPinSetup = false },
            title = {
                Text(
                    text = if (isConfirmMode) {
                        if (currentLanguage == "en") "Confirm PIN Code" else "پنکوډ تايد مې کړئ"
                    } else {
                        if (currentLanguage == "en") "Set Secure PIN" else "۴ هندی پین جوړ کړئ"
                    },
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (isConfirmMode) {
                            if (currentLanguage == "en") "Re-enter PIN sequence to verify" else "بیا خپل پنکوډ وليکئ"
                        } else {
                            if (currentLanguage == "en") "Enter a 4-digit setup PIN" else "خپل ۴ هندی پنکوډ ولیکئ"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (i in 0 until 4) {
                            val actVal = pinCodeBytes.getOrNull(i)
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (actVal != null) MaterialTheme.colorScheme.primary 
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                            )
                        }
                    }

                    if (errorPinMsg.isNotEmpty()) {
                        Text(text = errorPinMsg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                    }

                    // NumPad Selection Layout
                    val buttons = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "Clear", "0", "OK")
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (r in 0 until 4) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                for (c in 0 until 3) {
                                    val keyLabel = buttons[r * 3 + c]
                                    Button(
                                        onClick = {
                                            if (keyLabel == "Clear") {
                                                if (pinCodeBytes.isNotEmpty()) {
                                                    pinCodeBytes = pinCodeBytes.dropLast(1)
                                                }
                                            } else if (keyLabel == "OK") {
                                                if (pinCodeBytes.length < 4) {
                                                    errorPinMsg = if (currentLanguage == "en") "PIN must be exactly 4 digits" else "پنکوډ باید ۴ عدد وي"
                                                } else {
                                                    if (!isConfirmMode) {
                                                        tempPinCodeBytes = pinCodeBytes
                                                        pinCodeBytes = ""
                                                        isConfirmMode = true
                                                        errorPinMsg = ""
                                                    } else {
                                                        if (pinCodeBytes == tempPinCodeBytes) {
                                                            viewModel.setSecurity("pin", pinCodeBytes)
                                                            showPinSetup = false
                                                            showRecoverySetup = true
                                                            Toast.makeText(context, if (currentLanguage == "en") "PIN configured!" else "پین کوډ فعال شو!", Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            errorPinMsg = if (currentLanguage == "en") "PIN mismatch! Try again." else "پنکوډ یو شان ندی!"
                                                            pinCodeBytes = ""
                                                        }
                                                    }
                                                }
                                            } else {
                                                if (pinCodeBytes.length < 4) {
                                                    pinCodeBytes += keyLabel
                                                }
                                            }
                                        },
                                        modifier = Modifier.size(64.dp),
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (keyLabel == "Clear" || keyLabel == "OK") MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        contentPadding = PaddingValues(0.dp)
                                    ) {
                                        Text(text = keyLabel, fontWeight = FontWeight.Bold, fontSize = if (keyLabel == "Clear" || keyLabel == "OK") 12.sp else 18.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showPinSetup = false }) {
                    Text(text = if (currentLanguage == "en") "Cancel" else "بند کړئ")
                }
            }
        )
    }

    // High Fidelity Password Setup Wizard AlertDialog
    if (showPasswordSetup) {
        var pValue by remember { mutableStateOf("") }
        var tempPValue by remember { mutableStateOf("") }
        var isConfirmPass by remember { mutableStateOf(false) }
        var errorPassTxt by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showPasswordSetup = false },
            title = {
                Text(
                    text = if (isConfirmPass) {
                        if (currentLanguage == "en") "Confirm Password" else "پټ نوم تائید کړئ"
                    } else {
                        if (currentLanguage == "en") "Set Secure Password" else "پاسورډ جوړ کړئ"
                    },
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isConfirmPass) {
                            if (currentLanguage == "en") "Re-enter password configuration" else "پاسورډ تکرار کړئ"
                        } else {
                            if (currentLanguage == "en") "Enter password to block app access (min 3 chars)" else "د ننوتلو مخنیوي لپاره خپل پاسورډ کښیږئ"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )

                    OutlinedTextField(
                        value = if (isConfirmPass) tempPValue else pValue,
                        onValueChange = { if (isConfirmPass) tempPValue = it else pValue = it },
                        label = { Text(text = if (currentLanguage == "en") "Enter Password" else "پاسورډ ولیکئ") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (errorPassTxt.isNotEmpty()) {
                        Text(text = errorPassTxt, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (!isConfirmPass) {
                        if (pValue.trim().length < 3) {
                            errorPassTxt = if (currentLanguage == "en") "Password must be at least 3 symbols" else "باید حد اقل ۳ حرفونه وي"
                        } else {
                            isConfirmPass = true
                            errorPassTxt = ""
                        }
                    } else {
                        if (pValue == tempPValue) {
                            viewModel.setSecurity("password", pValue)
                            showPasswordSetup = false
                            showRecoverySetup = true
                            Toast.makeText(context, if (currentLanguage == "en") "Password activated successfully!" else "پاسورډ په بریالیتوب فعال شو!", Toast.LENGTH_SHORT).show()
                        } else {
                            errorPassTxt = if (currentLanguage == "en") "Password mismatch!" else "پاسورډ یو شان ندی!"
                            tempPValue = ""
                        }
                    }
                }) {
                    Text(text = if (isConfirmPass) (if (currentLanguage == "en") "Save Password" else "خوندي کړه") else (if (currentLanguage == "en") "Next" else "وروسته"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasswordSetup = false }) {
                    Text(text = if (currentLanguage == "en") "Cancel" else "بند کړئ")
                }
            }
        )
    }

    // Global Exit Confirmation Alert Dialog
    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = {
                Text(
                    text = if (currentLanguage == "en") "Exit Application" else "له اپلیکیشن څخه وتل",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            },
            text = {
                Text(text = if (currentLanguage == "en") "Are you sure you want to close and exit the application?" else "ایا ډاډه یاست چې غواړئ له اپلیکیشن څخه بهر شئ او بند یې کړئ؟")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExitDialog = false
                        (context as? android.app.Activity)?.finish()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(text = if (currentLanguage == "en") "Exit" else "وتل", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) {
                    Text(text = if (currentLanguage == "en") "Cancel" else "بندول")
                }
            }
        )
    }

    // Recovery Questions Setup Dialog
    if (showRecoverySetup) {
        val questions = if (currentLanguage == "en") {
            listOf(
                "What was your childhood nickname?",
                "What city were you born in?",
                "What is your favorite book?",
                "What is the name of your first school?",
                "What is your favorite food?",
                "Custom Security Question..."
            )
        } else {
            listOf(
                "ستاسو د ماشومتوب لقب څه و؟",
                "تاسو په کوم ښار کې پیدا شوي یاست؟",
                "ستاسو غوره کتاب کوم دی؟",
                "ستاسو د لومړي ښوونځي نوم څه دی؟",
                "ستاسو د خوښې خواړه څه دي؟",
                "خپله خوښه جوړه شوې پوښتنه وليکئ..."
            )
        }

        var selectedQuestionIdx by remember { mutableIntStateOf(0) }
        var customQuestionText by remember { mutableStateOf("") }
        var answerText by remember { mutableStateOf("") }
        var errorTextMsg by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showRecoverySetup = false },
            title = {
                Text(
                    text = if (currentLanguage == "en") "Setup Password Recovery" else "د شفر بیاموندنه منځته راوړل",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (currentLanguage == "en") {
                            "Select a security question and provide an answer to recover your app access if you forget your code."
                        } else {
                            "که خپل پټ پاسورډ هېر کړئ، ددې پوښتنې په ځوابولو کولي شئ اپلیکیشن بیرته خلاص کړئ."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )

                    Text(
                        text = if (currentLanguage == "en") "Choose Security Question:" else "امنیتي پوښتنه غوره کړئ:",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleSmall
                    )

                    questions.forEachIndexed { index, question ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedQuestionIdx = index }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedQuestionIdx == index,
                                onClick = { selectedQuestionIdx = index }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = question, style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    if (selectedQuestionIdx == 5) {
                        OutlinedTextField(
                            value = customQuestionText,
                            onValueChange = { customQuestionText = it },
                            label = { Text(text = if (currentLanguage == "en") "Custom Question" else "خپله پوښتنه ولیکئ") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    OutlinedTextField(
                        value = answerText,
                        onValueChange = { answerText = it },
                        label = { Text(text = if (currentLanguage == "en") "Your Secure Answer" else "ستاسو ډاډمن ځواب") },
                        singleLine = true,
                        placeholder = { Text(text = if (currentLanguage == "en") "Enter recovery answer" else "ځواب وليکئ") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (errorTextMsg.isNotEmpty()) {
                        Text(
                            text = errorTextMsg,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val finalQuestion = if (selectedQuestionIdx == 5) {
                            customQuestionText.trim()
                        } else {
                            questions[selectedQuestionIdx]
                        }

                        val finalAnswer = answerText.trim()

                        if (selectedQuestionIdx == 5 && finalQuestion.isEmpty()) {
                            errorTextMsg = if (currentLanguage == "en") "Please specify a question" else "مهرباني وکړئ پوښتنه وليکئ"
                        } else if (finalAnswer.isEmpty()) {
                            errorTextMsg = if (currentLanguage == "en") "Answer cannot be empty" else "ځواب خالي نشي کیدای"
                        } else {
                            viewModel.setRecovery(finalQuestion, finalAnswer)
                            showRecoverySetup = false
                            Toast.makeText(
                                context,
                                if (currentLanguage == "en") "Recovery question configured successfully!" else "د شفر بیاموندنې پوښتنه په بریا سره جوړه شوه!",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) {
                    Text(text = if (currentLanguage == "en") "Save Recovery" else "خوندي کړه")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRecoverySetup = false }) {
                    Text(text = if (currentLanguage == "en") "Cancel" else "بند کړئ")
                }
            }
        )
    }

    // Password Recovery Verification / Unlock Dialog
    if (showRecoveryUnlockDialog) {
        var answerUnlockInput by remember { mutableStateOf("") }
        var errorUnlockMsg by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showRecoveryUnlockDialog = false },
            title = {
                Text(
                    text = if (currentLanguage == "en") "Reset Security Lock" else "د شفر بیاموندنه",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (currentLanguage == "en") {
                            "Answer the security question to clear your app lock and restore full access:"
                        } else {
                            "د خلاصېدو لپاره خپلې غوره کړې پوښتنې ته ځواب ووایئ:"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = if (currentLanguage == "en") "Security Question:" else "ستاسو پوښتنه:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = recoveryQuestion,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    OutlinedTextField(
                        value = answerUnlockInput,
                        onValueChange = { answerUnlockInput = it },
                        label = { Text(text = if (currentLanguage == "en") "Your Answer" else "ستاسو ځواب") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (errorUnlockMsg.isNotEmpty()) {
                        Text(
                            text = errorUnlockMsg,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val input = answerUnlockInput.trim()
                        if (input.equals(recoveryAnswer.trim(), ignoreCase = true)) {
                            viewModel.authenticateSession()
                            viewModel.setSecurity("none", "") // reset security so they don't lock out
                            showRecoveryUnlockDialog = false
                            Toast.makeText(
                                context,
                                if (currentLanguage == "en") {
                                    "Access Granted! Security lock has been reset."
                                } else {
                                    "اپليکشن بریا سره خلاص شو او امنیتي کوډ لیرې شو!"
                                },
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            errorUnlockMsg = if (currentLanguage == "en") {
                                "Incorrect Answer! Try again."
                            } else {
                                "ستاسو ځواب ناسم دی! بیا هڅه وکړئ."
                            }
                        }
                    }
                ) {
                    Text(text = if (currentLanguage == "en") "Verify & Unlock" else "تائید کړه")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRecoveryUnlockDialog = false }) {
                    Text(text = if (currentLanguage == "en") "Cancel" else "بند کړه")
                }
            }
        )
    }
} // Box end
} // MaterialTheme end
} // CompositionLocalProvider end
} // MainAppScreen function end

// History List Row Component
@Composable
fun HistoryCardRow(
    item: HistoryEntity,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val formatter = remember { SimpleDateFormat("yyyy/MM/dd hh:mm a", Locale.getDefault()) }
    val dateString = remember(item.timestamp) { formatter.format(Date(item.timestamp)) }
    val isSecure = item.url.startsWith("https://")

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Rounded icon indicator badge
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        color = if (isSecure) Color(0xFFDCFCE7) else Color(0xFFFFEDD5),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isSecure) Icons.Default.Lock else Icons.Default.Language,
                    contentDescription = null,
                    tint = if (isSecure) Color(0xFF15803D) else Color(0xFFC2410C),
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title.ifEmpty { item.url },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = dateString,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete item",
                    tint = Color.Gray.copy(alpha = 0.6f)
                )
            }
        }
    }
}

// Bookmarks List Row Component
@Composable
fun FavoritesCardRow(
    item: FavoriteEntity,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    val isDark = !MaterialTheme.colorScheme.background.let {
        (it.red + it.green + it.blue) > 1.5f
    }
    BeautifulShortcutCard(
        item = item,
        isDark = isDark,
        onLaunch = onOpen,
        onDelete = onRemove
    )
}

// Beautiful Color Palette Chooser based on title string hash
fun getCardColorPalette(title: String, isDark: Boolean): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val hash = title.hashCode()
    val list = if (isDark) {
        listOf(
            Pair(Color(0xFF1E293B), Color(0xFF38BDF8)), // Cool Slate Blue
            Pair(Color(0xFF063327), Color(0xFF34D399)), // Emerald / Teal Green
            Pair(Color(0xFF2C163C), Color(0xFFC084FC)), // Royal Purple
            Pair(Color(0xFF3C1F16), Color(0xFFFB923C)), // Warm Sunset Orange
            Pair(Color(0xFF0F1E29), Color(0xFF22D3EE)), // Deep Cyan
            Pair(Color(0xFF1E1E2C), Color(0xFFF472B6))  // Rosy Magenta
        )
    } else {
        listOf(
            Pair(Color(0xFFF0F9FF), Color(0xFF0284C7)), // Sky/Ocean Blue
            Pair(Color(0xFFF0FDF4), Color(0xFF059669)), // Minty Fresh Emerald
            Pair(Color(0xFFFAF5FF), Color(0xFF7C3AED)), // Royal Purple
            Pair(Color(0xFFFFF7ED), Color(0xFFEA580C)), // Cozy Terracotta / Orange
            Pair(Color(0xFFECFEFF), Color(0xFF0891B2)), // Deep Cyan
            Pair(Color(0xFFFDF2F8), Color(0xFFDB2777))  // Warm Rose
        )
    }
    val index = kotlin.math.abs(hash) % list.size
    return list[index]
}

@Composable
fun BeautifulShortcutCard(
    item: FavoriteEntity,
    isDark: Boolean,
    onLaunch: () -> Unit,
    onDelete: () -> Unit
) {
    val (cardBg, accentColor) = remember(item.title, isDark) {
        getCardColorPalette(item.title, isDark)
    }

    val monogramLetter = remember(item.title) {
        item.title.trim().firstOrNull()?.toString()?.uppercase() ?: "W"
    }

    val displayUrl = remember(item.url) {
        item.url.replace("https://", "").replace("http://", "").replace("www.", "").substringBefore("/")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onLaunch() },
        colors = CardDefaults.cardColors(
            containerColor = cardBg
        ),
        shape = RoundedCornerShape(16.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            accentColor.copy(alpha = if (isDark) 0.15f else 0.12f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Elegant Monogram / website icon Circle
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(
                        color = accentColor.copy(alpha = if (isDark) 0.25f else 0.15f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                var isFaviconError by remember { mutableStateOf(false) }
                val domainName = remember(item.url) {
                    try {
                        val uri = java.net.URI(item.url)
                        var host = uri.host ?: ""
                        if (host.startsWith("www.")) {
                            host = host.substring(4)
                        }
                        if (host.isEmpty()) {
                            val cleaned = item.url.replace("https://", "").replace("http://", "")
                            val temp = cleaned.substringBefore("/")
                            if (temp.startsWith("www.")) temp.substring(4) else temp
                        } else {
                            host
                        }
                    } catch (e: Exception) {
                        val cleaned = item.url.replace("https://", "").replace("http://", "")
                        val temp = cleaned.substringBefore("/")
                        if (temp.startsWith("www.")) temp.substring(4) else temp
                    }
                }

                if (!isFaviconError) {
                    AsyncImage(
                        model = "https://www.google.com/s2/favicons?sz=128&domain=$domainName",
                        contentDescription = item.title,
                        modifier = Modifier.size(24.dp),
                        onError = { isFaviconError = true }
                    )
                } else {
                    Text(
                        text = monogramLetter,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = accentColor,
                        fontSize = 18.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Text Info
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) Color.White else Color(0xFF1E1E1E),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = null,
                        tint = if (isDark) Color.LightGray.copy(alpha = 0.5f) else Color.Gray.copy(alpha = 0.7f),
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = displayUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDark) Color.LightGray.copy(alpha = 0.6f) else Color.Gray.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Sleek Delete Button
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(28.dp)
                    .background(
                        color = if (isDark) Color.Black.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.4f),
                        shape = CircleShape
                    )
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Remove",
                    tint = if (isDark) Color.White.copy(alpha = 0.6f) else Color.Black.copy(alpha = 0.6f),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
fun FaviconImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val domain = remember(url) {
        try {
            val uri = java.net.URI(url)
            var host = uri.host ?: ""
            if (host.startsWith("www.")) {
                host = host.substring(4)
            }
            if (host.isEmpty()) {
                val cleaned = url.replace("https://", "").replace("http://", "")
                val temp = cleaned.substringBefore("/")
                if (temp.startsWith("www.")) temp.substring(4) else temp
            } else {
                host
            }
        } catch (e: Exception) {
            val cleaned = url.replace("https://", "").replace("http://", "")
            val temp = cleaned.substringBefore("/")
            if (temp.startsWith("www.")) temp.substring(4) else temp
        }
    }

    val faviconUrl = remember(domain) {
        "https://www.google.com/s2/favicons?sz=128&domain=$domain"
    }

    var isError by remember { mutableStateOf(false) }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        if (!isError) {
            AsyncImage(
                model = faviconUrl,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                onError = { isError = true }
            )
        } else {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxSize(0.6f)
            )
        }
    }
}

