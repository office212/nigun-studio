package studio.nigun.rhythm

/**
 * Klezmer (poyk = bass drum with a cymbal on top, plus snare) and the Hasidic wedding band on a kit.
 */
internal fun RhythmCollector.klezmer() {
    val kz = Style.KLEZMER
    val ee = listOf("Eastern Europe")
    r("freylekhs", "Freylekhs", "פריילך", kz, "2/4", 8, 150, 120..190, translit = "Freylekhs",
        aliases = listOf("freilach", "freylekh", "frailach", "פריילעך"), regions = ee) {
        a(PK to "X---x---", PKC to "--x---x-", SN to "--x-.-x-")
        b(PK to "X---x---", PKC to "--x---x-", SN to ".-x-..x.")
    }
    r("bulgar", "Bulgar", "בולגר", kz, "4/4", 16, 140, 110..170, translit = "Bulgar", aliases = listOf("bulgarish", "3+3+2"), regions = ee) {
        a(PK to "X-------X-------", PKC to "X-----x-----x---", SN to "--.-.---.-.-.-.-")
        b(PK to "X-----x-X-------", PKC to "X-----x-----x---", SN to "-..-..x-.-.-x-.-")
    }
    r("terkish", "Terkish", "טערקיש", kz, "4/4", 16, 96, 76..120, translit = "Terkish", aliases = listOf("turkish klezmer", "habanera"), regions = ee) {
        a(PK to "X-----x-x---x---", SN to "----x-------x---", PKC to "x---x---x---x---")
        b(PK to "X-----x-x---x---", SN to "----x--.----x-.-", PKC to "x---x---x---x---", TMB to "--o---o---o---o-")
    }
    r("sher", "Sher", "שער", kz, "2/4", 8, 120, 100..140, translit = "Sher", aliases = listOf("sherele", "scissors dance"), regions = ee) {
        a(PK to "X---X---", SN to ".-x-.-X-", PKC to "x---x---")
    }
    r("khosidl", "Khosidl", "חסידל", kz, "2/4", 8, 92, 72..112, translit = "Khosidl", aliases = listOf("chosidl", "hasidl", "חוסידל"), regions = ee) {
        a(PK to "X-----o-", SN to "----x---", PKC to "x-----x-")
        b(PK to "X-----o-", SN to "----x-.-", PKC to "x---o-x-")
    }
    r("zhok", "Zhok / Hora (3/8 limp)", "ז'וק / הורה (צולעת)", kz, "3/8", 6, 90, 70..120, translit = "Zhok",
        aliases = listOf("hora", "zhock", "limping hora"), regions = listOf("Romania", "Moldova")) {
        a(PK to "X-----", SN to "----x-", PKC to "x---x-")
        b(PK to "X-----", SN to "--.-x-", PKC to "x---x-")
    }
    r("kolomeyke", "Kolomeyke", "קולומייקה", kz, "2/4", 8, 160, 130..200, translit = "Kolomeyke", aliases = listOf("kolomyjka"), regions = listOf("Ukraine")) {
        a(PK to "X---X---", SN to "--xx-xx-", PKC to "--x---x-")
    }
    r("sirba", "Sirba", "סירבה", kz, "2/4", 12, 140, 110..170, translit = "Sârba", aliases = listOf("sarba", "sirbe"), regions = listOf("Romania")) {
        a(PK to "X-----X-----", SN to "---x-x---x-x", PKC to "x--x--x--x--")
        b(PK to "X-----X-----", SN to "-xxx-x-xxx-x", PKC to "x-----x-----")
    }
    r("klezmer_waltz", "Klezmer waltz", "ואלס כליזמר", kz, "3/4", 12, 150, 110..190, regions = ee) {
        a(PK to "X-----------", SN to "----x---x---", PKC to "----x---x---")
        b(PK to "X-------o---", SN to "----x---x---", PKC to "----x---x-x-")
    }
    r("marsh", "March (marsh)", "מארש", kz, "2/4", 8, 116, 96..132, translit = "Marsh", aliases = listOf("march", "מרש"), regions = ee) {
        a(PK to "X---X---", SN to "x-xxX-x-", PKC to "X-------")
        b(PK to "X---X---", SN to "x.xxX.xx", PKC to "X---x---")
    }
    r("kozatske", "Kozatske", "קוזאטסקה", kz, "2/4", 8, 140, 116..170, translit = "Kozatske", aliases = listOf("kazatsky", "kazachok"), regions = listOf("Ukraine")) {
        a(PK to "X---X---", SN to "-.X.-.X.", PKC to "x-x-x-x-")
    }
}

internal fun RhythmCollector.hasidic() {
    val hs = Style.HASIDIC
    val wed = listOf("Israel", "USA", "wedding")
    r("hasidic_two_step", "Hasidic two-step (freylekhs on kit)", "שתי-צעד חסידי (פריילך בתופים)", hs, "4/4", 16, 150, 126..176, regions = wed) {
        a(KICK to "X---X---X---X---", SN to "--x---x---x---x-", HH to "xoxoxoxoxoxoxoxo", CR to "X---------------")
        b(KICK to "X---X---X---X---", SN to "--x---x-.-x-.-X-", HH to "xoxoxoxoxoxoxo--", OH to "--------------x-")
    }
    r("simcha_bulgar", "Simcha bulgar (3+3+2 on kit)", "בולגר שמחה (3+3+2)", hs, "4/4", 16, 144, 120..170, regions = wed) {
        a(KICK to "X-----X-----X---", SN to "----X-------X---", HH to "x-x-x-x-x-x-x-x-", TMB to "x-----x-----x---")
        b(KICK to "X-----X-----X---", SN to "---.X--.----X-.-", RD to "x-x-x-x-x-x-x-x-", CR to "X---------------")
    }
    r("rikud", "Fast wedding dance (rikud)", "ריקוד חתונה מהיר", hs, "4/4", 16, 168, 140..190, regions = wed) {
        a(KICK to "X---X---X---X-X-", SN to "----X--.----X---", OH to "--x---x---x---x-", HH to "x---x---x---x---")
        b(KICK to "X---X---X---X-X-", SN to "--x-X-x---x-X-x-", RD to "x-x-x-x-x-x-x-x-", CR to "X---------------")
    }
    r("hora_israeli", "Israeli hora", "הורה ישראלית", hs, "4/4", 16, 132, 110..150, regions = listOf("Israel")) {
        a(KICK to "X-------X-------", SN to "----X--.----X-x-", TMB to "--x---x---x---x-", HH to "x---x---x---x---")
        b(KICK to "X-------X-x-----", SN to "----X--.----X-xx", TMB to "-xx--xx--xx--xx-")
    }
    r("slow_nigun", "Slow nigun 4/4", "ניגון איטי 4/4", hs, "4/4", 16, 66, 50..84, regions = wed) {
        a(KICK to "X-----x---------", RIM to "--------x-------", RD to "x---x---x---x-x-")
        b(KICK to "X---------x-----", RIM to "--------x-------", RD to "x---x---x---x-x-", SHK to "--o---o---o---o-")
    }
    r("slow_nigun_34", "Slow nigun 3/4", "ניגון איטי 3/4", hs, "3/4", 12, 72, 54..90, regions = wed) {
        a(KICK to "X-----------", RIM to "--------x---", SHK to "x-o-x-o-x-o-")
        b(KICK to "X-----------", RIM to "----x---x---", RD to "x---x---x---")
    }
    r("nigun_12_8", "Kumzitz 12/8", "קומזיץ 12/8", hs, "4/4", 12, 70, 54..88, swing = 0f, regions = wed) {
        a(KICK to "X--------x--", RIM to "---X-----X--", SHK to "xooxooxooxoo")
        b(KICK to "X-----X-----", RIM to "---x-----x--", SHK to "xoxxoxxoxxox", TMB to "---x-----x--")
    }
    r("carlebach_68", "Carlebach 6/8", "קרליבך 6/8", hs, "6/8", 12, 100, 80..124, regions = wed) {
        a(KICK to "X-------X---", SN to "------X-----", TMB to "x.x.x.x.x.x.")
        b(KICK to "X-----X-X---", SN to "------X---.-", TMB to "x-x-x-x-x-x-")
    }
    r("chabad_march", "Hasidic march", "מארש חסידי", hs, "4/4", 16, 120, 100..136, regions = wed) {
        a(KICK to "X---X---X---X---", SN to "X--xX-x-X--xX-xx", CR to "X---------------")
        b(KICK to "X---X---X---X---", SN to "X--xX-xxX--xXxxx", TMB to "--x---x---x---x-")
    }
    r("siman_tov", "Siman tov stomp", "סימן טוב (רקיעה)", hs, "4/4", 16, 118, 100..134, regions = wed) {
        a(KICK to "X---X---X-x-X---", CLP to "----X-------X-x-", TMB to "x-x-x-x-x-x-x-x-")
        b(KICK to "X---X---X-x-X---", CLP to "----X-------X-x-", TMB to "xxx-xxx-xxx-xxx-")
    }
    r("freylekhs_fast_kit", "Freylekhs finale (2/4)", "פריילך מסיים (2/4)", hs, "2/4", 8, 176, 150..210, regions = wed) {
        a(KICK to "X---X---", SN to "--xX--xX", HH to "x-x-x-x-")
        b(KICK to "X-X-X---", SN to "--xX--xX", OH to "--x---x-")
    }
    r("mizrahi_freylekhs", "Mizrahi-Hasidic freylekhs", "פריילך מזרחי-חסידי", hs, "4/4", 16, 140, 120..160, regions = listOf("Israel")) {
        a(KICK to "X---X---X---X---", SN to "--x---x-------x-", *dt(". . . . . . T . . . . . T . . ."), RQ to "x.x.x.x.x.x.x.x.")
    }
}
