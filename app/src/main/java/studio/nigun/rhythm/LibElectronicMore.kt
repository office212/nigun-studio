package studio.nigun.rhythm

internal fun RhythmCollector.electronic() {
    val s = Style.ELECTRONIC
    r("house", "House", "האוס", s, "4/4", 16, 124, 118..130) {
        a(KICK to "X---X---X---X---", CLP to "----X-------X---", OH to "--x---x---x---x-", HH to "x-x-x-x-x-x-x-x-")
        b(KICK to "X---X---X---X---", CLP to "----X-------X---", OH to "--x---x---x---x-", SHK to "xoxoxoxoxoxoxoxo")
    }
    r("deep_house", "Deep house", "דיפ האוס", s, "4/4", 16, 122, 116..126) {
        a(KICK to "X---X---X---X---", CLP to "----x-------x---", HH to "--x---x---x---x-", SHK to "-x---x---x---x--")
    }
    r("tech_house", "Tech house", "טק האוס", s, "4/4", 16, 126, 122..130) {
        a(KICK to "X---X---X---X---", CLP to "----X-------X---", HH to "-x-x-x-x-x-x-x-x", RIM to "---x--x----x--x-")
    }
    r("techno", "Techno", "טכנו", s, "4/4", 16, 132, 125..145) {
        a(KICK to "X---X---X---X---", OH to "--x---x---x---x-", HH to "xx.xxx.xxx.xxx.x", RIM to "------x-----x-x-")
    }
    r("minimal_techno", "Minimal techno", "טכנו מינימלי", s, "4/4", 16, 126, 120..132) {
        a(KICK to "X---X---X---X---", RIM to "---x------x-----", HH to "--x---x---x---x-")
    }
    r("trance", "Trance", "טראנס", s, "4/4", 16, 138, 130..145) {
        a(KICK to "X---X---X---X---", CLP to "----X-------X---", OH to "--x---x---x---x-", HH to "-x-x-x-x-x-x-x-x", RD to "x---x---x---x---")
    }
    r("psytrance", "Psytrance", "פסיי-טראנס", s, "4/4", 16, 145, 138..150) {
        a(KICK to "X---X---X---X---", HH to "--x---x---x---x-", SHK to "-x-x-x-x-x-x-x-x")
    }
    r("big_room", "Big room EDM", "ביג רום EDM", s, "4/4", 16, 128, 124..132) {
        a(KICK to "X---X---X---X---", CLP to "----X-------X---", OH to "--x---x---x---x-", CR to "X---------------")
    }
    r("hardstyle", "Hardstyle", "הארדסטייל", s, "4/4", 16, 150, 145..160) {
        a(KICK to "X---X---X---X-x-", CLP to "----X-------X---", HH to "--x---x---x---xx")
    }
    r("dnb", "Drum & bass", "דראם אנד בייס", s, "4/4", 16, 174, 160..180) {
        a(KICK to "X---------x-----", SN to "----X--.-.--X---", HH to "x-x-x-x-x-x-x-x-")
        b(KICK to "X---------x-----", SN to "----X-------X---", HH to "xxxxxxxxxxxxxxxx")
    }
    r("jungle", "Jungle (amen-style break)", "ג'אנגל", s, "4/4", 16, 165, 155..175) {
        a(KICK to "X-X-------XX----", SN to "----X--X-X--X--X", RD to "x-x-x-x-x-x-x-x-")
    }
    r("dubstep", "Dubstep", "דאבסטפ", s, "4/4", 16, 140, 136..150) {
        a(KICK to "X-----x---------", SN to "--------X-------", HH to "x---x---x-x-x---")
    }
    r("uk_garage", "UK garage (2-step)", "יו-קיי גראז'", s, "4/4", 16, 132, 128..138, swing = 0.5f) {
        a(KICK to "X-----x---x-----", SN to "----X-------X---", HH to "-x-x-x-x-x-x-x-x", RIM to "-------x-------x")
    }
    r("breakbeat", "Breakbeat", "ברייקביט", s, "4/4", 16, 130, 115..140) {
        a(KICK to "X--------x-x----", SN to "----X-------X---", HH to "x-x-x-x-x-x-x-x-", OH to "--------------x-")
    }
    r("synthwave", "Synthwave", "סינת'וייב", s, "4/4", 16, 100, 84..118) {
        a(KICK to "X-------X-------", SN to "----X-------X---", HH to "x-x-x-x-x-x-x-x-", T1 to "------------x-xx")
    }
    r("electro", "Electro", "אלקטרו", s, "4/4", 16, 120, 110..130, kit = "drums.808") {
        a(KICK to "X-----x---X-----", CLP to "----X-------X---", HH to "xxxxxxxxxxxxxxxx", CB to "x--x--x---x--x--")
    }
    r("future_bass", "Future bass", "פיוצ'ר בייס", s, "4/4", 16, 150, 140..160) {
        a(KICK to "X-----x---x-----", CLP to "--------X-------", HH to "x-x-x-xxx-x-x-x-", SHK to "-x-x-x-x-x-x-x-x")
    }
    r("jersey_club", "Jersey club", "ג'רזי קלאב", s, "4/4", 16, 140, 130..145, kit = "drums.808") {
        a(KICK to "X--X--X-X-X-----", CLP to "----X--x----X---", HH to "x-x-x-x-x-x-x-x-")
    }
    r("footwork", "Footwork", "פוטוורק", s, "4/4", 16, 160, 155..165, kit = "drums.808") {
        a(KICK to "X--X--X-X--X--X-", CLP to "----X-------X---", HH to "--xx--xx--xx--xx")
    }
    r("trip_hop", "Trip-hop", "טריפ-הופ", s, "4/4", 16, 84, 70..96, kit = "drums.lofi", swing = 0.3f) {
        a(KICK to "X------xx-x-----", SN to "----X-------X--.", HH to "x.x.x.x.x.x.x.x.")
    }
    r("speed_garage", "Speed garage", "ספיד גראז'", s, "4/4", 16, 134, 130..140) {
        a(KICK to "X---X---X---X---", SN to "----X--x----X---", OH to "--x---x---x---x-", RIM to "-x-----x-x-----x")
    }
    r("electro_swing", "Electro swing", "אלקטרו סווינג", s, "4/4", 12, 124, 115..130) {
        a(KICK to "X--X--X--X--", CLP to "---X-----X--", HH to "--x--x--x--x")
    }
    r("idm_broken", "Broken beat", "ברוקן ביט", s, "4/4", 16, 120, 110..130, swing = 0.3f) {
        a(KICK to "X------x--x---x-", SN to "----X---.--X----", HH to "x.x.x.x.x.x.x.x.")
    }
    r("garage_house", "Garage house (shuffled)", "גראז' האוס", s, "4/4", 16, 122, 118..128, swing = 0.6f) {
        a(KICK to "X---X---X---X---", CLP to "----X-------X---", HH to "-x-x-x-x-x-x-x-x", SHK to "o---o---o---o---")
    }
    r("ambient_pulse", "Ambient pulse", "פעימה אמביינטית", s, "4/4", 16, 90, 70..110) {
        a(KICK to "X-------------x-", SHK to "x.x.x.x.x.x.x.x.", RIM to "--------x-------")
    }
    }

internal fun RhythmCollector.hiphop() {
    val s = Style.HIPHOP
    r("boom_bap", "Boom bap", "בום באפ", s, "4/4", 16, 90, 80..98, kit = "drums.acoustic", swing = 0.18f) {
        a(KICK to "X------x-xx-----", SN to "----X--.----X--.", HH to "x-o-x-o-x-o-x-oo")
    }
    r("trap", "Trap", "טראפ", s, "4/4", 16, 140, 130..160) {
        a(KICK to "X------x--x-----", CLP to "--------X-------", HH to "xoxoxoxoxxxoxoxx", OH to "-------------o--")
    }
    r("drill", "Drill", "דריל", s, "4/4", 16, 142, 138..146) {
        a(KICK to "X--x------x--x--", SN to "--------X--x----", HH to "x-x-xxx-x-x-xxx-")
    }
    r("lofi", "Lo-fi hip-hop", "לו-פיי היפ הופ", s, "4/4", 16, 82, 70..92, kit = "drums.lofi", swing = 0.25f) {
        a(KICK to "X-------x-x--x--", SN to "----X-------X---", HH to "x-o-x-o-x-o-x-o-", SHK to "--.---.---.---.-")
    }
    r("west_coast", "West coast (G-funk)", "ווסט קוסט", s, "4/4", 16, 94, 86..100, swing = 0.2f) {
        a(KICK to "X--x--x-X-------", CLP to "----X-------X---", HH to "xxxxxxxxxxxxxxxx")
    }
    r("crunk", "Crunk", "קראנק", s, "4/4", 16, 76, 70..84) {
        a(KICK to "X--x----X-x-----", CLP to "----X-------X---", HH to "x-x-x-x-xxxxx-x-")
    }
    r("phonk", "Phonk (cowbell)", "פונק (פעמון)", s, "4/4", 16, 130, 120..140) {
        a(KICK to "X--x--x-X--x----", CLP to "--------X-------", CB to "x--x--x-x--x-x--", HH to "x-x-x-x-x-x-x-x-")
    }
    r("old_school_rap", "Old-school electro rap", "ראפ אולד-סקול", s, "4/4", 16, 104, 96..112) {
        a(KICK to "X--X--X-X-------", SN to "----X-------X---", HH to "x-x-x-x-x-x-x-x-", CB to "--x-------x-----")
    }
    r("jazz_rap", "Jazz rap", "ג'אז ראפ", s, "4/4", 16, 92, 84..100, kit = "drums.acoustic", swing = 0.3f) {
        a(KICK to "X------x--x-----", SN to "----X-------X---", RD to "x-xxx-xxx-xxx-xx")
    }
    r("bounce", "Bounce (Triggerman)", "באונס", s, "4/4", 16, 100, 94..106) {
        a(KICK to "X--X--X---X-X---", SN to "----X--X----X--X", HH to "x-x-x-x-x-x-x-x-")
    }
    r("rage", "Rage / half-time trap", "ריג' (טראפ חצי-זמן)", s, "4/4", 16, 160, 150..170) {
        a(KICK to "X-------X--X----", SN to "--------X-------", HH to "x-x-x-x-xxx-x-x-", OH to "------x---------")
    }
    r("grime", "Grime", "גריים", s, "4/4", 16, 140, 136..144) {
        a(KICK to "X-----x-------x-", SN to "----X-------X---", HH to "x---x---x---x---", RIM to "--x-----------x-")
    }
    r("hyphy", "Hyphy", "הייפי", s, "4/4", 16, 104, 96..112) {
        a(KICK to "X--x----X-x-----", CLP to "----X--x----X---", HH to "xxxxxxxxxxxxxxxx")
    }
    r("dirty_south", "Dirty south", "דירטי סאות'", s, "4/4", 16, 72, 66..80) {
        a(KICK to "X-----x-X-x---x-", CLP to "----X-------X---", HH to "xxxxxxxxxxxxxxxx")
    }
    r("boom_bap_dusty", "Dusty boom bap (late snare)", "בום באפ מאובק", s, "4/4", 16, 88, 80..96, kit = "drums.lofi", swing = 0.35f) {
        a(KICK to "X-x------xx-----", SN to "----X-------X---", HH to "x.x.x.x.x.x.x.x.", TMB to "------x-------x-")
    }
}

internal fun RhythmCollector.reggae() {
    val s = Style.REGGAE
    val jm = listOf("Jamaica")
    r("one_drop", "One drop", "וואן דרופ", s, "4/4", 16, 76, 64..88, swing = 0.4f, regions = jm) {
        a(KICK to "--------X-------", RIM to "--------X-------", HH to "x-x-x-x-x-x-x-x-")
    }
    r("rockers", "Rockers", "רוקרס", s, "4/4", 16, 80, 68..92, swing = 0.3f, regions = jm) {
        a(KICK to "X-------X-------", SN to "--------X-------", HH to "x-xxx-xxx-xxx-xx")
    }
    r("steppers", "Steppers", "סטפרס", s, "4/4", 16, 84, 70..96, regions = jm) {
        a(KICK to "X---X---X---X---", RIM to "--------X-------", HH to "--x---x---x---x-")
    }
    r("ska", "Ska", "סקא", s, "4/4", 16, 150, 130..170, regions = jm) {
        a(KICK to "X-------X-------", RIM to "----X-------X---", OH to "--x---x---x---x-")
    }
    r("dancehall", "Dancehall", "דאנסהול", s, "4/4", 16, 96, 88..104, regions = jm) {
        a(KICK to "X--x--x-X-------", SN to "------X-------X-", HH to "x-x-x-x-x-x-x-x-")
    }
    r("calypso", "Calypso", "קליפסו", s, "4/4", 16, 112, 100..124, regions = listOf("Trinidad")) {
        a(KICK to "X-------X-------", SN to "--x---x-.-x---x-", CB to "x-x-x-x-x-x-x-x-")
    }
    r("soca", "Soca", "סוקה", s, "4/4", 16, 156, 140..165, regions = listOf("Trinidad")) {
        a(KICK to "X---X---X---X---", SN to "------X-------X-", CB to "x-xxx-xxx-xxx-xx")
    }
    r("zouk", "Zouk", "זוק", s, "4/4", 16, 120, 108..130, regions = listOf("Antilles")) {
        a(KICK to "X--x--x-X--x--x-", RIM to "---x--x----x--x-", SHK to "xxxxxxxxxxxxxxxx")
    }
    r("lovers_rock", "Lovers rock", "לאברס רוק", s, "4/4", 16, 72, 62..84, swing = 0.4f, regions = listOf("UK", "Jamaica")) {
        a(KICK to "X-------X-x-----", RIM to "--------X-------", HH to "x-x-x-x-x-x-x-x-", SHK to "-o-o-o-o-o-o-o-o")
    }
}

internal fun RhythmCollector.african() {
    val s = Style.AFRICAN
    r("afrobeat", "Afrobeat", "אפרוביט", s, "4/4", 16, 110, 96..126, kit = "drums.acoustic", regions = listOf("Nigeria")) {
        a(KICK to "X-----x-X-x-----", SN to "--.-X-.-..-.X-.-", HH to "x.xxx.x.x.xxx.x.", CB to "x-x-xx-x-x-x-xx-")
    }
    r("afrobeats", "Afrobeats", "אפרוביטס", s, "4/4", 16, 104, 96..112, kit = "drums.tight", regions = listOf("Nigeria", "Ghana")) {
        a(KICK to "X--x--x-X--x--x-", RIM to "---x--x----x---x", SHK to "xoxoxoxoxoxoxoxo", CLP to "----x-------x---")
    }
    r("highlife", "Highlife", "הייליף", s, "4/4", 16, 120, 104..136, regions = listOf("Ghana")) {
        a(CB to "x-x-x--x-x-x-x--", KICK to "X-------X-------", CGO to "---x--x----x--x-", SHK to "x.x.x.x.x.x.x.x.")
    }
    r("bembe", "Bembé 6/8 (bell)", "במבה 6/8", s, "6/8", 12, 110, 90..130, regions = listOf("West Africa", "Cuba")) {
        a(CB to "X-x-xx-x-x-x", KICK to "X-----X-----", CGO to "--x-x---x-x-", CGL to "-----x-----x")
    }
    r("amapiano", "Amapiano", "אמאפיאנו", s, "4/4", 16, 112, 108..116, kit = "drums.tight", regions = listOf("South Africa")) {
        a(KICK to "X---X---X---X---", SHK to "xoxoxoxoxoxoxoxo", RIM to "---x--x-----x-x-", CLP to "--------X-------")
    }
    r("soukous", "Soukous", "סוקוס", s, "4/4", 16, 150, 130..170, kit = "drums.acoustic", regions = listOf("Congo")) {
        a(KICK to "X---X---X---X---", SN to "--x---x---x-x-x-", HH to "x-xxx-xxx-xxx-xx")
    }
    r("afro_house", "Afro house", "אפרו האוס", s, "4/4", 16, 122, 118..126, kit = "drums.909") {
        a(KICK to "X---X---X---X---", CGO to "x--x--x---x--x--", CGL to "------x-------x-", SHK to "-x-x-x-x-x-x-x-x")
    }
    r("gnawa", "Gnawa (qraqeb)", "גנאווה (קרקב)", Style.ARABIC, "6/8", 12, 110, 90..140, translit = "Gnawa", arabic = "كناوة",
        regions = listOf("Morocco")) {
        a(SGC to "x-xx-xx-xx-x", FL to "X-----X-----", FH to "---x-----x--")
    }
    r("kizomba", "Kizomba", "קיזומבה", s, "4/4", 16, 90, 80..100, kit = "drums.808", regions = listOf("Angola")) {
        a(KICK to "X--x--x-X--x--x-", SN to "----X-------X---", SHK to "x-x-x-x-x-x-x-x-", RIM to "---x-----x-x----")
    }
}

internal fun RhythmCollector.folk() {
    val s = Style.FOLK
    r("train_beat", "Country train beat", "ביט רכבת קאנטרי", s, "4/4", 16, 160, 130..190) {
        a(KICK to "X-------X-------", SN to "x.x.X.x.x.x.X.x.")
    }
    r("country_two_step", "Country two-step", "קאנטרי שתי-צעד", s, "4/4", 16, 120, 100..140) {
        a(KICK to "X-------X------x", RIM to "----X-------X---", PH to "x-x-x-x-x-x-x-x-")
    }
    r("bluegrass", "Bluegrass", "בלוגראס", s, "2/4", 8, 170, 140..200) {
        a(KICK to "X---X---", SN to "-.x.-xx.")
    }
    r("polka", "Polka", "פולקה", s, "2/4", 8, 120, 100..140) {
        a(KICK to "X---X---", SN to "--x--xx-", CR to "--o-----")
    }
    r("blues_shuffle", "Blues shuffle", "שאפל בלוז", s, "4/4", 12, 116, 90..140) {
        a(KICK to "X-----X-----", SN to "---X-----X--", RD to "x-xx-xx-xx-x")
    }
    r("slow_blues", "Slow blues 12/8", "בלוז איטי 12/8", s, "4/4", 12, 60, 46..72) {
        a(KICK to "X-----X-----", SN to "---X-----X--", HH to "xxxxxxxxxxxx")
    }
    r("gospel_shuffle", "Gospel shuffle", "שאפל גוספל", s, "4/4", 12, 130, 110..150) {
        a(KICK to "X--x-xX--x-x", SN to "---X-----X--", HH to "x-xx-xx-xx-x", TMB to "---x-----x--")
    }
    r("zydeco", "Zydeco", "זיידקו", s, "4/4", 16, 130, 110..150) {
        a(KICK to "X--xX---X--xX---", SN to "--x---x---x---x-", CAB to "x.x.x.x.x.x.x.x.")
    }
    r("folk_rock", "Folk rock (tambourine)", "פולק רוק (טמבורין)", s, "4/4", 16, 116, 100..132) {
        a(KICK to "X---X---X---X---", TMB to "x-xxx-xxx-xxx-xx", SN to "----x-------x---")
    }
    r("irish_jig", "Irish jig (bodhrán)", "ג'יג אירי (בודהראן)", s, "6/8", 12, 120, 100..140, kit = "drums.world", regions = listOf("Ireland")) {
        a(FL to "X-.-x-X-.-x-", FH to "--x-----x---")
    }
    r("irish_reel", "Irish reel (bodhrán)", "ריל אירי (בודהראן)", s, "4/4", 16, 110, 96..124, kit = "drums.world", regions = listOf("Ireland")) {
        a(FL to "X-o-x-o-X-o-x-o-", FH to "-.-.-.-.-.-.-.-.")
    }
    r("bolero_ravel", "Boléro (orchestral snare)", "בולרו (תוף סנר תזמורתי)", s, "3/4", 18, 72, 64..80) {
        a(SN to "X--xxxX--xxxX--X--", KICK to "X-----------------")
    }
    r("march", "Military march", "מארש צבאי", s, "4/4", 16, 116, 100..128) {
        a(KICK to "X---X---X---X---", SN to "X.xxX.x.X.xxX.xx", CR to "x-------x-------")
    }
    r("oom_pah", "Oom-pah (schlager)", "אום-פה (שלאגר)", s, "4/4", 16, 128, 110..140) {
        a(KICK to "X-------X-------", SN to "----x-------x---", HH to "----x-------x---", CR to "--------x-------")
    }
    r("cajun_waltz", "Cajun waltz", "ואלס קייג'ן", s, "3/4", 12, 120, 100..140) {
        a(KICK to "X-----------", SN to "----x---x---", TRI to "x.x.x.x.x.x.")
    }
}
