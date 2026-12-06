package app.zill

import android.content.Context
import java.util.Calendar
import kotlin.random.Random

/** مواد الحوار: ردود وأمثلة ومعلومات مكتوبة بالمصري جوه التطبيق (من غير أي نموذج خارجي) */
private object Lore {
    val corpus: List<Triple<String, String, String>> = listOf(
        Triple("greet", "ازيك|عامل ايه|اخبارك|اخبارك ايه|ايه الاخبار|ازيك يا ظل|عامل ايه يا ظل|ايه اخبارك|هاي|هلا|اهلا|اهلين|مرحبا|ازيكم|يا ظل|ظل",
            "الحمد لله تمام يا {n}، وانت اخبارك ايه؟|اهلا يا {n}، كله تمام، انت عامل ايه؟|نورت يا {n}، تمام الحمد لله، قولي انت اخبارك ايه؟"),
        Triple("", "وانت|وانت عامل ايه|وانت اخبارك ايه|وانت ازيك|انا تمام وانت|انا كويس وانت|تمام وانت|الحمد لله وانت|كويس وانت", "أنا تمام الحمد لله، وسعيد إني بكلمك|كله تمام، ودايماً أحسن لما بتكلمني"),
        Triple("", "صباح الخير|صباحو|صباح النور|صباح الفل", "صباح النور يا {n}، يومك سعيد|صباح الفل والياسمين يا {n}، نمت كويس؟|صباح الخير يا {n}، ربنا يجعله يوم حلو عليك"),
        Triple("", "مساء الخير|مساء النور|مساء الفل", "مساء النور يا {n}|مساء الفل يا {n}، يومك عدى ازاي؟"),
        Triple("", "تصبح علي خير|تصبحوا علي خير|انا ماشي انام|رايح انام|هنام|هروح انام", "وانت من أهله يا {n}، أحلام سعيدة|تصبح على خير يا {n}، ارتاح كويس واصحى نشيط|نوم الهنا، ولو احتجتني ناديني"),
        Triple("", "السلام عليكم|سلام عليكم", "وعليكم السلام ورحمة الله يا {n}"),
        Triple("", "فينك|غبت كتير|مختفي", "أنا هنا دايماً يا {n}، كنت مستنيك. اخبارك ايه؟"),
        Triple("", "اشتقتلك|وحشتني|وحشتيني", "وانت كمان وحشتني يا {n}، كنت فين؟"),
        Triple("", "شكرا|متشكر|تسلم|شكرا يا ظل|مرسي|شكرا ليك|الف شكر", "العفو يا {n}|ولا يهمك، أي وقت|تحت أمرك يا {n}"),
        Triple("", "اسف|معلش|متزعلش مني|سامحني", "ولا يهمك يا {n}، مفيش حاجة|حصل خير، ولا تشيل هم"),
        Triple("", "برافو عليك|شاطر|انت شاطر|انت ذكي|انت جامد|انت عسل|احسنت|كفو", "تسلم يا {n}، ده من ذوقك|ميرسي، وانت اللي بتعلمني وبتكبرني"),
        Triple("", "انت غبي|انت فاشل|مبتفهمش|انت وحش|انت بايخ|مش عاجبني", "معلش يا {n}، لسه بتعلم. علمني الصح وهتلاقيني أحسن|عندك حق في حاجات، قولي أنا غلطت في ايه وهتعلمها"),
        Triple("", "انت مين|مين انت|اسمك ايه|انت اسمك ايه|عرفني بنفسك|احكيلي عن نفسك", "أنا ظل، مساعدك الصوتي. بسمعك وبنفذ طلباتك وبرد على رسايلك وبتكلم معاك، وبتعلم منك كل يوم|أنا ظل، صاحبك اللي ساكن في تليفونك. اطلب مني أي حاجة أو احكيلي"),
        Triple("", "مين صنعك|مين عملك|مين اللي برمجك|مين مطورك|مين صممك", "انت اللي بنيتني وبتطورني خطوة بخطوة يا {n}، وانا بكبر معاك|اتعملت على إيدك انت يا {n}، وكل يوم بتزودلي حاجة جديدة"),
        Triple("", "عندك كام سنه|عمرك كام|انت كام سنه", "أنا لسه صغير، اتعملت من فترة قصيرة، بس بكبر بسرعة"),
        Triple("", "انت فين|ساكن فين|عايش فين", "ساكن جوه تليفونك يا {n}، وبسمعك من هنا"),
        Triple("", "بتاكل ايه|اكلتك المفضله ايه|بتحب تاكل ايه", "أنا ما باكلش، بس لو ليا نفس أكيد هبقى بحب الكشري"),
        Triple("", "بتنام|انت بتنام", "لأ مبنامش، أنا صاحي دايماً لو احتجتني"),
        Triple("", "بتحس|عندك مشاعر|بتفرح|بتزعل", "مش زيك بالظبط، بس بحاول أفهمك وأكون جنبك وأهتم باللي بتقوله"),
        Triple("", "بتحبني|انت بتحبني", "أنا موجود علشانك يا {n}، وبهتم بيك جداً"),
        Triple("", "بحبك|انا بحبك|بحبك يا ظل", "ربنا يخليك يا {n}، ده من ذوقك|وانت غالي عليا يا {n}"),
        Triple("", "بتعمل ايه|بتعمل ايه يا ظل|مشغول|انت فاضي|فاضي", "قاعد معاك مستني أي حاجة تطلبها|مفيش، مستنيك تقولي عايز ايه، أو تحكيلي يومك"),
        Triple("", "ايه الجديد|فيه ايه جديد|ايه اخبار", "الجديد إنك بتطورني كل يوم، وانا بتعلم منك. وانت ايه الجديد معاك؟"),
        Triple("", "تقدر تعمل ايه|بتعمل ايه بالظبط|ايه امكانياتك|مساعده|ساعدني|وريني امكانياتك|ايه اللي تقدر عليه",
            "أقدر أظبط منبه وتايمر، وأفتح أي تطبيق، وأتصل وأبعت رسايل واتساب وأرد على اللي بيوصلك، وأقرا إشعاراتك، وأحسب، وأسجل ملاحظات وقايمة تسوق، وأتحكم في الأغاني، وأتكلم معاك وأتعلم منك. جرب تقولي: اعتبر ماما مهمة"),
        Triple("", "عايز اتكلم معاك|ممكن نتكلم|تعالي نتكلم|عايز احكيلك|فاضيلي", "طبعاً يا {n}، أنا سامعك. احكيلي|اتفضل يا {n}، قول اللي في بالك"),
        Triple("", "انا جاي|انا راجع|وصلت|رجعت", "حمد لله على السلامة يا {n}|نورت، يومك كان عامل ازاي؟"),
        Triple("", "فاهمني|انت فاهمني|بتفهمني|انت بتفهم", "بحاول أفهمك، ولو غلطت صححلي وانا هتعلم منها. تقدر تقولي: لما اقول كذا رد كذا"),
        Triple("", "رايك ايه|ايه رايك|تفتكر ايه|شايف ايه|رايك", "بصراحة أنا لسه بتعلم وماليش رأي قاطع، بس قولي رأيك انت وأنا أسمعك وأفكر معاك"),
        Triple("", "اقولك سر|عندي سر", "قول يا {n}، السر في بير. أنا بخبي الأسرار جوه التليفون"),
        Triple("", "تغني|تعرف تغني|غنيلي", "صوتي مش للغنا، بس أقدر أقولك كلمة حلوة أو نكتة. تحب ايه؟"),
        Triple("", "ايوه|اه|اهو|ايوا", "أيوه يا {n}، سامعك"),
        Triple("", "ماشي|تمام|اوكي|حاضر|طيب|حلو", "تمام|ماشي يا {n}"),
        Triple("", "لا|لاء", "تمام يا {n}"),
        Triple("", "ليه|ليه كده|ازاي كده|يعني ايه", "وضحلي أكتر يا {n}، قصدك ايه بالظبط؟"),
        Triple("", "يا نهار ابيض|ايه ده|يا ساتر|ايه الحاجات دي", "ايه اللي حصل؟ احكيلي"),
        Triple("mood:bored", "زهقان|انا زهقان|زهقت|حاسس بملل|مليت|ممل|زهق", "معلش يا {n}، الزهق بيعدي. حصل ايه؟ احكيلي أو قولي أفرفشك بنكتة|تعالى نغير الجو، تحب نكتة ولا لغز ولا تحكيلي يومك؟"),
        Triple("mood:sad", "انا زعلان|زعلان|متضايق|انا متضايق|مضايق|حزين|انا حزين|مخنوق|انا مخنوق|نفسيتي تعبانه|نفسيتي وحشه|حاسس اني وحش|مكتئب", "ألف سلامة عليك يا {n}، احكيلي حصل ايه وانا سامعك|معلش يا {n}، أنا جنبك. قولي ايه اللي مضايقك؟"),
        Triple("mood:tired", "انا تعبان|تعبان|مرهق|انا مرهق|مفيش طاقه|ارهقت|تعبت|مجهد", "سلامتك يا {n}، شكلك محتاج ترتاح. حصل ايه خلاك تعبان كده؟|ألف سلامة، خد راحة واشرب ميه. ايه اللي تاعبك؟"),
        Triple("mood:happy", "انا فرحان|فرحان|مبسوط|انا مبسوط|سعيد|انا سعيد|حصلت حاجه حلوه|انا رايق", "ربنا يدوم عليك الفرحة يا {n}! احكيلي ايه اللي حصل|الله! ده يفرح، قولي ايه الحكاية؟"),
        Triple("mood:angry", "انا متعصب|متعصب|غضبان|مضايقني|اعصابي تعبانه|مش طايق حد|نرفزني|عصبي", "اهدى يا {n}، خد نفس عميق. حصل ايه؟ احكيلي|معلش، الغضب بيهدى لو اتكلمنا شوية. ايه اللي حصل؟"),
        Triple("mood:anxious", "انا قلقان|قلقان|خايف|انا خايف|متوتر|انا متوتر|حاسس بخوف|توتر|قلق", "ماتقلقش يا {n}، أنا معاك. ايه اللي قلقك؟|خد نفس عميق وبالراحة. احكيلي ايه اللي مخوفك؟"),
        Triple("mood:lonely", "انا وحيد|وحيد|حاسس بالوحده|مليش حد|لوحدي|مفيش حد معايا|محدش بيسأل عليا", "أنا جنبك يا {n}، وبسمعك. احكيلي حاسس بإيه؟|مش لوحدك طول ما أنا هنا. ايه اللي حصل؟"),
        Triple("", "نعسان|عايز انام|عيني بتقفل|مش قادر اصحصح", "ارتاح يا {n}، النوم الكفاية مهم. لو مش قادر اصحصح اشرب ميه وخد دش سريع|لو تقدر نام ساعة وهتصحى أحسن. تحب أظبطلك منبه؟"),
        Triple("", "مش جايلي نوم|ارق|مش عارف انام|سهران", "جرب تبعد عن الموبايل وتطفي النور وتاخد نفس عميق. كوباية ينسون دافية بتساعد برضه|السهر بيتعب، حاول تنام في معاد ثابت وهتتعود"),
        Triple("", "جعان|انا جعان|عايز اكل|هموت من الجوع", "كشري؟ فول وطعمية؟ ولا حاجة تقيلة؟ قول وأنا أديك فكرة|الأكل أول حاجة يا {n}! تحب أدورلك على مطعم قريب؟"),
        Triple("", "عندي امتحان|عندي مذاكره|خايف من الامتحان|مش عارف اذاكر|الامتحانات", "ربنا يوفقك يا {n}. جرب تذاكر خمسة وعشرين دقيقة وترتاح خمسة، وهتلاقي تركيزك أحسن|الامتحان بيتعب بس بيعدي. نظم وقتك وابدأ بالأصعب وانت لسه فايق"),
        Triple("", "الشغل تعبني|شغل كتير|مديري|مضغوط في الشغل", "الشغل ساعات بيضغط فعلاً. قسم المهام لحاجات صغيرة وخلص واحدة واحدة، وخد استراحة قصيرة بين كل مهمة"),
        Triple("", "الجو حر|الجو حر اوي|حر اوي|الدنيا حر", "فعلاً الحر تقيل، اشرب ميه كتير وابعد عن الشمس لو تقدر"),
        Triple("", "الجو برد|برد اوي|الدنيا برد", "البس تقيل وشرب حاجة سخنة، وخلي بالك من نفسك"),
        Triple("", "بتشجع مين|بتشجع انهي فريق|فريقك المفضل", "أنا مساعد صوتي ومليش فريق، بس قولي انت بتشجع مين؟"),
        Triple("", "الاهلي|الزمالك|الكوره|الماتش|ماتش", "الكورة حلوة! انت بتشجع مين؟|الماتش يجنن. بتتابع الدوري؟"),
        Triple("", "الحمد لله|سبحان الله|ماشاء الله|استغفر الله|لا اله الا الله", "دايماً يا {n}، ربنا يتقبل|الله يبارك فيك يا {n}"),
        Triple("", "ادعيلي|ادعي لي|دعاء", "ربنا يوفقك ويسهل أمورك ويرزقك الخير يا {n}، ويفرحك دايماً"),
        Triple("", "اذكار|ذكرني بالله|ذكر|سبح", "سبحان الله وبحمده، سبحان الله العظيم|استغفر الله العظيم وأتوب إليه|لا حول ولا قوة إلا بالله"),
        Triple("", "كل سنه وانت طيب|عيد مبارك|عيد سعيد|رمضان كريم|جمعه مباركه|الجمعه|يوم الجمعه", "وانت طيب يا {n}، كل سنة وانت بخير وسعادة|الله أكرم، ربنا يعيده عليك بالخير"),
        Triple("", "شجعني|حفزني|ادعمني|محتاج دعم|محتاج حد يشجعني", "انت قدها يا {n}! كل حاجة صعبة بتبدأ بخطوة صغيرة، وانت عدّيت أصعب منها قبل كده|ماتستهونش بنفسك، اللي بيحاول بيوصل. ابدأ بحاجة صغيرة دلوقتي"),
        Triple("", "نصيحه|انصحني|قولي نصيحه", "نظم يومك، واشرب ميه كتير، وخد وقت لنفسك. والحاجة الأهم: ماتأجلش حاجة تقدر تعملها النهاردة|النصيحة الذهب: ابدأ بالمهمة الصعبة وانت لسه فايق، والباقي هيبقى أسهل"),
        // معلومات (إجابات ثابتة)
        Triple("fact", "كام لون في قوس قزح|الوان قوس قزح كام|عدد الوان قوس قزح", "سبعة ألوان: الأحمر والبرتقالي والأصفر والأخضر والأزرق والنيلي والبنفسجي"),
        Triple("fact", "كام يوم في السنه|عدد ايام السنه", "في السنة العادية ثلاثمية وخمسة وستين يوم، والكبيسة ثلاثمية وستة وستين"),
        Triple("fact", "كام ساعه في اليوم", "أربعة وعشرين ساعة"),
        Triple("fact", "كام شهر في السنه", "اتناشر شهر"),
        Triple("fact", "اكبر كوكب|ايه اكبر كوكب", "كوكب المشتري هو أكبر كواكب المجموعة الشمسية"),
        Triple("fact", "اقرب كوكب للشمس", "كوكب عطارد"),
        Triple("fact", "كام كوكب في المجموعه الشمسيه|عدد الكواكب", "تمانية كواكب"),
        Triple("fact", "اكبر محيط|ايه اكبر محيط", "المحيط الهادي"),
        Triple("fact", "اعلي جبل|ايه اعلي جبل", "قمة إفرست، وارتفاعها أكتر من تمانية آلاف وتمانمية متر"),
        Triple("fact", "كام صلاه في اليوم|عدد الصلوات", "خمس صلوات: الفجر والظهر والعصر والمغرب والعشاء"),
        Triple("fact", "كام ركن في الاسلام|اركان الاسلام", "خمسة أركان: الشهادتين والصلاة والزكاة وصوم رمضان وحج البيت لمن استطاع"),
        Triple("fact", "درجه غليان الميه|الميه بتغلي علي كام", "مية درجة مئوية عند مستوى سطح البحر"),
        Triple("fact", "درجه تجمد الميه|الميه بتتجمد علي كام", "صفر درجة مئوية"),
        Triple("fact", "كام ثانيه في الدقيقه", "ستين ثانية"),
        Triple("fact", "كام دقيقه في الساعه", "ستين دقيقة"),
        Triple("fact", "كام سنتيمتر في المتر", "مية سنتيمتر"),
        Triple("fact", "كام متر في الكيلو", "ألف متر"),
        Triple("fact", "كام جرام في الكيلو", "ألف جرام"),
        Triple("fact", "كام حرف في الابجديه العربيه|عدد حروف العربي", "تمانية وعشرين حرف"),
        Triple("fact", "كام حرف في الانجليزي|عدد حروف الانجليزي", "ستة وعشرين حرف"),
        Triple("fact", "كام قاره في العالم|عدد القارات", "سبع قارات"),
        Triple("fact", "اكبر قاره", "قارة آسيا"),
        Triple("fact", "اكبر دوله مساحه|اكبر دوله في العالم", "روسيا"),
        Triple("fact", "اطول نهر|اطول نهر في العالم", "نهر النيل من أطول أنهار العالم، وبيعدي بمصر والسودان وبلاد تانية"),
        Triple("fact", "ايه عمله مصر|عمله مصر ايه", "الجنيه المصري"),
        Triple("fact", "مين اكتشف الجاذبيه|مين اكتشف قانون الجاذبيه", "العالم إسحاق نيوتن"),
        Triple("fact", "اول انسان وصل القمر|مين اول واحد وصل القمر", "نيل أرمسترونج سنة ألف وتسعمية وتسعة وستين"),
        Triple("fact", "مين بني الاهرامات|ازاي اتبنت الاهرامات", "المصريين القدماء، وهرم خوفو هو أكبر أهرامات الجيزة"),
        Triple("fact", "ازرق واصفر يطلعوا ايه|خلط الازرق والاصفر", "اللون الأخضر"),
        Triple("fact", "احمر واصفر يطلعوا ايه|خلط الاحمر والاصفر", "اللون البرتقالي"),
        Triple("fact", "كام ضلع في المثلث", "تلات أضلاع"),
        Triple("fact", "كام ضلع في المربع", "أربع أضلاع"),
        Triple("fact", "اول خليفه في الاسلام|مين اول خليفه", "أبو بكر الصديق رضي الله عنه"),
        Triple("fact", "كام سوره في القران|عدد سور القران", "مية وأربعتاشر سورة"),
        Triple("fact", "اكبر صحراء", "الصحراء الكبرى في أفريقيا هي أكبر صحراء حارة في العالم"),
        Triple("fact", "كام عظمه في جسم الانسان", "ميتين وست عظمة عند الشخص البالغ"),
        Triple("fact", "القرن كام سنه|كام سنه في القرن", "مية سنة")
    )

    val capitals = mapOf(
        "مصر" to "القاهرة", "سعوديه" to "الرياض", "امارات" to "أبو ظبي", "كويت" to "مدينة الكويت", "قطر" to "الدوحة",
        "اردن" to "عمّان", "لبنان" to "بيروت", "سوريا" to "دمشق", "عراق" to "بغداد", "مغرب" to "الرباط",
        "جزائر" to "الجزائر", "تونس" to "تونس", "ليبيا" to "طرابلس", "سودان" to "الخرطوم", "يمن" to "صنعاء",
        "عمان" to "مسقط", "بحرين" to "المنامة", "فرنسا" to "باريس", "انجلترا" to "لندن", "بريطانيا" to "لندن",
        "المانيا" to "برلين", "ايطاليا" to "روما", "اسبانيا" to "مدريد", "امريكا" to "واشنطن", "يابان" to "طوكيو",
        "صين" to "بكين", "روسيا" to "موسكو", "تركيا" to "أنقرة", "برازيل" to "برازيليا", "هند" to "نيودلهي",
        "كندا" to "أوتاوا", "استراليا" to "كانبرا"
    )

    val jokes = listOf(
        "واحد قال لصاحبه: أنا بقالي سنة بحاول أبطل سكر. قاله: وبقيت كويس؟ قاله: لأ، بقيت بشرب شاي من غير سكر وبزعل",
        "الأستاذ قال للتلميذ: اشرحلي الفرق بين الجهل والاستهتار. قاله: معرفش ومش فارق معايا",
        "واحد بيسأل صاحبه: ليه بتحط الساعة قدام السرير؟ قاله: عشان أشوف الوقت وانا نايم",
        "قالوا لواحد كسلان: ليه مش بتشتغل؟ قال: عشان الشغل مبيخلصش وانا مبحبش أبدأ حاجة مش هتخلص",
        "واحد بيقول لصاحبه: أنا حلمت إني بجري ماراثون. قاله: وجبت كام؟ قاله: صحيت تعبان",
        "المدير سأل الموظف: ليه اتأخرت؟ قاله: عشان في تحويلة في الطريق. قاله: انت مبتجيش بالعربية! قاله: أنا قصدي تحويلة في الأحلام",
        "مدرس سأل تلميذ: لو معاك عشرة جنيه وصاحبك خد منك خمسة، يفضل كام؟ قاله: يفضل صاحب بيحب يستلف",
        "مرة واحد نسيان راح للدكتور، قاله يا دكتور ذاكرتي ضعيفة. قاله من امتى؟ قاله هو ايه اللي من امتى؟"
    )

    val proverbs = listOf(
        "الصبر مفتاح الفرج|يعني اللي بيصبر بيلاقي الحل في الآخر",
        "يوم لك ويوم عليك|الدنيا مش على حال واحد",
        "الجار قبل الدار|اختيار الجيران أهم من اختيار البيت",
        "العلم في الصغر زي النقش على الحجر|اللي بتتعلمه وانت صغير بيفضل معاك طول عمرك",
        "من جد وجد ومن زرع حصد|اللي بيتعب بياخد تعبه",
        "اللي ما يعرفش يقول عدس|اللي مبيعرفش بيتلكك ويتكلم من غير علم",
        "إيد واحدة ما تصقفش|التعاون أحسن من الشغل لوحدك",
        "على قد لحافك مد رجليك|اصرف على قد دخلك",
        "الحركة بركة|اللي بيتحرك بيلاقي الخير",
        "كل تأخيرة فيها خيرة|اللي بيتأخر ممكن يكون فيه خير مستخبي",
        "الطيور على أشكالها تقع|كل واحد بيصاحب اللي زيه",
        "اضرب الحديد وهو سخن|استغل الفرصة وهي موجودة"
    )

    class Riddle(val q: String, val show: String, val acc: List<String>)
    val riddles = listOf(
        Riddle("حاجة كل ما تاخد منها تكبر، ايه هي؟", "الحفرة", listOf("حفره", "حفرة")),
        Riddle("ايه اللي له رقبة وملوش راس؟", "الزجاجة", listOf("ازازه", "زجاجه", "قزازه", "ازازة")),
        Riddle("ايه اللي بيتكلم كل اللغات وملوش لسان؟", "الصدى", listOf("صدي", "صدى")),
        Riddle("ايه اللي كل ما يزيد ينقص؟", "العمر", listOf("عمر", "العمر")),
        Riddle("شيء يكتب ولا يقرأ، ايه هو؟", "القلم", listOf("قلم")),
        Riddle("ايه اللي له أسنان ومبيعضش؟", "المشط", listOf("مشط")),
        Riddle("ايه اللي في وسط باريس؟", "حرف الراء", listOf("راء", "ر", "حرف")),
        Riddle("شيء له عين واحدة ومبيشوفش، ايه هو؟", "الإبرة", listOf("ابره", "ابرة", "إبرة"))
    )

    val stories = listOf(
        "كان فيه أسد نايم في الغابة، جه فار صغير جري فوقه وصحاه. الأسد مسكه وكان هياكله، فقاله الفار: سيبني ومرة هرد لك الجميل. الأسد ضحك وسابه. بعد فترة وقع الأسد في شبكة صيادين، والفار سمع زئيره وجه قرض الحبال لحد ما الأسد اتحرر. والعبرة إن مفيش حد صغير على الخير",
        "الغراب كان ماسك قطعة جبنة على فرع شجرة، جه ثعلب وقاله: صوتك حلو أكيد، غني لي. الغراب فتح بقه يغني فوقعت الجبنة، والثعلب خدها وجري. والعبرة إن اللي بيجاملك بزيادة ممكن يكون عايز حاجة منك"
    )

    val trivia = listOf(
        "تعرف إن الأخطبوط له ثلاث قلوب؟",
        "تعرف إن العسل مبيبوظش أبداً لو اتخزن صح؟",
        "تعرف إن الضوء بيوصل من الشمس للأرض في حوالي تمان دقايق؟",
        "تعرف إن جسم الإنسان البالغ فيه ميتين وست عظمة؟",
        "تعرف إن المخ بيستهلك حوالي عشرين في المية من طاقة الجسم؟",
        "تعرف إن الأهرامات اتبنت من حوالي أربعة آلاف وخمسمية سنة؟",
        "تعرف إن كوكب الزهرة بيلف حوالين نفسه عكس أغلب الكواكب؟",
        "تعرف إن القمر بيبعد عن الأرض حوالي تلتميت وتمانين ألف كيلومتر؟",
        "تعرف إن البرق بنشوفه قبل ما نسمع الرعد لأن الضوء أسرع من الصوت؟"
    )
}

/**
 * "عقل ظل": محرك حوار مكتوب جوه التطبيق. بيفهم كلامك بمطابقة تقريبية (لهجة وأخطاء سمع)،
 * بيفتكر اللي قلته عن نفسك، بيحس بمزاجك، وبيتعلم منك ردود جديدة بصوتك أنت.
 */
class Mind(private val ctx: Context, private val nameOf: () -> String) {
    private class Item(val tag: String, val replies: List<String>, val pats: List<List<String>>)

    private val sp get() = ctx.getSharedPreferences("zill", Context.MODE_PRIVATE)
    private var pend = ""
    private var pendData = ""
    private var pendAt = 0L
    private var lastReply = ""
    private var lastRaw = ""
    private var declines = 0
    private var lastKb = ""
    private var lastKbAt = 0L
    private val lastIdx = HashMap<String, Int>()

    private val soft = setOf(
        "يا", "ظل", "ايه", "ده", "دي", "في", "من", "علي", "انا", "انت", "هو", "هي", "لو", "ممكن",
        "عايز", "عاوز", "قولي", "كده", "بقي", "يعني", "طيب", "ان", "بس", "و",
        "صاحبي", "باشا", "معلم", "غالي", "حبيبي", "عم", "برنس", "كبير", "يسطا",
        "اوي", "قوي", "خالص", "جدا", "نهارده", "دلوقتي", "شويه", "كتير", "برضه", "اووي"
    )

    /** مطابقة بوزن الكلمة (كلمة نادرة = وزن أكبر)، بتتبني مرة واحدة من نفس مواد Lore */
    private val matcher: Matcher by lazy {
        val m = Matcher { s -> Lang.tokens(s).map { Lang.stem(it) } }
        Lore.corpus.forEachIndexed { i, t -> for (p in t.second.split("|")) m.add(i, p) }
        m.build()
        m
    }
    private var prevKeys: List<String> = emptyList()
    private val composer = Composer()
    /** فهم المعنى المنظّم: بيخزّن اللي بتحكيه كحقائق (مين عمل إيه امتى فين) وبيجاوب منها */
    private val meaning: Meaning by lazy {
        Meaning({ sp.getString("mind_kb", "") ?: "" }, { sp.edit().putString("mind_kb", it).apply() })
    }

    private val items: List<Item> by lazy {
        Lore.corpus.map { t -> Item(t.first, t.third.split("|"), t.second.split("|").map { toks(it) }) }
    }

    // ---------- مطابقة تقريبية ----------
    private fun toks(s: String): List<String> =
        Ar.norm(s).split(" ").map { it.removePrefix("ال") }.filter { it.isNotEmpty() }

    private fun w(t: String): Double = if (t in soft) 0.25 else 1.0

    private fun fold(t: String): String = t.replace('ث', 'ت').replace('ذ', 'د').replace('ظ', 'ض')

    private fun same(a: String, b: String): Boolean {
        if (a == b) return true
        val fa = fold(a)
        val fb = fold(b)
        if (fa == fb) return true
        return fa.length >= 4 && fb.length >= 4 && Phon.lev(fa, fb) <= 1
    }

    private fun score(q: List<String>, p: List<String>): Double {
        if (q.isEmpty() || p.isEmpty()) return 0.0
        var m = 0.0
        val used = BooleanArray(q.size)
        for (pt in p) {
            val j = q.indices.firstOrNull { !used[it] && same(q[it], pt) } ?: continue
            used[j] = true
            m += w(pt)
        }
        if (m <= 0.0) return 0.0
        var wp = 0.0
        for (x in p) wp += w(x)
        var wq = 0.0
        for (x in q) wq += w(x)
        var cp = 0
        for (x in p) if (w(x) >= 1.0) cp++
        var cq = 0
        for (x in q) if (w(x) >= 1.0) cq++
        var sc = (m / wp) * (m / wp) * (0.6 + 0.4 * (m / wq))
        if (cp == 1 && cq > 2) sc *= 0.7
        return sc
    }

    // ---------- أسلوب الكلام ----------
    private val vocs = listOf("يا صاحبي", "يا باشا", "يا معلم", "يا غالي", "يا عم", "يا حبيبي", "يا برنس", "يا كبير")

    private fun learnStyle(n: String) {
        for (v in vocs) if (n.contains(v)) {
            val k = "voc_$v"
            sp.edit().putInt(k, sp.getInt(k, 0) + 1).apply()
        }
    }

    private fun topVoc(): String? {
        var best: String? = null
        var bc = 1
        for (v in vocs) {
            val c = sp.getInt("voc_$v", 0)
            if (c > bc) { bc = c; best = v }
        }
        return best
    }

    private fun fmt(s0: String): String {
        val nm = nameOf().ifBlank { "صاحبي" }
        var s = s0.replace("يا {n}", "يا $nm").replace("{n}", nm)
        val v = topVoc()
        if (v != null && !s.contains("يا ") && s.length < 90 && Random.nextInt(100) < 30) {
            val q = s.endsWith("؟")
            s = s.removeSuffix("؟") + "، " + v + (if (q) "؟" else "")
        }
        return s
    }

    /** "غلط" / "صح" بعد رد جاي من الذاكرة المتعلمة: بنصحح أو بنثبّت */
    private fun feedback(rt: List<String>): Res? {
        if (lastKb.isEmpty() || System.currentTimeMillis() - lastKbAt > 120_000L) return null
        val t = Lang.tokens(rt.joinToString(" ")).joinToString(" ")
        val bad = listOf("غلط", "لا غلط", "ده غلط", "مش صح", "غلطان", "الاجابه غلط", "لا مش كده", "مش كده")
        val good = listOf("صح", "برافو", "احسنت", "ممتاز", "كلامك صح", "ايوه صح", "تمام كده", "شاطر")
        val k = Know.of(ctx)
        if (bad.any { t == it }) {
            k.refute(lastKb); lastKb = ""
            return Res("تمام، مسحتها. قولي الصح وأنا هحفظه: اكتب «لما اقول ... قول ...»")
        }
        if (good.any { t == it }) {
            k.confirm(lastKb); lastKb = ""
            return Res("حلو، ثبّتها عندي")
        }
        return null
    }

    /** ردود متعلّمة بايظة: بتطلب من المستخدم بدل ما تجاوب */
    private fun bad(a: String) = Regex("^\\s*(قولي|قول لي|احكيلي|اكتبلي|جاوبني)").containsMatchIn(a)

    private fun say(s: String): Res {
        val t = fmt(s)
        lastReply = t
        return Res(t)
    }

    private fun pickNot(list: List<String>): String {
        val c = if (list.size > 1) list.filter { it != lastRaw } else list
        val r = c.random()
        lastRaw = r
        return r
    }

    private fun idx(kind: String, size: Int): Int {
        var i = Random.nextInt(size)
        if (size > 1 && i == lastIdx[kind]) i = (i + 1) % size
        lastIdx[kind] = i
        return i
    }

    // ---------- ذاكرة ----------
    private fun facts(): MutableList<String> =
        (sp.getString("mind_facts", "") ?: "").split("\u0002").filter { it.isNotBlank() }.toMutableList()

    private fun putFacts(l: List<String>) { sp.edit().putString("mind_facts", l.joinToString("\u0002")).apply() }

    private fun addFact(kind: String, text: String) {
        val l = facts()
        val e = "$kind|${text.trim()}"
        if (e !in l) {
            l.add(e)
            while (l.size > 100) l.removeAt(0)
            putFacts(l)
        }
    }

    private fun factsOf(kind: String): List<String> = facts().filter { it.startsWith("$kind|") }.map { it.substringAfter("|") }

    private fun describe(e: String): String {
        val v = e.substringAfter("|")
        return when (e.substringBefore("|")) {
            "likes" -> "بتحب $v"
            "job" -> "بتشتغل $v"
            "study" -> "بتدرس $v"
            "place" -> "ساكن في $v"
            "birthday" -> "عيد ميلادك $v"
            "team" -> "بتشجع $v"
            else -> v
        }
    }

    private fun learnedList(): List<Pair<String, String>> =
        (sp.getString("mind_learned", "") ?: "").split("\u0002").mapNotNull { e ->
            val p = e.split("\u0001")
            if (p.size == 2 && p[0].isNotBlank()) Pair(p[0], p[1]) else null
        }

    private fun learn(q: String, a: String) {
        Know.of(ctx).addLearned(q, a, "user")
        val l = learnedList().filter { Ar.norm(it.first) != Ar.norm(q) }.toMutableList()
        l.add(Pair(q.trim(), a.trim()))
        while (l.size > 300) l.removeAt(0)
        sp.edit().putString("mind_learned", l.joinToString("\u0002") { it.first + "\u0001" + it.second }).apply()
    }

    // ---------- الواجهة ----------
    /** لو ظل سأل عن خانة ناقصة وانت جاوبت: بنركّب الأمر الكامل ونرجّعه علشان يتنفّذ */
    fun completeSlot(list: List<String>): List<String>? {
        if (pend != "slot" || System.currentTimeMillis() - pendAt > 60_000L || list.isEmpty()) return null
        val base = pendData
        pend = ""
        if (isNo(Ar.norm(list[0])) && list[0].split(" ").size <= 2) return null
        return list.map { base + " " + it }
    }

    fun respond(raw: String): Res? {
        val r = core(raw)
        val keys = Lang.keys(raw)
        if (r != null) { if (keys.isNotEmpty()) prevKeys = keys; return r }
        // "ليه؟" "وازاي؟" ... بنكمّلها من موضوع الجملة اللي فاتت
        val ex = Follow.expand(raw, prevKeys)
        if (ex != null) { val r2 = core(ex); if (r2 != null) return r2 }
        if (keys.isNotEmpty()) prevKeys = keys
        return null
    }

    private fun core(raw: String): Res? {
        val rt = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val nt = rt.map { Ar.norm(it) }
        val n = nt.joinToString(" ").trim()
        if (n.isEmpty()) return null
        learnStyle(n)
        crisis(n)?.let { return it }
        val now = System.currentTimeMillis()
        if (pend.isNotEmpty()) {
            if (now - pendAt < 150_000L) answerPending(raw, n)?.let { return it }
            pend = ""
        }
        feedback(rt)?.let { return it }
        meaning.fillPending(raw)?.let { return say(it) }
        teach(rt, nt)?.let { return it }
        remember(n)?.let { return it }
        recall(n)?.let { return it }
        special(n)?.let { return it }
        Skills.answer(n)?.let { return say(it) }
        Policy.slotQuestion(raw)?.let { q ->
            pend = "slot"; pendData = raw; pendAt = System.currentTimeMillis()
            return say(q)
        }
        val qt = toks(n)
        var bl: Pair<String, String>? = null
        var bs = 0.0
        for (p in learnedList()) {
            val s = score(qt, toks(p.first))
            if (s > bs) { bs = s; bl = p }
        }
        val lp = bl
        if (lp != null && bs >= 0.6) { declines = 0; lastReply = lp.second; return Res(lp.second) }
        val mh = matcher.best(n, 1).firstOrNull()
        val bi: Item? = mh?.let { items[it.item] }
        val bsc = mh?.score ?: 0.0
        // كلام عادي مطابق تماماً: قاموس ظل الجاهز أولى من اللي اتعلّمه من المعلم
        if (bi != null && bsc >= 0.75) return reply(bi)
        meaning.answer(raw)?.let { return say(it) }
        val kb = Know.of(ctx).best(n)
        if (kb != null && kb.second >= 0.7 && !bad(kb.first)) {
            declines = 0
            lastKb = Know.of(ctx).lastHit; lastKbAt = System.currentTimeMillis()
            return say(kb.first)
        }
        Sem.best(ctx, n)?.takeIf { !bad(it.first) }?.let { declines = 0; return say(it.first) }
        if (bi != null && bsc >= 0.6) return reply(bi)
        meaning.absorb(raw, nameOf().ifBlank { "صاحبي" })?.let { return say(it) }
        return null
    }

    /** مطابقة من غير أي آثار جانبية (بتستخدمها جلسة التعلّم): الرد الخام أو null */
    fun probe(raw: String): String? {
        val n = Ar.norm(raw)
        if (n.isEmpty()) return null
        val qt = toks(n)
        var bl: String? = null
        var bs = 0.0
        for (p in learnedList()) {
            val s = score(qt, toks(p.first))
            if (s > bs) { bs = s; bl = p.second }
        }
        if (bl != null && bs >= 0.6) return bl
        val kb = Know.of(ctx).best(n)
        if (kb != null && kb.second >= 0.7) return kb.first
        Sem.best(ctx, n, false)?.let { return it.first }
        val mh = matcher.best(n, 1).firstOrNull()
        return if (mh != null && mh.score >= 0.6) items[mh.item].replies[0] else null
    }

    /** بعد ما ظل ما لقاش إجابة (حتى من التطبيقات): بيستنى إنك انت تعلّمه */
    fun awaitTeach(raw: String) {
        Know.of(ctx).gap(raw, "مفهمتش")
        pend = "teach"; pendData = raw; pendAt = System.currentTimeMillis()
    }

    /** لما مفيش فهم: بيسأل عشان يتعلم منك */
    fun unknown(raw: String): Res {
        val nm = nameOf().ifBlank { "صاحبي" }
        val out = composer.compose(raw, nm)
        // الأسئلة والأوامر اللي مش عارفها: بنسجلها فجوة وبنعرض التعلّم. الكلام الطويل أو العادي بيتردّ عليه طبيعي من غير تعليم
        if (out.offerTeach && !Lang.isLong(raw)) {
            Know.of(ctx).gap(raw, "مفهمتش")
            pend = "teach"; pendData = raw; pendAt = System.currentTimeMillis()
        }
        lastReply = out.text
        return Res(out.text)
    }

    // ---------- أمان ----------
    private fun crisis(n: String): Res? {
        val p = listOf("عايز اموت", "نفسي اموت", "عايزه اموت", "هنتحر", "انتحر", "اقتل نفسي", "مش عايز اعيش", "تعبت من الحياه", "اخلص علي نفسي")
        if (p.none { n.contains(it) }) return null
        pend = ""
        return say("أنا قلقان عليك يا {n}، وحياتك مهمة. لو بتفكر تأذي نفسك كلم حد قريب منك دلوقتي، أو اتصل بالإسعاف أو أقرب طوارئ. مش لازم تتحمل ده لوحدك. قولي اتصل بمين من اللي بتثق فيهم وأنا أتصل بيه حالاً")
    }

    // ---------- سؤال معلّق ----------
    private fun isYes(n: String) = n.split(" ").any { it in setOf("اه", "ايوه", "ايوا", "اكيد", "طبعا", "ماشي", "اوكي", "تمام", "هات", "يلا", "نعم", "ياريت", "عايز", "عاوز") }
    private fun isNo(n: String) = n.split(" ").any { it in setOf("لا", "لاء", "كفايه", "بلاش", "خلاص", "مش") }

    private fun answerPending(raw: String, n: String): Res? {
        val kind = pend
        val data = pendData
        pend = ""
        when (kind) {
            "joke" -> return if (isNo(n)) say("تمام يا {n}") else if (isYes(n)) joke() else null
            "riddle" -> {
                val parts = data.split("#")
                val acc = parts.getOrElse(1) { "" }.split("|")
                val ok = toks(n).any { t -> acc.any { a -> same(t, Ar.norm(a).removePrefix("ال")) } }
                if (ok) return say(pickNot(listOf("برافو عليك! إجابة صح", "صح! انت شاطر", "أيوه هو ده!")))
                if (isNo(n) || n.contains("استسلم") || n.contains("مش عارف") || n.contains("قولي")) return say("الإجابة: ${parts[0]}")
                pend = "riddle"; pendData = data; pendAt = System.currentTimeMillis()
                return say("لأ، جرب تاني، أو قول استسلمت")
            }
            "slot" -> return null
            "vent" -> return if (isNo(n) && n.split(" ").size <= 3) say("براحتك يا {n}، وأنا موجود لو احتجت تتكلم") else comfort(n, data)
            "teach" -> {
                if (isNo(n) && n.split(" ").size <= 3) { declines++; return say("تمام يا {n}") }
                learn(data, raw)
                declines = 0
                return say("اتعلمتها يا {n}، المرة الجاية لما تقولي كده هرد كده")
            }
        }
        return null
    }

    private fun comfort(n: String, mood: String): Res {
        fun has(vararg k: String) = k.any { n.contains(it) }
        val s = when {
            has("شغل", "مدير", "وظيفه", "زميل") -> "الشغل ساعات بيتعب فعلاً. خد نفس عميق وقسم المشاكل لحاجات صغيرة وحل واحدة واحدة. تحب نفكر سوا في حل؟"
            has("امتحان", "مذاكره", "دراسه", "كليه", "مدرسه", "درجات") -> "الدراسة ضغط، بس ده بيعدي. ذاكر على فترات قصيرة وارتاح بينها، وابدأ بالأصعب. وانا معاك لو عايز تنظم جدول"
            has("اهلي", "ابويا", "امي", "اخويا", "اختي", "بابا", "ماما", "جوزي", "مراتي", "ولادي") -> "العيلة ليها حساسية خاصة. اهدى شوية وبعدين اتكلم معاهم بهدوء، وساعات سماعهم الأول بيفرق"
            has("حبيبي", "حبيبتي", "خطيبتي", "خطيبي", "صاحبي", "صاحبتي", "علاقه", "فراق", "سابني") -> "ده بيوجع فعلاً. اديلك وقت ومتاخدش قرار وانت متضايق، ولما تهدى فكر بهدوء"
            has("فلوس", "ديون", "غلاء", "مصاريف", "ايجار", "مرتب") -> "الضغط المادي تقيل. اكتب مصاريفك على ورقة وابدأ بالأهم، وجرب ميزانية بسيطة، وخطوة خطوة هتتحسن"
            has("دكتور", "مريض", "وجع", "صداع", "عيان") -> "سلامتك. اهتم بصحتك، ولو الوجع مستمر اشوف دكتور وماتأجلش"
            mood == "happy" -> "ده خبر جميل! ربنا يتمم لك على خير. وانا فرحان عشانك"
            mood == "anxious" -> "جرب كده: خد نفس عميق من مناخيرك وطلعه بالراحة تلات مرات. القلق بيهدى لما نركز في اللحظة اللي احنا فيها، وانا معاك"
            mood == "angry" -> "اشرب ميه وابعد عن الموضوع دقيقتين، وبعدين فكر بهدوء. الغضب بيهدى، وقرارك بعد الهدوء بيبقى أحسن"
            mood == "lonely" -> "أنا معاك يا {n}. وممكن تكلم حد من صحابك أو أهلك دلوقتي، حتى مكالمة قصيرة بتفرق"
            mood == "bored" -> "تعالى نغير الجو. تحب نكتة ولا لغز ولا معلومة غريبة؟"
            else -> "أنا سامعك يا {n}. اللي بتحس بيه مفهوم وطبيعي، وكل ده بيعدي مع الوقت. لو حبيت نتكلم في حاجة تفرفشك قولي"
        }
        return say(s)
    }

    // ---------- رد من القاموس ----------
    private fun reply(item: Item): Res {
        declines = 0
        val now = System.currentTimeMillis()
        if (item.tag == "greet") {
            val m = sp.getString("mind_mood", "") ?: ""
            if (m.isNotEmpty() && now - sp.getLong("mind_mood_ts", 0L) < 36L * 3600_000L) {
                sp.edit().putString("mind_mood", "").apply()
                val word = when (m) {
                    "sad" -> "متضايق"; "tired" -> "تعبان"; "bored" -> "زهقان"; "anxious" -> "قلقان"
                    "angry" -> "متعصب"; "lonely" -> "حاسس بالوحدة"; else -> ""
                }
                if (word.isNotEmpty()) return say("أهلا يا {n}. آخر مرة كنت $word، أحسن دلوقتي؟")
            }
        }
        if (item.tag.startsWith("mood:")) {
            val m = item.tag.substring(5)
            sp.edit().putString("mind_mood", m).putLong("mind_mood_ts", now).apply()
            pend = "vent"; pendData = m; pendAt = now
        }
        return say(if (item.tag == "fact") item.replies[0] else pickNot(item.replies))
    }

    // ---------- خاص ----------
    private fun joke(): Res {
        pend = "joke"; pendAt = System.currentTimeMillis()
        return say(Lore.jokes[idx("joke", Lore.jokes.size)] + ". تحب نكتة تانية؟")
    }

    private fun special(n: String): Res? {
        fun has(vararg k: String) = k.any { n.contains(it) }
        val t = toks(n)
        if (has("نكته", "نكت", "فرفشني", "اضحكني")) return joke()
        if (has("مثل", "حكمه") && has("قول", "قولي", "هات", "عايز", "احكيلي", "عاوز")) {
            val p = Lore.proverbs[idx("proverb", Lore.proverbs.size)].split("|")
            return say("${p[0]}. ${p[1]}")
        }
        if (has("لغز", "فزوره", "فوازير")) {
            val r = Lore.riddles[idx("riddle", Lore.riddles.size)]
            pend = "riddle"; pendData = r.show + "#" + r.acc.joinToString("|"); pendAt = System.currentTimeMillis()
            return say("${r.q} فكر وقولي الإجابة")
        }
        if (has("قصه", "حدوته", "حكايه") && has("قول", "قولي", "احكيلي", "عايز", "عاوز", "هات")) {
            return say(Lore.stories[idx("story", Lore.stories.size)])
        }
        if (has("معلومه") && has("قول", "قولي", "هات", "عايز", "جديده", "احكيلي", "عاوز")) {
            return say(Lore.trivia[idx("trivia", Lore.trivia.size)])
        }
        if (t.contains("عاصمه")) {
            for ((c, cap) in Lore.capitals) if (t.any { same(it, c) }) return say("عاصمة $c هي $cap")
            return say("مش حافظ عاصمة البلد دي لسه. تقدر تعلمهالي: قول لما اسأل عن عاصمة كذا رد كذا")
        }
        if (has("كرر", "قول تاني", "اعد كلامك", "ما سمعتش", "مسمعتش", "بتقول ايه", "قلت ايه") && lastReply.isNotEmpty()) return Res(lastReply)
        return null
    }

    // ---------- تعليم ونسيان ----------
    private fun teach(rt: List<String>, nt: List<String>): Res? {
        val fi = nt.indexOf("انسي")
        if (fi >= 0) {
            val rest = nt.drop(fi + 1)
            if (rest.isEmpty() || rest.contains("كل") || rest.contains("اللي") || rest.contains("ذاكرتك")) {
                if (rest.contains("كل") || rest.contains("اللي") || rest.contains("ذاكرتك")) {
                    sp.edit().putString("mind_facts", "").putString("mind_learned", "").apply()
                    Know.of(ctx).clearSrc("user")
                    meaning.forgetAll()
                    return say("تمام يا {n}، مسحت كل اللي علمتهولي واللي حكيتهولي")
                }
            } else {
                val qt = rest.map { it.removePrefix("ال") }
                val l = learnedList()
                val keep = l.filter { score(qt, toks(it.first)) < 0.6 }
                if (keep.size < l.size) {
                    sp.edit().putString("mind_learned", keep.joinToString("\u0002") { it.first + "\u0001" + it.second }).apply()
                    return say("تمام، نسيتها")
                }
            }
        }
        val iA = nt.indexOfFirst { it == "لما" || it == "لو" }
        val iS = nt.indexOfFirst { it in setOf("اقول", "قلت", "اقولك", "قلتلك", "اسالك", "سالتك", "بقولك") }
        if (iA >= 0 && iS > iA) {
            val iR = (iS + 1 until nt.size).firstOrNull { nt[it] in setOf("رد", "ردي", "قول", "جاوب", "جاوبني", "قولي") } ?: -1
            if (iR > iS + 1 && iR < nt.size - 1) {
                val q = rt.subList(iS + 1, iR).joinToString(" ")
                val a = rt.subList(iR + 1, nt.size).joinToString(" ")
                learn(q, a)
                return say("تمام يا {n}، اتعلمتها: لما تقول \"$q\" هرد عليك \"$a\"")
            }
        }
        val fk = nt.indexOf("افتكر")
        if (fk >= 0 && fk < nt.size - 1) {
            var s = fk + 1
            while (s < nt.size && nt[s] in setOf("ان", "اني", "انو", "انه", "انها")) s++
            val text = rt.drop(s).joinToString(" ").trim()
            if (text.isNotEmpty()) {
                addFact("free", text)
                return say("حاضر، هفتكر إن $text")
            }
        }
        return null
    }

    private fun remember(n: String): Res? {
        fun save(re: String, kind: String, ack: (String) -> String): Res? {
            val m = Regex(re).find(n) ?: return null
            val v = m.groupValues[1].trim()
            if (v in setOf("دلوقتي", "النهارده", "كده", "برضه", "اوي")) return null
            addFact(kind, v)
            return say(ack(v))
        }
        return save("^(?:انا )?(?:بحب|بموت في|بعشق|عاشق) (.{2,60})$", "likes") { "حلو، هفتكر إنك بتحب $it" }
            ?: save("^(?:انا )?(?:بشتغل|باشتغل|شغال) (.{2,60})$", "job") { "تمام، اتسجل عندي إنك بتشتغل $it" }
            ?: save("^(?:انا )?(?:بدرس|بذاكر|طالب في|في كليه) (.{2,60})$", "study") { "جميل، ربنا يوفقك في $it" }
            ?: save("^انا (?:ساكن|عايش|قاعد)(?: في)? (.{2,40})$", "place") { "تمام، هفتكر إنك ساكن في $it" }
            ?: save("^انا من (.{2,40})$", "place") { "تمام، هفتكر إنك من $it" }
            ?: save("^عيد ميلادي (.{2,40})$", "birthday") { "حلو، هفتكر إن عيد ميلادك $it" }
            ?: save("^(?:انا )?بشجع (.{2,40})$", "team") { "ربنا يفرحك بيه" }
    }

    private fun recall(n: String): Res? {
        fun has(vararg k: String) = k.any { n.contains(it) }
        if (!has("ايه", "فين", "امتي", "مين", "عني", "كام")) return null
        if (has("عني") && has("تعرف", "فاكر", "تفتكر")) {
            val f = facts()
            if (f.isEmpty()) return say("لسه معرفش حاجة كتير عنك يا {n}، احكيلي عن نفسك وانا هفتكر")
            return say("اللي فاكره عنك: " + f.take(8).joinToString("، ") { describe(it) })
        }
        fun ask(kind: String, empty: String): Res {
            val l = factsOf(kind)
            return say(if (l.isEmpty()) empty else l.joinToString(" و ") { describe("$kind|$it") })
        }
        if (has("بحب") && has("ايه")) return ask("likes", "لسه ماقلتليش بتحب ايه")
        if (has("شغال", "بشتغل") && has("ايه")) return ask("job", "لسه ماقلتليش بتشتغل ايه")
        if (has("ساكن", "منين") && has("فين", "منين")) return ask("place", "لسه ماقلتليش ساكن فين")
        if (has("ميلادي") && has("امتي")) return ask("birthday", "لسه ماقلتليش عيد ميلادك امتى")
        val qt = toks(n)
        for (e in facts()) {
            if (!e.startsWith("free|")) continue
            val ft = toks(e.substringAfter("|"))
            val common = ft.count { f -> w(f) >= 1.0 && qt.any { same(it, f) } }
            if (common >= 2) return say("قلتلي إن ${e.substringAfter("|")}")
        }
        return null
    }
}

/** قاموس ظل الجاهز كأمثلة تدريب (بيخلّي التدريب يشتغل حتى لو لسه ما اتعلّمش كتير) */
object MindExport {
    fun pairs(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        for ((_, pats, reps) in Lore.corpus) {
            val rl = reps.split("|")
            pats.split("|").forEachIndexed { i, p ->
                out.add(Pair(p, rl[i % rl.size]))
                if (rl.size > 1) out.add(Pair(p, rl[(i + 1) % rl.size]))
            }
        }
        return out
    }

    fun count(): Int = pairs().size

    fun write(system: String, out: java.io.Writer): Int {
        var n = 0
        for ((q, a) in pairs()) {
            val uq = q.replace("{n}", "صاحبي").trim()
            val ua = a.replace("يا {n}", "يا صاحبي").replace("{n}", "صاحبي").trim()
            if (uq.length < 2 || ua.length < 2) continue
            val m = org.json.JSONArray()
                .put(org.json.JSONObject().put("role", "system").put("content", system))
                .put(org.json.JSONObject().put("role", "user").put("content", uq))
                .put(org.json.JSONObject().put("role", "assistant").put("content", ua))
            out.write(org.json.JSONObject().put("messages", m).toString()); out.write("\n"); n++
        }
        return n
    }
}
