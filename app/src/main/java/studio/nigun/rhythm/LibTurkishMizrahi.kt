package studio.nigun.rhythm

/** Turkish, Greek and Balkan usul, and their modern pop forms. */
internal fun RhythmCollector.turkish() {
    val tr = Style.TURKISH
    r("ciftetelli", "Chiftetelli", "צ'יפטטלי", tr, "8/4", 32, 80, 55..120, translit = "Çiftetelli",
        aliases = listOf("chiftitelli", "tsifteteli", "ciftetelli", "sheftetilli", "wahda kabira"), regions = listOf("Turkey", "Greece"),
        structure = "D - - T - - T - | D - D - T - - - (eighths)") {
        source("A = the 3+3+2 reduction of the Turkish usul tables; MaqamWorld (maqamworld.com/en/iqaa/ciftetelli.php, checked 2026-12) writes the fuller first half D-TT-TT- which the library plays as B; Turkish usul tables (TRT / standard makam theory texts)")
        darbukaLayers(ka = "CD", riq = "CD"); cleanA()
        // A is the clean skeleton (one soft ka on the empty last beat, as players breathe into the
        // repeat); the busier forms come after it (musician review: chiftetelli clean by default)
        a(*dt("D . . . . . T . . . . . T . . . D . . . D . . . T . . . k . . ."))     // bare Greek/Turkish skeleton
        b(*dt("D . . . T . T . . . T . T . . . D . . . D . . . T . . . . . . ."))     // MaqamWorld form, more teks
        c(*dt("D . . . k . T . . . k . T . . . D . . . D . . . T . k . t . k ."))
        d(*dt("D . t k t . T . t k D . T . . . D . t k D . . . T k t k t . . ."))
    }
    r("aqsaq", "Aksak 9/8", "אקסאק 9/8", tr, "9/8", 18, 120, 90..170, translit = "Aksak", arabic = "أقصاق",
        aliases = listOf("aqsaq", "aksak"), regions = listOf("Turkey"), structure = "D - T - D - T - T") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/aqsaq.php) [notation image not re-checked]; Turkish usul tables (TRT / standard makam theory texts)")
        darbukaLayers(riq = "B", roll = "B")
        a(*dt("D . . . T . . . D . . . T . . . T ."))
        b(*dt("D . t k T . t k D . t k T . t k T ."))
    }
    r("karsilama", "Karsilama 9/8", "קרשילמה 9/8", tr, "9/8", 18, 130, 100..180, translit = "Karşılama",
        aliases = listOf("karshilama", "kashlimah", "karsilamas", "turkish 9/8"), regions = listOf("Turkey", "Greece"), structure = "D - T - D - T T T") {
        a(*dt("D . t k T . t k D . . . T . K . T ."))
        b(*dt("D . . . T . . . D . . . T . T . T ."))
        c(*dt("D . t k T . t k D . t k T . T . T k"))
    }
    r("roman_havasi", "Roman Havası 9/8", "רומן האוואסי 9/8", tr, "9/8", 18, 120, 90..160, translit = "Roman Havası",
        aliases = listOf("romany 9", "roman 9/8", "gypsy 9/8"), regions = listOf("Turkey"), structure = "D - D - D - t t -") {
        a(*dt("D . . . D . . . D . . . t . t . . ."))
        b(*dt("D . k . D . k . D . t k t . t . . ."))
        c(*dt("D . . . D . . . t k t k T . T . . ."))
    }
    r("zeibekiko", "Zeibekiko 9/8", "זייבקיקו 9/8", tr, "9/8", 18, 60, 45..80, translit = "Zeibekiko",
        aliases = listOf("zeybek", "zeimbekiko", "zembekiko"), regions = listOf("Greece", "Turkey"), structure = "D D t D T | D D t D T T") {
        a(*dt("D . D t D . T . D . D t D . T . T ."))
        b(*dt("D . t k D . t k D . t k D . T . T ."))
        c(*dt("D t . t D . T . D t . t D . T . T ."))
    }
    r("laz", "Laz 7/8", "לאז 7/8", tr, "7/8", 14, 120, 90..160, translit = "Laz", aliases = listOf("laz bar", "2+2+3"),
        regions = listOf("Black Sea", "Greece"), structure = "D - D - T - -") {
        source("Black Sea / Greek dance method books (Laz 7/8, 2+2+3) [no single source checked]")
        a(*dt("D . . . D . . . T . . . . ."))
        b(*dt("D . k . D . k . T . k . t ."))
        c(*dt("D . k . T . k . D . k . t ."))
    }
    r("kalamatianos", "Kalamatianos 7/8", "קלמטיאנוס 7/8", tr, "7/8", 14, 120, 90..150, translit = "Kalamatianos",
        regions = listOf("Greece"), structure = "D - - T - T -") {
        a(*dt("D . . . . . T . . . T . . ."))
        b(*dt("D . t . t . D . t . D . t ."))
        c(*dt("D . t k t . D . t k T . t ."))
    }
    r("yuruk_semai", "Yürük Semai 6/8", "יורוק סמאי 6/8", tr, "6/8", 12, 120, 90..160, translit = "Yürük Semai",
        aliases = listOf("yuruk samai", "yurk semai"), regions = listOf("Turkey"), structure = "D T T D T -") {
        a(*dt("D . T . T . D . T . . ."))
        b(*dt("D k T k T k D k T . t k"))
    }
    r("tsamikos", "Tsamikos 3/4", "צאמיקוס 3/4", tr, "3/4", 12, 100, 80..130, translit = "Tsamikos", regions = listOf("Greece"),
        structure = "D - - k T - k - T - k -") {
        a(*dt("D . . k T . k . T . k ."))
        b(*dt("D . t k T . t . D . t ."))
    }
    r("sema", "Sema (whirling dervish)", "סמע (דרווישים)", tr, "3/4", 12, 90, 60..120, translit = "Sema",
        aliases = listOf("dervish", "mevlevi", "sufi"), regions = listOf("Turkey"), structure = "D - D - - -") {
        a(*daf("D . t k D . . . D . t k"))
        b(*daf("D . . . D . . . . . . ."), *dt(". . t k . . t k . . t k"))
    }
    r("syrtos", "Syrtos", "סירטוס", tr, "4/4", 8, 110, 90..140, translit = "Syrtos", aliases = listOf("serto", "ballos", "syrto"),
        regions = listOf("Greece"), structure = "D - k D - k T - | D - k T - k T -") {
        a(*dt("D . k D . k T . D . k T . k T ."))
        b(*dt("D . k D . k T k D . k T . k T k"))
    }
    r("rachenitsa", "Rachenitsa 7/16", "רצ'ניצה 7/16", tr, "7/16", 7, 110, 90..150, translit = "Rachenitsa", aliases = listOf("ruchenitsa"),
        regions = listOf("Bulgaria"), structure = "D - T - T k -") {
        a(*dt("D . T . T k ."))
        b(*dt("D k T k T k T"))
    }
    r("kopanitsa", "Kopanitsa 11/16", "קופניצה 11/16", tr, "11/16", 11, 110, 90..140, translit = "Kopanitsa", regions = listOf("Bulgaria"),
        structure = "D - T - D - - T - T -") {
        a(*dt("D . T . D . . T . T ."))
        b(*dt("D k T k D k k T k T k"))
    }
    r("daychovo", "Daychovo 9/16", "דייצ'ובו 9/16", tr, "9/16", 9, 110, 90..140, translit = "Daychovo", regions = listOf("Bulgaria"),
        structure = "D - T - D - T - -") {
        a(*dt("D . T . D . T . k"))
        b(*dt("D k T k D k T k k"))
    }
    r("sofyan", "Sofyan", "סופיאן", tr, "4/4", 16, 92, 70..120, translit = "Sofyan", regions = listOf("Turkey"),
        structure = "Düm - Te Ke (D - T T in quarters)") {
        a(*dt("D . . . . . . . T . . . T . . ."))
        b(*dt("D . . k . . k . T . k . T . k ."))
    }
    r("turkish_pop_ciftetelli", "Turkish pop (çiftetelli 4/4)", "פופ טורקי (צ'יפטטלי 4/4)", tr, "4/4", 16, 96, 80..120, kit = "drums.tight",
        translit = "Türk pop", regions = listOf("Turkey")) {
        a(KICK to "X-------X-X-----", CLP to "------x-----x---", HH to "x-x-x-x-x-x-x-x-", *dt("D . . T . . T . D . D . T . . ."))
        b(KICK to "X-------X-X-----", CLP to "------x-----x---", HH to "x.x.x.x.x.x.x.x.", *dt("D . k T . k T . D . D k T . k k"))
    }
    r("greek_laiko", "Laïko tsifteteli", "לאיקו צ'יפטטלי", tr, "4/4", 16, 92, 76..116, kit = "drums.acoustic", translit = "Laïkó",
        regions = listOf("Greece")) {
        a(KICK to "X--x--x-X-x-----", SN to "------------X---", TMB to "x-x-x-x-x-x-x-x-", *dt(". . . T . . . . . . . . . . . ."))
    }
}

/** Israeli Mizrahi music and modern Arabic pop: the iqa' under a drum kit. */
internal fun RhythmCollector.mizrahi() {
    val mz = Style.MIZRAHI
    val il = listOf("Israel")
    r("mizrahi_pop_maqsum", "Mizrahi pop (maqsum)", "פופ מזרחי (מקסום)", mz, "4/4", 16, 104, 88..128, kit = "drums.tight", regions = il,
        structure = "D T - T D - T -") {
        a(KICK to "X-------X-------", CLP to "--x---x-----x---", HH to "x-x-x-x-x-x-x-x-", *dt(". . . . k . . . . . k . . . t k"))
        b(KICK to "X-------X-x-----", CLP to "--x---x-----x---", HH to "xxx-xxx-xxx-xxx-", *dt("D . T . k . T . D . k . T . t k"))
    }
    r("mizrahi_wedding_baladi", "Mizrahi wedding (fast baladi)", "חתונה מזרחית (בלדי מהיר)", mz, "4/4", 16, 128, 110..150, kit = "drums.acoustic",
        regions = il, structure = "D D - T D - T -") {
        a(KICK to "X-X-----X-------", SN to "------X-----X---", HH to "xxxxxxxxxxxxxxxx", *dt("D . D . t k T . D . t k T . t k"))
        b(KICK to "X-X-----X-x-----", SN to "------X-----X-.-", OH to "x-------x-------", HH to "-xxx-xxx-xxx-xxx", *dt("D k D . t k t k D . t k T . t k"))
    }
    r("mizrahi_ballad", "Mizrahi ballad (wahda w-nuss)", "בלדה מזרחית (וחדה ו-נוס)", mz, "4/4", 16, 72, 58..90, kit = "drums.acoustic", regions = il) {
        a(KICK to "X-------X-------", RIM to "---x--x-----x---", HH to "x-o-x-o-x-o-x-o-", SHK to ".o.o.o.o.o.o.o.o")
        b(KICK to "X-------X-x-----", SN to "------------x---", RIM to "---x--x---------", HH to "x-o-x-o-x-o-x-o-", *dt(". . k . . k . . . . k k . . k k"))
    }
    r("mizrahi_68", "Mizrahi 6/8 (Moroccan-Israeli)", "מזרחי 6/8 (מרוקאי-ישראלי)", mz, "6/8", 12, 116, 90..140, kit = "drums.acoustic", regions = il) {
        a(KICK to "X-----X-----", SN to "---x-----x--", HH to "x-x-x-x-x-x-", *bendir("T . k . k . T . D . . ."))
        b(KICK to "X-----X-X---", SN to "---x-----x-x", HH to "x.x.x.x.x.x.", *dt("D . k . k . T . k . k ."))
    }
    r("hafla_malfuf", "Hafla (fast malfuf)", "חפלה (מלפוף מהיר)", mz, "2/4", 8, 150, 130..180, kit = "drums.acoustic", regions = il) {
        a(KICK to "X-------", SN to "---x--x-", HH to "xxxxxxxx", *dt(". k k . k k . k"))
        b(KICK to "X--x----", SN to "---x--X-", OH to "------x-", HH to "xxxxxx--", *dt(". k k . k k . k"))
    }
    r("ayoub_pop", "Ayoub pop", "פופ איוב", mz, "2/4", 8, 120, 100..140, kit = "drums.tight", regions = il) {
        a(KICK to "X---X---", CLP to "------x-", HH to "x-x-x-x-", *dt(". . . k . . . ."))
        b(KICK to "X--xX---", CLP to "------x-", HH to "xxxxxxxx", *dt(". . k k . . t ."))
    }
    r("mizrahi_dance", "Mizrahi dance (four on the floor)", "דאנס מזרחי", mz, "4/4", 16, 126, 115..135, kit = "drums.909", regions = il) {
        a(KICK to "X---X---X---X---", CLP to "----x-------x---", OH to "--x---x---x---x-", *dt(". . T . . . T . . . . . T . . ."))
        b(KICK to "X---X---X---X---", CLP to "----x-------x---", OH to "--x---x---x---x-", HH to "x.x.x.x.x.x.x.x.", *dt(". . T . k . T . . . k . T . t k"))
    }
    r("yemenite_step", "Yemenite step", "צעד תימני", mz, "4/4", 16, 108, 90..126, kit = "drums.acoustic", regions = il + listOf("Yemen")) {
        a(KICK to "X-------X-X-----", SN to "------X---------", TMB to "x-x-x-x-x-x-x-x-", CLP to "------x-------x-")
        b(KICK to "X-------X-X-----", SN to "------X-------.-", TMB to "x.x.x.x.x.x.x.x.", *dt(". . t k t . . . . . . . t k t k"))
    }
    r("mahraganat", "Mahraganat (electro shaabi)", "מהרג'אנאת (אלקטרו שעבי)", mz, "4/4", 16, 130, 120..140, kit = "drums.808", translit = "Mahraganat",
        arabic = "مهرجانات", regions = listOf("Egypt")) {
        a(KICK to "X-------X-X-----", CLP to "--x---x-----x---", HH to "xxxxxxxxxxxxxxxx", SGC to "x-x-x-x-x-x-x-x-")
        b(KICK to "X--x----X-X--x--", CLP to "--x---x-----x-x-", HH to "xx.xxx.xxx.xxx.x", *dt(". . . . k , . . . . k , . . . ."))
    }
    r("khaleeji_pop", "Khaleeji pop", "פופ ח'ליג'י", mz, "4/4", 16, 100, 86..118, kit = "drums.tight", regions = listOf("Gulf")) {
        a(KICK to "X-----X-X-----X-", CLP to "------x-------x-", HH to "x-x-x-x-x-x-x-x-", *dt(". . . . . . . . . . k . . . . ."))
        b(KICK to "X--X--X-X--X--X-", CLP to "---x--x----x--x-", SHK to "x.x.x.x.x.x.x.x.")
    }
    r("dabke_pop", "Dabke pop", "פופ דבקה", mz, "4/4", 16, 118, 100..140, kit = "drums.acoustic", regions = listOf("Levant")) {
        a(KICK to "--X-----X-------", SN to "X-----X-----X---", HH to "x-x-x-x-x-x-x-x-", *tabl(". . . . t k . . . . t k . . t k"))
        b(KICK to "--X-----X-X-----", SN to "X-----X-----X-x-", HH to "xxxxxxxxxxxxxxxx")
    }
    r("rai", "Raï pop", "ראי פופ", mz, "4/4", 16, 104, 90..120, kit = "drums.tight", regions = listOf("Algeria"), translit = "Raï", arabic = "راي") {
        a(KICK to "X--x--x-X--x--x-", CLP to "----x-------x---", SHK to "xoxoxoxoxoxoxoxo", *bendir("D . . . . . . . D . . . . . . ."))
        b(KICK to "X--x--x-X--x--x-", CLP to "----x-------x---", SHK to "xoxoxoxoxoxoxoxo", *dt(". . T . . . T . . . T . . . T ."))
    }
    r("shaabi_sagat", "Shaabi with sagat", "שעבי עם צאגאת", mz, "4/4", 16, 112, 96..130, kit = "drums.world", regions = listOf("Egypt")) {
        a(*dt("D . T . t k T . D . t k T . t k"), SGO to "x---x---x---x---", SGC to "--o---o---o---o-", RQ to "x.x.x.x.x.x.x.x.")
        b(*dt("D . S . t k S . D . t k S . t k"), SGC to "x.x.x.x.x.x.x.x.", TNA to "---o---o---o---o")
    }
    r("mizrahi_rock_saidi", "Mizrahi rock (saidi)", "רוק מזרחי (סעידי)", mz, "4/4", 16, 112, 96..132, kit = "drums.acoustic", regions = il) {
        a(KICK to "X-----X-X-------", SN to "--X---------X---", HH to "x-x-x-x-x-x-x-x-", CR to "X---------------")
        b(KICK to "X-----XXX-------", SN to "--X---------X--x", RD to "x-x-x-x-x-x-x-x-")
    }
}
