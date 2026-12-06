package app.zill

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import java.io.File
import java.io.FileOutputStream
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var orb: Orb
    private lateinit var status: TextView
    private lateinit var modeBtn: TextView
    private lateinit var voicePage: LinearLayout
    private lateinit var chatPage: LinearLayout
    private lateinit var tabVoice: TextView
    private lateinit var tabChat: TextView
    private lateinit var tabLearn: TextView
    private lateinit var learnPage: LinearLayout
    private lateinit var learnStats: TextView
    private lateinit var learnLog: TextView
    private lateinit var learnScroll: ScrollView
    private lateinit var learnBtn: TextView
    @Volatile private var learning = false
    @Volatile private var learnStop = false
    private var lastUserText: String? = null
    private lateinit var msgs: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private val h = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("zill", MODE_PRIVATE) }
    private val cmds by lazy { Commands(this) { userName() } }
    private val mind by lazy { Mind(this) { userName() } }
    private val engine: Engine by lazy {
        Engines.create(this, { Engines.cfgOf(prefs) }, { userName() }, { prefs.getString("engine", "auto") ?: "auto" })
    }
    private val purple = 0xFF9575CD.toInt()
    private val dim = 0xFF8A8FA3.toInt()

    private val tick = object : Runnable {
        override fun run() {
            orb.state = Bus.state; orb.level = Bus.level
            status.text = if (Bus.dl >= 0) "بنزّل النموذج الأوفلاين: ${Bus.dl}%" else Bus.status
            h.postDelayed(this, 80)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun sleepMode() = prefs.getString("standby", "wake") == "sleep"
    private fun userName(): String =
        (prefs.getString("name", "") ?: "").replace(Regex("^\\s*(?:يا\\s+)+"), "").trim()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        orb = Orb(this).apply { setOnClickListener { send("WAKE") } }
        status = TextView(this).apply {
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(0xFFE0E0E0.toInt())
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            text = "..."
        }
        modeBtn = TextView(this).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(dim)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { toggleMode() }
        }
        voicePage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), dp(16))
            addView(orb, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(status, LinearLayout.LayoutParams(-1, -2))
            addView(modeBtn, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }

        // ----- واجهة الكتابة -----
        msgs = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
        }
        scroll = ScrollView(this).apply { addView(msgs) }
        input = EditText(this).apply {
            hint = "اكتب رسالتك أو أمرك..."
            setHintTextColor(dim)
            setTextColor(Color.WHITE)
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(0xFF1A2033.toInt()) }
            setOnEditorActionListener { _, act, _ ->
                if (act == EditorInfo.IME_ACTION_SEND) { sendChat(); true } else false
            }
        }
        val sendBtn = TextView(this).apply {
            text = "إرسال"
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(0xFF6A4FB6.toInt()) }
            setOnClickListener { sendChat() }
        }
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
            addView(input, LinearLayout.LayoutParams(0, -2, 1f))
            addView(sendBtn, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
        }
        chatPage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(inputRow, LinearLayout.LayoutParams(-1, -2))
        }

        // ----- واجهة التعلّم -----
        learnStats = TextView(this).apply { textSize = 15f; setTextColor(Color.WHITE); setPadding(dp(16), dp(12), dp(16), dp(8)) }
        learnLog = TextView(this).apply {
            textSize = 14f; setTextColor(0xFFC9CCDA.toInt()); setPadding(dp(16), dp(8), dp(16), dp(16)); setTextIsSelectable(true)
        }
        learnScroll = ScrollView(this).apply { addView(learnLog) }
        fun lbtn(t: String, f: () -> Unit) = TextView(this).apply {
            text = t; textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(dp(10), dp(12), dp(10), dp(12))
            background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(0xFF6A4FB6.toInt()) }
            setOnClickListener { f() }
        }
        learnBtn = lbtn("ابدأ جلسة تعلّم") { toggleLearn() }
        val repBtn = lbtn("إرسال التقرير") { shareReport() }
        val copyBtn = lbtn("نسخ") { copyReport() }
        val expBtn = lbtn("تصدير للتدريب") { exportTraining() }
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), 0, dp(12), dp(8))
            addView(learnBtn, LinearLayout.LayoutParams(0, -2, 2f).apply { marginEnd = dp(6) })
            addView(repBtn, LinearLayout.LayoutParams(0, -2, 2f).apply { marginEnd = dp(6) })
            addView(copyBtn, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
            addView(expBtn, LinearLayout.LayoutParams(0, -2, 2f))
        }
        learnPage = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(learnStats, LinearLayout.LayoutParams(-1, -2))
            addView(btnRow, LinearLayout.LayoutParams(-1, -2))
            addView(learnScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        }

        // ----- شريط التبويبات -----
        fun tab(t: String) = TextView(this).apply {
            text = t
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(14))
        }
        tabVoice = tab("🎙  صوتي").apply { setOnClickListener { showTab(true) } }
        tabChat = tab("⌨  كتابة").apply { setOnClickListener { showTab(false) } }
        tabLearn = tab("🎓  تعلّم").apply { setOnClickListener { showPage(2) } }
        val gear = tab("⚙").apply { setTextColor(Color.WHITE); setOnClickListener { menu() } }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(tabVoice, LinearLayout.LayoutParams(0, -2, 1f))
            addView(tabChat, LinearLayout.LayoutParams(0, -2, 1f))
            addView(tabLearn, LinearLayout.LayoutParams(0, -2, 1f))
            addView(gear, LinearLayout.LayoutParams(dp(56), -2))
        }

        val content = FrameLayout(this).apply {
            addView(voicePage, FrameLayout.LayoutParams(-1, -1))
            addView(chatPage, FrameLayout.LayoutParams(-1, -1))
            addView(learnPage, FrameLayout.LayoutParams(-1, -1))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(0xFF0B0F1A.toInt())
            addView(bar, LinearLayout.LayoutParams(-1, -2))
            addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
            setOnApplyWindowInsetsListener { v, ins ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                    v.setPadding(i.left, i.top, i.right, i.bottom)
                } else {
                    v.setPadding(0, ins.systemWindowInsetTop, 0, ins.systemWindowInsetBottom)
                }
                ins
            }
        }
        setContentView(root)
        loadChat()
        showTab(true)
        refreshMode()

        val need = ArrayList<String>()
        for (p in listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS))
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        startSvc()
    }

    override fun onResume() {
        super.onResume(); Bus.fg = true; GemBridge.inMulti = isInMultiWindowMode; startSvc(); h.post(tick)
        if (::learnStats.isInitialized) refreshLearn()
        input.hint = "اكتب رسالتك... (" + Engines.activeText(this, prefs).substringBefore("\n").substringBefore(" — ") + ")"
    }
    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        GemBridge.inMulti = isInMultiWindowMode
    }
    override fun onPause() { Bus.fg = false; h.removeCallbacks(tick); super.onPause() }

    private fun startSvc() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            startForegroundService(Intent(this, VoiceService::class.java))
        else Bus.status = "محتاج صلاحية الميكروفون عشان أسمعك"
    }

    private fun send(action: String) {
        startService(Intent(this, VoiceService::class.java).setAction(action))
    }

    // ===== التبويبات =====
    private fun showTab(voice: Boolean) = showPage(if (voice) 0 else 1)

    private fun showPage(p: Int) {
        voicePage.visibility = if (p == 0) View.VISIBLE else View.GONE
        chatPage.visibility = if (p == 1) View.VISIBLE else View.GONE
        learnPage.visibility = if (p == 2) View.VISIBLE else View.GONE
        tabVoice.setTextColor(if (p == 0) purple else dim)
        tabChat.setTextColor(if (p == 1) purple else dim)
        tabLearn.setTextColor(if (p == 2) purple else dim)
        if (p == 1) {
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        } else {
            val tk = input.windowToken
            if (tk != null) (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(tk, 0)
        }
        if (p == 2) { refreshLearn(); startPoll() }
    }

    // ===== التعلّم من المعلم + التقرير =====
    private var lastLearnLog = ""
    private var pollUntil = 0L
    private val mindN by lazy { MindExport.count() + BigCorpus.count() }
    private fun startPoll() { pollUntil = System.currentTimeMillis() + 25_000L; h.removeCallbacks(learnPoll); h.post(learnPoll) }
    private val learnPoll: Runnable = object : Runnable {
        override fun run() {
            val t = Learner.lines()
            if (t != lastLearnLog) { lastLearnLog = t; learnLog.text = t; learnScroll.post { learnScroll.fullScroll(View.FOCUS_DOWN) } }
            if (::learnStats.isInitialized) refreshLearn()
            if (Learner.running || CmdGen.running || CloudTrainer.running || System.currentTimeMillis() < pollUntil) h.postDelayed(this, 1500L)
        }
    }

    private fun refreshLearn() {
        val cfg = Engines.cfgOf(prefs)
        learnStats.text = Know.of(this).stats() + "\n" +
            "أمثلة التدريب الجاهزة: ${Know.of(this).learnedCount() + CmdGen.count(this) + mindN} (الحد الأدنى ${CloudTrainer.MIN_EXAMPLES})\n" +
            (if (cfg.second.isNotBlank()) "المعلم: ${cfg.third}" else if (GemBridge.anyInstalled(this)) "المعلم: " + GemBridge.ALL.filter { GemBridge.installed(this, it) }.joinToString(" و") { it.name } + " (من غير مفتاح)" else "⚠ لا جيميناي ولا شات جي بي تي ولا كلود متسطّبين")
    }

    private fun logLine(s: String) {
        learnLog.append(s + "\n\n")
        if (learnLog.text.length > 20000) learnLog.text = learnLog.text.toString().takeLast(12000)
        learnScroll.post { learnScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun toggleLearn() {
        if (learning) { learnStop = true; learnBtn.text = "بوقف..."; return }
        val cfg = Engines.cfgOf(prefs)
        val hasKey = cfg.second.isNotBlank()
        val np = Council.providers(this).size
        val busy = Learner.running || CmdGen.running || CloudTrainer.running
        val opts = ArrayList<Pair<String, () -> Unit>>()
        fun needKey(f: () -> Unit) = { if (np == 0) startViaApp() else f() }
        if (busy) opts.add("⏹ إيقاف اللي شغال في الخلفية" to { LearnService.stop(this); logLine("⏹ بوقف...") })
        else {
            opts.add("♾ وسيط جيميناي ⇄ شات جي بي تي: تعلّم مستمر (من غير مفاتيح)" to { startViaApp() })
            opts.add("(اختياري، بمزوّدين أونلاين) ✦ تلقائي بالكامل: يتعلّم ← يولّد أوامر ← يدرّب نفسه ← يركّب النموذج" to needKey {
                CloudTrainer.ready(this)?.let { m -> Toast.makeText(this, m, Toast.LENGTH_LONG).show(); trainDialog(); return@needKey }
                LearnService.start(this, 1500, "auto"); logLine("▶ بدأ الوضع التلقائي في الخلفية (هياخد ساعات). تقدر تقفل الشاشة"); startPoll()
            })
            opts.add("تعلّم في الخلفية بالمجلس ($np مزوّد)" to needKey {
                AlertDialog.Builder(this).setTitle("كام إجابة يتعلّمها؟").setItems(arrayOf("200", "1000", "3000", "10000")) { _, j ->
                    LearnService.start(this, intArrayOf(200, 1000, 3000, 10000)[j]); logLine("▶ بدأ التعلّم في الخلفية"); startPoll()
                }.show()
            })
            opts.add("ولّد أمثلة أوامر (موجود ${CmdGen.count(this)})" to needKey { LearnService.start(this, 12, "cmd"); logLine("▶ بولّد أمثلة أوامر"); startPoll() })
            opts.add("(اختياري، محتاج حساب سحابي) درّب النموذج وركّبه" to {
                CloudTrainer.ready(this)?.let { m -> Toast.makeText(this, m, Toast.LENGTH_LONG).show(); trainDialog() }
                    ?: run { LearnService.start(this, 0, "train"); logLine("▶ بدأ التدريب السحابي"); startPoll() }
            })
            opts.add("(اختياري) إعداد حساب التدريب السحابي" to { trainDialog() })
        }
        AlertDialog.Builder(this).setTitle("التعلّم").setItems(opts.map { it.first }.toTypedArray()) { _, i -> opts[i].second() }.show()
    }

    /** مفاتيح التدريب السحابي */
    private fun trainDialog() {
        fun field(label: String, v: String) = EditText(this).apply { hint = label; setText(v); setSingleLine() }
        val hf = field("توكن Hugging Face (صلاحية Write)", prefs.getString("hf_token", "") ?: "")
        val ku = field("اسم المستخدم في Kaggle", prefs.getString("kg_user", "") ?: "")
        val kk = field("توكن Kaggle (API)", prefs.getString("kg_key", "") ?: "")
        val cb = android.widget.CheckBox(this).apply {
            text = "ضمّ محادثاتي الشخصية في التدريب (بتتبعت لـ Hugging Face وKaggle)"; isChecked = prefs.getBoolean("train_convo", false)
        }
        val curBase = CloudTrainer.base(prefs)
        val rg = android.widget.RadioGroup(this)
        CloudTrainer.BASES.forEachIndexed { i, b ->
            rg.addView(android.widget.RadioButton(this).apply { id = 7000 + i; text = b.second; isChecked = (b.first == curBase) })
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(40, 20, 40, 0)
            addView(TextView(this@MainActivity).apply { text = "حجم النموذج اللي هيتدرّب:" })
            addView(rg)
            addView(hf); addView(ku); addView(kk); addView(cb)
        }
        AlertDialog.Builder(this).setTitle("التدريب السحابي").setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                prefs.edit().putString("hf_token", hf.text.toString().trim()).putString("kg_user", ku.text.toString().trim())
                    .putString("kg_key", kk.text.toString().trim()).putBoolean("train_convo", cb.isChecked)
                    .putString("train_base", CloudTrainer.BASES[(0 until CloudTrainer.BASES.size).firstOrNull { rg.checkedRadioButtonId == 7000 + it } ?: 1].first).apply()
                Toast.makeText(this, "اتحفظ", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("صفحة توكن HF") { _, _ -> go(Intent(Intent.ACTION_VIEW, Uri.parse("https://huggingface.co/settings/tokens"))) }
            .setNegativeButton("صفحة Kaggle") { _, _ -> go(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.kaggle.com/settings"))) }
            .show()
    }

    private fun askCount(f: (Int) -> Unit) {
        AlertDialog.Builder(this).setTitle("كام سؤال في الجلسة؟")
            .setItems(arrayOf("5 أسئلة", "10 أسئلة", "20 سؤال")) { _, i -> f(intArrayOf(5, 10, 20)[i]) }.show()
    }

    private fun startViaApp() {
        if (!GemBridge.anyInstalled(this)) { Toast.makeText(this, "لازم جيميناي أو شات جي بي تي أو كلود يكونوا متسطّبين", Toast.LENGTH_LONG).show(); return }
        if (!GemBridge.serviceOn(this)) {
            Toast.makeText(this, "فعّل «ظل - إرسال الرسائل» من إمكانية الوصول الأول", Toast.LENGTH_LONG).show()
            go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        startLearnAuto()
    }

    /** تعلّم مستمر لوحده من غير عدد محدد، والشاشة بتفضل منوّرة لحد ما توقفه */
    private fun startLearnAuto() {
        learning = true; learnStop = false
        learnBtn.text = "إيقاف الجلسة"
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        logLine("▶ الوسيط شغّال: بيسأل جيميناي وشات جي بي تي ويتعلّم منهم، ولو واحد خلصت فترته المجانية يكمّل مع التاني. الشاشة هتفضل منوّرة والتليفون يفضل شاحن. اضغط «إيقاف الجلسة» لما تحب")
        Thread {
            val st = try {
                Teacher.sessionAppAuto(this, { q -> mind.probe(q) }, { l -> runOnUiThread { logLine(l) } }, { learnStop })
            } catch (e: Exception) { runOnUiThread { logLine("⚠ ${e.message}") }; null }
            learning = false
            runOnUiThread {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                learnBtn.text = "ابدأ جلسة تعلّم"
                if (st != null) logLine("✅ وقفت: سأل ${st.asked}، اتعلّم ${st.taught}، فشل ${st.failed}")
                refreshLearn()
            }
        }.start()
    }

    private fun startLearnApp(n: Int) {
        learning = true; learnStop = false
        learnBtn.text = "إيقاف الجلسة"
        logLine("▶ جلسة عن طريق تطبيق جيميناي ($n سؤال). الشاشة هتتقسم: ظل فوق وجيميناي تحت، والاتنين باينين. متلمسش التليفون")
        Thread {
            val st = try {
                Teacher.sessionApp(this, n, { q -> mind.probe(q) }, { l -> runOnUiThread { logLine(l) } }, { learnStop })
            } catch (e: Exception) { runOnUiThread { logLine("⚠ ${e.message}") }; null }
            learning = false
            runOnUiThread {
                learnBtn.text = "ابدأ جلسة تعلّم"
                if (st != null) logLine("✅ خلصت: سأل ${st.asked}، اتعلّم ${st.taught}، فشل ${st.failed}")
                refreshLearn()
            }
        }.start()
    }

    private fun startLearn(cfg: Triple<String, String, String>, n: Int) {
        learning = true; learnStop = false
        learnBtn.text = "إيقاف الجلسة"
        logLine("▶ بدأت جلسة تعلّم ($n سؤال). سيبها شغالة والشاشة مفتوحة")
        Thread {
            val st = try {
                Teacher.session(this, cfg, n, { q -> mind.probe(q) }, { l -> runOnUiThread { logLine(l) } }, { learnStop })
            } catch (e: Exception) { runOnUiThread { logLine("⚠ ${e.message}") }; null }
            learning = false
            runOnUiThread {
                learnBtn.text = "ابدأ جلسة تعلّم"
                if (st != null) logLine("✅ خلصت: سأل ${st.asked}، كان عارف ${st.known}، اتحسّن ${st.improved}، اتعلّم ${st.taught}، فشل ${st.failed}")
                refreshLearn()
            }
        }.start()
    }

    /** بيكتب zill_train.jsonl في مجلد التنزيلات عشان تدرّب بيه النموذج على الكمبيوتر أو Colab */
    private fun exportTraining() {
        Thread {
            val sys = localSys("صاحبي")
            try {
                val name = "zill_train.jsonl"
                val w: java.io.OutputStream
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    val cv = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
                        put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/json")
                    }
                    val uri = contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)!!
                    w = contentResolver.openOutputStream(uri, "wt")!!
                } else {
                    w = java.io.FileOutputStream(java.io.File(getExternalFilesDir(null), name))
                }
                val n = w.bufferedWriter(Charsets.UTF_8).use { Know.of(this).exportJsonl(sys, it, prefs.getBoolean("train_convo", false)) + CmdGen.export(this, sys, it) }
                runOnUiThread { logLine("📤 اتصدّر $n مثال في $name (مجلد التنزيلات). كمّل بملف train/README.md") }
            } catch (e: Exception) { runOnUiThread { logLine("⚠ التصدير فشل: ${e.message}") } }
        }.start()
    }

    private fun reportText(): String = Know.of(this).report(prefs, ver())

    private fun shareReport() {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "تقرير تعلّم ظل").putExtra(Intent.EXTRA_TEXT, reportText().take(90_000))
        go(Intent.createChooser(i, "ابعت التقرير"))
    }

    private fun copyReport() {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("zill", reportText()))
        Toast.makeText(this, "اتنسخ التقرير", Toast.LENGTH_SHORT).show()
    }

    // ===== وضع الميكروفون =====
    private fun refreshMode() {
        modeBtn.text = if (sleepMode()) "وضع الميكروفون: نوم (بيقفل بعد دقيقة) — اضغط للتغيير"
                       else "وضع الميكروفون: نداء «${prefs.getString("wake", "ظل")}» دايم — اضغط للتغيير"
    }

    private fun toggleMode() {
        val toSleep = !sleepMode()
        prefs.edit().putString("standby", if (toSleep) "sleep" else "wake").apply()
        refreshMode()
        send("MODE")
        Toast.makeText(this,
            if (toSleep) "الميكروفون هيقفل بعد دقيقة من آخر كلام. صحّيه بالكورة أو زر «اسمعني» في الإشعار"
            else "هيفضل سامع كلمة النداء", Toast.LENGTH_LONG).show()
    }

    // ===== المحادثة الكتابية =====
    private fun addBubble(t: String, mine: Boolean, save: Boolean = true): TextView {
        val tv = TextView(this).apply {
            text = t
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            maxWidth = (resources.displayMetrics.widthPixels * 0.78).toInt()
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(if (mine) 0xFF6A4FB6.toInt() else 0xFF1F2437.toInt())
            }
            setTextIsSelectable(true)
        }
        msgs.addView(tv, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = if (mine) Gravity.START else Gravity.END
            topMargin = dp(8)
        })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        if (save) persist(t, mine)
        return tv
    }

    private fun persist(t: String, mine: Boolean) {
        if (mine) lastUserText = t else lastUserText?.let { u -> Know.of(this).turn(u, t); lastUserText = null }
        val arr = try { JSONArray(prefs.getString("chat", "[]")) } catch (e: Exception) { JSONArray() }
        arr.put(JSONObject().put("m", mine).put("t", t))
        val out = JSONArray()
        for (i in maxOf(0, arr.length() - 60) until arr.length()) out.put(arr.get(i))
        prefs.edit().putString("chat", out.toString()).apply()
    }

    private fun loadChat() {
        val arr = try { JSONArray(prefs.getString("chat", "[]")) } catch (e: Exception) { JSONArray() }
        if (arr.length() == 0) {
            addBubble("أهلا! اكتبلي أي أمر زي: اظبط المنبه الساعة 7، افتح واتساب، اتصل بماما. أو اسألني أي سؤال.", false, false)
            return
        }
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            addBubble(o.getString("t"), o.getBoolean("m"), false)
        }
    }

    private var pendingFollow: ((String) -> Res?)? = null

    private fun clearChat() {
        prefs.edit().remove("chat").apply()
        msgs.removeAllViews()
        loadChat()
    }

    private fun runAfter(r: Res) {
        try { r.after?.invoke() } catch (e: Exception) {
            addBubble("ما قدرتش أنفذ الأمر (${e.javaClass.simpleName})", false)
        }
    }

    private fun showConfirm(r: Res) {
        AlertDialog.Builder(this).setMessage(r.say)
            .setPositiveButton("ابعت") { _, _ -> addBubble(r.doneSay, false); runAfter(r) }
            .setNegativeButton("لأ") { _, _ -> addBubble("تمام، لغيتها", false) }.show()
    }

    /** ظل ما يعرفش: يسأل جيميناي وشات جي بي تي (تطبيقاتهم) وبعدين يرد، ولو فشل يقولك السبب */
    private fun resolveAsync(q: String) {
        val typing = addBubble("ثواني، بسأل جيميناي وشات جي بي تي...", false, false)
        Thread {
            val r = try { Resolver.resolve(this, q, mind) } catch (e: Exception) { Res("حصلت مشكلة وأنا بسأل التطبيقات: ${e.message ?: e.javaClass.simpleName}") }
            runOnUiThread {
                typing.text = r.say
                persist(r.say, false)
                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
            }
        }.start()
    }

    private fun showRes(r: Res) {
        addBubble(r.say, false)
        if (r.followUp != null) { pendingFollow = r.followUp; return }
        if (r.confirm) showConfirm(r) else runAfter(r)
    }

    private fun sendChat() {
        val t0 = input.text.toString().trim()
        if (t0.isEmpty()) return
        input.setText("")
        addBubble(t0, true)
        val pf = pendingFollow
        if (pf != null) {
            pendingFollow = null
            val low = Ar.norm(t0)
            val rr = if (low in setOf("لا", "الغي", "بلاش", "كنسل")) null else try { pf(t0) } catch (e: Exception) { null }
            if (rr != null) showRes(rr) else addBubble("تمام، لغيتها", false)
            return
        }
        cmds.chatOff = true
        val t = mind.completeSlot(listOf(t0))?.get(0) ?: t0
        val res = try { cmds.runOrNull(listOf(t)) } catch (e: Exception) { Res("حصلت مشكلة: ${e.javaClass.simpleName}") }
        if (res != null) { showRes(res); return }
        val mr = mind.respond(t)
        if (mr != null) { showRes(mr); return }
        if (!engine.enabled()) {
            if (Resolver.eligible(this, t)) { resolveAsync(t); return }
            showRes(mind.unknown(t)); return
        }
        val typing = addBubble("...", false, false)
        Thread {
            val ans = try { engine.ask(t) } catch (e: Exception) { "مش قادر أوصل للذكاء: ${e.message ?: e.javaClass.simpleName}" }
            runOnUiThread {
                val c = extractCmd(ans)
                val r = if (c != null) cmds.runOrNull(listOf(c)) else null
                if (r?.followUp != null) pendingFollow = r.followUp
                if (r != null && r.confirm) {
                    typing.text = r.say; persist(r.say, false); showConfirm(r); return@runOnUiThread
                }
                val shown = when {
                    r != null -> r.say
                    c != null -> "فهمت إنك عايز تنفذ حاجة بس ما قدرتش أنفذها"
                    else -> ans
                }
                typing.text = shown
                persist(shown, false)
                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                try { r?.after?.invoke() } catch (e: Exception) {}
            }
        }.start()
    }

    private fun go(i: Intent) {
        try { startActivity(i) } catch (e: Exception) {
            Toast.makeText(this, "الشاشة دي مش متاحة على التليفون", Toast.LENGTH_SHORT).show()
        }
    }

    private fun menu() {
        val items = arrayOf(
            "وضع الميكروفون (${if (sleepMode()) "نوم" else "نداء"})",
            "اختيار الصوت",
            "تغيير اسم النداء (${prefs.getString("wake", "ظل")})",
            "السماح بقراءة الإشعارات",
            "الظهور فوق التطبيقات",
            "استثناء البطارية",
            "إعدادات التطبيق",
            "الذكاء (محادثة طبيعية أونلاين)",
            "الذكاء الأوفلاين (على التليفون)",
            "تشخيص",
            "سرعة الصوت",
            "مسح المحادثة الكتابية",
            "التحديثات (${if (prefs.getBoolean("auto_update", true)) "تلقائي" else "يدوي"})",
            "مدة بقاء الميكروفون شغال (${prefs.getInt("session_sec", 60) / 60} دقيقة)",
            "التعرف على الكلام (أوفلاين / المحرك)",
            "الإرسال التلقائي على واتساب (إمكانية الوصول)",
            "اسأل جيميناي وشات جي بي تي لما معرفش (${if (Resolver.enabled(this)) "شغّال" else "موقّف"})",
            "البحث في النت وقراءة المواقع قبل الرد (${if (Researcher.enabled(this)) "شغّال" else "موقّف"})"
        )
        AlertDialog.Builder(this).setTitle("الإعدادات").setItems(items) { _, i ->
            when (i) {
                0 -> toggleMode()
                1 -> pickVoice()
                2 -> askWake()
                3 -> go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                4 -> go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                5 -> go(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                6 -> go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                7 -> brainDialog()
                8 -> offlineDialog()
                9 -> diag()
                10 -> rateDialog()
                11 -> clearChat()
                12 -> updatesDialog()
                13 -> sessionDialog()
                14 -> sttDialog()
                15 -> {
                    Toast.makeText(this, "افتح «ظل - إرسال الرسائل» وشغّله، عشان زر الإرسال يتضغط لوحده", Toast.LENGTH_LONG).show()
                    go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                16 -> {
                    val on = !Resolver.enabled(this)
                    Resolver.setEnabled(this, on)
                    Toast.makeText(this, if (on) "هسأل جيميناي وشات جي بي تي لما معرفش (أسئلتك بتتبعت لتطبيقاتهم)" else "وقفت السؤال التلقائي", Toast.LENGTH_LONG).show()
                }
                17 -> {
                    val on = !Researcher.enabled(this)
                    Researcher.setEnabled(this, on)
                    Toast.makeText(this, if (on) "هدوّر في النت وأقرا المواقع قبل ما أرد (نص سؤالك بيتبعت لمحركات البحث)" else "وقفت البحث في النت", Toast.LENGTH_LONG).show()
                }
            }
        }.show()
    }

    // ===== الذكاء الأوفلاين =====
    // ===== التحديثات =====
    private fun updatesDialog() {
        val auto = prefs.getBoolean("auto_update", true)
        val repo = Updater.repo(prefs).ifEmpty { "مش محدد" }
        val items = arrayOf(
            "افحص دلوقتي (النسخة الحالية: ${ver()})",
            "التحديث التلقائي: ${if (auto) "شغال" else "متوقف"} (اضغط للتغيير)",
            "ريبو جيت هاب: $repo",
            "توكن جيت هاب (للريبو الخاص بس): ${if (Updater.token(prefs).isEmpty()) "مفيش" else "محفوظ"}"
        )
        AlertDialog.Builder(this).setTitle("التحديثات").setItems(items) { _, i ->
            when (i) {
                0 -> { startSvc(); send("UPD"); Toast.makeText(this, "بفحص التحديثات...", Toast.LENGTH_SHORT).show() }
                1 -> { prefs.edit().putBoolean("auto_update", !auto).apply(); updatesDialog() }
                2 -> textPref("ريبو جيت هاب (اسم/ريبو)", "gh_repo", Updater.repo(prefs))
                3 -> textPref("توكن جيت هاب", "gh_token", Updater.token(prefs))
            }
        }.setNegativeButton("رجوع", null).show()
    }

    private fun textPref(label: String, key: String, cur: String) {
        val e = EditText(this).apply { hint = label; setText(cur); setSingleLine() }
        AlertDialog.Builder(this).setTitle(label).setView(e)
            .setPositiveButton("حفظ") { _, _ -> prefs.edit().putString(key, e.text.toString().trim()).apply(); updatesDialog() }
            .setNegativeButton("إلغاء", null).show()
    }

    private fun recognizers(): List<Pair<String, ComponentName>> {
        val l = packageManager.queryIntentServices(Intent("android.speech.RecognitionService"), 0)
        return l.map { Pair("${it.loadLabel(packageManager)} (${it.serviceInfo.packageName})",
            ComponentName(it.serviceInfo.packageName, it.serviceInfo.name)) }
    }

    private fun sttDialog() {
        val off = prefs.getBoolean("stt_offline", true)
        val cur = prefs.getString("stt_service", null)
        val items = arrayOf(
            "التعرف أوفلاين أولا: ${if (off) "شغال" else "متوقف"} (اضغط للتغيير)",
            "اختيار محرك التعرف (الحالي: ${if (cur == null) "تلقائي" else ComponentName.unflattenFromString(cur)?.packageName ?: "؟"})",
            "تنزيل العربي أوفلاين (إعدادات الإدخال الصوتي)",
            "كتم صوت بيب الميكروفون: ${if (prefs.getBoolean("mute_beep", true)) "شغال" else "متوقف"} (اضغط للتغيير)"
        )
        AlertDialog.Builder(this).setTitle("التعرف على الكلام").setItems(items) { _, i ->
            when (i) {
                0 -> { prefs.edit().putBoolean("stt_offline", !off).apply(); send("WAKE"); sttDialog() }
                1 -> {
                    val l = recognizers()
                    val names = (listOf("تلقائي") + l.map { it.first }).toTypedArray()
                    AlertDialog.Builder(this).setTitle("محرك التعرف").setItems(names) { _, k ->
                        prefs.edit().apply {
                            if (k == 0) remove("stt_service") else putString("stt_service", l[k - 1].second.flattenToString())
                        }.apply()
                        send("WAKE")
                    }.show()
                }
                2 -> {
                    Toast.makeText(this, "اختار «خدمات جوجل» ثم اللغات ثم نزّل العربي (مصر) للاستخدام بدون نت", Toast.LENGTH_LONG).show()
                    go(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
                }
                3 -> {
                    prefs.edit().putBoolean("mute_beep", !prefs.getBoolean("mute_beep", true)).apply()
                    sttDialog()
                }
            }
        }.setNegativeButton("رجوع", null).show()
    }

    private fun sessionDialog() {
        val mins = intArrayOf(1, 3, 5, 10, 30)
        AlertDialog.Builder(this).setTitle("بعد قد إيه من آخر كلام الميكروفون يقفل؟")
            .setItems(arrayOf("دقيقة", "3 دقايق", "5 دقايق", "10 دقايق", "نص ساعة")) { _, i ->
                prefs.edit().putInt("session_sec", mins[i] * 60).apply()
                Toast.makeText(this, "اتحفظ", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun offlineDialog() {
        val mode = prefs.getString("engine", "auto") ?: "auto"
        val modeTxt = when (mode) { "online" -> "أونلاين أولا"; "local" -> "أوفلاين أولا"; else -> "تلقائي" }
        val items = arrayOf(
            "${Engines.activeText(this, prefs)}\nالنموذج: ${LocalLlm.status(this)}${if (Bus.dl >= 0) " — بينزل ${Bus.dl}%" else ""}",
            "تنزيل نموذج صغير Qwen2.5 0.5B (550 ميجا، عربيه ضعيف)",
            "تنزيل نموذج أقوى Qwen2.5 1.5B (حوالي 1.6 جيجا، واي فاي)",
            "تنزيل من رابط مخصص (.task)",
            "اختيار ملف .task من التليفون",
            "ترتيب المحركات: $modeTxt",
            "حذف النموذج"
        )
        AlertDialog.Builder(this).setTitle("الذكاء الأوفلاين").setItems(items) { _, i ->
            when (i) {
                1 -> startModelDownload(DEF_MODEL_URL)
                2 -> startModelDownload(BIG_MODEL_URL)
                3 -> customUrlDialog()
                4 -> pickModelFile()
                5 -> {
                    val order = arrayOf("auto", "local", "online")
                    prefs.edit().putString("engine", order[(order.indexOf(mode) + 1) % 3]).apply()
                    offlineDialog()
                }
                6 -> { LocalLlm.delete(this); Toast.makeText(this, "اتحذف", Toast.LENGTH_SHORT).show() }
            }
        }.setNegativeButton("رجوع", null).show()
    }

    private fun startModelDownload(url: String) {
        if (Bus.dl >= 0) { Toast.makeText(this, "فيه تنزيل شغال دلوقتي", Toast.LENGTH_SHORT).show(); return }
        if (LocalLlm.installed(this) && prefs.getString("model_url", "") == url) {
            AlertDialog.Builder(this).setTitle("النموذج موجود بالفعل")
                .setMessage("${prefs.getString("model_name", "النموذج")} متنزّل (${LocalLlm.sizeMb(this)} ميجا) وجاهز.\n${Engines.activeText(this, prefs)}")
                .setPositiveButton("تمام", null)
                .setNegativeButton("نزّله تاني") { _, _ -> downloadNow(url) }.show()
            return
        }
        downloadNow(url)
    }

    private fun downloadNow(url: String) {
        startSvc()
        startService(Intent(this, VoiceService::class.java).setAction("DL").putExtra("url", url))
        Toast.makeText(this, "بدأ التنزيل. تابع النسبة في الشاشة الصوتية", Toast.LENGTH_LONG).show()
        showTab(true)
    }

    private fun customUrlDialog() {
        val e = EditText(this).apply { hint = "https://.../model.task"; setSingleLine() }
        AlertDialog.Builder(this).setTitle("رابط النموذج").setView(e)
            .setPositiveButton("نزّل") { _, _ ->
                val u = e.text.toString().trim()
                if (u.startsWith("http")) startModelDownload(u)
            }.setNegativeButton("إلغاء", null).show()
    }

    private fun pickModelFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try { startActivityForResult(i, 77) } catch (e: Exception) {
            Toast.makeText(this, "مفيش مدير ملفات", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data
        if (req != 77 || res != RESULT_OK || uri == null) return
        if (Bus.dl >= 0) return
        Bus.dl = 0
        Thread {
            try {
                val total = contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                val dest = File(filesDir, "local_model.part")
                var done = 0L
                var last = -1
                contentResolver.openInputStream(uri)!!.use { ins ->
                    FileOutputStream(dest).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val r = ins.read(buf)
                            if (r < 0) break
                            out.write(buf, 0, r)
                            done += r
                            if (total > 0) { val p = (done * 100 / total).toInt(); if (p != last) { last = p; Bus.dl = p } }
                        }
                    }
                }
                LocalLlm.reset()
                val f = LocalLlm.file(this)
                f.delete()
                dest.renameTo(f)
                Bus.dl = -1
                runOnUiThread { Toast.makeText(this, "النموذج اتركّب", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) {
                Bus.dl = -1
                runOnUiThread { Toast.makeText(this, "فشل: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    private fun pickVoice() {
        var t: TextToSpeech? = null
        t = TextToSpeech(this) { s ->
            val vs = if (s == TextToSpeech.SUCCESS)
                (t?.voices ?: emptySet()).filter { it.locale.language == "ar" }.sortedBy { it.name }
            else emptyList()
            t?.shutdown()
            if (vs.isEmpty()) {
                Toast.makeText(this, "مفيش أصوات عربي. نزّل صوت من إعدادات تحويل النص لكلام", Toast.LENGTH_LONG).show()
                go(Intent("com.android.settings.TTS_SETTINGS"))
            } else {
                val names = vs.map { it.name + if (it.isNetworkConnectionRequired) " (نت)" else " (أوفلاين)" }.toTypedArray()
                AlertDialog.Builder(this).setTitle("اختار الصوت").setItems(names) { _, i ->
                    prefs.edit().putString("voice", vs[i].name).apply()
                    send("PREVIEW")
                }.show()
            }
        }
    }

    private fun brainDialog() {
        fun field(label: String, v: String) = EditText(this).apply { hint = label; setText(v); setSingleLine() }
        val u = field("رابط الـ API", prefs.getString("api_url", DEF_URL) ?: DEF_URL)
        val k = field("المفتاح (API key)", prefs.getString("api_key", "") ?: "")
        val m = field("اسم النموذج", prefs.getString("api_model", DEF_MODEL) ?: DEF_MODEL)
        val extra = EditText(this).apply {
            hint = "مزوّدين إضافيين (سطر لكل واحد): اسم|رابط|مفتاح|نموذج"
            setText(prefs.getString("providers_txt", "") ?: "")
            minLines = 3; textSize = 12f
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 0)
            addView(u); addView(k); addView(m); addView(extra)
        }
        AlertDialog.Builder(this).setTitle("الذكاء (محادثة طبيعية)").setView(box)
            .setPositiveButton("حفظ") { _, _ ->
                prefs.edit().putString("api_url", u.text.toString().trim())
                    .putString("api_key", k.text.toString().trim())
                    .putString("api_model", m.text.toString().trim())
                    .putString("providers_txt", extra.text.toString().trim()).apply()
                Toast.makeText(this, "اتحفظ", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("صفحة المفتاح") { _, _ ->
                go(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
            }
            .setNegativeButton("إلغاء", null).show()
    }

    private fun ver(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (e: Exception) { "?" }

    private fun rateDialog() {
        val names = arrayOf("بطيء", "عادي", "أسرع شوية", "سريع")
        val vals = floatArrayOf(0.8f, 1.0f, 1.2f, 1.4f)
        AlertDialog.Builder(this).setTitle("سرعة الصوت").setItems(names) { _, i ->
            prefs.edit().putFloat("rate", vals[i]).apply()
            send("PREVIEW")
        }.show()
    }

    private fun exitReasons(): String {
        if (Build.VERSION.SDK_INT < 30) return "(مش متاح على أندرويد أقل من 11)"
        val names = mapOf(1 to "خروج", 2 to "اتقفل بإشارة", 3 to "رام قليلة", 4 to "كراش", 5 to "كراش native",
            6 to "ANR", 7 to "فشل تشغيل", 9 to "استهلاك زيادة", 10 to "المستخدم", 11 to "المستخدم أوقفه", 13 to "تاني")
        return try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val l = am.getHistoricalProcessExitReasons(packageName, 0, 5)
            if (l.isEmpty()) "مفيش" else l.joinToString("\n") {
                "${it.processName}: ${names[it.reason] ?: it.reason}${if (!it.description.isNullOrEmpty()) " (" + it.description + ")" else ""}"
            }
        } catch (e: Exception) { "مش قادر أقرأها" }
    }

    private fun diag() {
        val pm = packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val labels = apps.map { it.loadLabel(pm).toString() }
        val wa = labels.filter { it.lowercase().contains("whats") || it.contains("واتس") || it.contains("وتس") }
        val waPkg = listOf("com.whatsapp", "com.whatsapp.w4b").filter { pm.getLaunchIntentForPackage(it) != null }
        val nl = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")?.contains(packageName) == true
        val ov = Settings.canDrawOverlays(this)
        val bat = (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val rec = SpeechRecognizer.isRecognitionAvailable(this)
        val g = try {
            pm.getServiceInfo(ComponentName("com.google.android.googlequicksearchbox",
                "com.google.android.voicesearch.serviceapi.GoogleRecognitionService"), 0); true
        } catch (e: Exception) { false }
        val msg = "النسخة: ${ver()}\n" +
            "النموذج الأوفلاين: ${LocalLlm.status(this)}\n" +
            "${Engines.activeText(this, prefs)}\n" +
            "ريبو التحديث: ${Updater.repo(prefs).ifEmpty { "مش محدد" }}\n" +
            "تطبيقات شايفها: ${apps.size}\n" +
            "واتساب (بالاسم): ${wa.joinToString().ifEmpty { "مفيش" }}\n" +
            "واتساب (بالحزمة): ${waPkg.joinToString().ifEmpty { "مفيش" }}\n" +
            "الميكروفون: $mic\n" +
            "خدمة التعرف: $rec / جوجل: $g\n" +
            "قراءة الإشعارات: $nl\n" +
            "الظهور فوق التطبيقات: $ov\n" +
            "استثناء البطارية: $bat\n" +
            "آخر خطأ ميكروفون: ${Bus.lastErr}\n" +
            "محرك التعرف المستخدم: ${Bus.stt.ifEmpty { "لسه" }} | أوفلاين أولا: ${prefs.getBoolean("stt_offline", true)}\n" +
            "محركات التعرف المتاحة: ${recognizers().joinToString { it.first }}\n" +
            "آخر مرات التطبيق وقف:\n${exitReasons()}"
        AlertDialog.Builder(this).setTitle("تشخيص").setMessage(msg).setPositiveButton("تمام", null).show()
    }

    private fun askWake() {
        val e = EditText(this).apply { setText(prefs.getString("wake", "ظل")) }
        AlertDialog.Builder(this).setTitle("اسم النداء (كلمة واحدة)").setView(e)
            .setPositiveButton("حفظ") { _, _ ->
                val w = e.text.toString().trim().split(" ")[0]
                if (w.isNotEmpty()) { prefs.edit().putString("wake", w).apply(); refreshMode() }
            }
            .setNegativeButton("إلغاء", null).show()
    }
}
