package app.zill

import java.time.LocalDate
import java.time.chrono.HijrahDate
import java.time.temporal.ChronoField
import java.time.temporal.ChronoUnit
import java.util.Random

/**
 * قدرات حسابية ومنطقية بتشتغل أوفلاين من غير نموذج: نسب مئوية وخصومات، قسمة ومتوسط،
 * تحويل وحدات (طول، وزن، حجم، حرارة، بيانات، وقت)، تاريخ هجري وأيام باقية على رمضان والأعياد،
 * حساب العمر، ونرد وعملة وأرقام عشوائية. بتاخد الجملة بعد ما Ar.norm نضّفها وبترجّع رد أو null.
 */
object Skills {
    private const val NUM = "([0-9]+(?:\\.[0-9]+)?)"
    private val rnd = Random()

    fun answer(n: String): String? = try {
        percent(n) ?: split(n) ?: avg(n) ?: convert(n) ?: hijri(n) ?: age(n) ?: random(n)
    } catch (e: Exception) { null }

    private fun fmt(d: Double): String {
        if (d.isNaN() || d.isInfinite()) return "؟"
        val r = Math.round(d * 1000.0) / 1000.0
        return if (r == Math.floor(r) && Math.abs(r) < 1e12) r.toLong().toString() else r.toString()
    }

    private fun d(s: String) = s.toDouble()

    // ---------- النسب والخصومات ----------
    private fun percent(n0: String): String? {
        var n = n0
        for (w in listOf("في الميه", "بالميه", "بالمايه", "بالمائه", "في المائه", "في المايه", "فالميه")) n = n.replace(w, " % ")
        n = n.replace("%", " % ").replace(Regex("\\s+"), " ")
        if (!n.contains("%")) return null
        Regex("خصم $NUM % (?:علي|من) $NUM").find(n)?.let {
            val p = d(it.groupValues[1]); val x = d(it.groupValues[2])
            val off = x * p / 100
            return "السعر بعد الخصم ${fmt(x - off)}، يعني وفرت ${fmt(off)}"
        }
        Regex("(?:زود|زياده|ضريبه|ضيف|اضافه) $NUM % (?:علي|من|ل)? ?$NUM").find(n)?.let {
            val p = d(it.groupValues[1]); val x = d(it.groupValues[2])
            return "الزيادة ${fmt(x * p / 100)} والإجمالي ${fmt(x + x * p / 100)}"
        }
        Regex("$NUM كام % من $NUM").find(n)?.let {
            val a = d(it.groupValues[1]); val b = d(it.groupValues[2])
            if (b == 0.0) return null
            return "${fmt(a)} هي ${fmt(a / b * 100)} في المية من ${fmt(b)}"
        }
        Regex("$NUM % من $NUM").find(n)?.let {
            val p = d(it.groupValues[1]); val x = d(it.groupValues[2])
            return "${fmt(p)} في المية من ${fmt(x)} هي ${fmt(x * p / 100)}"
        }
        return null
    }

    // ---------- قسمة ومتوسط ----------
    private fun split(n: String): String? {
        val m = Regex("قسم $NUM (?:علي|ع) $NUM").find(n) ?: return null
        val a = d(m.groupValues[1]); val b = d(m.groupValues[2])
        if (b == 0.0) return "مينفعش أقسم على صفر"
        return "${fmt(a)} على ${fmt(b)} = ${fmt(a / b)}"
    }

    private fun avg(n: String): String? {
        if (!n.contains("متوسط")) return null
        val rest = n.substringAfter("متوسط")
        val xs = Regex("[0-9]+(?:\\.[0-9]+)?").findAll(rest).map { it.value.toDouble() }.toList()
        if (xs.size < 2) return null
        return "المتوسط ${fmt(xs.sum() / xs.size)}"
    }

    // ---------- تحويل الوحدات ----------
    private class U(val cat: String, val f: Double, val name: String)

    private val units: Map<String, U> = HashMap<String, U>().apply {
        fun a(cat: String, f: Double, name: String, vararg keys: String) { for (k in keys) put(Ar.norm(k), U(cat, f, name)) }
        a("len", 1.0, "متر", "متر", "امتار")
        a("len", 0.01, "سنتيمتر", "سنتي", "سنتيمتر", "سم")
        a("len", 0.001, "مليمتر", "مليمتر", "ملم")
        a("len", 1000.0, "كيلومتر", "كيلومتر", "كم", "كيلومترات")
        a("len", 1609.344, "ميل", "ميل", "اميال")
        a("len", 0.3048, "قدم", "قدم", "اقدام")
        a("len", 0.0254, "بوصة", "بوصه", "انش", "انچ", "بوصات")
        a("len", 0.9144, "ياردة", "ياردة", "يارده", "ياردات")
        a("mass", 1.0, "جرام", "جرام", "غرام", "جرامات")
        a("mass", 0.001, "ملّيجرام", "ملجرام", "ميليجرام")
        a("mass", 1000.0, "كيلو", "كيلو", "كيلوجرام", "كجم", "كيلوغرام", "كيلوهات")
        a("mass", 1000000.0, "طن", "طن", "اطنان")
        a("mass", 453.592, "باوند", "باوند", "باوندات")
        a("mass", 28.3495, "أوقية", "اوقيه", "اونصه", "اونصة")
        a("vol", 1.0, "لتر", "لتر", "لترات")
        a("vol", 0.001, "مللي", "مللي", "ملل", "مليلتر")
        a("vol", 3.78541, "جالون", "جالون", "جالونات")
        a("temp", 1.0, "درجة مئوية", "مئويه", "سلزيوس", "سيلزيوس", "سيلسيوس")
        a("temp", 1.0, "درجة فهرنهايت", "فهرنهايت", "فهرنهيت", "فهرنهايتي")
        a("temp", 1.0, "كلفن", "كلفن")
        a("data", 1.0, "بايت", "بايت")
        a("data", 1024.0, "كيلوبايت", "كيلوبايت", "كيلوبيت")
        a("data", 1048576.0, "ميجابايت", "ميجا", "ميجابايت", "ميغا", "ميغابايت")
        a("data", 1073741824.0, "جيجابايت", "جيجا", "جيجابايت", "جيغا", "جيغابايت")
        a("data", 1099511627776.0, "تيرابايت", "تيرا", "تيرابايت")
        a("time", 1.0, "ثانية", "ثانيه", "ثواني", "ثانية")
        a("time", 60.0, "دقيقة", "دقيقه", "دقايق", "دقائق")
        a("time", 3600.0, "ساعة", "ساعه", "ساعات")
        a("time", 86400.0, "يوم", "يوم", "ايام")
        a("time", 604800.0, "أسبوع", "اسبوع", "اسابيع")
        a("time", 31536000.0, "سنة", "سنه", "سنين", "سنوات")
    }

    private fun unitOf(t: String): U? {
        units[t]?.let { return it }
        for (p in listOf("بال", "لل", "ل", "ب")) if (t.startsWith(p) && t.length > p.length + 1) units[t.removePrefix(p)]?.let { return it }
        return null
    }

    private fun tempConv(v: Double, from: String, to: String): Double {
        val c = when {
            from.contains("فهرنهايت") -> (v - 32) * 5 / 9
            from.contains("كلفن") -> v - 273.15
            else -> v
        }
        return when {
            to.contains("فهرنهايت") -> c * 9 / 5 + 32
            to.contains("كلفن") -> c + 273.15
            else -> c
        }
    }

    private fun convert(n: String): String? {
        val toks = n.split(" ").filter { it.isNotEmpty() }
        if (toks.none { it in setOf("حول", "حولي", "كام", "يساوي", "تساوي") }) return null
        val numM = Regex("[0-9]+(?:\\.[0-9]+)?").find(n) ?: return null
        val v = numM.value.toDouble()
        val ni = toks.indexOfFirst { it == numM.value }
        if (ni < 0) return null
        val found = ArrayList<Pair<Int, U>>()
        toks.forEachIndexed { i, t -> unitOf(t)?.let { found.add(Pair(i, it)) } }
        if (found.size < 2) return null
        val src = (found.firstOrNull { it.first > ni } ?: found.last()).second
        val dst = found.map { it.second }.firstOrNull { it.name != src.name && it.cat == src.cat } ?: return null
        val res = if (src.cat == "temp") tempConv(v, src.name, dst.name) else v * src.f / dst.f
        return "${fmt(v)} ${src.name} = ${fmt(res)} ${dst.name}"
    }

    // ---------- التاريخ الهجري والأيام الباقية ----------
    private val hMonths = listOf("محرم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان", "رمضان", "شوال", "ذو القعدة", "ذو الحجة")

    private fun hijri(n: String): String? {
        val today = LocalDate.now()
        if (n.contains("هجري") && (n.contains("النهارده") || n.contains("التاريخ") || n.contains("اليوم") || n.contains("كام"))) {
            val h = HijrahDate.from(today)
            return "النهارده ${h.get(ChronoField.DAY_OF_MONTH)} ${hMonths[h.get(ChronoField.MONTH_OF_YEAR) - 1]} ${h.get(ChronoField.YEAR)} هجري (تقويم أم القرى، وممكن يختلف يوم عن دار الإفتاء)"
        }
        val asksLeft = (n.contains("كام يوم") || n.contains("فاضل") || n.contains("باقي")) && (n.contains("علي") || n.contains("لحد"))
        if (!asksLeft) return null
        var target: LocalDate? = null
        var name = ""
        if (n.contains("رمضان")) { name = "رمضان"; target = nextHijri(today, 9, 1) }
        else if (n.contains("الفطر") || n.contains("العيد الصغير")) { name = "عيد الفطر"; target = nextHijri(today, 10, 1) }
        else if (n.contains("الاضحي") || n.contains("العيد الكبير")) { name = "عيد الأضحى"; target = nextHijri(today, 12, 10) }
        else if (n.contains("راس السنه") && n.contains("هجري")) { name = "رأس السنة الهجرية"; target = nextHijri(today, 1, 1) }
        else if (n.contains("راس السنه")) {
            name = "رأس السنة الميلادية"
            target = LocalDate.of(today.year + 1, 1, 1)
        }
        val t = target ?: return null
        val days = ChronoUnit.DAYS.between(today, t)
        return if (days <= 0L) "النهارده $name!" else "فاضل $days يوم تقريبا على $name" + (if (name.contains("الميلادية")) "" else " (حسب تقويم أم القرى، والميعاد الفعلي بيتحدد برؤية الهلال)")
    }

    private fun nextHijri(today: LocalDate, month: Int, day: Int): LocalDate {
        var y = HijrahDate.from(today).get(ChronoField.YEAR)
        var t = LocalDate.from(HijrahDate.of(y, month, day))
        if (t.isBefore(today)) { y += 1; t = LocalDate.from(HijrahDate.of(y, month, day)) }
        return t
    }

    // ---------- العمر ----------
    private fun age(n: String): String? {
        if (!(n.contains("اتولدت") || n.contains("مواليد") || n.contains("ولدت") || n.contains("مولود"))) return null
        if (!(n.contains("عمري") || n.contains("سني") || n.contains("كام سنه"))) return null
        val y = Regex("\\b(19[0-9]{2}|20[0-2][0-9])\\b").find(n)?.groupValues?.get(1)?.toInt() ?: return null
        val a = LocalDate.now().year - y
        if (a !in 0..120) return null
        return "عمرك $a أو ${a - 1} سنة، حسب ميعاد عيد ميلادك"
    }

    // ---------- عشوائي ----------
    private fun random(n: String): String? {
        val act = n.contains("ارمي") || n.contains("اضرب") || n.contains("العب") || n.contains("اقلب") || n.contains("هات")
        if (act && n.contains("نرد")) return "النرد طلّع ${1 + rnd.nextInt(6)}"
        if (act && (n.contains("عمله") || n.contains("طرة") || n.contains("صوره وكتابه"))) return if (rnd.nextBoolean()) "طلعت صورة" else "طلعت كتابة"
        if (n.contains("اختار رقم") || n.contains("رقم عشوائي")) {
            val xs = Regex("[0-9]+").findAll(n).map { it.value.toLong() }.toList()
            if (xs.size >= 2 && xs[0] <= xs[1] && xs[1] - xs[0] <= 1_000_000L) {
                val r = xs[0] + (rnd.nextDouble() * (xs[1] - xs[0] + 1)).toLong()
                return "اخترت لك $r"
            }
        }
        return null
    }
}
