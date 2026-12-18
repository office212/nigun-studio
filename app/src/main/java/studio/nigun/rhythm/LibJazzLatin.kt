package studio.nigun.rhythm

/* Jazz is written on an eighth-note-triplet grid (12 steps per 4/4 bar) so the swing is exact. */
internal fun RhythmCollector.jazz() {
    val s = Style.JAZZ
    val ride = "x--x-xx--x-x"
    r("swing", "Medium swing", "סווינג בינוני", s, "4/4", 12, 132, 100..170) {
        a(RD to ride, PH to "---x-----x--", KICK to ".--.--.--.--")
        b(RD to ride, PH to "---x-----x--", KICK to ".--.--.--.-X", SN to "-----.----.-")
    }
    r("swing_fast", "Up-tempo swing", "סווינג מהיר", s, "4/4", 12, 240, 200..300) {
        a(RD to ride, PH to "---x-----x--", SN to "--.-----.--.")
    }
    r("two_feel", "Jazz two-feel", "ג'אז בשתיים", s, "4/4", 12, 120, 90..150) {
        a(RD to "x--x-xx--x-x", PH to "---x-----x--", RIM to "---------x--", KICK to "X-----X-----")
    }
    r("bebop", "Bebop comping", "ביבופ", s, "4/4", 12, 200, 170..260) {
        a(RD to ride, PH to "---x-----x--", SN to "--.--.---.--", KICK to "----------.X")
    }
    r("brushes_ballad", "Brushes ballad", "בלדת מברשות", s, "4/4", 12, 60, 44..76) {
        a(SN to "o..o..o..o..", PH to "---x-----x--", KICK to "X-----------")
    }
    r("brushes_medium", "Brushes medium swing", "מברשות סווינג", s, "4/4", 12, 120, 96..150) {
        a(SN to "x-.x-xx-.x-x", PH to "---x-----x--")
    }
    r("jazz_waltz", "Jazz waltz", "ואלס ג'אז", s, "3/4", 9, 150, 110..200) {
        a(RD to "x--x-xx--", PH to "---x--x--", KICK to "X--------")
        b(RD to "x--x-xx-x", PH to "---x--x--", KICK to "X-----.--", SN to "-----.---")
    }
    r("jazz_ballad_ride", "Jazz ballad (ride)", "בלדת ג'אז (רייד)", s, "4/4", 12, 66, 50..80) {
        a(RD to "x--x--x--x-x", PH to "---x-----x--")
    }
    r("bossa", "Bossa nova", "בוסה נובה", s, "4/4", 16, 130, 110..150, regions = listOf("Brazil")) {
        a(KICK to "X--xX--xX--xX--x", RIM to "x--x--x---x--x--", HH to "x-x-x-x-x-x-x-x-")
        b(KICK to "X--xX--xX--xX--x", RIM to "--x--x---x--x---", SHK to "xoxoxoxoxoxoxoxo")
    }
    r("samba", "Samba", "סמבה", s, "4/4", 16, 100, 90..120, regions = listOf("Brazil")) {
        a(KICK to "X--xX--xX--xX--x", SN to "x.xxx.x.x.xxx.x.", TMB to "X.xxX.xxX.xxX.xx")
    }
    r("samba_partido_alto", "Partido alto", "פרטידו אלטו", s, "4/4", 16, 96, 84..110, regions = listOf("Brazil")) {
        a(KICK to "X--xX--xX--xX--x", RIM to "-x--x-x--x--x-x-", SHK to "xxxxxxxxxxxxxxxx")
    }
    r("second_line", "Second line (New Orleans)", "סקנד ליין (ניו אורלינס)", s, "4/4", 16, 104, 90..120, regions = listOf("New Orleans")) {
        a(KICK to "X--x--x-X-------", SN to "x.xxX.x.x.x.X.xx", CB to "x---x---x---x---")
    }
    r("jazz_funk", "Jazz funk", "ג'אז פאנק", s, "4/4", 16, 104, 90..118) {
        a(KICK to "X--x--x---x-----", SN to "----X--.-.--X---", RD to "x-x-x-x-x-x-x-x-")
    }
    r("jazz_5_4", "Jazz 5/4", "ג'אז 5/4", s, "5/4", 15, 170, 140..200) {
        a(RD to "x--x-xx--x-xx--", PH to "---x-----x-----", SN to "------x--x--x--")
    }
}

internal fun RhythmCollector.latin() {
    val s = Style.LATIN
    val cuba = listOf("Cuba")
    r("salsa", "Salsa (son clave 3-2)", "סלסה (קלאבה 3-2)", s, "4/4", 16, 180, 150..210, regions = cuba) {
        a(CLV to "X--X--X---X-X---", CB to "X-x-X-x-X-x-X-x-", CGM to "--x-x-----x-x---", CGO to "------xx------xx", KICK to "---x-------x----")
        b(CLV to "X--X--X---X-X---", BL to "X-xxX-xxX-xxX-xx", CGO to "------xx------xx", CGM to "x-x-x-x-x-x-x-x-")
    }
    r("rumba_guaguanco", "Rumba guaguancó", "רומבה גואגואנקו", s, "4/4", 16, 112, 96..130, regions = cuba) {
        a(CLV to "X--X---X--X-X---", CGO to "---x-x-----x-x--", CGL to "-------x-------x", CGM to "x-x-x---x-x-x---")
    }
    r("son_montuno", "Son montuno", "סון מונטונו", s, "4/4", 16, 104, 90..120, regions = cuba) {
        a(CLV to "X--X--X---X-X---", BGH to "x-xxx-xxx-xxx-xx", CGO to "------xx------xx", KICK to "------X-------X-")
    }
    r("cha_cha", "Cha-cha-chá", "צ'ה-צ'ה-צ'ה", s, "4/4", 16, 120, 104..130, regions = cuba) {
        a(CB to "x---x---x---x---", CGO to "------------x-x-", CGM to "--x-------x-----", CAB to "x-xxx-xxx-xxx-xx", KICK to "X-------X-------")
    }
    r("mambo", "Mambo", "מאמבו", s, "4/4", 16, 190, 160..210, regions = cuba) {
        a(CB to "x-x-x-xxx-x-xxx-", CLV to "--X-X---X--X--X-", CGO to "------xx------xx", KICK to "---x-------x----")
    }
    r("songo", "Songo", "סונגו", s, "4/4", 16, 112, 96..130, regions = cuba) {
        a(KICK to "---x-------x---x", SN to "--.-x-..--x-x-.-", BL to "x-x-x-x-x-x-x-x-", CGO to "------xx------xx")
    }
    r("cumbia", "Cumbia", "קומביה", s, "4/4", 16, 96, 84..110, regions = listOf("Colombia")) {
        a(KICK to "X-------X-------", CGO to "--x---x---x---x-", CAB to "x.xxx.xxx.xxx.xx")
        b(KICK to "X-------X-------", CGO to "--x---x---x---x-", CGM to "---x-------x----", CAB to "x.xxx.xxx.xxx.xx")
    }
    r("reggaeton", "Reggaeton", "רגאטון", s, "4/4", 16, 95, 88..104, kit = "drums.808") {
        a(KICK to "X---X---X---X---", SN to "---x--x----x--x-", HH to "x-x-x-x-x-x-x-x-")
        b(KICK to "X---X---X---X---", SN to "---x--x----x--x-", CLP to "---x--x----x--x-", HH to "x-xxx-x-x-xxx-x-")
    }
    r("dembow", "Dembow (Dominican)", "דמבו דומיניקני", s, "4/4", 16, 120, 110..130, kit = "drums.808", regions = listOf("Dominican Republic")) {
        a(KICK to "X---X---X---X---", SN to "---x---x---x---x", HH to "xxxxxxxxxxxxxxxx", RIM to "-x-----x-x-----x")
    }
    r("moombahton", "Moombahton", "מומבהטון", s, "4/4", 16, 108, 100..115, kit = "drums.909") {
        a(KICK to "X---X---X---X---", SN to "---x--x----x--x-", CLP to "----X-------X---", OH to "--x---x---x---x-")
    }
    r("bachata", "Bachata", "באצ'טה", s, "4/4", 16, 128, 110..140, regions = listOf("Dominican Republic")) {
        a(BGH to "x-x-x-x-x-x-xxx-", BGL to "-------x-------x", CAB to "X.xxX.xxX.xxX.xx", KICK to "X-------X-------")
    }
    r("merengue", "Merengue", "מרנגה", s, "4/4", 16, 150, 130..170, regions = listOf("Dominican Republic")) {
        a(KICK to "X---X---X---X---", CGO to "-x-x-x-xx-x-x-x-", CAB to "X.xxX.xxX.xxX.xx", T3 to "-------X-------X")
    }
    r("tango", "Tango", "טנגו", s, "4/4", 16, 120, 100..132, regions = listOf("Argentina")) {
        a(KICK to "X-----x-X-------", SN to "----x-------x-x-", CB to "o---o---o---o---")
    }
    r("bolero_cubano", "Cuban bolero", "בולרו קובני", s, "4/4", 16, 80, 64..96, regions = cuba) {
        a(BGH to "x-.xx-x-x-.xx-x-", CLV to "--X-X---X--X--X-", KICK to "X-------X-------", SHK to "x.x.x.x.x.x.x.x.")
    }
    r("baiao", "Baião", "באיאו", s, "4/4", 16, 112, 96..130, regions = listOf("Brazil")) {
        a(KICK to "X--x----X--x----", TRI to "x.xxx.xxx.xxx.xx", RIM to "----x-------x---")
    }
    r("boogaloo", "Boogaloo", "בוגאלו", s, "4/4", 16, 112, 100..124, regions = listOf("New York")) {
        a(KICK to "X---X---X---X---", CGO to "------xx------xx", CLP to "----X-------X---", HH to "x-x-x-x-x-x-x-x-")
    }
    r("funk_carioca", "Funk carioca (tamborzão)", "פאנק קריוקה", s, "4/4", 16, 130, 125..150, kit = "drums.808", regions = listOf("Brazil")) {
        a(KICK to "X--X--X---X--X--", CLP to "---X--X------X--", CGO to "-x---x--x-x---x-")
    }
    r("paso_doble", "Paso doble", "פאסו דובלה", s, "2/4", 8, 120, 110..130, regions = listOf("Spain")) {
        a(KICK to "X---X---", SN to "x--xx--x", CR to "X-------")
    }
    r("rumba_flamenca", "Rumba flamenca", "רומבה פלמנקה", s, "4/4", 16, 104, 90..120, regions = listOf("Spain")) {
        a(CLP to "X--X--X-X--X--X-", CJB to "X-------X-------", CJS to "----X-------X---")
    }
    r("bulerias", "Bulerías (12 compás)", "בולריאס", s, "12/8", 12, 120, 100..140, regions = listOf("Spain")) {
        a(CLP to "--X--X-X-X-X", CJB to "X-----------", RIM to "x-x-x-x-x-x-")
    }
}

internal fun RhythmCollector.funk() {
    val s = Style.FUNK
    r("funk", "Funk", "פאנק", s, "4/4", 16, 100, 86..118, swing = 0.1f) {
        a(KICK to "X--x--x---x--x--", SN to "----X--.-.--X--.", HH to "xoxoxoxoxoxoxoxo")
    }
    r("funky_drummer", "Breakbeat funk (clyde)", "פאנק ברייקביט", s, "4/4", 16, 102, 90..116) {
        a(KICK to "X-X---x---x--x--", SN to "----X--.-.-.X--.", HH to "xxxxxxxoxxxxxoxx", OH to "-------x-----x--")
    }
    r("cold_sweat", "Hard funk", "פאנק קשה", s, "4/4", 16, 110, 96..124) {
        a(KICK to "X-------x-x-----", SN to "----X--.-.--X-.-", HH to "x-x-x-x-x-x-x-x-")
    }
    r("purdie_shuffle", "Half-time shuffle (Purdie)", "שאפל חצי-זמן (פרדי)", s, "4/4", 12, 88, 76..100) {
        a(KICK to "X--x-------x", SN to ".-..-.X-..-.", HH to "x-xx-xx-xx-x")
    }
    r("disco", "Disco", "דיסקו", s, "4/4", 16, 116, 108..126) {
        a(KICK to "X---X---X---X---", SN to "----X-------X---", OH to "--x---x---x---x-", TMB to "x.x.x.x.x.x.x.x.")
    }
    r("philly_soul", "Philly soul", "פילי סול", s, "4/4", 16, 110, 100..120) {
        a(KICK to "X---X---X---X---", SN to "----X--.----X---", HH to "x-x-x-x-x-x-x-x-", CB to "--x---x---x---x-")
    }
    r("soul_12_8", "Soul ballad 12/8", "בלדת סול 12/8", s, "4/4", 12, 64, 50..76) {
        a(KICK to "X-----X--x--", SN to "---X--.--X--", HH to "xxxxxxxxxxxx")
    }
    r("new_jack_swing", "New jack swing", "ניו ג'ק סווינג", s, "4/4", 16, 104, 96..114, swing = 0.6f) {
        a(KICK to "X--x--x---x-x---", SN to "----X-------X---", HH to "xoxoxoxoxoxoxoxo")
    }
    r("neo_soul", "Neo-soul (late feel)", "ניאו-סול", s, "4/4", 16, 84, 72..96, swing = 0.7f) {
        a(KICK to "X-----x--x-x----", SN to "----X-------X--.", HH to "x-x-x-x-x-x-x-x-")
    }
    r("gospel_chops", "Gospel chops", "גוספל צ'ופס", s, "4/4", 16, 96, 80..112, swing = 0.3f) {
        a(KICK to "X-X-----X-X--x--", SN to "----X--x-x--X-x.", HH to "x-x-x-x-x-x-x-x-")
    }
    r("go_go", "Go-go", "גו-גו", s, "4/4", 16, 98, 88..108, swing = 0.4f) {
        a(KICK to "X--x--x-X-------", SN to "----X-------X---", CB to "x--x--x---x-x---", CGO to "--xx----x--x--xx")
    }
    r("linear_funk", "Linear funk", "פאנק לינארי", s, "4/4", 16, 96, 84..110) {
        a(KICK to "X--x---x-x---x--", SN to "----X-x-----X-x-", HH to "-xx--x--x-xx---x")
    }
    r("funk_rock", "Funk rock", "פאנק רוק", s, "4/4", 16, 104, 90..120) {
        a(KICK to "X-x---x-X-x---x-", SN to "----X--.----X--.", HH to "xxxxxxxxxxxxxxxx")
    }
    r("slow_jam", "Slow jam", "סלואו ג'אם", s, "4/4", 16, 66, 56..78, swing = 0.3f) {
        a(KICK to "X-----x---x-----", SN to "----X-------X---", HH to "x-x-x-x-x-x-x-x-", SHK to "-o-o-o-o-o-o-o-o")
    }
    r("rnb_90s", "90s R&B", "R&B שנות ה-90", s, "4/4", 16, 92, 80..104, swing = 0.5f) {
        a(KICK to "X--x---x-x------", SN to "----X-------X---", HH to "x-xxx-xxx-xxx-xx", RIM to "-------x--------")
    }
    r("soul_motor", "Northern soul", "נורת'רן סול", s, "4/4", 16, 128, 116..140) {
        a(KICK to "X-------X-------", SN to "X---X---X---X---", TMB to "--x---x---x---x-")
    }
    r("funk_16_open", "Sixteenth funk (open hats)", "פאנק 16 (היי-הט פתוח)", s, "4/4", 16, 108, 96..120) {
        a(KICK to "X------xX-x-----", SN to "----X-------X---", HH to "xxxxxx-xxxxxxx-x", OH to "------x-------x-")
    }
}
