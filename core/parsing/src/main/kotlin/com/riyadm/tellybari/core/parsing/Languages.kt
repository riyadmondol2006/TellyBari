package com.riyadm.tellybari.core.parsing

import java.util.Locale

/**
 * Language handling. IPTV-org's index.language.m3u uses English language names as group titles ("Bengali",
 * "Panjabi"); the model stores ISO 639-3 codes ("ben", "pan").
 */
object Languages {
    /** Codes that mean "no language information" and are therefore never stored. */
    private val NOT_A_LANGUAGE = setOf("und", "zxx", "mis", "mul")

    /**
     * English name -> ISO 639-3, for every language name used in IPTV-org's index.language.m3u on 2026-12-07.
     * Generated from https://iptv-org.github.io/api/languages.json (IPTV-org data, Unlicense). Names not listed
     * here fall back to the platform's locale data, and stay unknown when that has no match.
     */
    private val byEnglishName: Map<String, String> = hashMapOf(
        "abkhazian" to "abk",
        "acoli" to "ach",
        "adhola" to "adh",
        "afghan sign language" to "afg",
        "afrikaans" to "afr",
        "ahom" to "aho",
        "albanian" to "sqi",
        "algerian sign language" to "asp",
        "alur" to "alz",
        "amharic" to "amh",
        "arabic" to "ara",
        "armenian" to "hye",
        "assamese" to "asm",
        "assyrian neo-aramaic" to "aii",
        "ayizo gbe" to "ayb",
        "aymara" to "aym",
        "azerbaijani" to "aze",
        "bambara" to "bam",
        "bashkir" to "bak",
        "basque" to "eus",
        "belarusian" to "bel",
        "bengali" to "ben",
        "bhojpuri" to "bho",
        "bisa" to "bib",
        "bosnian" to "bos",
        "buamu" to "box",
        "bulgarian" to "bul",
        "burmese" to "mya",
        "catalan" to "cat",
        "cebuano" to "ceb",
        "central atlas tamazight" to "tzm",
        "central kurdish" to "ckb",
        "chenoua" to "cnu",
        "chewa" to "nya",
        "chhattisgarhi" to "hne",
        "chiga" to "cgg",
        "chinese" to "zho",
        "croatian" to "hrv",
        "czech" to "ces",
        "danish" to "dan",
        "dari (parsi)" to "prd",
        "dhivehi" to "div",
        "dholuo" to "luo",
        "dimili" to "zza",
        "dutch" to "nld",
        "dyula" to "dyu",
        "egyptian arabic" to "arz",
        "english" to "eng",
        "estonian" to "est",
        "ewe" to "ewe",
        "fataleka" to "far",
        "filipino" to "fil",
        "finnish" to "fin",
        "fon" to "fon",
        "french" to "fra",
        "fulah" to "ful",
        "gaelic" to "gla",
        "galician" to "glg",
        "ganda" to "lug",
        "georgian" to "kat",
        "german" to "deu",
        "gikuyu" to "kik",
        "goan konkani" to "gom",
        "gourmanchéma" to "gux",
        "greek" to "ell",
        "guadeloupean creole french" to "gcf",
        "guarani" to "grn",
        "gujarati" to "guj",
        "haitian" to "hat",
        "hausa" to "hau",
        "hebrew" to "heb",
        "herero" to "her",
        "hindi" to "hin",
        "hiri motu" to "hmo",
        "hmong" to "hmn",
        "huizhou chinese" to "czh",
        "hungarian" to "hun",
        "icelandic" to "isl",
        "indonesian" to "ind",
        "inuktitut" to "iku",
        "irish" to "gle",
        "isekiri" to "its",
        "islander creole english" to "icr",
        "italian" to "ita",
        "japanese" to "jpn",
        "javanese" to "jav",
        "kabiyè" to "kbp",
        "kabyle" to "kab",
        "kannada" to "kan",
        "kapampangan" to "pam",
        "kazakh" to "kaz",
        "khmer" to "khm",
        "khorasani turkish" to "kmz",
        "kinyarwanda" to "kin",
        "kirghiz" to "kir",
        "kituba (congo)" to "mkw",
        "konabéré" to "bbo",
        "kongo" to "kon",
        "konkani (macrolanguage)" to "kok",
        "konzo" to "koo",
        "korean" to "kor",
        "kumam" to "kdi",
        "kurdish" to "kur",
        "lahnda" to "lah",
        "lango (uganda)" to "laj",
        "lao" to "lao",
        "latin" to "lat",
        "latvian" to "lav",
        "letzeburgesch" to "ltz",
        "lingala" to "lin",
        "lithuanian" to "lit",
        "lobi" to "lob",
        "luba-lulua" to "lua",
        "lushai" to "lus",
        "lyélé" to "lee",
        "macedonian" to "mkd",
        "maithili" to "mai",
        "makasar" to "mak",
        "malay" to "msa",
        "malayalam" to "mal",
        "maltese" to "mlt",
        "mandarin chinese" to "cmn",
        "mandinka" to "mnk",
        "maori" to "mri",
        "marathi" to "mar",
        "marka" to "rkm",
        "matya samo" to "stj",
        "maya samo" to "sym",
        "min nan chinese" to "nan",
        "mongolian" to "mon",
        "montenegrin" to "cnr",
        "moroccan sign language" to "xms",
        "mossi" to "mos",
        "nepali" to "nep",
        "northern dagara" to "dgi",
        "norwegian" to "nor",
        "nyankole" to "nyn",
        "nyoro" to "nyo",
        "odia" to "ory",
        "oriya (macrolanguage)" to "ori",
        "panjabi" to "pan",
        "papiamento" to "pap",
        "paraguayan guaraní" to "gug",
        "pashto" to "pus",
        "persian" to "fas",
        "polish" to "pol",
        "portuguese" to "por",
        "pulaar" to "fuc",
        "quechua" to "que",
        "romanian" to "ron",
        "romany" to "rom",
        "rundi" to "run",
        "russian" to "rus",
        "saint lucian creole french" to "acf",
        "samoan" to "smo",
        "santali" to "sat",
        "serbian" to "srp",
        "serrano" to "ser",
        "sicilian" to "scn",
        "sindhi" to "snd",
        "sinhala" to "sin",
        "slovak" to "slk",
        "slovenian" to "slv",
        "somali" to "som",
        "south african sign language" to "sfs",
        "south ndebele" to "nbl",
        "southern samo" to "sbd",
        "spanish" to "spa",
        "standard arabic" to "arb",
        "sundanese" to "sun",
        "swahili" to "swa",
        "swati" to "ssw",
        "swedish" to "swe",
        "tachawit" to "shy",
        "tachelhit" to "shi",
        "tagalog" to "tgl",
        "tajik" to "tgk",
        "tamashek" to "tmh",
        "tamasheq" to "taq",
        "tamil" to "tam",
        "tarifit" to "rif",
        "tatar" to "tat",
        "telugu" to "tel",
        "thai" to "tha",
        "tibetan" to "bod",
        "tigre" to "tig",
        "tigrinya" to "tir",
        "tok pisin" to "tpi",
        "tooro" to "ttj",
        "tsonga" to "tso",
        "tumzabt" to "mzb",
        "turkish" to "tur",
        "turkmen" to "tuk",
        "uighur" to "uig",
        "ukrainian" to "ukr",
        "urdu" to "urd",
        "uzbek" to "uzb",
        "venda" to "ven",
        "vietnamese" to "vie",
        "vincentian creole english" to "svc",
        "welsh" to "cym",
        "western frisian" to "fry",
        "wolof" to "wol",
        "xhosa" to "xho",
        "yakut" to "sah",
        "yoruba" to "yor",
        "yucatec maya" to "yua",
        "yue chinese" to "yue",
        "zarma" to "dje",
        "zulu" to "zul",
    )

    private val platformByName: Map<String, String> by lazy {
        val map = HashMap<String, String>()
        for (code in Locale.getISOLanguages()) {
            val locale = Locale.forLanguageTag(code)
            val name = locale.getDisplayLanguage(Locale.ENGLISH).lowercase(Locale.ROOT)
            val iso3 = runCatching { locale.isO3Language }.getOrNull()
            if (name.isNotEmpty() && name != code && !iso3.isNullOrEmpty()) map.putIfAbsent(name, iso3)
        }
        map
    }

    /** ISO 639-3 code for an English language name ("Bengali" -> "ben"), or null when unknown. */
    fun codeForEnglishName(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val key = name.trim().lowercase(Locale.ROOT)
        val code = byEnglishName[key] ?: platformByName[key] ?: return null
        return code.takeIf { it !in NOT_A_LANGUAGE }
    }

    /**
     * Normalises one code: 3-letter codes are kept (lowercase), 2-letter codes are converted to ISO 639-3
     * ("bn" -> "ben"). Returns null for anything else.
     */
    fun normalizeCode(code: String?): String? {
        if (code.isNullOrBlank()) return null
        val c = code.trim().lowercase(Locale.ROOT)
        if (c.any { it !in 'a'..'z' }) return null
        val iso3 = when (c.length) {
            3 -> c
            2 -> runCatching { Locale.forLanguageTag(c).isO3Language }.getOrNull()?.takeIf { it.length == 3 }
            else -> null
        }
        return iso3?.takeIf { it !in NOT_A_LANGUAGE }
    }

    /** Parses a `tvg-language` attribute: names or codes separated by ';' or ','. */
    fun fromAttribute(value: String?): List<String> {
        if (value.isNullOrBlank()) return emptyList()
        return value.split(';', ',')
            .mapNotNull { part -> normalizeCode(part) ?: codeForEnglishName(part) }
            .distinct()
            .take(MAX_LANGUAGES)
    }

    const val MAX_LANGUAGES = 8
}
