package studio.nigun.rhythm

/*
 * Arabic iqa'at. Skeletons (dum/tek) follow MaqamWorld's iqa' notation (maqamworld.com/en/iqaa) and
 * the common darbuka variations collected by BabaYagaMusic ("Middle Eastern Dance Rhythm Diagrams").
 * Notation: one character per step, D doum, T tek, k ka, S slap; '.' rest. Grids are 16ths unless the
 * comment says otherwise.
 */
internal fun RhythmCollector.arabic() {
    val ar = Style.ARABIC
    val egypt = listOf("Egypt")
    val levant = listOf("Levant")

    r("maqsum", "Maqsum", "מקסום", ar, "4/4", 16, 100, 75..140, translit = "Maqsum", arabic = "مقسوم",
        aliases = listOf("maksoum", "maqsoum", "wahda saghira", "duyek"), regions = egypt + levant, structure = "D T - T D - T -") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/maqsum.php, notation image checked 2026-12)")
        darbukaLayers()
        a(*dt("D . T . . . T . D . . . T . . ."))
        b(*dt("D . T . k . T . D . k . T . t k"))             // walking maqsum
        c(*dt("D . S . t k S . D . t k S . t k"))             // with slaps
        d(*riq("D . T . k , T , D , k , T , k ,"), RQ to "x.o.x.o.x.o.x.o.") // riq
        fill(*dt("D . T . k . T . D . t k t k S S"))
        fill2(*dt("D . T k T k T k S . S . S k T ."))
        intro(*dt("T . . . T . . . T . . . T k T k"))
    }
    r("baladi", "Baladi (Masmoudi Saghir)", "בלדי (מסמודי סע'יר)", ar, "4/4", 16, 96, 70..130, translit = "Baladi", arabic = "بلدي",
        aliases = listOf("beledi", "masmoudi saghir", "masmudi saghir", "little masmoudi", "מסמודי"), regions = egypt, structure = "D D - T D - T -") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/baladi.php, notation image checked 2026-12); Masmoudi Saghir = Baladi per Hossam Ramzy, Rhythms of the Middle East (darbuka method)")
        darbukaLayers()
        a(*dt("D . D . . . T . D . . . T . . ."))
        b(*dt("D . D . t k T . D . t k T . t k"))
        c(*dt("D k D . t k t k D . t k T . t k"))
        d(*dt("D . D . k . T . D . k . T . t k"), SGC to "x-o-x-o-x-o-x-o-") // with sagat
        fill(*dt("D . D . t k T . D k T k T k S ."))
    }
    r("saidi", "Saidi", "סעידי", ar, "4/4", 16, 104, 80..130, translit = "Sa'idi", arabic = "صعيدي",
        aliases = listOf("saiidi", "sahidi", "tahtib"), regions = listOf("Upper Egypt"), structure = "D T - D D - T -") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/saidi.php, notation image checked 2026-12)")
        darbukaLayers(riq = "")
        a(*dt("D . T . . . D . D . . . T . . ."))
        b(*dt("D . T . t k D . D . t k T . t k"))
        c(*dt("D k S . k k D D D . t k S . t k"))
        d(*tabl("D . T . . . D . D . . . T . T ."))
        fill(*dt("D . T . t k D . D . T k T k S ."))
    }
    r("wahda", "Wahda", "וחדה", ar, "4/4", 16, 80, 55..110, translit = "Wahda", arabic = "وحدة",
        aliases = listOf("wahda tawila", "wahded tawila", "wihda"), regions = egypt, structure = "D - - T - - T -") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/wahda.php, notation image checked 2026-12)")
        darbukaLayers()
        a(*dt("D . . . . . T . . . . . T . . ."))
        b(*dt("D . t k t k T . t k t k T . . ."))
        c(*dt("D . . k t . T . . k t . T . k ."))
    }
    r("wahda_w_nuss", "Wahda w-Nuss (Sombati)", "וחדה ו-נוס (סומבטי)", ar, "4/4", 16, 76, 55..110, translit = "Wahda wa Nuss", arabic = "وحدة ونص",
        aliases = listOf("sombati", "sonbati", "wahde u nas", "dar e noss"), regions = egypt + levant, structure = "D - - T - - T - D - - - T - - -") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/wahda_w_nuss.php) [notation image not re-checked]")
        darbukaLayers()
        a(*dt("D . . T . . T . D . . . T . . ."))
        b(*dt("D . k T . k T . D . D k T . . ."))
        c(*dt("D . k T . k T . D . k k T . k k"))
        d(*dt("D . t k T . K . D . . . T . . ."))
    }
    r("wahda_kabira", "Wahda Kabira", "וחדה כבירה", ar, "8/4", 32, 70, 50..100, translit = "Wahda Kabira", arabic = "وحدة كبيرة",
        aliases = listOf("wahda kebira", "wahda el kevira"), regions = egypt, structure = "D - - T - - T - | D - - - T - - - (quarters: D . T . T D . T .)") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/wahda_kabira.php, notation image checked 2026-12)")
        darbukaLayers(riq = "B", roll = "B")
        a(*dt("D . . . . . T . . . . . T . . . D . . . . . . . T . . . . . . ."))
        b(*dt("D . t k t . T . t k t . T . k . D . t k t k t . T . t k t . t k"))
    }
    r("masmoudi_kabir", "Masmoudi Kabir", "מסמודי כביר", ar, "8/4", 32, 80, 55..110, translit = "Masmudi Kabir", arabic = "مصمودي كبير",
        aliases = listOf("masmudi kabir", "big masmoudi", "masmoudi"), regions = egypt, structure = "D D - T D - T T (quarters)") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/masmudi_kabir.php, notation image checked 2026-12)")
        darbukaLayers()
        a(*dt("D . . . D . . . . . . . T . . . D . . . . . . . T . . . T . . ."))
        b(*dt("D . . . D . . . t . k . T . k . D . . . t . t . T . . . T . k ."))
        c(*dt("D . . . D . . . t k t k T . . . D . t k t k t . T k t k T . t k"))
    }
    r("masmoudi_walking", "Masmoudi (3-doum, walking)", "מסמודי הולך (3 דום)", ar, "8/4", 32, 84, 60..110, translit = "Masmudi Mashi",
        aliases = listOf("walking masmoudi", "3 doum masmoudi"), regions = egypt, structure = "D D D - T - - - (quarters)") {
        a(*dt("D . . . D . . . D . . . . . . . T . . . . . . . . . . . . . . ."))
        b(*dt("D . . . D . . . D . . . t k t k T . . . t k t k T . t k t k t k"))
    }
    r("malfuf", "Malfuf", "מלפוף", ar, "2/4", 8, 140, 110..190, translit = "Malfuf", arabic = "ملفوف",
        aliases = listOf("malfouf", "laff", "leff", "baladi malfuf"), regions = egypt, structure = "D - - T - - T -") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/malfuf.php, notation image checked 2026-12)")
        darbukaLayers(tekka = "D")
        a(*dt("D . . T . . T ."))
        b(*dt("D . k T . k T ."))
        c(*dt("D k t K t k T k"))
        d(*dt("D k k S k k S k"))
        fill(*dt("D k T k T k S ."))
    }
    r("ayoub", "Ayoub", "איוב", ar, "2/4", 8, 120, 90..190, translit = "Ayyub", arabic = "أيوب",
        aliases = listOf("ayyub", "ayub", "zar", "zaar"), regions = egypt + levant, structure = "D - - k D - T -") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/ayyub.php, notation image checked 2026-12)")
        darbukaLayers(tekka = "D")
        a(*dt("D . . k D . T ."))
        b(*dt("D . k k D . t ."))
        c(*dt("D k t k D . S ."))
        fill(*dt("D k T k T k S S"))
    }
    r("bayou", "Bayou", "באיו", ar, "2/4", 8, 126, 100..180, translit = "Bayou", aliases = listOf("bayouk", "bayu"), regions = egypt,
        structure = "D - - D D - T -") {
        a(*dt("D . k D D . T ."))
        b(*dt("D . k D D . S ."), RQ to "x.x.x.x.")
    }
    r("karachi", "Karachi", "קראצ'י", ar, "2/4", 8, 120, 90..170, translit = "Karachi", arabic = "كراتشي",
        aliases = listOf("karatchi", "kartachi"), regions = egypt, structure = "T - - - T - D -") {
        a(*dt("T . . k T . D ."))
        b(*dt("T . . . T . D ."))
        c(*dt("T k t k T . D ."))
    }
    r("fallahi", "Fallahi", "פלאחי", ar, "2/4", 8, 140, 110..190, translit = "Fallahi", arabic = "فلاحي",
        aliases = listOf("felahi", "fellahi"), regions = egypt, structure = "D k T k D - T -") {
        a(*dt("D k T k D . T ."))
        b(*dt("D t . t D . t ."))
        c(*dt("D k t k D k t ~"))
    }
    r("fox", "Fox (Vox)", "פוקס", ar, "2/4", 8, 116, 90..140, translit = "Fox", arabic = "فوكس", aliases = listOf("vox", "foks"),
        regions = egypt, structure = "D - T - D - T -") {
        a(*dt("D . T . D . T ."))
        b(*dt("D . P . D . P ."))
    }
    r("wahda_saghira", "Wahda Saghira", "וחדה סע'ירה", ar, "2/4", 8, 110, 80..150, translit = "Wahda Saghira", arabic = "وحدة صغيرة",
        aliases = listOf("wahda sayra", "wahda saira", "wahda basita", "haja", "haje"), regions = egypt + listOf("Iraq"), structure = "D - - - T - T -") {
        a(*dt("D . . . T . T ."))
        b(*dt("D . D . T . T ."))
        c(*dt("D . . . T T T T"))
    }
    r("samai_darij", "Sama'i Darij (Arabic waltz)", "סמאעי דארג' (ואלס ערבי)", ar, "3/4", 12, 120, 90..170, translit = "Sama'i Darij",
        arabic = "سماعي دارج", aliases = listOf("darij", "daraj", "vals", "valz"), regions = egypt + levant, structure = "D T T") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/samai_darij.php, notation image checked 2026-12)")
        darbukaLayers()
        a(*dt("D . . . T . . . T . . ."))
        b(*dt("D . k . T . k . T . k ."))
        c(*dt("D . . k T . k . T . k ."))
    }
    r("samai_thaqil", "Sama'i Thaqil", "סמאעי ת'קיל", ar, "10/8", 20, 120, 80..150, translit = "Sama'i Thaqil", arabic = "سماعي ثقيل",
        aliases = listOf("samai thakil", "heavy samai", "aksak semai"), regions = egypt + levant + listOf("Turkey"),
        structure = "D - - T - D D T - -") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/samai_thaqil.php, notation image checked 2026-12)")
        darbukaLayers(roll = "")
        a(*dt("D . . . . . T . . . D . D . T . . . . ."))
        b(*dt("D . . . . . T . . . D . D . T . . . . k"))
        c(*dt("D . t k t k T . t k D . D . T . t k t k"))
    }
    r("dawr_hindi", "Dawr Hindi", "דאוור הינדי", ar, "7/8", 14, 110, 80..150, translit = "Dawr Hindi", arabic = "دور هندي",
        aliases = listOf("devr-i hindi", "dawr indi"), regions = egypt + levant + listOf("Turkey"), structure = "D T T D - T -") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/dawr_hindi.php) [notation image not re-checked]")
        darbukaLayers()
        a(*dt("D . T . T . D . . . T . . ."))
        b(*dt("D . T k T . D . t k T . t k"))
        c(*riq("D . T , T , D , k , T , k ,"), RQ to "x.o.o.x.o.o.o.")
    }
    r("jurjina", "Jurjina", "ג'ורג'ינה", ar, "10/8", 20, 130, 100..180, translit = "Jurjina", arabic = "جورجينا",
        aliases = listOf("jurjuna", "curcuna", "gurgina", "10/16"), regions = listOf("Iraq", "Turkey", "Armenia"), structure = "D - T T - D - T - -") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/jurjina.php) [notation image not re-checked]")
        a(*dt("D . . . T . T . . . D . . . T . . . . ."))
        b(*dt("D . . . T . T . . . D . T . T . . . T ."))
        c(*dt("D . k . T . T . k . D . k . T . k . t ."))
    }
    r("sudasi", "Sudasi", "סודאסי", ar, "6/4", 24, 100, 70..130, translit = "Sudasi", arabic = "سداسي", regions = egypt,
        structure = "D t k T D | D t k T D | D - T -") {
        a(*dt("D . t k T . D . D . t k T . D . D . . . T . . ."))
        b(*dt("D . t k T . D . D . t k T . D . D . k . T . t k"))
    }
    r("murabba", "Murabba'", "מורבע", ar, "13/4", 26, 120, 90..150, translit = "Murabba'", arabic = "مربع", regions = egypt + levant,
        structure = "D T T D - T - T - T T D - (quarters)") {
        a(*dt("D . T . T . D . . . T . . . T . . . T . T . D . . ."))
        b(*dt("D . T k T . D . t k T . t k T . t k T . T . D . t k"))
    }
    r("mudawwar", "Mudawwar (Shami)", "מודוואר (שאמי)", ar, "10/4", 20, 120, 90..150, translit = "Mudawwar Shami", arabic = "مدور شامي",
        regions = listOf("Syria"), structure = "T - D - T - D D D - (quarters)") {
        a(*dt("T . . . D . . . T . . . D . D . D . . ."))
        b(*dt("T . k . D . k . T . k . D . D . D . t k"))
    }
    r("nawari", "Nawari (Dabke)", "נוארי (דבקה)", ar, "4/4", 16, 116, 90..150, translit = "Nawari", arabic = "نواري",
        aliases = listOf("dabke", "dabka", "debka", "דבקה", "دبكة"), regions = levant + listOf("Lebanon"), structure = "T D - T D - T -") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/nawari.php, notation image checked 2026-12) (Levantine folk music and dabke line dances)")
        darbukaLayers(); layer(Ornaments.claps("CD"))
        a(*dt("T . D . . . T . D . . . T . . ."))
        b(*dt("T . D . t k T . D . t k t . t k"))
        c(*dt("S . D . t k S . D . t k S . t k"))
        d(*tabl("T . D . . . T . D . . . T . T ."))      // on the tabl, as with the zurna
    }
    r("zaffa", "Zaffa", "זפה", ar, "4/4", 16, 100, 80..124, translit = "Zaffa", arabic = "زفة", aliases = listOf("zeffa", "el zaffa", "wedding procession"),
        regions = egypt, structure = "D - T k T - T - D - T - T - - -") {
        source("MaqamWorld iqa' page (maqamworld.com/en/iqaa/zaffa.php, notation image checked 2026-12)")
        darbukaLayers(sagat = "CD")
        a(*dt("D . T k T . T . D . T . T . . ."))
        b(*dt("D . D . D . t . t k t k t . t ."))
        c(*dt("D t t . t . t . D . t . t . . ."), SGO to "x-o-x-o-x-o-x-o-")
    }
    // ---- weddings. The skeletons are MaqamWorld's (Nawari for the dabke line, Zaffa for the procession);
    // the orchestration (tabl doubling the doums, claps, sagat, the tabl's tak pickups) is the app's own
    // arrangement of what wedding bands play [not from a written source].
    r("dabke_wedding", "Dabke (Levantine wedding)", "דבקה (חתונה לבנטינית)", ar, "4/4", 16, 126, 104..150, translit = "Dabke", arabic = "دبكة",
        aliases = listOf("dabka", "debka", "dabkeh", "shamaliyya", "dal'ona", "dalouna", "דבקה", "דבקה חתונה", "levant wedding"),
        regions = levant + listOf("Lebanon", "Palestine", "Syria", "Jordan"), structure = "T D - T D - T -") {
        source("Nawari skeleton per MaqamWorld (maqamworld.com/en/iqaa/nawari.php: 'Levantine folk music and dabke line dances'); tabl/darbuka/claps orchestration: the app's own [not from a written source]")
        a(*dt("T . D . . . T . D . . . T . . ."), *tabl("- . D . . . - . D . . . - . t t"))
        b(*dt("T . D . . k T . D . . k T . . k"), *tabl("t . D . . . t . D . . . t . t t"))
        c(*dt("T . D . t k T . D . t k T . t k"), *tabl("t . D . . . t . D . t . t . t t"))
        d(*dt("S . D k t k S . D k t k S k t k"), *tabl("t t D . t . t t D . t t t . t t"))
        fill(*dt("T . D . T k T k T k T k S . S ."), *tabl("D . D . D . D . D t D t D . D ."))
        fill2(*dt("D . . . D . . . D . D . D k D k"), *tabl("D . . . D . . . D . D . D . D ."))
        intro(*tabl("D . . . D . . . D . D . D t t t"))
        end(*dt("T . D . . . T . D . T . D . . ."), *tabl("t . D . . . t . D . t . D . . ."))
        darbukaLayers(tekka = "D", riq = "", roll = "D")
        layer(Ornaments.claps("BCD"))
    }
    r("zaffa_wedding", "Zaffa (wedding procession)", "זפה (תהלוכת חתונה)", ar, "4/4", 16, 104, 88..124, translit = "Zaffa", arabic = "زفة",
        aliases = listOf("zeffa", "zaffet el arousa", "wedding zaffa", "זפה חתונה"), regions = egypt + levant,
        structure = "D - T k T - T - D - T - T - - -") {
        source("Zaffa skeleton per MaqamWorld (maqamworld.com/en/iqaa/zaffa.php, notation image checked 2026-12); tabl and sagat orchestration: the app's own [not from a written source]")
        a(*dt("D . T k T . T . D . T . T . . ."), *tabl("D . . . . . . . D . . . . . . ."), SGO to "x-------x-------")
        b(*dt("D . T k T . T . D . T k T . t k"), *tabl("D . . . t . . . D . . . t . . ."))
        c(*dt("D . T k T k T k D . T k T . t k"), *tabl("D . . . t . t . D . . . t . t ."), SGO to "x---------------")
        d(*dt("D k T k T k T k D k T k T k S k"), *tabl("D . t . t . t . D . t . t . t t"), SGO to "x-------x-------")
        fill(*dt("D . T k T k T k D . D . S . S ."), *tabl("D . . . . . . . D . D . D . D ."))
        darbukaLayers(tekka = "D", riq = "", roll = "", sagat = "BCD")
        layer(Ornaments.claps("CD"))
    }
    r("hachaa", "Hacha'a", "האצ'אע", ar, "4/4", 16, 110, 90..140, translit = "Hacha'", arabic = "هچع", aliases = listOf("hachaa", "hacha"),
        regions = listOf("Iraq"), structure = "D - T T T - T T") {
        a(*dt("D . . . T . T . T . . . T . T ."))
        b(*dt("D . k . T . T . T . k . T . T k"))
    }
    r("rumba_arabi", "Rumba (Arabic)", "רומבה ערבית", ar, "4/4", 16, 96, 76..120, translit = "Rumba", arabic = "رومبا", regions = egypt,
        structure = "D - - T - - D -") {
        a(*dt("D . . . . . T . . . . . D . . ."))
        b(*dt("D . t k t k T . t k t k D . t k"))
    }
    r("bolero_arabi", "Bolero (Arabic)", "בולרו ערבי", ar, "4/4", 16, 84, 66..110, translit = "Bolero", regions = egypt,
        structure = "D - T - T - D -") {
        a(*dt("D . . k T . k . T . k . D . . ."))
        b(*dt("D . . . T . . . T . . . D . . ."))
    }
    r("khaleeji", "Khaleeji", "ח'ליג'י", ar, "2/4", 8, 100, 80..130, translit = "Khaliji", arabic = "خليجي",
        aliases = listOf("khaliji", "khaligi", "saudi", "saudii", "gulf"), regions = listOf("Gulf"), structure = "D - - D - - T -") {
        a(*dt("D . k D . k T k"), CLP to "---x--x-")
        b(*dt("D . . D . . T ."), CLP to "------x-")
        c(*dt("D D . D D . T ."), CLP to "--x--x-x")
    }
    r("ghawazee", "Ghawazee", "ע'וואזי", ar, "4/4", 16, 104, 84..130, translit = "Ghawazi", arabic = "غوازي", regions = egypt,
        structure = "D - D D - - T -") {
        a(*dt("D . . . D . D . . . . . T . . ."))
        b(*dt("D . t k D . D . t k t . T . . ."))
        c(*dt("D . t k D . D . t k t . T k t k"), SGC to "x.x.x.x.x.x.x.x.")
    }
    r("jerk", "Jerk (Nubian)", "ג'רק (נובי)", ar, "4/4", 16, 120, 100..150, translit = "Jaark", aliases = listOf("jaark", "sherk", "nubian"),
        regions = listOf("Nubia", "Egypt"), structure = "D - T - D D T -") {
        a(*dt("D . . . T . . . D D . . T . . ."))
        b(*dt("D . D . T . . k D D . k T . . ."))
        c(*dt("D . k k T . t k D D t k T . t k"))
    }
    r("thurayya", "Thurayya", "ת'וריא", ar, "5/8", 10, 120, 90..160, translit = "Thurayya", arabic = "ثريا", regions = egypt + levant,
        structure = "D - T - T") {
        a(*dt("D . . . T . . . T ."))
        b(*dt("D . t k T . t k T k"))
    }
    r("katakufti", "Katakufti", "קטקופטי", ar, "8/8", 16, 110, 80..150, translit = "Katakufti", arabic = "كاتاكوفتي", regions = egypt + levant,
        structure = "D T T D - T - T") {
        a(*dt("D . T k T . D . t k T . t k T k"))
        b(*dt("D . T . T . D . . . T . . . T ."))
    }
    r("bambi", "Bambi", "במבי", ar, "8/4", 16, 130, 100..170, translit = "Bambi", regions = egypt, structure = "D - - T - - T - - T - - D - D -") {
        a(*dt("D . . T . . T . . T . . D . D ."))
        b(*dt("D . T k . k T . T k . k D . D ."))
    }
    r("adani", "Adani (Yemenite)", "עדני (תימני)", ar, "4/4", 16, 104, 84..130, translit = "Adani", arabic = "عدني", aliases = listOf("yemeni", "תימני"),
        regions = listOf("Yemen"), structure = "D - - T D D - -") {
        a(*dt("D . . . . . T . D . D . . . . ."))
        b(*dt("D . t k t . T . D . D . t k t k"))
    }
    r("maghrebi_68", "Maghrebi 6/8", "מגרבי 6/8", ar, "6/8", 12, 110, 80..150, translit = "Maghrebi", aliases = listOf("maghreb", "north african", "מרוקאי"),
        regions = listOf("Morocco", "Algeria", "Tunisia"), structure = "T - - T D -") {
        a(*bendir("T . . . . . T . D . . ."))
        b(*bendir("T . k . k . T . D . . ."), *dt("D . . . . . . . . . . ."))
    }
    r("moroccan_6", "Moroccan 6 (hemiola)", "מרוקאי 6 (המיולה)", ar, "6/8", 12, 120, 90..160, translit = "Chaabi 6/8",
        aliases = listOf("chaabi", "shaabi maghribi", "moroccan"), regions = listOf("Morocco"), structure = "3+3 | 2+2+2") {
        a(*dt("D . k . k . T . k . k . D . k . S . k . S . k ."))
        b(*dt("T . k t D k T . k t D k T . k t D k T . k t D k"))
        c(*dt("T . t k D k T . T . t k D k T . T . t k D k T ."))
    }

    // ---- the long classical iqa'at (MaqamWorld), for muwashshahat, bashraf and sama'i forms; written in eighths
    val cl = egypt + levant
    r("nawakht", "Nawakht", "נוואח'ת", ar, "7/4", 14, 140, 100..180, translit = "Nawakht", arabic = "نوخت", regions = cl,
        structure = "D - T D - T T (quarters)") {
        a(*dt("D . . . T . D . . . T . T ."))
        b(*dt("D . k . T . D . k . T . T k"))
    }
    r("awis", "'Awis", "עוויס", ar, "11/8", 22, 130, 100..170, translit = "'Awis", arabic = "عويص", regions = cl,
        structure = "D - T D - T T D D - T") {
        a(*dt("D . . . T . D . . . T . T . D . D . . . T ."))
    }
    r("dharafat", "Dharafat", "ד'רפאת", ar, "13/8", 26, 130, 100..170, translit = "Dharafat", arabic = "ظرافات", regions = cl,
        structure = "D - - T - - D - D D T - -") {
        a(*dt("D . . . . . T . . . . . D . . . D . D . T . . . . ."))
    }
    r("muhajjar", "Muhajjar", "מוחג'ר", ar, "14/4", 28, 150, 110..190, translit = "Muhajjar", arabic = "محجر", regions = cl,
        structure = "D D D - T - D - T - T - T T (quarters)") {
        a(*dt("D . D . D . . . T . . . D . . . T . . . T . . . T . T ."))
    }
    r("mukhammas", "Mukhammas", "מוח'מס", ar, "16/4", 32, 150, 110..190, translit = "Mukhammas", arabic = "مخمس", regions = cl,
        structure = "D - D - D - T - T - T T D - T T (quarters)") {
        a(*dt("D . . . D . . . D . . . T . . . T . . . T . T . D . . . T . T ."))
    }
    r("khosh_rang", "Khosh Rang", "ח'וש רנג", ar, "17/8", 34, 130, 100..170, translit = "Khosh Rang", arabic = "خوش رنك", regions = cl,
        structure = "D - T D - D D T - T T - D D T - T") {
        a(*dt("D . . . T . D . . . D . D . T . . . T . T . . . D . D . T . . . T ."))
    }
    r("fakhit", "Fakhit", "פאח'ית", ar, "20/4", 40, 150, 110..190, translit = "Fakhit", arabic = "فاخت", regions = cl,
        structure = "D T D DD | T - T - | T T D - | T T D - | T - T T (quarters)") {
        a(*dt("D . T . D . D D T . . . T . . . T . T . D . . . T . T . D . . . T . . . T . T ."))
    }
    r("awfar", "Awfar Masri", "אופר מצרי", ar, "19/4", 38, 150, 110..190, translit = "Awfar", arabic = "أوفر", regions = egypt,
        structure = "D - D - | - - T - | T - D - | D T - | T - - - (quarters)") {
        a(*dt("D . . . D . . . . . . . T . . . T . . . D . . . D . T . . . T . . . . . . ."))
    }
    r("mudawwar_masri", "Mudawwar Masri", "מודוואר מצרי", ar, "12/4", 24, 130, 100..170, translit = "Mudawwar Masri", arabic = "مدور مصري", regions = egypt,
        structure = "T - D - T - D D D - T - (quarters)") {
        a(*dt("T . . . D . . . T . . . D . D . D . . . T . . ."))
    }
    r("nawakht_hindi", "Nawakht Hindi", "נוואח'ת הינדי", ar, "16/4", 32, 150, 110..190, translit = "Nawakht Hindi", arabic = "نوخت هندي", regions = cl,
        structure = "D D D - T D - T T D - T D - T T (quarters)") {
        a(*dt("D . D . D . . . T . D . . . T . T . D . . . T . D . . . T . T ."))
    }
}
