package dev.theaddonn.goodpuppy.i18n

/**
 * A language the app can be read in, in the order the pickers list them. Spanish and English are the
 * website's own wording; the others are translations made for the app.
 */
enum class Language(
    val code: String,
    /** Its name in itself, so that it can be found whatever the app is showing. */
    val label: String,
    internal val strings: Map<String, String>,
    /** Day and short month, as the browser writes {day: "numeric", month: "short"}. Months count from 1. */
    val shortDate: (day: Int, month: Int) -> String,
) {
    GERMAN("de", "Deutsch", DE, { d, m -> "$d. ${MONTHS_DE[m - 1]}" }),
    ENGLISH("en", "English", Strings.EN, { d, m -> "${MONTHS_EN[m - 1]} $d" }),
    SPANISH("es", "Español", Strings.ES, { d, m -> "$d ${MONTHS_ES[m - 1]}" }),
    FRENCH("fr", "Français", FR, { d, m -> "$d ${MONTHS_FR[m - 1]}" }),
    ITALIAN("it", "Italiano", IT, { d, m -> "$d ${MONTHS_IT[m - 1]}" }),
    DUTCH("nl", "Nederlands", NL, { d, m -> "$d ${MONTHS_NL[m - 1]}" }),
    POLISH("pl", "Polski", PL, { d, m -> "$d ${MONTHS_PL[m - 1]}" }),
    PORTUGUESE("pt", "Português", PT, { d, m -> "$d de ${MONTHS_PT[m - 1]}" }),
    RUSSIAN("ru", "Русский", RU, { d, m -> "$d ${MONTHS_RU[m - 1]}" }),
    JAPANESE("ja", "日本語", JA, { d, m -> "${m}月${d}日" }),
    CHINESE("zh", "简体中文", ZH, { d, m -> "${m}月${d}日" }),
    ;

    /** What the server is told: the website knows only its own two languages. */
    val serverCode: String get() = if (code == "es") "es" else "en"

    companion object {
        /** The language of a stored code. Spanish, the website's default, for anything unknown. */
        fun of(code: String): Language = entries.firstOrNull { it.code == code } ?: SPANISH

        /** The first of the phone's [preferred] language tags ("de-AT") that the app speaks, if any. */
        fun best(preferred: List<String>): Language? = preferred.firstNotNullOfOrNull { tag ->
            val primary = tag.substringBefore('-').substringBefore('_').lowercase()
            entries.firstOrNull { it.code == primary }
        }
    }
}

private val MONTHS_DE = "Jan. Feb. März Apr. Mai Juni Juli Aug. Sept. Okt. Nov. Dez.".split(' ')
private val MONTHS_EN = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split(' ')
private val MONTHS_ES = "ene feb mar abr may jun jul ago sept oct nov dic".split(' ')
private val MONTHS_FR = "janv. févr. mars avr. mai juin juil. août sept. oct. nov. déc.".split(' ')
private val MONTHS_IT = "gen feb mar apr mag giu lug ago set ott nov dic".split(' ')
private val MONTHS_NL = "jan feb mrt apr mei jun jul aug sep okt nov dec".split(' ')
private val MONTHS_PL = "sty lut mar kwi maj cze lip sie wrz paź lis gru".split(' ')
private val MONTHS_PT = "jan. fev. mar. abr. mai. jun. jul. ago. set. out. nov. dez.".split(' ')
private val MONTHS_RU = "янв. февр. мар. апр. мая июн. июл. авг. сент. окт. нояб. дек.".split(' ')
