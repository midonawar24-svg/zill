package app.zill
fun main() {
    var kept = 0
    for ((q, a0) in REAL) {
        val a = LearnGuard.clean(a0)
        val r = if (a.isEmpty()) "فاضي" else LearnGuard.reject(q, a)
        if (r == null) { kept++; println("KEEP  $q -> $a") } else println("DROP($r)  $q")
    }
    println("kept $kept of ${REAL.size}")
    // اختبارات مباشرة
    fun chk(n: String, ok: Boolean) { println((if (ok) "ok   " else "FAIL ") + n); if (!ok) System.exit(1) }
    chk("disclaimer removed", !LearnGuard.clean("الشاي بيهدي الأعصاب شوية. ‫Gemini هو نموذج ذكاء اصطناعي وقد ينتج عنه أخطاء.").contains("Gemini"))
    chk("lead stripped", LearnGuard.clean("يا صاحبي، الأهرامات في الجيزة وعمرها آلاف السنين.").startsWith("الأهرامات"))
    chk("cut mid word dropped", LearnGuard.clean("الجملة الأولى كاملة وواضحة. والتانية مقطوعة في النص من غير ن").endsWith("واضحة."))
    chk("years differ", !LearnGuard.sameNumbers("ازاي احدث دريم ليج 2018", "ازاي احدث دريم ليج 2026"))
    chk("good kept", LearnGuard.reject("ايه عاصمه فرنسا", "عاصمة فرنسا باريس وهي من أشهر مدن العالم.") == null)
}
