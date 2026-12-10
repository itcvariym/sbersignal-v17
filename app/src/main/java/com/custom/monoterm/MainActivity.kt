package com.custom.monoterm

import android.Manifest
import android.app.Activity
import android.app.ActivityOptions
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Rect
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : Activity() {

    companion object {
        private const val DEFAULT_GEMINI_KEY = """"
    }

    sealed class DesktopItem {
        data class App(val info: ResolveInfo) : DesktopItem()
        data class Folder(val name: String, val apps: MutableList<ResolveInfo>) : DesktopItem()
        object EmptySlot : DesktopItem()
    }

    private lateinit var cbEnable: CheckBox
    private lateinit var btnGeminiKey: TextView
    private lateinit var btnEnableAccess: TextView
    private lateinit var btnRunClaudePro: TextView
    private lateinit var appsGrid: GridView
    private lateinit var tvTerminal: TextView
    private lateinit var terminalScroll: ScrollView
    private lateinit var aiSphere: Jarvis3DSphereView
    private lateinit var tvAiStatus: TextView

    private lateinit var searchBarBtn: TextView
    private lateinit var allAppsDrawer: LinearLayout
    private lateinit var etSearchApps: EditText
    private lateinit var allAppsGrid: GridView

    private lateinit var folderOverlay: LinearLayout
    private lateinit var folderCard: LinearLayout
    private lateinit var tvFolderTitle: TextView
    private lateinit var folderGrid: GridView

    private lateinit var dockPhone: ImageView
    private lateinit var dockGallery: ImageView
    private lateinit var dockCamera: ImageView

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isAutoListenEnabled = true
    private var torchEnabled = false
    private var touchStartY = 0f

    private var allInstalledApps: List<ResolveInfo> = emptyList()
    private val desktopItems = mutableListOf<DesktopItem>()
    private lateinit var bwFilter: ColorMatrixColorFilter
    private val geminiHistory = mutableListOf<Pair<String, String>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        cbEnable = findViewById(R.id.cbEnableInterface)
        btnGeminiKey = findViewById(R.id.btnGeminiKey)
        btnEnableAccess = findViewById(R.id.btnEnableAccess)
        btnRunClaudePro = findViewById(R.id.btnRunClaudePro)
        appsGrid = findViewById(R.id.appsGrid)
        tvTerminal = findViewById(R.id.tvTerminalStatus)
        terminalScroll = findViewById(R.id.terminalScroll)
        aiSphere = findViewById(R.id.aiSphere)
        tvAiStatus = findViewById(R.id.tvAiStatus)

        searchBarBtn = findViewById(R.id.searchBarBtn)
        allAppsDrawer = findViewById(R.id.allAppsDrawer)
        etSearchApps = findViewById(R.id.etSearchApps)
        allAppsGrid = findViewById(R.id.allAppsGrid)

        folderOverlay = findViewById(R.id.folderOverlay)
        folderCard = findViewById(R.id.folderCard)
        tvFolderTitle = findViewById(R.id.tvFolderTitle)
        folderGrid = findViewById(R.id.folderGrid)

        dockPhone = findViewById(R.id.dockPhone)
        dockGallery = findViewById(R.id.dockGallery)
        dockCamera = findViewById(R.id.dockCamera)

        initBwFilter()
        requestNeededPermissions()
        updateGeminiKeyBadge()

        cbEnable.setOnCheckedChangeListener { _, _ ->
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        }

        btnGeminiKey.setOnClickListener { showGeminiKeyDialog() }

        btnEnableAccess.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnRunClaudePro.setOnClickListener { view ->
            animateSpringTap(view)
            appendTerminal("> launching Claude_Pro.sh...")
            runTermuxCommand("bash ~/.shortcuts/Claude_Pro.sh || free-claude-code", background = false)
        }

        findViewById<View>(R.id.terminalBox).setOnClickListener { view ->
            animateSpringTap(view)
            appendTerminal("> opening Termux...")
            runTermuxCommand("bash ~/.shortcuts/Claude_Pro.sh || claude", background = false)
        }

        searchBarBtn.setOnClickListener { view ->
            animateSpringTap(view)
            openAppDrawerSmooth()
        }
        findViewById<View>(R.id.btnCloseDrawer).setOnClickListener { closeAppDrawerSmooth() }
        findViewById<View>(R.id.btnCloseFolder).setOnClickListener { closeFolderSmooth() }
        folderOverlay.setOnClickListener { closeFolderSmooth() }

        etSearchApps.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterAllApps(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        initJarvisVoice()
        setupSpeechRecognizer()

        aiSphere.setOnClickListener {
            isAutoListenEnabled = !isAutoListenEnabled
            if (isAutoListenEnabled) {
                startListeningCycle()
            } else {
                speechRecognizer?.stopListening()
                aiSphere.stateMode = 0
                tvAiStatus.text = "[ GEMINI STANDBY ]"
            }
        }

        buildExactDesktopFromScreenshot()
        setupBottomDock()
        playEntranceAnimations()
    }

    private fun playEntranceAnimations() {
        val views = listOf(findViewById<View>(R.id.textClock), findViewById(R.id.middleSection), appsGrid, findViewById(R.id.bottomDock))
        views.forEachIndexed { idx, v ->
            v.alpha = 0f
            v.translationY = 26f
            v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay((idx * 65).toLong())
                .setDuration(380)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
        }
    }

    private fun animateSpringTap(view: View, onEnd: (() -> Unit)? = null) {
        view.animate()
            .scaleX(0.90f)
            .scaleY(0.90f)
            .setDuration(90)
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(180)
                    .setInterpolator(OvershootInterpolator(2.2f))
                    .withEndAction { onEnd?.invoke() }
                    .start()
            }
            .start()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> touchStartY = ev.y
            MotionEvent.ACTION_UP -> {
                val deltaY = ev.y - touchStartY
                if (allAppsDrawer.visibility != View.VISIBLE && folderOverlay.visibility != View.VISIBLE) {
                    if (deltaY < -200f) {
                        openAppDrawerSmooth()
                        return true
                    } else if (deltaY > 230f && touchStartY < 340f) {
                        JarvisAccessibilityService.instance?.openNotifications()
                        return true
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onBackPressed() {
        when {
            folderOverlay.visibility == View.VISIBLE -> closeFolderSmooth()
            allAppsDrawer.visibility == View.VISIBLE -> closeAppDrawerSmooth()
            else -> {}
        }
    }

    override fun onResume() {
        super.onResume()
        val accActive = JarvisAccessibilityService.instance != null
        btnEnableAccess.text = if (accActive) "[ SYS: ON ]" else "[ SYS: OFF ]"
        btnEnableAccess.setTextColor(if (accActive) Color.WHITE else Color.parseColor("#777777"))
        updateGeminiKeyBadge()

        if (isAutoListenEnabled && aiSphere.stateMode == 0) {
            mainHandler.postDelayed({ startListeningCycle() }, 500)
        }
    }

    private fun getSavedGeminiKey(): String {
        val saved = getSharedPreferences("monoterm_prefs", Context.MODE_PRIVATE)
            .getString("gemini_api_key", "")?.trim() ?: ""
        return saved.ifEmpty { DEFAULT_GEMINI_KEY }
    }

    private fun updateGeminiKeyBadge() {
        val hasKey = getSavedGeminiKey().isNotEmpty()
        btnGeminiKey.text = if (hasKey) "[ GEMINI: 2.5 ]" else "[ + GEMINI KEY ]"
        btnGeminiKey.setTextColor(if (hasKey) Color.WHITE else Color.parseColor("#AAAAAA"))
    }

    private fun showGeminiKeyDialog() {
        val input = EditText(this).apply {
            hint = "Вставь API-ключ Gemini"
            setText(getSavedGeminiKey())
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setSingleLine(true)
        }

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Привязка J.A.R.V.I.S. к Google Gemini")
            .setMessage("API-ключ активен. При необходимости можешь обновить его здесь:")
            .setView(input)
            .setPositiveButton("Сохранить") { _, _ ->
                val key = input.text.toString().trim()
                getSharedPreferences("monoterm_prefs", Context.MODE_PRIVATE)
                    .edit().putString("gemini_api_key", key).apply()
                updateGeminiKeyBadge()
                appendTerminal("> Gemini API key updated.")
                speakJarvis("Ключ Джимини обновлен, сэр.")
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun initBwFilter() {
        val bwMatrix = ColorMatrix().apply {
            setSaturation(0f)
            val contrast = 1.35f
            val translate = (-.5f * contrast + .5f) * 255f
            postConcat(ColorMatrix(floatArrayOf(
                contrast, 0f, 0f, 0f, translate,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )))
        }
        bwFilter = ColorMatrixColorFilter(bwMatrix)
    }

    private fun requestNeededPermissions() {
        val perms = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.RECORD_AUDIO)
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.CAMERA)
        }
        if (perms.isNotEmpty()) {
            requestPermissions(perms.toTypedArray(), 101)
        }
    }

    private fun buildExactDesktopFromScreenshot() {
        val pm = packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        allInstalledApps = pm.queryIntentActivities(mainIntent, 0)
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        fun findApp(vararg keys: String): ResolveInfo? {
            return allInstalledApps.firstOrNull { info ->
                val lbl = info.loadLabel(pm).toString().lowercase()
                val pkg = info.activityInfo.packageName.lowercase()
                keys.any { k -> lbl.contains(k) || pkg.contains(k) }
            }
        }

        desktopItems.clear()

        // РЯД 1: [Пусто/Время] | СберБанк | Google | Каталог (ИИ)
        desktopItems.add(DesktopItem.EmptySlot)
        findApp("сбербанк", "ru.sberbankmobile")?.let { desktopItems.add(DesktopItem.App(it)) }
            ?: desktopItems.add(DesktopItem.EmptySlot)
        findApp("google", "googlequicksearchbox")?.let { desktopItems.add(DesktopItem.App(it)) }
            ?: desktopItems.add(DesktopItem.EmptySlot)

        val aiFolderApps = allInstalledApps.filter {
            val lbl = it.loadLabel(pm).toString().lowercase()
            val pkg = it.activityInfo.packageName.lowercase()
            listOf("gemini", "bard", "chatgpt", "openai", "claude", "deepseek", "perplexity", "grok").any { k -> lbl.contains(k) || pkg.contains(k) }
        }.toMutableList()
        desktopItems.add(DesktopItem.Folder("Каталог", aiFolderApps))

        // РЯД 2: [Пусто/Время] | Планер | Я.Музыка | Instagram
        desktopItems.add(DesktopItem.EmptySlot)
        findApp("планер", "planer", "planner", "todo")?.let { desktopItems.add(DesktopItem.App(it)) }
            ?: desktopItems.add(DesktopItem.EmptySlot)
        findApp("я.музыка", "музыка", "ru.yandex.music")?.let { desktopItems.add(DesktopItem.App(it)) }
            ?: desktopItems.add(DesktopItem.EmptySlot)
        findApp("instagram")?.let { desktopItems.add(DesktopItem.App(it)) }
            ?: desktopItems.add(DesktopItem.EmptySlot)

        // РЯД 3: SberPay | Худеем В... | Телега | Happ | Каталог (Терминал)
        findApp("sberpay", "сберпэй")?.let { desktopItems.add(DesktopItem.App(it)) }
        findApp("худеем", "health", "фитнес", "fatsecret", "yazio")?.let { desktopItems.add(DesktopItem.App(it)) }
        findApp("телега", "telegram", "org.telegram")?.let { desktopItems.add(DesktopItem.App(it)) }
        findApp("happ")?.let { desktopItems.add(DesktopItem.App(it)) }

        val termFolderApps = allInstalledApps.filter {
            val lbl = it.loadLabel(pm).toString().lowercase()
            val pkg = it.activityInfo.packageName.lowercase()
            listOf("termux", "macrodroid", "opencode", "shizuku", "mt manager").any { k -> lbl.contains(k) || pkg.contains(k) }
        }.toMutableList()
        desktopItems.add(DesktopItem.Folder("Каталог", termFolderApps))

        refreshDesktopGrid()
        filterAllApps("")
    }

    private fun refreshDesktopGrid() {
        val pm = packageManager
        appsGrid.adapter = object : BaseAdapter() {
            override fun getCount() = desktopItems.size
            override fun getItem(pos: Int) = desktopItems[pos]
            override fun getItemId(pos: Int) = pos.toLong()

            override fun getView(pos: Int, convertView: View?, parent: ViewGroup?): View {
                val item = desktopItems[pos]
                val container = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(4, 4, 4, 4)
                }

                when (item) {
                    is DesktopItem.EmptySlot -> {
                        val spacer = View(this@MainActivity).apply {
                            layoutParams = LinearLayout.LayoutParams(96, 118)
                        }
                        container.addView(spacer)
                    }

                    is DesktopItem.App -> {
                        val iconView = ImageView(this@MainActivity).apply {
                            layoutParams = LinearLayout.LayoutParams(98, 98)
                            setImageDrawable(item.info.loadIcon(pm))
                            colorFilter = bwFilter
                        }
                        val labelView = TextView(this@MainActivity).apply {
                            text = item.info.loadLabel(pm)
                            setTextColor(Color.parseColor("#B5B5B5"))
                            textSize = 9.5f
                            maxLines = 1
                            gravity = Gravity.CENTER
                            setPadding(0, 4, 0, 0)
                        }
                        container.addView(iconView)
                        container.addView(labelView)

                        container.setOnClickListener {
                            animateSpringTap(container) {
                                pm.getLaunchIntentForPackage(item.info.activityInfo.packageName)?.let { startActivity(it) }
                            }
                        }
                        container.setOnLongClickListener {
                            animateSpringTap(container)
                            showAppContextMenu(item.info, pos)
                            true
                        }
                    }

                    is DesktopItem.Folder -> {
                        val folderBox = LinearLayout(this@MainActivity).apply {
                            layoutParams = LinearLayout.LayoutParams(98, 98)
                            setBackgroundResource(R.drawable.folder_bg)
                            gravity = Gravity.CENTER
                            orientation = LinearLayout.VERTICAL
                            setPadding(6, 6, 6, 6)
                        }
                        val previewText = TextView(this@MainActivity).apply {
                            text = "● ● ●\n${item.apps.size}"
                            setTextColor(Color.WHITE)
                            textSize = 10f
                            gravity = Gravity.CENTER
                        }
                        folderBox.addView(previewText)

                        val labelView = TextView(this@MainActivity).apply {
                            text = item.name
                            setTextColor(Color.parseColor("#B5B5B5"))
                            textSize = 9.5f
                            maxLines = 1
                            gravity = Gravity.CENTER
                            setPadding(0, 4, 0, 0)
                        }
                        container.addView(folderBox)
                        container.addView(labelView)

                        container.setOnClickListener {
                            animateSpringTap(container) { openFolderSmooth(item) }
                        }
                    }
                }
                return container
            }
        }
    }

    private fun showAppContextMenu(info: ResolveInfo, position: Int) {
        val pm = packageManager
        val pkg = info.activityInfo.packageName
        val options = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            try {
                val launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
                val query = LauncherApps.ShortcutQuery().apply {
                    setPackage(pkg)
                    setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
                }
                val shortcuts = launcherApps.getShortcuts(query, Process.myUserHandle()) ?: emptyList()
                for (sc in shortcuts.take(3)) {
                    val label = sc.shortLabel?.toString() ?: continue
                    options.add("⚡ $label")
                    actions.add {
                        launcherApps.startShortcut(pkg, sc.id, null, null, Process.myUserHandle())
                    }
                }
            } catch (_: Exception) {}
        }

        options.add("🖥 Открыть в окне (режим ПК)")
        actions.add {
            val metrics = resources.displayMetrics
            launchAppInFreeformWindow(
                pkg,
                Rect(40, 140, metrics.widthPixels - 40, metrics.heightPixels / 2 + 120)
            )
        }

        options.add("ℹ О приложении")
        actions.add {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        }

        if (position > 0) {
            options.add("⬅ Переместить левее")
            actions.add {
                val item = desktopItems.removeAt(position)
                desktopItems.add(position - 1, item)
                refreshDesktopGrid()
            }
        }

        options.add("✕ Убрать с экрана")
        actions.add {
            desktopItems.removeAt(position)
            refreshDesktopGrid()
        }

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(info.loadLabel(pm))
            .setItems(options.toTypedArray()) { _, which -> actions[which].invoke() }
            .show()
    }

    private fun openFolderSmooth(folder: DesktopItem.Folder) {
        val pm = packageManager
        tvFolderTitle.text = folder.name
        folderOverlay.alpha = 0f
        folderOverlay.visibility = View.VISIBLE
        folderCard.scaleX = 0.85f
        folderCard.scaleY = 0.85f

        folderOverlay.animate().alpha(1f).setDuration(200).start()
        folderCard.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(260)
            .setInterpolator(OvershootInterpolator(1.4f))
            .start()

        folderGrid.adapter = object : BaseAdapter() {
            override fun getCount() = folder.apps.size
            override fun getItem(pos: Int) = folder.apps[pos]
            override fun getItemId(pos: Int) = pos.toLong()

            override fun getView(pos: Int, convertView: View?, parent: ViewGroup?): View {
                val info = folder.apps[pos]
                val box = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(6, 6, 6, 6)
                }
                val iv = ImageView(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(98, 98)
                    setImageDrawable(info.loadIcon(pm))
                    colorFilter = bwFilter
                }
                val tv = TextView(this@MainActivity).apply {
                    text = info.loadLabel(pm)
                    setTextColor(Color.WHITE)
                    textSize = 10f
                    maxLines = 1
                    gravity = Gravity.CENTER
                    setPadding(0, 6, 0, 0)
                }
                box.addView(iv)
                box.addView(tv)
                box.setOnClickListener {
                    animateSpringTap(box) {
                        closeFolderSmooth()
                        pm.getLaunchIntentForPackage(info.activityInfo.packageName)?.let { startActivity(it) }
                    }
                }
                return box
            }
        }
    }

    private fun closeFolderSmooth() {
        folderCard.animate().scaleX(0.88f).scaleY(0.88f).setDuration(150).start()
        folderOverlay.animate()
            .alpha(0f)
            .setDuration(160)
            .withEndAction { folderOverlay.visibility = View.GONE }
            .start()
    }

    private fun setupBottomDock() {
        val pm = packageManager
        val bindDockIcon = { view: ImageView, keys: List<String>, fallbackAction: Intent ->
            val match = allInstalledApps.firstOrNull { info ->
                val lbl = info.loadLabel(pm).toString().lowercase()
                val pkg = info.activityInfo.packageName.lowercase()
                keys.any { lbl.contains(it) || pkg.contains(it) }
            }
            if (match != null) {
                view.setImageDrawable(match.loadIcon(pm))
                view.colorFilter = bwFilter
                view.setOnClickListener {
                    animateSpringTap(view) {
                        pm.getLaunchIntentForPackage(match.activityInfo.packageName)?.let { startActivity(it) }
                    }
                }
            } else {
                view.setImageResource(android.R.drawable.ic_menu_call)
                view.setOnClickListener { startActivity(fallbackAction) }
            }
        }

        bindDockIcon(dockPhone, listOf("dialer", "contacts", "телефон"), Intent(Intent.ACTION_DIAL))
        bindDockIcon(dockGallery, listOf("gallery", "photos", "галерея", "фото"), Intent(Intent.ACTION_VIEW).setType("image/*"))
        bindDockIcon(dockCamera, listOf("camera", "камера"), Intent("android.media.action.IMAGE_CAPTURE"))
    }

    private fun openAppDrawerSmooth() {
        allAppsDrawer.alpha = 0f
        allAppsDrawer.translationY = 90f
        allAppsDrawer.visibility = View.VISIBLE
        etSearchApps.setText("")
        filterAllApps("")
        allAppsDrawer.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(240)
            .setInterpolator(DecelerateInterpolator(2f))
            .start()
    }

    private fun closeAppDrawerSmooth() {
        allAppsDrawer.animate()
            .alpha(0f)
            .translationY(80f)
            .setDuration(180)
            .withEndAction { allAppsDrawer.visibility = View.GONE }
            .start()
    }

    private fun filterAllApps(query: String) {
        val pm = packageManager
        val q = query.lowercase().trim()
        val list = if (q.isEmpty()) allInstalledApps else allInstalledApps.filter {
            it.loadLabel(pm).toString().lowercase().contains(q)
        }

        allAppsGrid.adapter = object : BaseAdapter() {
            override fun getCount() = list.size
            override fun getItem(pos: Int) = list[pos]
            override fun getItemId(pos: Int) = pos.toLong()

            override fun getView(pos: Int, convertView: View?, parent: ViewGroup?): View {
                val info = list[pos]
                val box = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(4, 6, 4, 6)
                }
                val iv = ImageView(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(98, 98)
                    setImageDrawable(info.loadIcon(pm))
                    colorFilter = bwFilter
                }
                val tv = TextView(this@MainActivity).apply {
                    text = info.loadLabel(pm)
                    setTextColor(Color.parseColor("#CCCCCC"))
                    textSize = 9.5f
                    maxLines = 1
                    gravity = Gravity.CENTER
                    setPadding(0, 5, 0, 0)
                }
                box.addView(iv)
                box.addView(tv)

                box.setOnClickListener {
                    animateSpringTap(box) {
                        closeAppDrawerSmooth()
                        pm.getLaunchIntentForPackage(info.activityInfo.packageName)?.let { startActivity(it) }
                    }
                }
                box.setOnLongClickListener {
                    animateSpringTap(box)
                    desktopItems.add(DesktopItem.App(info))
                    refreshDesktopGrid()
                    Toast.makeText(this@MainActivity, "Добавлено на рабочий стол", Toast.LENGTH_SHORT).show()
                    true
                }
                return box
            }
        }
    }

    private fun initJarvisVoice() {
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("ru", "RU")
                tts?.setPitch(0.80f)
                tts?.setSpeechRate(0.96f)

                val maleVoice = tts?.voices?.firstOrNull {
                    it.locale.language == "ru" && (it.name.contains("ruf", true) || it.name.contains("rud", true) || it.name.contains("male", true))
                }
                if (maleVoice != null) tts?.voice = maleVoice

                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post {
                            aiSphere.stateMode = 2
                            tvAiStatus.text = "[ GEMINI J.A.R.V.I.S. SPEAKING ]"
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            aiSphere.stateMode = 0
                            if (isAutoListenEnabled) startListeningCycle()
                            else tvAiStatus.text = "[ TAP SPHERE TO TALK ]"
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            aiSphere.stateMode = 0
                            if (isAutoListenEnabled) startListeningCycle()
                        }
                    }
                })
            }
        }
    }

    private fun speakJarvis(text: String) {
        speechRecognizer?.stopListening()
        appendTerminal("J.A.R.V.I.S.: $text")
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_utterance")
    }

    private fun setupSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                aiSphere.stateMode = 1
                tvAiStatus.text = "[ LISTENING... ]"
            }

            override fun onRmsChanged(rmsdB: Float) {
                aiSphere.voiceAmplitude = rmsdB.coerceAtLeast(0f)
            }

            override fun onResults(results: Bundle?) {
                aiSphere.voiceAmplitude = 0f
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) {
                    tvAiStatus.text = "> $text"
                    appendTerminal("> $text")
                    processVoiceCommand(text)
                } else if (isAutoListenEnabled) {
                    startListeningCycle()
                }
            }

            override fun onError(error: Int) {
                aiSphere.voiceAmplitude = 0f
                aiSphere.stateMode = 0
                if (isAutoListenEnabled && aiSphere.stateMode != 2) {
                    mainHandler.postDelayed({ startListeningCycle() }, 650)
                }
            }

            override fun onBeginningOfSpeech() {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                aiSphere.stateMode = 3
                tvAiStatus.text = "[ GEMINI THINKING... ]"
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun startListeningCycle() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (aiSphere.stateMode == 2) return
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {}
    }

    private fun processVoiceCommand(rawCommand: String) {
        val cmd = rawCommand.lowercase(Locale("ru"))
        val acc = JarvisAccessibilityService.instance

        // Быстрый мультиоконный режим ПК ("открой ютуб и клод код")
        if ((cmd.startsWith("открой ") || cmd.startsWith("запусти ")) && cmd.contains(" и ")) {
            val clean = cmd.removePrefix("открой ").removePrefix("запусти ").trim()
            val parts = clean.split(" и ").map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size >= 2) {
                openTwoAppsInPcWindows(parts[0], parts[1])
                return
            }
        }

        // Быстрый одиночный запуск
        if (cmd.startsWith("открой ") || cmd.startsWith("запусти ") || cmd.startsWith("включи ")) {
            val target = cmd.removePrefix("открой ").removePrefix("запусти ").removePrefix("включи ")
                .removeSuffix(" в окне").removeSuffix(" как на пк").trim()

            if (target.contains("фонар")) {
                toggleFlashlight()
                speakJarvis(if (torchEnabled) "Фонарик включен, сэр." else "Фонарик выключен.")
                return
            }

            val inWindow = cmd.contains("окн") || cmd.contains("пк") || cmd.contains("комп")
            if (launchSingleTarget(target, asFreeformWindow = inWindow)) {
                speakJarvis(if (inWindow) "Открываю $target в окне, сэр." else "Открываю $target.")
                return
            }
        }

        when {
            cmd.contains("сколько времени") || cmd.contains("который час") -> {
                val timeStr = SimpleDateFormat("HH:mm", Locale("ru")).format(Date())
                speakJarvis("Сейчас $timeStr, сэр.")
            }
            cmd.contains("нажми ") -> {
                val target = rawCommand.substringAfter("нажми ", "").trim()
                val clicked = acc?.clickNodeByText(target) ?: false
                if (clicked) speakJarvis("Нажимаю $target.")
                else speakJarvis("Кнопка $target не найдена.")
            }
            else -> {
                askGoogleGeminiAgent(rawCommand)
            }
        }
    }

    private fun askGoogleGeminiAgent(userMessage: String) {
        val apiKey = getSavedGeminiKey()
        if (apiKey.isEmpty()) {
            mainHandler.post {
                speakJarvis("Сэр, ключ Джимини не задан.")
            }
            return
        }

        mainHandler.post {
            aiSphere.stateMode = 3
            tvAiStatus.text = "[ GEMINI 2.5 AGENT... ]"
        }

        thread {
            try {
                geminiHistory.add("user" to userMessage)
                if (geminiHistory.size > 10) geminiHistory.removeAt(0)

                val contentsArray = JSONArray()
                for ((role, msgText) in geminiHistory) {
                    val partObj = JSONObject().put("text", msgText)
                    val contentObj = JSONObject()
                        .put("role", if (role == "assistant") "model" else "user")
                        .put("parts", JSONArray().put(partObj))
                    contentsArray.put(contentObj)
                }

                val systemPrompt = "Ты ДЖАРВИС (J.A.R.V.I.S.), голосовой ИИ-агент управления Android-смартфоном на базе Google Gemini. " +
                    "Отвечай на русском языке кратко (1-2 предложения), четко, вежливо, обращаясь на 'сэр', без markdown и списков. " +
                    "Если пользователь просит выполнить действие на телефоне (даже в свободной разговорной форме, например 'темно тут', 'сделай потише', 'хочу посмотреть ютуб и поработать в терминале', 'зайди в телегу', 'открой шторку', 'вернись назад', 'нажми кнопку ОК'), добавь в самом конце ответа ОДИН служебный тег:\n" +
                    "[ACTION:TORCH_ON] или [ACTION:TORCH_OFF] - фонарик\n" +
                    "[ACTION:VOL_UP], [ACTION:VOL_DOWN], [ACTION:VOL_MUTE] - громкость\n" +
                    "[ACTION:WIFI] - настройки сети\n" +
                    "[ACTION:NOTIFICATIONS] - шторка уведомлений\n" +
                    "[ACTION:BACK] - назад\n" +
                    "[ACTION:HOME] - главный экран\n" +
                    "[ACTION:SWIPE_UP] - пролистать вниз\n" +
                    "[ACTION:CLICK:текст_кнопки] - нажать кнопку на экране\n" +
                    "[ACTION:OPEN:название_приложения] - открыть приложение (youtube, telegram, sber, music, instagram, google, termux, camera, settings)\n" +
                    "[ACTION:PC_WINDOWS:приложение1,приложение2] - открыть два приложения одновременно в окнах как на ПК (например youtube,termux)\n" +
                    "[ACTION:TERMUX:команда] - выполнить задачу в Claude Code / Termux\n" +
                    "Если это обычный разговор или вопрос без действий с телефоном - отвечай без тегов."

                val sysInstruction = JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemPrompt))
                )

                val payload = JSONObject()
                    .put("system_instruction", sysInstruction)
                    .put("contents", contentsArray)

                val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey"
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    connectTimeout = 10000
                    readTimeout = 15000
                    doOutput = true
                }

                OutputStreamWriter(conn.outputStream, "UTF-8").use { it.write(payload.toString()) }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val rawResponse = BufferedReader(InputStreamReader(stream, "UTF-8")).use { it.readText() }

                if (code in 200..299) {
                    val json = JSONObject(rawResponse)
                    val fullReply = json.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text")
                        .trim()

                    geminiHistory.add("assistant" to fullReply)
                    mainHandler.post { handleGeminiAgentResponse(fullReply) }
                } else {
                    mainHandler.post {
                        appendTerminal("[GEMINI ERR $code]")
                        speakJarvis("Ошибка запроса к Джимини, сэр. Проверьте интернет или VPN.")
                    }
                }
            } catch (e: Exception) {
                mainHandler.post {
                    speakJarvis("Нет связи с серверами Джимини, сэр.")
                }
            }
        }
    }

    private fun handleGeminiAgentResponse(fullReply: String) {
        val acc = JarvisAccessibilityService.instance
        val actionRegex = Regex("\\[ACTION:([^\\]]+)\\]")
        val match = actionRegex.find(fullReply)
        val spokenText = fullReply.replace(actionRegex, "").replace("*", "").replace("#", "").trim()

        if (match != null) {
            val actionPayload = match.groupValues[1].trim()
            appendTerminal("> AGENT: $actionPayload")

            when {
                actionPayload == "TORCH_ON" -> if (!torchEnabled) toggleFlashlight()
                actionPayload == "TORCH_OFF" -> if (torchEnabled) toggleFlashlight()
                actionPayload == "VOL_UP" -> adjustVolume(AudioManager.ADJUST_RAISE)
                actionPayload == "VOL_DOWN" -> adjustVolume(AudioManager.ADJUST_LOWER)
                actionPayload == "VOL_MUTE" -> adjustVolume(AudioManager.ADJUST_MUTE)
                actionPayload == "WIFI" -> startActivity(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                actionPayload == "NOTIFICATIONS" -> acc?.openNotifications()
                actionPayload == "BACK" -> acc?.goBack()
                actionPayload == "HOME" -> acc?.goHome()
                actionPayload == "SWIPE_UP" -> acc?.swipeScreen(up = true)
                actionPayload.startsWith("CLICK:") -> {
                    val btnText = actionPayload.removePrefix("CLICK:").trim()
                    acc?.clickNodeByText(btnText)
                }
                actionPayload.startsWith("OPEN:") -> {
                    val appName = actionPayload.removePrefix("OPEN:").trim()
                    launchSingleTarget(appName, asFreeformWindow = false)
                }
                actionPayload.startsWith("PC_WINDOWS:") -> {
                    val apps = actionPayload.removePrefix("PC_WINDOWS:").split(",")
                    if (apps.size >= 2) {
                        openTwoAppsInPcWindows(apps[0].trim(), apps[1].trim())
                        return
                    }
                }
                actionPayload.startsWith("TERMUX:") -> {
                    val termCmd = actionPayload.removePrefix("TERMUX:").trim()
                    runTermuxCommand("free-claude-code -p \"$termCmd\"", background = false)
                }
            }
        }

        if (spokenText.isNotEmpty()) {
            speakJarvis(spokenText)
        }
    }

    private fun openTwoAppsInPcWindows(app1Query: String, app2Query: String) {
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val margin = 24

        val topWindowBounds = Rect(margin, 110, w - margin, (h * 0.49f).toInt())
        val bottomWindowBounds = Rect(margin, (h * 0.50f).toInt(), w - margin, h - 90)

        appendTerminal("> PC-WINDOWS: [$app1Query] + [$app2Query]")

        val pkg1 = resolvePackageForQuery(app1Query)
        val pkg2 = resolvePackageForQuery(app2Query)

        if (pkg1 != null) {
            if (pkg1 == "com.termux") runTermuxCommand("bash ~/.shortcuts/Claude_Pro.sh || claude", background = false)
            launchAppInFreeformWindow(pkg1, topWindowBounds)
        }

        if (pkg2 != null) {
            mainHandler.postDelayed({
                if (pkg2 == "com.termux") runTermuxCommand("bash ~/.shortcuts/Claude_Pro.sh || claude", background = false)
                launchAppInFreeformWindow(pkg2, bottomWindowBounds)
            }, 650)
        }

        if (pkg1 != null || pkg2 != null) {
            speakJarvis("Открываю $app1Query и $app2Query в оконном режиме, сэр.")
        } else {
            speakJarvis("Указанные приложения не найдены, сэр.")
        }
    }

    private fun launchAppInFreeformWindow(packageName: String, bounds: Rect) {
        val pm = packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName) ?: return
        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
            Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
        )

        try {
            val options = ActivityOptions.makeBasic()
            options.setLaunchBounds(bounds)
            try {
                val method = ActivityOptions::class.java.getMethod("setLaunchWindowingMode", Int::class.javaPrimitiveType)
                method.invoke(options, 5)
            } catch (_: Exception) {}
            startActivity(launchIntent, options.toBundle())
        } catch (_: Exception) {
            startActivity(launchIntent)
        }
    }

    private fun launchSingleTarget(query: String, asFreeformWindow: Boolean): Boolean {
        val pkg = resolvePackageForQuery(query) ?: return false
        if (pkg == "com.termux" && (query.contains("клод") || query.contains("claude") || query.contains("склад") || query.contains("код"))) {
            runTermuxCommand("bash ~/.shortcuts/Claude_Pro.sh || claude", background = false)
        }
        if (asFreeformWindow) {
            val metrics = resources.displayMetrics
            launchAppInFreeformWindow(pkg, Rect(36, 140, metrics.widthPixels - 36, (metrics.heightPixels * 0.62f).toInt()))
        } else {
            packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
        }
        return true
    }

    private fun resolvePackageForQuery(rawQuery: String): String? {
        val q = rawQuery.lowercase().trim()
        val aliases = mapOf(
            "ютюб" to "youtube", "ютуб" to "youtube", "youtube" to "youtube",
            "клод" to "com.termux", "клод код" to "com.termux", "claude" to "com.termux",
            "склад кодом" to "com.termux", "терминал" to "com.termux", "термукс" to "com.termux",
            "гугл" to "google", "google" to "google", "хром" to "chrome",
            "телегу" to "telegram", "телеграм" to "telegram", "тг" to "telegram",
            "сбер" to "sberbankmobile", "сбербанк" to "sberbankmobile", "сберпэй" to "sberpay",
            "музыку" to "music", "яндекс музыку" to "music",
            "инсту" to "instagram", "инстаграм" to "instagram",
            "хапп" to "happ", "happ" to "happ", "худеем" to "худеем",
            "настройки" to "settings", "камеру" to "camera", "галерею" to "gallery",
            "планер" to "планер", "калькулятор" to "calc"
        )

        for ((key, target) in aliases) {
            if (q.contains(key)) {
                if (target == "com.termux") return "com.termux"
                val found = allInstalledApps.firstOrNull {
                    it.loadLabel(packageManager).toString().lowercase().contains(target) ||
                    it.activityInfo.packageName.lowercase().contains(target)
                }
                if (found != null) return found.activityInfo.packageName
            }
        }

        val directMatch = allInstalledApps.firstOrNull {
            it.loadLabel(packageManager).toString().lowercase().contains(q) ||
            it.activityInfo.packageName.lowercase().contains(q)
        }
        return directMatch?.activityInfo?.packageName
    }

    private fun toggleFlashlight() {
        try {
            val camManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = camManager.cameraIdList.firstOrNull() ?: return
            torchEnabled = !torchEnabled
            camManager.setTorchMode(cameraId, torchEnabled)
        } catch (_: Exception) {}
    }

    private fun adjustVolume(direction: Int) {
        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
    }

    private fun runTermuxCommand(command: String, background: Boolean) {
        try {
            val intent = Intent().apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                action = "com.termux.RUN_COMMAND"
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", command))
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", background)
            }
            startService(intent)
        } catch (_: Exception) {
            appendTerminal("[ERR] allow-external-apps=true")
        }
    }

    private fun appendTerminal(line: String) {
        mainHandler.post {
            tvTerminal.append("\n$line")
            terminalScroll.post { terminalScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    override fun onDestroy() {
        isAutoListenEnabled = false
        speechRecognizer?.destroy()
        tts?.shutdown()
        super.onDestroy()
    }
}
