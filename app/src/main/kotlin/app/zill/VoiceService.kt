package app.zill

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object Bus {
    @Volatile var state = 0
    @Volatile var level = 0f
    @Volatile var status = "..."
    @Volatile var service: VoiceService? = null
    @Volatile var lastErr = 0
    @Volatile var dl = -1          // نسبة تنزيل النموذج الأوفلاين (-1 = مفيش تنزيل)
    @Volatile var dlErr = ""
    @Volatile var dlLabel = "بنزّل النموذج الأوفلاين"
    @Volatile var lastEngine = ""
    @Volatile var fg = false        // التطبيق مفتوح قدام المستخدم
    @Volatile var sendUntil = 0L      // مهلة الإرسال التلقائي على واتساب
    @Volatile var stt = ""          // محرك التعرف على الكلام المستخدم
    @Volatile var lastMsg: Msg? = null
    val recent = ArrayList<Msg>()
}

class Msg(val sender: String, val text: String, val app: String, val act: Notification.Action? = null)

class VoiceService : Service(), TextToSpeech.OnInitListener {
    private val h = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("zill", MODE_PRIVATE) }
    private lateinit var tts: TextToSpeech
    private lateinit var cmds: Commands
    private var wl: PowerManager.WakeLock? = null
    private var rec: SpeechRecognizer? = null
    private var recGen = 0
    private var ready = false
    private var speaking = false
    private var listening = false
    private var paused = false
    private var session = false
    private var asking = false
    private var lastActive = 0L
    private var langIdx = 0
    private var busyRetries = 0
    private var curVoice: String? = null
    private var lastHeard = ""
    private val mind by lazy { Mind(this) { userName() } }
    private var pendingUser: String? = null
    private var errCount = 0
    private var thinking = false
    private var sleeping = false
    private var beepMuted = false
    private val muteR: Runnable = Runnable { checkMute(); h.postDelayed(muteR, 2000L) }
    private var pendingRes: Res? = null
    private var offOk = true        // لسه ينفع نطلب التعرف الأوفلاين
    private var onDeviceOk = true   // لسه ينفع نستخدم المحرك اللي على الجهاز
    private var usedOnDevice = false
    private var netErr = 0
    private var lastEvt = 0L
    private var updThread: Thread? = null
    private val wdR: Runnable = Runnable { watchdog(); h.postDelayed(wdR, 10_000L) }
    private val updR: Runnable = Runnable { checkUpdate(false); h.postDelayed(updR, 6 * 3600_000L) }
    private val idleR = Runnable { onIdleTick() }
    private val brain: Engine by lazy { Engines.create(this, { Engines.cfgOf(prefs) }, { userName() }, { prefs.getString("engine", "auto") ?: "auto" }) }
    private var after: (() -> Unit)? = null
    private val langs = listOf("ar-EG", "ar")
    private fun sessionMs(): Long = prefs.getInt("session_sec", 60) * 1000L
    private val queue = ArrayDeque<Msg>()
    private val missed = ArrayList<Msg>()
    private val seen = HashSet<String>()
    private var cur: Msg? = null
    private var askMode = 0      // 0 لا شيء، 1 رسالة جديدة، 2 رسايل فايتة
    private var askTries = 0
    private var askDeadline = 0L
    private val remindR = Runnable { remindNow() }
    private val yesWords = setOf("اه", "ايوه", "ايوا", "اي", "نعم", "طبعا", "ماشي", "اوكي", "تمام", "هات", "اقراها", "اقرا")

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Bus.service = this
        cmds = Commands(this) { userName() }
        wl = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "zill:svc").apply { acquire() }
        unmuteBeep(force = true)
        tts = TextToSpeech(this, this)
        h.postDelayed(muteR, 2000L)
        h.postDelayed(wdR, 10_000L)
        h.postDelayed(updR, 30_000L)
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        startFg()
        when (i?.action) {
            "WAKE" -> wake()
            "MODE" -> applyMode()
            "DL" -> startDownload(i.getStringExtra("url") ?: DEF_MODEL_URL)
            "UPD" -> checkUpdate(true)
            "PREVIEW" -> if (ready) say("ده صوتي الجديد يا ${userName()}")
        }
        return START_STICKY
    }

    private fun buildNotif(): Notification {
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val wakePi = PendingIntent.getService(
            this, 1, Intent(this, VoiceService::class.java).setAction("WAKE"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val act = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_btn_speak_now), "اسمعني", wakePi
        ).build()
        return Notification.Builder(this, "zill")
            .setContentTitle(if (sleeping) "ظل نايم" else "ظل شغال")
            .setContentText(if (sleeping) "الميكروفون مقفول. اضغط «اسمعني»" else "ناديني وقول: ${wakeName()}")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pi).addAction(act).setOngoing(true).build()
    }

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("zill", "ظل", NotificationManager.IMPORTANCE_LOW))
        val n = buildNotif()
        if (Build.VERSION.SDK_INT >= 30) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)
    }

    private fun updateNotif() {
        getSystemService(NotificationManager::class.java).notify(1, buildNotif())
    }

    // ===== وضع الاستعداد: "نداء" (يفضل سامع كلمة النداء) أو "نوم" (يقفل الميكروفون بعد دقيقة) =====
    private fun sleepMode() = prefs.getString("standby", "wake") == "sleep"

    private fun goSleep() {
        sleeping = true; paused = true; session = false
        stopRec()
        unmuteBeep()
        Bus.state = 0
        Bus.status = "الميكروفون مقفول\nاضغط على الكورة أو «اسمعني» في الإشعار"
        updateNotif()
    }

    private fun unsleep() {
        if (!sleeping && !paused) return
        sleeping = false; paused = false
        updateNotif()
    }

    private fun applyMode() {
        if (sleepMode()) { if (!session && !speaking && askMode == 0 && !asking) goSleep() }
        else { unsleep(); Bus.status = "ناديني: ${wakeName()}"; startIfIdle() }
    }

    private fun onIdleTick() {
        checkTimeouts()
        if (session) { h.postDelayed(idleR, 5000); return }
        if (sleepMode() && !speaking && !thinking && askMode == 0 && !asking && queue.isEmpty()) goSleep()
    }


    // ===== تنزيل النموذج الأوفلاين (بيكمّل من حيث وقف لو النت قطع) =====
    private var dlThread: Thread? = null

    private fun startDownload(url: String) {
        if (dlThread?.isAlive == true) return
        Bus.dl = 0; Bus.dlErr = ""; Bus.dlLabel = "بنزّل النموذج الأوفلاين"
        dlThread = Thread {
            val dest = LocalLlm.file(this)
            val part = File(filesDir, "local_model.part")
            try {
                var have = if (part.exists()) part.length() else 0L
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 20000
                c.readTimeout = 30000
                c.instanceFollowRedirects = true
                if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
                val code = c.responseCode
                if (code == 416) {
                    part.renameTo(dest)
                } else {
                    if (code != 200 && code != 206) throw RuntimeException("HTTP $code")
                    if (code == 200) have = 0
                    val total = have + c.contentLengthLong
                    if (total > 0 && filesDir.usableSpace < total - have + 50_000_000L)
                        throw RuntimeException("مفيش مساحة كفاية على التليفون")
                    var done = have
                    var lastPct = -1
                    c.inputStream.use { ins ->
                        FileOutputStream(part, code == 206).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val r = ins.read(buf)
                                if (r < 0) break
                                out.write(buf, 0, r)
                                done += r
                                if (total > 0) {
                                    val pct = (done * 100 / total).toInt()
                                    if (pct != lastPct) { lastPct = pct; Bus.dl = pct }
                                }
                            }
                        }
                    }
                    if (total > 0 && done < total) throw RuntimeException("التنزيل اتقطع، ابدأ تاني وهيكمّل")
                    dest.delete()
                    if (!part.renameTo(dest)) throw RuntimeException("ما قدرتش أحفظ النموذج")
                }
                LocalLlm.reset()
                Bus.dl = -1
                h.post {
                    prefs.edit().putString("model_url", url).putString("model_name", url.substringAfterLast('/').substringBefore("_multi")).apply()
                    Bus.status = "النموذج الأوفلاين اتركّب"
                    if (ready && !speaking) say("النموذج الأوفلاين اتركّب يا ${userName()}. جرب اسألني أي حاجة")
                }
            } catch (e: Exception) {
                Bus.dl = -1
                Bus.dlErr = e.message ?: e.javaClass.simpleName
                h.post { Bus.status = "فشل تنزيل النموذج: ${Bus.dlErr}" }
            }
        }.also { it.start() }
    }

    // ===== حارس: لو الميكروفون وقف أو علّق من غير ما حد يطلب، يرجّعه =====
    private fun watchdog() {
        val now = SystemClock.elapsedRealtime()
        if (listening && now - lastEvt > 45_000L) stopRec()
        if (!paused && !sleeping && !speaking && !listening && !thinking && ready) startIfIdle()
    }

    // ===== التحديث التلقائي من جيت هاب =====
    private fun checkUpdate(manual: Boolean) {
        if (!manual && !prefs.getBoolean("auto_update", true)) return
        if (updThread?.isAlive == true) return
        val repo = Updater.repo(prefs)
        if (repo.isBlank()) {
            if (manual) h.post { say("لسه ما حددتش ريبو جيت هاب للتحديثات. من الإعدادات اختار التحديثات") }
            return
        }
        val token = Updater.token(prefs)
        updThread = Thread {
            try {
                val info = Updater.latest(repo, token)
                val cur = Updater.currentCode(this)
                if (info == null || info.code <= cur) {
                    if (manual) h.post { say("إنت على آخر نسخة يا ${userName()}") }
                    return@Thread
                }
                h.post {
                    Bus.status = "فيه تحديث جديد، بنزّله"
                    if (ready && !speaking && !session && askMode == 0) say("فيه تحديث جديد يا ${userName()}، بنزّله دلوقتي")
                }
                val f = File(cacheDir, "update.apk")
                Bus.dlLabel = "بنزّل التحديث"
                Bus.dl = 0
                Updater.download(info, token, f) { Bus.dl = it }
                Bus.dl = -1
                if (!packageManager.canRequestPackageInstalls()) {
                    val pi = PendingIntent.getActivity(
                        this, 8,
                        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:$packageName"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_IMMUTABLE
                    )
                    Updater.notify(this, "التحديث نزل", "اضغط واسمح لظل بتثبيت التطبيقات، وبعدين قول لي: فيه تحديث؟", pi)
                    h.post { say("نزّلت التحديث، بس محتاج تسمحلي أثبّت تطبيقات. شوف الإشعار") }
                    return@Thread
                }
                h.post { say("التحديث نزل يا ${userName()}، بثبّته دلوقتي") }
                Thread.sleep(4000)
                Updater.install(this, f)
            } catch (e: Exception) {
                Bus.dl = -1
                if (manual) h.post { say("ما قدرتش أفحص التحديثات: ${e.message ?: e.javaClass.simpleName}") }
            }
        }.also { it.start() }
    }

    private fun userName(): String {
        val raw = prefs.getString("name", "") ?: ""
        return raw.replace(Regex("^\\s*(?:يا\\s+)+"), "").trim()
    }

    private fun wakeName(): String = prefs.getString("wake", "ظل") ?: "ظل"
    private fun touch() {
        lastActive = SystemClock.elapsedRealtime()
        h.removeCallbacks(idleR); h.postDelayed(idleR, sessionMs() + 500)
    }
    private fun hasMic() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onInit(s: Int) {
        if (s != TextToSpeech.SUCCESS) { Bus.status = "الصوت مش شغال"; return }
        val r = tts.setLanguage(Locale("ar", "EG"))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(Locale("ar"))
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { Bus.state = 3 }
            override fun onError(id: String?) { h.post { spoke() } }
            override fun onDone(id: String?) { h.post { spoke() } }
        })
        ready = true
        if (userName().isEmpty()) { asking = true; session = true; touch(); say("أنا ظل. اسمك إيه؟") }
        else if (sleepMode()) goSleep()
        else { Bus.status = "ناديني: ${wakeName()}"; startIfIdle() }
    }

    private fun applyVoice() {
        val v = prefs.getString("voice", null) ?: return
        if (v == curVoice) return
        tts.voices?.firstOrNull { it.name == v }?.let { tts.setVoice(it); curVoice = v }
    }

    private fun say(t: String, shown: String = t, act: (() -> Unit)? = null) {
        Bus.status = shown
        stopRec()
        unmuteBeep()
        speaking = true
        after = act
        applyVoice()
        tts.setSpeechRate(prefs.getFloat("rate", 1.0f))
        Bus.state = 3
        tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "u")
        pendingUser?.let { u -> Know.of(this).turn(u, t); pendingUser = null }
    }

    private fun spoke() {
        speaking = false
        Bus.state = 0
        touch()
        val act = after
        after = null
        if (act != null) try { act() } catch (e: Exception) { Bus.status = "ما قدرتش أنفذ الأمر (${e.javaClass.simpleName})" }
        h.postDelayed({ startIfIdle() }, 250)
        if (queue.isNotEmpty() && askMode == 0) h.postDelayed({ pump() }, 400)
    }

    private fun wake() {
        if (!ready) return
        if (speaking) { tts.stop(); speaking = false; after = null }
        sleeping = false; paused = false; busyRetries = 0; langIdx = 0
        offOk = true; onDeviceOk = true; netErr = 0
        updateNotif()
        session = true; touch()
        Bus.status = "سامعك..."
        startIfIdle()
    }

    private fun startIfIdle() {
        if (ready && !paused && !speaking && !listening && hasMic()) listen()
    }

    // ===== كتم صوت "بيب" فتح وقفل الميكروفون =====
    private fun audio(): AudioManager = getSystemService(AUDIO_SERVICE) as AudioManager

    /** بيكتم قناة الميديا بس وإحنا بنسمع، عشان صوت بيب خدمة التعرف ما يتسمعش */
    private fun muteBeep() {
        if (beepMuted || speaking || !prefs.getBoolean("mute_beep", true)) return
        try {
            val a = audio()
            if (a.isMusicActive) return          // فيه حاجة شغالة، منكتمهاش
            a.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            beepMuted = true
            prefs.edit().putBoolean("beep_flag", true).apply()
        } catch (e: Exception) {}
    }

    private fun unmuteBeep(force: Boolean = false) {
        if (!beepMuted && !(force && prefs.getBoolean("beep_flag", false))) return
        try { audio().adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) } catch (e: Exception) {}
        beepMuted = false
        prefs.edit().putBoolean("beep_flag", false).apply()
    }

    /** لو حد شغّل ميديا وإحنا كاتمين، نفك الكتم فورا */
    private fun checkMute() {
        if (beepMuted) {
            if (paused || sleeping) { unmuteBeep(); return }
            try { if (audio().isMusicActive) unmuteBeep() } catch (e: Exception) {}
        }
    }

    private fun stopRec() {
        recGen++
        listening = false
        rec?.destroy()
        rec = null
    }

    private fun preferOffline(): Boolean = prefs.getBoolean("stt_offline", true) && offOk

    private fun newRecognizer(): SpeechRecognizer {
        usedOnDevice = false
        if (Build.VERSION.SDK_INT >= 33 && preferOffline() && onDeviceOk &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            try {
                val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
                usedOnDevice = true; Bus.stt = "على الجهاز (أوفلاين)"
                return r
            } catch (e: Exception) {}
        }
        prefs.getString("stt_service", null)?.let { flat ->
            ComponentName.unflattenFromString(flat)?.let { c ->
                try {
                    packageManager.getServiceInfo(c, 0)
                    Bus.stt = c.packageName
                    return SpeechRecognizer.createSpeechRecognizer(this, c)
                } catch (e: Exception) {}
            }
        }
        val g = ComponentName(
            "com.google.android.googlequicksearchbox",
            "com.google.android.voicesearch.serviceapi.GoogleRecognitionService"
        )
        return try {
            packageManager.getServiceInfo(g, 0)
            Bus.stt = "جوجل"
            SpeechRecognizer.createSpeechRecognizer(this, g)
        } catch (e: Exception) {
            Bus.stt = "الافتراضي"
            SpeechRecognizer.createSpeechRecognizer(this)
        }
    }

    private fun errText(e: Int): String = when (e) {
        12, 13 -> "العربي مش متاح في خدمة التعرف على الكلام ($e). من ⚙ > التعرف على الكلام نزّل العربي"
        1, 2, 4, 11 -> "التعرف على الكلام محتاج نت أو لغة أوفلاين ($e). من ⚙ > التعرف على الكلام نزّل العربي أوفلاين"
        9 -> "محتاج صلاحية الميكروفون ($e)"
        10 -> "الميكروفون مشغول، بحاول تاني ($e)"
        else -> "خطأ في الميكروفون ($e). اضغط على الكورة"
    }

    private fun checkTimeouts() {
        val now = SystemClock.elapsedRealtime()
        if (askMode != 0 && now > askDeadline) {
            if (askMode == 1) cur?.let { missed.add(it) }
            cur = null; askMode = 0; pendingRes = null
            scheduleRemind()
        }
        if (session && askMode == 0 && !asking && now - lastActive > sessionMs()) {
            session = false
            Bus.status = "ناديني: ${wakeName()}"
        }
    }

    private fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            paused = true; Bus.status = "مفيش خدمة تعرف على الكلام في التليفون"; return
        }
        stopRec()
        muteBeep()
        val gen = recGen
        listening = true
        lastEvt = SystemClock.elapsedRealtime()
        rec = newRecognizer().apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) {
                    if (gen != recGen) return
                    val on = session || askMode != 0 || Bus.fg
                    Bus.state = if (on) 1 else 0
                    Bus.status = if (on) "سامعك... قول أمرك" else idleText()
                }
                override fun onRmsChanged(v: Float) {
                    if (gen == recGen) { lastEvt = SystemClock.elapsedRealtime(); Bus.level = ((v + 2f) / 12f).coerceIn(0f, 1f) }
                }
                override fun onEndOfSpeech() {
                    if (gen == recGen && (session || askMode != 0)) { Bus.state = 2; Bus.status = "بفكر..." }
                }
                override fun onResults(r: Bundle) {
                    if (gen != recGen) return
                    listening = false; busyRetries = 0; errCount = 0
                    handle(r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: arrayListOf())
                }
                override fun onError(e: Int) {
                    if (gen != recGen) return
                    listening = false
                    Bus.state = 0
                    checkTimeouts()
                    Bus.lastErr = e
                    val d = if (session || askMode != 0) 300L else 700L
                    if (e == 1 || e == 2 || e == 4 || e == 11) netErr++ else if (e != 5) netErr = 0
                    when {
                        (e == 12 || e == 13) && usedOnDevice -> { onDeviceOk = false; h.post { startIfIdle() } }
                        (e == 12 || e == 13) && offOk && prefs.getBoolean("stt_offline", true) -> { offOk = false; h.post { startIfIdle() } }
                        (e == 1 || e == 2 || e == 4 || e == 11) && netErr >= 2 && usedOnDevice -> { onDeviceOk = false; stopRec(); h.postDelayed({ startIfIdle() }, 500) }
                        (e == 12 || e == 13) && langIdx < langs.size - 1 -> { langIdx++; h.post { startIfIdle() } }
                        e == 6 || e == 7 || e == 5 -> { errCount = 0; h.postDelayed({ startIfIdle() }, d) }
                        e == 9 -> { paused = true; Bus.status = errText(e) }
                        errCount < 12 -> {
                            errCount++
                            stopRec()
                            if (errCount >= 3) Bus.status = errText(e)
                            h.postDelayed({ startIfIdle() }, minOf(1000L * errCount, 8000L))
                        }
                        else -> {
                            paused = true; Bus.status = errText(e)
                            h.postDelayed({ if (!sleeping) { paused = false; errCount = 0; startIfIdle() } }, 60_000L)
                        }
                    }
                }
                override fun onBeginningOfSpeech() {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langs[langIdx])
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline())
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
            })
        }
    }

    private fun wakeWord(): String = Ar.norm(wakeName()).split(" ")[0]
    private fun isWake(t: String) = Phon.wakeHit(t, wakeWord())
    private fun hasWake(s: String) = Ar.norm(s).split(" ").any { isWake(it) }
    private fun stripWake(s: String) =
        Ar.norm(s).split(" ").filter { !isWake(it) && it != "يا" && it != "هاي" }.joinToString(" ").trim()
    private fun idleText() = "ناديني: ${wakeName()}" + if (lastHeard.isEmpty()) "" else "\nسمعت: «$lastHeard»"

    private fun handle(list: List<String>) {
        val alts = list.filter { it.isNotBlank() }
        if (alts.isEmpty()) { checkTimeouts(); h.postDelayed({ startIfIdle() }, 300); return }
        val heard = alts[0]
        if (asking) {
            val name = heard.replace(Regex("^\\s*(?:(?:اسمي|إسمي|اسمى|انا|أنا|إنا|يا)\\s+)+"), "").trim()
            if (name.isEmpty() || name.split(" ").size > 3) { say("ما سمعتش اسمك كويس، قوله تاني"); return }
            prefs.edit().putString("name", name).apply()
            asking = false
            say("اتشرفت يا $name. ناديني بـ ${wakeName()} في أي وقت")
            return
        }
        if (askMode != 0) { answerAsk(heard); return }
        if (!session && !Bus.fg) {
            if (alts.none { hasWake(it) }) { lastHeard = heard; Bus.status = idleText(); h.postDelayed({ startIfIdle() }, 200); return }
            session = true; lastHeard = ""
        }
        session = true
        touch()
        val cl = alts.map { stripWake(it) }.filter { it.isNotBlank() }
        if (cl.isEmpty()) { say("أيوه يا ${userName()}", "«$heard»"); return }
        val n = cl[0]
        if (n.contains("تحديث") && listOf("فيه", "في ", "اتحقق", "شوف", "دور", "نزل", "جديد", "حدث", "فحص").any { n.contains(it) }) {
            say("حاضر، بفحص التحديثات", "«$heard»") { checkUpdate(true) }
            return
        }
        val sk = cl.maxOf { stopKind(it) }
        if (sk > 0) {
            session = false
            if (sk == 2) {
                say("تمام يا ${userName()}، قفلت الميكروفون. اضغط على الكورة لما تحتاجني", "«$heard»") { goSleep() }
            } else {
                say("حاضر يا ${userName()}، ناديني لما تحتاجني", "«$heard»") { if (sleepMode()) goSleep() }
            }
            return
        }
        if (!n.contains("اخر") && !n.contains("اكتم") && !n.contains("رجع") && !n.contains("مهم") &&
            (n.contains("رسايل") || n.contains("رسائل") || n.contains("اشعارات")) &&
            (n.contains("اقر") || n.contains("فيه") || n.contains("في ") || n.contains("عندي") || n.contains("جالي"))) {
            readMissed(); return
        }
        lastHeard = heard
        pendingUser = heard
        cmds.chatOff = true
        val cx = mind.completeSlot(cl) ?: cl
        val res = cmds.runOrNull(cx)
        if (res != null) { deliver(res, "«$heard»\n${res.say}"); return }
        val mr = mind.respond(cx[0])
        if (mr != null) { deliver(mr, "«$heard»\n${mr.say}"); return }
        if (brain.enabled()) { think(cx[0]); return }
        if (Resolver.eligible(this, cx[0])) { resolveVoice(cx[0], heard); return }
        val u = mind.unknown(cx[0])
        deliver(u, "«$heard»\n${u.say}")
    }

    /** ظل ما يعرفش: يسأل جيميناي وشات جي بي تي في الخلفية وبعدين يرد بصوته */
    private fun resolveVoice(q: String, heard: String) {
        thinking = true
        Bus.state = 2; Bus.status = "بسأل جيميناي وشات جي بي تي..."
        Thread {
            val r = try { Resolver.resolve(this, q, mind) } catch (e: Exception) { Res("حصلت مشكلة وأنا بسأل التطبيقات") }
            h.post {
                thinking = false
                deliver(r, "«$heard»\n${r.say}")
            }
        }.start()
    }

    private val stopWords = setOf(
        "ستوب", "stop", "اقف", "وقف", "وقفي", "كفايه", "كفايا", "خلاص", "اسكت", "اسكتي",
        "سلام", "باي", "بس", "نام", "اقفل", "مع", "السلامه"
    )
    private val micWords = setOf("الميكروفون", "ميكروفون", "المايك", "مايك", "الاستماع", "نوم")
    private val fillers = setOf(
        "كده", "ده", "دلوقتي", "بقي", "يا", "لو", "سمحت", "من", "فضلك", "ممكن", "الكلام", "كلام",
        "عشان", "الصوت", "تاني", "شويه", "لحد", "ما", "اتكلم", "تتكلم", "كلمني"
    )

    /** 0 = مش أمر وقف، 1 = وقف الكلام والجلسة، 2 = قفل الميكروفون صراحة */
    private fun stopKind(n: String): Int {
        val t = n.split(" ").filter { it.isNotEmpty() }
        if (t.isEmpty() || t.size > 6 || t.none { it in stopWords }) return 0
        val rest = t.filter { it !in stopWords && it !in fillers }
        if (rest.any { it !in micWords }) return 0
        return if (rest.isNotEmpty() || t.contains("نام")) 2 else 1
    }

    private fun think(text: String) {
        thinking = true
        Bus.state = 2; Bus.status = "بفكر..."
        Thread {
            var ans: String? = null
            var err = ""
            try { ans = brain.ask(text) } catch (e: Exception) { err = e.message ?: e.javaClass.simpleName }
            val a = ans
            h.post {
                thinking = false
                val c = if (a != null) extractCmd(a) else null
                if (c != null) {
                    val r = cmds.runOrNull(listOf(c))
                    if (r != null) deliver(r, "«$text»\n${r.say}")
                    else say("فهمت إنك عايز تنفذ حاجة بس ما قدرتش أنفذها يا ${userName()}", "«$text»\nCMD: $c")
                } else if (a != null) say(a, "«$text»\n$a")
                else say("مش قادر أوصل للذكاء يا ${userName()}", "خطأ: $err")
            }
        }.start()
    }

    // ===== الرسايل والإشعارات =====
    fun onIncoming(m: Msg) {
        h.post {
            if (!seen.add(m.app + "|" + m.sender + "|" + m.text)) return@post
            if (Extras.isMuted(this, m.sender)) return@post
            Bus.lastMsg = m
            Bus.recent.add(0, m)
            while (Bus.recent.size > 10) Bus.recent.removeAt(Bus.recent.size - 1)
            if (System.currentTimeMillis() < prefs.getLong("dnd_until", 0L)) { missed.add(m); return@post }
            queue.addLast(m)
            pump()
        }
    }

    private fun busy() = speaking || thinking || askMode != 0 || asking ||
        (session && SystemClock.elapsedRealtime() - lastActive < 8000)

    private fun pump() {
        if (queue.isEmpty()) return
        if (busy()) { h.postDelayed({ pump() }, 3000); return }
        val m = queue.removeFirst()
        if (Extras.isVip(this, m.sender)) {
            cur = null
            unsleep(); session = true; touch()
            deliver(offerRes(m, "${m.sender} بيقول: ${m.text}"), "${m.sender}: ${m.text}")
            return
        }
        cur = m
        unsleep()
        askMode = 1; askTries = 0; session = true; touch()
        askDeadline = SystemClock.elapsedRealtime() + 40_000
        say("يا ${userName()}، ${m.sender} بعتلك رسالة على ${m.app}، أقراها؟")
    }

    private fun readMissed() {
        if (missed.isEmpty()) { say("مفيش رسايل جديدة يا ${userName()}"); return }
        val t = missed.joinToString(". ") { "${it.sender} بيقول: ${it.text}" }
        missed.clear(); h.removeCallbacks(remindR)
        say(t)
    }

    private fun scheduleRemind() {
        h.removeCallbacks(remindR)
        if (missed.isNotEmpty()) h.postDelayed(remindR, 30 * 60_000L)
    }

    private fun remindNow() {
        if (missed.isEmpty()) return
        val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        if (hr >= 23 || hr < 7) { h.postDelayed(remindR, 30 * 60_000L); return }
        if (busy()) { h.postDelayed(remindR, 60_000L); return }
        unsleep()
        askMode = 2; askTries = 0; session = true; touch()
        askDeadline = SystemClock.elapsedRealtime() + 40_000
        val q = if (missed.size == 1) "لسه عندك رسالة من ${missed[0].sender} مقرتهاش، أقراها؟"
                else "لسه عندك ${missed.size} رسايل مقرتهاش، أقراهم؟"
        say("يا ${userName()}، $q")
        scheduleRemind()
    }

    private fun postpone(speak: Boolean) {
        val m = cur
        if (askMode == 1 && m != null) missed.add(m)
        cur = null; askMode = 0
        scheduleRemind()
        if (speak) say("تمام يا ${userName()}، هفكرك بعد نص ساعة")
        else h.postDelayed({ startIfIdle() }, 200)
    }

    // ===== الرد على الرسايل =====
    private fun chanOfApp(app: String): String {
        val x = app.lowercase()
        return when {
            x.contains("whatsapp") || x.contains("واتس") -> "wa"
            x.contains("messag") || x.contains("sms") || x.contains("رسائل") || x.contains("رسايل") -> "sms"
            else -> ""
        }
    }

    fun offerRes(m: Msg, txt: String): Res {
        val r = Res("$txt. تحب ترد؟")
        r.followUp = { ans ->
            val t = Ar.norm(ans).split(" ")
            when {
                t.size <= 3 && t.any { it in setOf("لا", "لاء", "بلاش", "كفايه", "مش") } -> Res("تمام يا ${userName()}")
                t.any { it == "اتصل" || it == "كلمه" || it == "كلميه" || it == "كلمها" } -> cmds.callByName(Ar.norm(m.sender))
                else -> {
                    val body = Extras.stripLead(ans)
                    if (body.isBlank()) askReplyBody(m) else confirmReply(m, body)
                }
            }
        }
        return r
    }

    private fun askReplyBody(m: Msg): Res {
        val r = Res("قول الرد")
        r.followUp = { b -> confirmReply(m, b.trim()) }
        return r
    }

    private fun confirmReply(m: Msg, body: String): Res {
        if (body.isBlank()) return Res("ما سمعتش الرد")
        if (m.act == null) {
            return cmds.sendFlow(m.sender, chanOfApp(m.app), body) ?: Res("مقدرتش أرد على ${m.sender}")
        }
        val r = Res("هرد على ${m.sender}: $body. أبعت؟") { sendReply(m, body) }
        r.doneSay = "تمام، رديت على ${m.sender}"
        r.confirm = true
        r.body = body
        r.rebuild = { nb -> confirmReply(m, nb) }
        return r
    }

    fun replyRes(body: String): Res {
        val m = Bus.lastMsg ?: return Res("مفيش رسالة أرد عليها")
        return if (body.isBlank()) askReplyBody(m) else confirmReply(m, body)
    }

    private fun sendReply(m: Msg, body: String) {
        val act = m.act ?: return
        val ris = act.remoteInputs ?: return
        val i = Intent()
        val b = Bundle()
        for (ri in ris) b.putCharSequence(ri.resultKey, body)
        android.app.RemoteInput.addResultsToIntent(ris, i, b)
        try { act.actionIntent.send(this, 0, i) } catch (e: Exception) { Bus.status = "الرد فشل: ${e.javaClass.simpleName}" }
    }

    /** بيسلّم نتيجة أمر: لو محتاجة تأكيد بيسأل الأول */
    private fun deliver(r: Res, shown: String) {
        if (r.followUp != null) {
            pendingRes = r
            askMode = 4; askTries = 0; session = true; touch()
            askDeadline = SystemClock.elapsedRealtime() + 30_000
            say(r.say, shown)
            return
        }
        if (!r.confirm) { say(r.say, shown, r.after); return }
        pendingRes = r
        askMode = 3; askTries = 0; session = true; touch()
        askDeadline = SystemClock.elapsedRealtime() + 25_000
        say(r.say, shown)
    }

    private fun answerConfirm(heard: String) {
        val t = Ar.norm(heard).split(" ")
        val rr = pendingRes
        val rb = rr?.rebuild
        if (rr != null && rb != null) {
            val first = t.firstOrNull() ?: ""
            val isAdd = first in setOf("ضيف", "زود", "كمل")
            val isEdit = t.take(3).any { it in setOf("غير", "غيري", "عدل", "عدلي", "بدل", "بدلي") }
            if (isAdd || isEdit) {
                val tail = Extras.stripLead(heard)
                askMode = 0; pendingRes = null
                val nx: Res? = when {
                    isAdd && tail.isNotBlank() -> rb(rr.body + " " + tail)
                    isEdit && tail.isNotBlank() -> rb(tail)
                    else -> null
                }
                if (nx != null) deliver(nx, "«$heard»\n${nx.say}")
                else {
                    val q = Res("قول الرسالة الجديدة")
                    q.followUp = { b -> rb(b.trim()) }
                    deliver(q, "قول الرسالة الجديدة")
                }
                return
            }
            if (t.any { it in setOf("تاني", "كرر", "كررها", "اعد", "اسمعها") }) {
                askDeadline = SystemClock.elapsedRealtime() + 25_000
                say(rr.say, "«$heard»\n${rr.say}")
                return
            }
        }
        val no = t.any { it in setOf("لا", "لاء", "الغي", "كنسل", "بلاش", "وقف", "لغي", "مش") } || Ar.norm(heard).contains("مش عايز")
        val yes = !no && t.any { it in yesWords || it in setOf("ابعت", "ابعتها", "ابعتي", "بعتها", "ايوه", "اه", "ياله", "يلا") }
        val r = pendingRes
        when {
            yes && r != null -> { askMode = 0; pendingRes = null; say(r.doneSay, "تمام", r.after) }
            no -> { askMode = 0; pendingRes = null; say("تمام يا ${userName()}، لغيتها") }
            else -> { askTries++; if (askTries >= 2) { askMode = 0; pendingRes = null; say("لغيتها لأني ما سمعتش ردك") } else say("أبعتها ولا لأ؟") }
        }
    }

    private fun answerFollow(heard: String) {
        val r = pendingRes
        val t = Ar.norm(heard).split(" ")
        val cancel = t.size <= 3 && t.any { it in setOf("لا", "لاء", "الغي", "كنسل", "بلاش", "وقف", "لغي", "خلاص") }
        askMode = 0; pendingRes = null
        if (cancel || r == null) { say("تمام يا ${userName()}، لغيتها"); return }
        val next = try { r.followUp?.invoke(heard) } catch (e: Exception) { null }
        if (next == null) { say("ما فهمتش، لغيت الأمر"); return }
        deliver(next, "«$heard»\n${next.say}")
    }

    private fun answerAsk(heard: String) {
        if (askMode == 3) { answerConfirm(heard); return }
        if (askMode == 4) { answerFollow(heard); return }
        val n = Ar.norm(heard)
        val t = n.split(" ")
        val dismiss = n.contains("متفكر") || n.contains("ما تفكر") || n.contains("كفايه") || n.contains("الغي")
        val later = n.contains("بعدين") || n.contains("فكرني") || n.contains("مش دلوقت")
        val no = !later && t.any { it == "لا" || it == "لاء" || it == "كلا" } || n.contains("متقر") || n.contains("ما تقر")
        val yes = !dismiss && !later && !no && (n.contains("اقر") || n.contains("قرا") || t.any { it in yesWords })
        when {
            dismiss -> {
                if (askMode == 2) missed.clear()
                cur = null; askMode = 0
                if (missed.isEmpty()) h.removeCallbacks(remindR)
                Bus.status = "تمام"
                h.postDelayed({ startIfIdle() }, 200)
            }
            yes -> {
                val m = cur
                val wasOne = askMode == 1 && m != null
                val txt = if (askMode == 1 && m != null) "${m.sender} بيقول: ${m.text}"
                          else missed.joinToString(". ") { "${it.sender} بيقول: ${it.text}" }
                if (askMode == 2) { missed.clear(); h.removeCallbacks(remindR) }
                cur = null; askMode = 0
                if (wasOne && m != null) deliver(offerRes(m, txt), txt) else say(txt)
            }
            later -> postpone(true)
            no -> postpone(false)
            else -> {
                askTries++
                if (askTries >= 2) postpone(true) else say("أقراها ولا لأ؟")
            }
        }
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        stopRec()
        unmuteBeep(force = true)
        if (::tts.isInitialized) tts.shutdown()
        wl?.let { if (it.isHeld) it.release() }
        Bus.service = null
        super.onDestroy()
    }
}
