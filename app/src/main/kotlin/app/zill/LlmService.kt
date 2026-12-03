package app.zill

import android.app.ActivityManager
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.RemoteException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * النموذج بيشتغل في عملية منفصلة (:llm). لو الرام خلصت أو حصل كراش، العملية دي بس هي اللي بتقع
 * والتطبيق والميكروفون بيفضلوا شغالين، وبنرجع للأونلاين أو بنقولك السبب.
 */
class LlmService : Service() {
    private lateinit var ht: HandlerThread
    private lateinit var messenger: Messenger

    override fun onCreate() {
        super.onCreate()
        ht = HandlerThread("llm").also { it.start() }
        messenger = Messenger(object : Handler(ht.looper) {
            override fun handleMessage(m: Message) {
                if (m.what != 1) return
                val reply = m.replyTo ?: return
                val out = Bundle()
                var r: Message
                try {
                    val prompt = m.data.getString("p") ?: ""
                    if (!LocalLlm.isLoaded()) {
                        val mi = ActivityManager.MemoryInfo()
                        (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
                        val need = LocalLlm.file(this@LlmService).length()
                        if (mi.availMem < need)
                            throw RuntimeException("الرام المتاحة (${mi.availMem / 1048576} ميجا) مش كفاية للنموذج ده. اقفل تطبيقات أو استخدم نموذج أصغر")
                    }
                    out.putString("t", LocalLlm.generate(this@LlmService, prompt))
                    r = Message.obtain(null, 2)
                } catch (e: Throwable) {
                    out.putString("e", e.message ?: e.javaClass.simpleName)
                    r = Message.obtain(null, 3)
                }
                r.data = out
                try { reply.send(r) } catch (e: RemoteException) {}
            }
        })
    }

    override fun onBind(i: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        try { LocalLlm.reset() } catch (e: Throwable) {}
        super.onDestroy()
        Process.killProcess(Process.myPid())   // نفضّي الرام بالكامل
    }
}

/** الجسر اللي بتستخدمه عملية التطبيق عشان تكلم النموذج */
object LlmBridge {
    private val askLock = Any()
    private val stateLock = Any()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var asking = false
    @Volatile private var out: Messenger? = null
    @Volatile private var latch: CountDownLatch? = null
    @Volatile private var result: Pair<String?, String?>? = null
    private var conn: ServiceConnection? = null
    private var app: Context? = null
    private val idle = Runnable { release() }

    private val reply = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(m: Message) {
            when (m.what) {
                2 -> result = Pair(m.data.getString("t"), null)
                3 -> result = Pair(null, m.data.getString("e"))
            }
            latch?.countDown()
        }
    })

    private fun ensure(ctx: Context): Messenger {
        out?.let { if (it.binder.isBinderAlive) return it }
        val a = ctx.applicationContext
        app = a
        val l = CountDownLatch(1)
        val c = object : ServiceConnection {
            override fun onServiceConnected(n: ComponentName, b: IBinder) { out = Messenger(b); l.countDown() }
            override fun onServiceDisconnected(n: ComponentName) {
                out = null
                result = Pair(null, "عملية النموذج وقعت (غالبا الرام مش كفاية للنموذج ده)")
                latch?.countDown()
            }
        }
        if (!a.bindService(Intent(a, LlmService::class.java), c, Context.BIND_AUTO_CREATE))
            throw RuntimeException("مش قادر أشغّل خدمة النموذج")
        synchronized(stateLock) { conn = c }
        if (!l.await(20, TimeUnit.SECONDS)) { release(); throw RuntimeException("خدمة النموذج ما ردتش") }
        return out ?: throw RuntimeException("خدمة النموذج وقعت")
    }

    fun ask(ctx: Context, prompt: String): String = synchronized(askLock) {
        asking = true
        try {
            main.removeCallbacks(idle)
            val m = ensure(ctx)
            val l = CountDownLatch(1)
            latch = l
            result = null
            val msg = Message.obtain(null, 1)
            msg.data = Bundle().apply { putString("p", prompt) }
            msg.replyTo = reply
            try { m.send(msg) } catch (e: RemoteException) { throw RuntimeException("عملية النموذج وقعت") }
            if (!l.await(180, TimeUnit.SECONDS)) { throw RuntimeException("النموذج اتأخر أوي") }
            val r = result ?: throw RuntimeException("مفيش رد من النموذج")
            r.second?.let { throw RuntimeException(it) }
            r.first ?: ""
        } catch (e: RuntimeException) {
            asking = false
            release()
            throw e
        } finally {
            asking = false
            main.postDelayed(idle, 120_000L)   // بعد دقيقتين من غير استخدام نحرر الرام
        }
    }

    fun release() {
        synchronized(stateLock) {
            if (asking) return
            val c = conn
            if (c != null) { try { app?.unbindService(c) } catch (e: Exception) {} }
            conn = null
            out = null
        }
    }
}
