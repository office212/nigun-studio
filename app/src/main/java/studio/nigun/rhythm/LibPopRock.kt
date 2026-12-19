package studio.nigun.rhythm

internal fun RhythmCollector.pop() {
    val s = Style.POP
    r("pop", "Pop", "פופ", s, "4/4", 16, 104, 88..124) {
        a(KICK to "X-----x-x-------", SN to "----X-------X---", HH to "x-x-x-x-x-x-x-x-")
        b(KICK to "X-----x-x-------", SN to "----X-------X---", CLP to "----x-------x---", HH to "x-x-x-x-x-x-x-x-", SHK to "o.o.o.o.o.o.o.o.")
    }
    r("dance_pop", "Dance pop", "דאנס פופ", s, "4/4", 16, 120, 110..130) {
        a(KICK to "X---X---X---X---", CLP to "----X-------X---", HH to "xoxoxoxoxoxoxoxo")
    }
    r("pop_half_time", "Pop half-time", "פופ חצי-זמן", s, "4/4", 16, 140, 120..160) {
        a(KICK to "X-------------x-", SN to "--------X-------", HH to "x-x-x-x-x-x-x-x-")
    }
    r("pop_ballad", "Pop ballad", "בלדת פופ", s, "4/4", 16, 72, 58..86) {
        a(KICK to "X------x--X-----", RIM to "----x-------x---", HH to "x-x-x-x-x-x-x-x-")
        b(KICK to "X------x--X-----", SN to "----x-------x---", HH to "x-x-x-x-x-x-x-xo", CR to "X---------------")
    }
    r("pop_syncopated", "Syncopated pop", "פופ מסונכרן", s, "4/4", 16, 100, 86..116) {
        a(KICK to "X--x--x---x-----", SN to "----X-------X---", HH to "x-x-x-x-x-x-x-x-")
    }
    r("motown", "Motown", "מוטאון", s, "4/4", 16, 116, 100..132) {
        a(KICK to "X-x---x-X-x---x-", SN to "o---X---o---X---", TMB to "x---x---x---x---")
    }
    r("pop_80s", "80s gated pop", "פופ שנות ה-80", s, "4/4", 16, 118, 100..130) {
        a(KICK to "X-------X-x-----", SN to "----X-------X---", HH to "x-xxx-xxx-xxx-xx")
        b(KICK to "X-------X-x-----", SN to "----X-------X---", HH to "xxxxxxxxxxxx----", T1 to "------------xx--", T3 to "--------------xx")
    }
    r("indie_floor_tom", "Indie floor-tom", "אינדי טום רצפה", s, "4/4", 16, 124, 108..140) {
        a(KICK to "X-------X-------", SN to "----X-------X---", T4 to "x-x-x-x-x-x-x-x-")
    }
    r("pop_68_ballad", "6/8 ballad", "בלדה 6/8", s, "6/8", 12, 70, 54..90) {
        a(KICK to "X-----------", SN to "------X-----", HH to "x-x-x-x-x-x-")
        b(KICK to "X---x-------", SN to "------X-----", HH to "x-x-x-x-x-x-")
    }
    r("power_ballad", "Power ballad", "בלדת רוק", s, "4/4", 16, 76, 62..90) {
        a(KICK to "X------xX-------", SN to "----X-------X---", RD to "x-x-x-x-x-x-x-x-", CR to "X-------X-------")
    }
    r("kpop_bounce", "K-pop bounce", "קיי-פופ", s, "4/4", 16, 124, 110..136) {
        a(KICK to "X--x---xX--x----", CLP to "----X-------X---", HH to "x.x.x.x.x.x.x.x.", OH to "--------------x-")
    }
    r("stomp_clap", "Stomp-stomp-clap", "רקיעה-רקיעה-מחיאה", s, "4/4", 16, 82, 70..100) {
        a(KICK to "X-x-----X-x-----", CLP to "----X-------X---")
    }
    r("tribal_pop", "Tribal tom pop", "פופ טומים שבטי", s, "4/4", 16, 110, 96..126) {
        a(KICK to "X-------X-------", CLP to "----X-------X---", T4 to "X--x--x-X--x--x-", T3 to "---------------x")
    }
    r("pop_rnb", "Pop R&B", "פופ R&B", s, "4/4", 16, 96, 84..108, swing = 0.4f) {
        a(KICK to "X--x------x-x---", CLP to "----X-------X---", HH to "x-x-x-xxx-x-x-xx")
    }
        r("pop_tropical", "Tropical pop", "פופ טרופי", s, "4/4", 16, 102, 94..112) {
        a(KICK to "X---X---X---X---", RIM to "---x--x----x--x-", SHK to "xoxoxoxoxoxoxoxo", CLP to "----x-------x---")
    }
    r("pop_shuffle_halftime", "Half-time shuffle pop", "שאפל חצי-זמן", s, "4/4", 12, 86, 72..100) {
        a(KICK to "X--------x--", SN to "------X-----", HH to "x-xx-xx-xx-x")
    }
    r("pop_millennial", "Millennial pop", "פופ מילניאלי", s, "4/4", 16, 112, 100..124) {
        a(KICK to "X---X---X--xX---", SN to "----X-------X--.", HH to "x-x-x-x-x-x-x-x-", TMB to "----x-------x---")
    }
    r("acoustic_pop", "Acoustic pop (cajon)", "פופ אקוסטי (קחון)", s, "4/4", 16, 96, 80..112, kit = "drums.world") {
        a(CJB to "X-----x-X--x----", CJS to "----X--.----X---", SHK to "x-x-x-x-x-x-x-x-")
        b(CJB to "X-----x-X-x-----", CJS to "----X--.----X-.-", SHK to "xoxoxoxoxoxoxoxo")
    }
    }

internal fun RhythmCollector.rock() {
    val s = Style.ROCK
    r("rock", "Rock", "רוק", s, "4/4", 16, 118, 96..140) {
        a(KICK to "X-------x-x-----", SN to "----X-------X---", HH to "x-o-x-o-x-o-x-o-", CR to "X---------------")
        b(KICK to "X-------x-x-----", SN to "----X-------X---", HH to "x-o-x-o-x-o-x-o-", OH to "--------------x-")
    }
    r("rock_four", "Four-on-the-floor rock", "רוק ארבע ברצפה", s, "4/4", 16, 146, 126..160) {
        a(KICK to "X---X---X---X---", SN to "----X-------X---", HH to "x-x-x-x-x-x-x-x-")
    }
    r("rock_half_time", "Half-time rock", "רוק חצי-זמן", s, "4/4", 16, 140, 110..160) {
        a(KICK to "X---------x-----", SN to "--------X-------", HH to "x-x-x-x-x-x-x-x-", CR to "X---------------")
    }
    r("rock_shuffle", "Rock shuffle", "שאפל רוק", s, "4/4", 12, 128, 100..160) {
        a(KICK to "X----xX----x", SN to "---X-----X-.", HH to "x-xx-xx-xx-x")
    }
    r("rock_heavy", "Heavy rock (big room)", "רוק כבד", s, "4/4", 16, 84, 70..100) {
        a(KICK to "X-x-----X-xx----", SN to "----X-------X---", HH to "x-x-x-x-x-x-x-x-", OH to "------------x---")
    }
    r("rock_open_hat", "Disco-hat rock", "רוק היי-הט פתוח", s, "4/4", 16, 124, 110..140) {
        a(KICK to "X-----x-X-x-----", SN to "----X-------X---", OH to "--x---x---x---x-", HH to "x---x---x---x---")
    }
    r("garage_rock", "Garage rock", "רוק מוסכים", s, "4/4", 16, 150, 130..176) {
        a(KICK to "X-x-----X-x-----", SN to "----X-------X---", HH to "xxxxxxxxxxxxxxxx")
    }
    r("rock_jungle_toms", "Jungle-tom rock", "רוק טומים", s, "4/4", 16, 116, 100..136) {
        a(KICK to "X-------X-------", T3 to "X-xX-xX-X-xX-xX-", T4 to "-------x-------x", SN to "----X-------X---")
    }
    r("bo_diddley", "Bo Diddley beat", "ביט בו דידלי", s, "4/4", 16, 118, 100..134) {
        a(T4 to "X--X--X---X-X---", SHK to "xoxoxoxoxoxoxoxo", KICK to "X-------X-------")
    }
    r("surf_rock", "Surf rock", "סרף רוק", s, "4/4", 16, 160, 140..180) {
        a(KICK to "X-------X-------", SN to "----X-------X---", T1 to "x.x.x.x.x.x.x.x.", CR to "X---------------")
    }
    r("grunge", "Grunge", "גראנג'", s, "4/4", 16, 112, 90..130) {
        a(KICK to "X--x--x-X-------", SN to "----X-------X---", OH to "x-x-x-x-x-x-x-x-")
    }
    r("rock_68", "6/8 rock", "רוק 6/8", s, "6/8", 12, 100, 80..120) {
        a(KICK to "X--x--X-----", SN to "------X-----", RD to "x-x-x-x-x-x-")
    }
    r("rock_7_8", "Prog rock 7/8", "פרוג רוק 7/8", s, "7/8", 14, 130, 100..160) {
        a(KICK to "X-------X-----", SN to "----X-----X---", HH to "x-x-x-x-x-x-x-")
    }
    r("rock_5_4", "Rock 5/4", "רוק 5/4", s, "5/4", 20, 120, 96..150) {
        a(KICK to "X-------X-x-----x---", SN to "----X-------X-------", HH to "x-x-x-x-x-x-x-x-x-x-")
    }
        r("rock_ride_groove", "Ride groove rock", "רוק רייד", s, "4/4", 16, 108, 90..126) {
        a(KICK to "X---------X-x---", SN to "----X-------X---", RD to "x-x-x-x-x-x-x-x-", BL to "x---x---x---x---")
    }
    r("rock_tom_backbeat", "Tom-backbeat rock", "רוק עם טומים", s, "4/4", 16, 100, 84..120) {
        a(KICK to "X-x---x-X-x-----", T4 to "----X-------X---", HH to "x-x-x-x-x-x-x-x-")
    }
    r("southern_rock", "Southern rock", "רוק דרומי", s, "4/4", 12, 104, 88..124) {
        a(KICK to "X-----X-x---", SN to "---X-----X-.", RD to "x-xx-xx-xx-x")
    }
        r("britpop", "Britpop", "בריטפופ", s, "4/4", 16, 128, 110..140) {
        a(KICK to "X-x-----X-x---x-", SN to "----X-------X---", TMB to "x-x-x-x-x-x-x-x-")
    }
    r("rock_n_roll", "Rock 'n' roll", "רוקנרול", s, "4/4", 12, 168, 140..200) {
        a(KICK to "X--X--X--X--", SN to "---X--.--X--", HH to "x--x--x--x--", RD to "--x--x--x--x")
    }
}

internal fun RhythmCollector.metal() {
    val s = Style.METAL
    r("punk", "Punk", "פאנק-רוק", s, "4/4", 16, 190, 160..220) {
        a(KICK to "X--x--x-X--x--x-", SN to "----X-------X---", CR to "x-x-x-x-x-x-x-x-")
    }
    r("pop_punk", "Pop punk", "פופ פאנק", s, "4/4", 16, 170, 150..200) {
        a(KICK to "X-x---x-X-x---x-", SN to "----X-------X---", OH to "x-x-x-x-x-x-x-x-")
    }
    r("double_kick", "Metal double kick", "מטאל דאבל-קיק", s, "4/4", 16, 160, 120..200) {
        a(KICK to "XXXXXXXXXXXXXXXX", SN to "----X-------X---", CR to "x---x---x---x---")
    }
    r("blast_beat", "Blast beat", "בלאסט ביט", s, "4/4", 16, 200, 170..240) {
        a(KICK to "XXXXXXXXXXXXXXXX", SN to "XXXXXXXXXXXXXXXX", CR to "X-X-X-X-X-X-X-X-")
    }
    r("gallop", "Metal gallop", "גאלופ מטאל", s, "4/4", 16, 150, 120..180) {
        a(KICK to "X-xxX-xxX-xxX-xx", SN to "----X-------X---", CR to "x-------x-------")
    }
    r("breakdown", "Metalcore breakdown", "ברייקדאון מטאלקור", s, "4/4", 16, 120, 90..140) {
        a(KICK to "X--X--X-X--X----", SN to "--------X-------", CR2 to "x---x---x---x---")
    }
    r("thrash", "Thrash", "ת'ראש", s, "4/4", 16, 200, 170..230) {
        a(KICK to "X-x-X---X-x-X---", SN to "--X---X---X---X-", HH to "x-x-x-x-x-x-x-x-")
    }
    r("djent", "Djent (3 over 4)", "ג'נט (3 על 4)", s, "4/4", 16, 130, 100..150) {
        a(KICK to "X--X--X--X--X-X-", SN to "--------X-------", CR to "x---x---x---x---")
    }
    r("doom", "Doom", "דום מטאל", s, "4/4", 16, 64, 50..80) {
        a(KICK to "X-------X-x-----", SN to "--------X-------", CR to "X---------------", RD to "x---x---x---x---")
    }
}
